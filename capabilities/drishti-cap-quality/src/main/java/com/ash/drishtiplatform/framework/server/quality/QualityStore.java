/*
 * Project Drishti · Any data. Any domain. One grammar.
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY AND CONFIDENTIAL.
 *
 * This file is the confidential and proprietary property of Ashutosh Sinha.
 * Unauthorised copying, use, modification, distribution or disclosure of this
 * file, via any medium, is strictly prohibited except with the express prior
 * written permission of the copyright holder.
 *
 * See the LICENSE file in the root of this repository for the full terms.
 */
package com.ash.drishtiplatform.framework.server.quality;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;

/**
 * The results of the checks and the data holds, in {@code quality_result} and {@code quality_hold} of the identity database (both
 * complete schema files): every node reads the same rows. Holds are never deleted; results older than the kept days are.
 */
public final class QualityStore {

    /** One stored result row: the rule's result with where and when it ran. */
    public record Stored(String runId, String pack, String kind, LocalDate date, String loadId, RuleResult result, long atMs) {}

    /** A data hold of a kind on a date: {@code held}, {@code releasing} (a four-eyes release waits for approval) or {@code released}. */
    public record Hold(String id, String pack, String kind, LocalDate date, String rule, String runId, String reason, String placedBy, long placedAtMs,
            String state, String releasedBy, Long releasedAtMs, String releaseReason) {

        public static final String HELD = "held";
        public static final String RELEASING = "releasing";
        public static final String RELEASED = "released";

        /** True while the hold stops official records and scheduled sends. */
        public boolean active() {
            return !RELEASED.equals(state);
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {};
    private final DataSource ds;

    public QualityStore(DataSource ds) {
        this.ds = ds;
    }

    // ---- results ---------------------------------------------------------------------------------------------------------------------

    /** Writes the results of one run. */
    public void save(String runId, String pack, String kind, LocalDate date, String loadId, List<RuleResult> results, long atMs) {
        tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO quality_result (run_id, pack, kind, business_date, load_id, rule_name, rule_kind, on_fail, state,"
                    + " checked, failing, value, limit_text, sample_keys, words, fields, source, at_ms) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)")) {
                for (RuleResult r : results) {
                    ps.setString(1, runId);
                    ps.setString(2, pack);
                    ps.setString(3, kind);
                    ps.setString(4, date.toString());
                    ps.setString(5, loadId);
                    ps.setString(6, r.rule());
                    ps.setString(7, r.word());
                    ps.setString(8, r.onFail());
                    ps.setString(9, r.state());
                    ps.setLong(10, r.checked());
                    ps.setLong(11, r.failing());
                    if (r.value() == null) {
                        ps.setNull(12, Types.DOUBLE);
                    } else {
                        ps.setDouble(12, r.value());
                    }
                    ps.setString(13, r.limit());
                    ps.setString(14, json(r.sampleKeys()));
                    ps.setString(15, r.words());
                    ps.setString(16, json(r.fields()));
                    ps.setString(17, r.source());
                    ps.setLong(18, atMs);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            return null;
        });
    }

    /** The newest result of each rule of a kind on a date (contract runs and engine findings alike), in rule-name order. */
    public List<Stored> latest(String kind, LocalDate date) {
        return tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT r.* FROM quality_result r JOIN (SELECT rule_name, MAX(at_ms) AS m FROM quality_result"
                    + " WHERE kind = ? AND business_date = ? GROUP BY rule_name) l ON r.rule_name = l.rule_name AND r.at_ms = l.m"
                    + " WHERE r.kind = ? AND r.business_date = ? ORDER BY r.rule_name")) {
                ps.setString(1, kind);
                ps.setString(2, date.toString());
                ps.setString(3, kind);
                ps.setString(4, date.toString());
                return rows(ps);
            }
        });
    }

    /** Every result of a kind between two dates (inclusive), newest first, at most {@code limit}. */
    public List<Stored> results(String kind, LocalDate from, LocalDate to, String rule, int limit) {
        return tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM quality_result WHERE kind = ? AND business_date >= ? AND business_date <= ?"
                    + (rule == null ? "" : " AND rule_name = ?") + " ORDER BY at_ms DESC, rule_name")) {
                ps.setString(1, kind);
                ps.setString(2, from.toString());
                ps.setString(3, to.toString());
                if (rule != null) {
                    ps.setString(4, rule);
                }
                ps.setMaxRows(Math.max(1, limit));
                return rows(ps);
            }
        });
    }

    /** The values of a rule on dates before {@code date}, the newest result of each date, newest date first (row counts, totals). */
    public List<Double> previous(String kind, String rule, LocalDate date, int n) {
        return tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT business_date, value FROM quality_result WHERE kind = ? AND rule_name = ? AND business_date < ?"
                    + " AND value IS NOT NULL ORDER BY business_date DESC, at_ms DESC")) {
                ps.setString(1, kind);
                ps.setString(2, rule);
                ps.setString(3, date.toString());
                List<Double> out = new ArrayList<>();
                String last = null;
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next() && out.size() < n) {
                        String d = rs.getString(1);
                        if (!d.equals(last)) {
                            out.add(rs.getDouble(2));
                            last = d;
                        }
                    }
                }
                return out;
            }
        });
    }

    /** Removes results stored before {@code beforeMs}; returns how many. */
    public int purge(long beforeMs) {
        return tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM quality_result WHERE at_ms < ?")) {
                ps.setLong(1, beforeMs);
                return ps.executeUpdate();
            }
        });
    }

    private static List<Stored> rows(PreparedStatement ps) throws SQLException {
        List<Stored> out = new ArrayList<>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                double v = rs.getDouble("value");
                Double value = rs.wasNull() ? null : v;
                RuleResult r = new RuleResult(rs.getString("rule_name"), rs.getString("rule_kind"), rs.getString("on_fail"), rs.getString("state"),
                        rs.getLong("checked"), rs.getLong("failing"), value, rs.getString("limit_text"), list(rs.getString("sample_keys")),
                        rs.getString("words"), list(rs.getString("fields")), rs.getString("source"));
                out.add(new Stored(rs.getString("run_id"), rs.getString("pack"), rs.getString("kind"), LocalDate.parse(rs.getString("business_date")),
                        rs.getString("load_id"), r, rs.getLong("at_ms")));
            }
        }
        return out;
    }

    // ---- holds -----------------------------------------------------------------------------------------------------------------------

    /** Places a hold; returns it. */
    public Hold place(Hold h) {
        tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO quality_hold (hold_id, pack, kind, business_date, rule_name, run_id, reason, placed_by,"
                    + " placed_at_ms, state) VALUES (?,?,?,?,?,?,?,?,?,?)")) {
                ps.setString(1, h.id());
                ps.setString(2, h.pack());
                ps.setString(3, h.kind());
                ps.setString(4, h.date().toString());
                ps.setString(5, h.rule());
                ps.setString(6, h.runId());
                ps.setString(7, h.reason());
                ps.setString(8, h.placedBy());
                ps.setLong(9, h.placedAtMs());
                ps.setString(10, h.state());
                ps.executeUpdate();
            }
            return null;
        });
        return h;
    }

    /** Moves a hold to {@code state} (releasing or released) with who, when and why; false when it was released already. */
    public boolean move(String id, String state, String by, long atMs, String reason) {
        return tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE quality_hold SET state = ?, released_by = ?, released_at_ms = ?, release_reason = ?"
                    + " WHERE hold_id = ? AND state <> ?")) {
                ps.setString(1, state);
                ps.setString(2, by);
                ps.setLong(3, atMs);
                ps.setString(4, reason);
                ps.setString(5, id);
                ps.setString(6, Hold.RELEASED);
                return ps.executeUpdate() == 1;
            }
        });
    }

    /** A release asked for and rejected: the hold is held again, the request's who and why cleared. */
    public boolean back(String id) {
        return tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE quality_hold SET state = ?, released_by = NULL, released_at_ms = NULL, release_reason = NULL"
                    + " WHERE hold_id = ? AND state = ?")) {
                ps.setString(1, Hold.HELD);
                ps.setString(2, id);
                ps.setString(3, Hold.RELEASING);
                return ps.executeUpdate() == 1;
            }
        });
    }

    /** One hold by id. */
    public Optional<Hold> hold(String id) {
        return tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM quality_hold WHERE hold_id = ?")) {
                ps.setString(1, id);
                List<Hold> l = holds(ps);
                return l.isEmpty() ? Optional.<Hold>empty() : Optional.of(l.get(0));
            }
        });
    }

    /** The holds of a kind on a date (null kind: every kind; null date: every date), newest first; {@code activeOnly} leaves released ones out. */
    public List<Hold> holds(String kind, LocalDate date, boolean activeOnly) {
        return tx(c -> {
            StringBuilder sql = new StringBuilder("SELECT * FROM quality_hold WHERE 1 = 1");
            List<String> args = new ArrayList<>();
            if (kind != null) {
                sql.append(" AND kind = ?");
                args.add(kind);
            }
            if (date != null) {
                sql.append(" AND business_date = ?");
                args.add(date.toString());
            }
            if (activeOnly) {
                sql.append(" AND state <> ?");
                args.add(Hold.RELEASED);
            }
            sql.append(" ORDER BY placed_at_ms DESC");
            try (PreparedStatement ps = c.prepareStatement(sql.toString())) {
                for (int i = 0; i < args.size(); i++) {
                    ps.setString(i + 1, args.get(i));
                }
                return holds(ps);
            }
        });
    }

    private static List<Hold> holds(PreparedStatement ps) throws SQLException {
        List<Hold> out = new ArrayList<>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                long ra = rs.getLong("released_at_ms");
                Long releasedAt = rs.wasNull() ? null : ra;
                out.add(new Hold(rs.getString("hold_id"), rs.getString("pack"), rs.getString("kind"), LocalDate.parse(rs.getString("business_date")),
                        rs.getString("rule_name"), rs.getString("run_id"), rs.getString("reason"), rs.getString("placed_by"), rs.getLong("placed_at_ms"),
                        rs.getString("state"), rs.getString("released_by"), releasedAt, rs.getString("release_reason")));
            }
        }
        return out;
    }

    // ---- plumbing --------------------------------------------------------------------------------------------------------------------

    private interface Work<T> {
        T run(Connection c) throws SQLException;
    }

    private <T> T tx(Work<T> w) {
        try (Connection c = ds.getConnection()) {
            boolean auto = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                T t = w.run(c);
                c.commit();
                return t;
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(auto);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("the data quality tables could not be read or written: " + e.getMessage(), e);
        }
    }

    static String json(List<String> l) {
        try {
            return JSON.writeValueAsString(l == null ? List.of() : l);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    static List<String> list(String s) {
        if (s == null || s.isBlank()) {
            return List.of();
        }
        try {
            return JSON.readValue(s, STRINGS);
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }
}
