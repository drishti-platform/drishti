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
package com.ash.drishtiplatform.framework.server.issues;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;

/** The issues, in {@code data_issue} of the identity database (both complete schema files): every node reads the same rows; never deleted. */
public final class IssueStore {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {};
    private final DataSource ds;

    public IssueStore(DataSource ds) {
        this.ds = ds;
    }

    /** The issue of a kind, date and rule, if any. */
    public Optional<Issue> find(String kind, LocalDate date, String rule) {
        return one("SELECT * FROM data_issue WHERE kind = ? AND business_date = ? AND rule_name = ?", kind, date.toString(), rule);
    }

    /** One issue by id. */
    public Optional<Issue> get(String id) {
        return one("SELECT * FROM data_issue WHERE issue_id = ?", id);
    }

    /**
     * Stores a new issue under the next number ({@code Q-<n>}); two nodes adding at once retry on the unique number. Returns it with its id.
     */
    public Issue add(Issue i) {
        for (int attempt = 0; ; attempt++) {
            try (Connection c = ds.getConnection()) {
                long seq;
                try (PreparedStatement ps = c.prepareStatement("SELECT COALESCE(MAX(seq), 0) + 1 FROM data_issue"); ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    seq = rs.getLong(1);
                }
                Issue saved = new Issue("Q-" + seq, seq, i.title(), i.source(), i.pack(), i.kind(), i.date(), i.rule(), i.columns(), i.sampleKeys(),
                        i.severity(), i.state(), i.owner(), i.due(), i.reasonCode(), i.reason(), i.waivedUntil(), i.openedBy(), i.openedAtMs(),
                        i.updatedAtMs(), i.lastRun(), i.failing());
                try (PreparedStatement ps = c.prepareStatement("INSERT INTO data_issue (issue_id, seq, title, source, pack, kind, business_date, rule_name,"
                        + " columns_json, sample_keys, severity, state, owner_user, due, reason_code, reason, waived_until, opened_by, opened_at_ms,"
                        + " updated_at_ms, last_run, failing) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)")) {
                    ps.setString(1, saved.id());
                    ps.setLong(2, seq);
                    ps.setString(3, saved.title());
                    ps.setString(4, saved.source());
                    ps.setString(5, saved.pack());
                    ps.setString(6, saved.kind());
                    ps.setString(7, saved.date().toString());
                    ps.setString(8, saved.rule());
                    ps.setString(9, json(saved.columns()));
                    ps.setString(10, json(saved.sampleKeys()));
                    ps.setString(11, saved.severity());
                    ps.setString(12, saved.state());
                    ps.setString(13, saved.owner());
                    ps.setString(14, saved.due() == null ? null : saved.due().toString());
                    ps.setString(15, saved.reasonCode());
                    ps.setString(16, saved.reason());
                    ps.setString(17, saved.waivedUntil() == null ? null : saved.waivedUntil().toString());
                    ps.setString(18, saved.openedBy());
                    ps.setLong(19, saved.openedAtMs());
                    ps.setLong(20, saved.updatedAtMs());
                    ps.setString(21, saved.lastRun());
                    ps.setLong(22, saved.failing());
                    ps.executeUpdate();
                }
                return saved;
            } catch (SQLException e) {
                Optional<Issue> there = find(i.kind(), i.date(), i.rule());
                if (there.isPresent()) {
                    return there.get();                          // another node opened the same issue first: one issue per kind, date and rule
                }
                if (attempt >= 3) {
                    throw new IllegalStateException("the issue could not be stored: " + e.getMessage(), e);
                }
            }
        }
    }

    /** Writes the issue's changing fields (state, owner, due, reason, waiver, counts, sample, last run). */
    public void update(Issue i) {
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement("UPDATE data_issue SET severity = ?, state = ?, owner_user = ?, due = ?,"
                + " reason_code = ?, reason = ?, waived_until = ?, updated_at_ms = ?, last_run = ?, failing = ?, sample_keys = ?, columns_json = ? WHERE issue_id = ?")) {
            ps.setString(1, i.severity());
            ps.setString(2, i.state());
            ps.setString(3, i.owner());
            ps.setString(4, i.due() == null ? null : i.due().toString());
            ps.setString(5, i.reasonCode());
            ps.setString(6, i.reason());
            ps.setString(7, i.waivedUntil() == null ? null : i.waivedUntil().toString());
            ps.setLong(8, i.updatedAtMs());
            ps.setString(9, i.lastRun());
            ps.setLong(10, i.failing());
            ps.setString(11, json(i.sampleKeys()));
            ps.setString(12, json(i.columns()));
            ps.setString(13, i.id());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("the issue could not be written: " + e.getMessage(), e);
        }
    }

    /** Marks the issue reminded on {@code day}; true for the one node that marks it first that day (the overdue notice goes once). */
    public boolean remind(String id, LocalDate day) {
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement("UPDATE data_issue SET reminded = ? WHERE issue_id = ?"
                + " AND (reminded IS NULL OR reminded <> ?)")) {
            ps.setString(1, day.toString());
            ps.setString(2, id);
            ps.setString(3, day.toString());
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new IllegalStateException("the issue could not be written: " + e.getMessage(), e);
        }
    }

    /** Issues by state (null: all), kind (null: all), newest first, at most {@code limit}. */
    public List<Issue> list(String state, String kind, int limit) {
        StringBuilder sql = new StringBuilder("SELECT * FROM data_issue WHERE 1 = 1");
        List<String> args = new ArrayList<>();
        if (state != null) {
            sql.append(" AND state = ?");
            args.add(state);
        }
        if (kind != null) {
            sql.append(" AND kind = ?");
            args.add(kind);
        }
        sql.append(" ORDER BY seq DESC");
        return rows(sql.toString(), Math.max(1, limit), args.toArray(String[]::new));
    }

    /** The live (open or acknowledged) issues of a kind on a date. */
    public int liveCount(String kind, LocalDate date) {
        return rows("SELECT * FROM data_issue WHERE kind = ? AND business_date = ? AND state IN ('open', 'acknowledged')", 1000, kind, date.toString()).size();
    }

    private Optional<Issue> one(String sql, String... args) {
        List<Issue> l = rows(sql, 1, args);
        return l.isEmpty() ? Optional.empty() : Optional.of(l.get(0));
    }

    private List<Issue> rows(String sql, int limit, String... args) {
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) {
                ps.setString(i + 1, args[i]);
            }
            ps.setMaxRows(limit);
            List<Issue> out = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new Issue(rs.getString("issue_id"), rs.getLong("seq"), rs.getString("title"), rs.getString("source"), rs.getString("pack"),
                            rs.getString("kind"), LocalDate.parse(rs.getString("business_date")), rs.getString("rule_name"), list(rs.getString("columns_json")),
                            list(rs.getString("sample_keys")), rs.getString("severity"), rs.getString("state"), rs.getString("owner_user"),
                            date(rs.getString("due")), rs.getString("reason_code"), rs.getString("reason"), date(rs.getString("waived_until")),
                            rs.getString("opened_by"), rs.getLong("opened_at_ms"), rs.getLong("updated_at_ms"), rs.getString("last_run"), rs.getLong("failing")));
                }
            }
            return out;
        } catch (SQLException e) {
            throw new IllegalStateException("the issues could not be read: " + e.getMessage(), e);
        }
    }

    private static LocalDate date(String s) {
        return s == null || s.isBlank() ? null : LocalDate.parse(s);
    }

    private static String json(List<String> l) {
        try {
            return JSON.writeValueAsString(l);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<String> list(String s) {
        try {
            return s == null || s.isBlank() ? List.of() : JSON.readValue(s, STRINGS);
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }
}
