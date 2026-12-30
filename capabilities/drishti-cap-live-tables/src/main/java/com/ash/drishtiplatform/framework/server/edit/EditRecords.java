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
package com.ash.drishtiplatform.framework.server.edit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.sql.DataSource;

/**
 * What an applied change leaves in the Drishti database besides its log row (ADMIN_GUIDE.md › The design and its reasons, section 5.2): <b>overlays</b>
 * ({@code drishti_overlay}: a dated value laid over the source's at read time, with the source's value beside it), <b>owned</b> values
 * ({@code drishti_owned}: the kind is Drishti's own), and each record's <b>version</b> ({@code drishti_edit_version}: +1 per applied
 * change, the {@code basedOn} a form opens on). The writes run on the apply's own connection and transaction; an overlay or owned
 * row already written for a change id is not written again (a replayed apply is safe). Reads are cached per record; a write takes the
 * record out of the cache for as long as its transaction is open and drops what is cached once it ends ({@link EditLog#afterTx}), so the
 * moment an apply commits (and its state "applied" can be read) every read shows the new value, with no wait for {@link #forget}.
 */
public final class EditRecords {

    public static final String ACTIVE = "active";
    public static final String WITHDRAWN = "withdrawn";

    private static final ObjectMapper JSON = new ObjectMapper();

    /**
     * One overlay value.
     *
     * @param path the record's field ({@code $.NOTIONAL}, or a row of a page: {@code $.TRADES[TRADE_ID=MX-1].NOTIONAL})
     * @param value the value laid over the source's
     * @param sourceValue what the source said when it was applied
     * @param businessDate from when it holds
     * @param until the last date it holds, or null
     */
    public record Overlay(String changeId, String path, String kind, String entity, Object value, Object sourceValue, LocalDate businessDate,
            LocalDate until, String state, String by, Instant appliedAt) {

        public boolean validOn(LocalDate d) {
            return d == null || !businessDate.isAfter(d) && (until == null || !until.isBefore(d));
        }
    }

    /** One owned value. */
    public record Owned(String kind, String entity, String path, Object value, String changeId, String by, Instant at) {}

    /**
     * Every row write-back holds for a kind (the routes that read a kind whole lay them over as sparse cells): its active overlays,
     * oldest first, its owned values, and its revision.
     *
     * @param revision empty when nothing was ever written to the kind; else the count of its rows and a hash of what identifies them
     *     (each overlay's change, path, record and state; each owned value's record, path and change), so it is the same on every node
     *     that holds the same rows, survives a restart, and moves when a change is applied or withdrawn
     */
    public record KindRows(List<Overlay> overlays, List<Owned> owned, String revision) {
        static final KindRows NONE = new KindRows(List.of(), List.of(), "");
    }

    private final DataSource ds;
    // per entity read once any edit exists (soak audit H11): bounded since 2.9.7, 100,000 entities each and an idle hour; a miss reads the table
    private final Map<String, List<Overlay>> overlayCache = com.github.benmanes.caffeine.cache.Caffeine.newBuilder().maximumSize(100_000)
            .expireAfterAccess(java.time.Duration.ofHours(1)).<String, List<Overlay>>build().asMap();
    private final Map<String, List<Owned>> ownedCache = com.github.benmanes.caffeine.cache.Caffeine.newBuilder().maximumSize(100_000)
            .expireAfterAccess(java.time.Duration.ofHours(1)).<String, List<Owned>>build().asMap();
    private final java.util.concurrent.atomic.AtomicLong forgotten = new java.util.concurrent.atomic.AtomicLong();
    // records a transaction is writing (how many open writes each): read from the database and never cached until the write ends
    private final Map<String, Integer> writing = new java.util.concurrent.ConcurrentHashMap<>();
    // per kind, every row (read once per kind and kept until a write to the kind): sparse, as write-back is
    private final Map<String, KindRows> kindCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, Integer> writingKinds = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile boolean any = true;

    public EditRecords(DataSource ds) {
        this.ds = ds;
        any = probe();
    }

    /**
     * True when the database holds any write-back row: any overlay, withdrawn ones too (a kind whose corrections were all withdrawn keeps
     * its revision across a restart), or any owned value; true as well when it cannot tell (the reads then go to the database).
     */
    private boolean probe() {
        try (Connection c = ds.getConnection(); PreparedStatement s = c.prepareStatement("SELECT 1 FROM drishti_overlay LIMIT 1")) {
            try (ResultSet r = s.executeQuery(); PreparedStatement o = c.prepareStatement("SELECT 1 FROM drishti_owned LIMIT 1"); ResultSet r2 = o.executeQuery()) {
                return r.next() || r2.next();
            }
        } catch (SQLException e) {
            return true;
        }
    }

    /**
     * False while nothing was ever written: reads skip the database entirely (a site that never edits pays nothing). A node that started
     * empty learns of another node's first correction from its broadcast ({@link #forget}) or, when that was missed, from the next
     * {@link #forgetAll} (every 30 s), which probes the database again while this is false: other nodes are at most 30 s behind.
     */
    public boolean any() {
        return any;
    }

    // ------------------------------------------------------------------------------------------------------- writes (in the apply's tx)

    /** Writes an overlay row unless this change already wrote this path. */
    public void overlay(Connection c, Overlay o) throws SQLException {
        writing(o.kind(), o.entity());
        try (PreparedStatement s = c.prepareStatement("INSERT INTO drishti_overlay (change_id, path, kind, entity, value, source_value, business_date, "
                + "valid_until, state, by_user, applied_at) SELECT ?,?,?,?,?,?,?,?,?,?,? WHERE NOT EXISTS (SELECT 1 FROM drishti_overlay WHERE change_id = ? AND path = ?)")) {
            s.setString(1, o.changeId());
            s.setString(2, o.path());
            s.setString(3, o.kind());
            s.setString(4, o.entity());
            s.setString(5, json(o.value()));
            s.setString(6, json(o.sourceValue()));
            s.setString(7, o.businessDate().toString());
            s.setString(8, o.until() == null ? null : o.until().toString());
            s.setString(9, ACTIVE);
            s.setString(10, o.by());
            s.setTimestamp(11, Timestamp.from(o.appliedAt()));
            s.setString(12, o.changeId());
            s.setString(13, o.path());
            s.executeUpdate();
        }
        any = true;
    }

    /** Sets an owned value (the newest change holds it). */
    public void owned(Connection c, Owned o) throws SQLException {
        writing(o.kind(), o.entity());
        try (PreparedStatement d = c.prepareStatement("DELETE FROM drishti_owned WHERE kind = ? AND entity = ? AND path = ?")) {
            d.setString(1, o.kind());
            d.setString(2, o.entity());
            d.setString(3, o.path());
            d.executeUpdate();
        }
        try (PreparedStatement s = c.prepareStatement("INSERT INTO drishti_owned (kind, entity, path, value, change_id, updated_by, updated_at) VALUES (?,?,?,?,?,?,?)")) {
            s.setString(1, o.kind());
            s.setString(2, o.entity());
            s.setString(3, o.path());
            s.setString(4, json(o.value()));
            s.setString(5, o.changeId());
            s.setString(6, o.by());
            s.setTimestamp(7, Timestamp.from(o.at()));
            s.executeUpdate();
        }
        any = true;
    }

    /** Moves a record's version up by one, unless {@code changeId} already moved it; returns the version now. */
    public long bump(Connection c, String key, String changeId, Instant at) throws SQLException {
        long now = 0;
        String last = null;
        try (PreparedStatement s = c.prepareStatement("SELECT version, change_id FROM drishti_edit_version WHERE change_key = ?")) {
            s.setString(1, key);
            try (ResultSet r = s.executeQuery()) {
                if (r.next()) {
                    now = r.getLong(1);
                    last = r.getString(2);
                }
            }
        }
        if (changeId.equals(last)) {
            return now;
        }
        if (last == null) {
            try (PreparedStatement s = c.prepareStatement("INSERT INTO drishti_edit_version (change_key, version, change_id, updated_at) VALUES (?,?,?,?)")) {
                s.setString(1, key);
                s.setLong(2, 1);
                s.setString(3, changeId);
                s.setTimestamp(4, Timestamp.from(at));
                s.executeUpdate();
            }
            return 1;
        }
        try (PreparedStatement s = c.prepareStatement("UPDATE drishti_edit_version SET version = version + 1, change_id = ?, updated_at = ? WHERE change_key = ?")) {
            s.setString(1, changeId);
            s.setTimestamp(2, Timestamp.from(at));
            s.setString(3, key);
            s.executeUpdate();
        }
        return now + 1;
    }

    /** Withdraws a change's overlays (a source that refused the command later, or an operator). */
    public void withdraw(Connection c, String changeId) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("SELECT DISTINCT kind, entity FROM drishti_overlay WHERE change_id = ?")) {
            s.setString(1, changeId);
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    writing(r.getString(1), r.getString(2));
                }
            }
        }
        try (PreparedStatement s = c.prepareStatement("UPDATE drishti_overlay SET state = ? WHERE change_id = ?")) {
            s.setString(1, WITHDRAWN);
            s.setString(2, changeId);
            s.executeUpdate();
        }
    }

    /**
     * A write to a record in the open transaction: until it ends the record is read from the database and never kept (a read now sees
     * the record as it was, a read after the commit the new value); when it ends, what was cached is dropped.
     */
    private void writing(String kind, String entity) {
        String key = Change.keyOf(kind, entity);
        writing.merge(key, 1, Integer::sum);                 // first marked, then counted: a read that missed the mark is never kept
        writingKinds.merge(kind, 1, Integer::sum);
        forget(kind, entity);
        EditLog.afterTx(() -> {
            forget(kind, entity);                            // dropped before the mark goes: no read in between keeps the old value
            writing.computeIfPresent(key, (k, n) -> n == 1 ? null : n - 1);
            writingKinds.computeIfPresent(kind, (k, n) -> n == 1 ? null : n - 1);
        });
    }

    /** Drops what is cached for a record (after an apply commits, or a follower learns one). */
    public void forget(String kind, String entity) {
        any = true;                                          // a change was applied to the record (here or on another node): rows exist
        forgotten.incrementAndGet();
        overlayCache.remove(Change.keyOf(kind, entity));
        ownedCache.remove(Change.keyOf(kind, entity));
        kindCache.remove(kind);
    }

    public void forgetAll() {
        forgotten.incrementAndGet();
        overlayCache.clear();
        ownedCache.clear();
        kindCache.clear();
        if (!any) {
            any = probe();                                   // another node's first correction, when its broadcast was missed
        }
    }

    /** Every row of a kind (see {@link KindRows}); read from the database while a write to the kind is open, else cached. */
    public KindRows ofKind(String kind) {
        if (!any) {
            return KindRows.NONE;
        }
        long before = forgotten.get();                       // taken before the write mark is looked at (see writing)
        if (writingKinds.containsKey(kind)) {
            return readKind(kind);
        }
        KindRows got = kindCache.get(kind);
        if (got == null) {
            got = readKind(kind);
            if (forgotten.get() == before && !writingKinds.containsKey(kind)) {
                kindCache.putIfAbsent(kind, got);
            }
        }
        return got;
    }

    private KindRows readKind(String kind) {
        List<Overlay> active = new ArrayList<>();
        List<Owned> owned = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        try (Connection c = ds.getConnection()) {
            try (PreparedStatement s = c.prepareStatement("SELECT change_id, path, kind, entity, value, source_value, business_date, valid_until, state, by_user, "
                    + "applied_at FROM drishti_overlay WHERE kind = ?")) {
                s.setString(1, kind);
                try (ResultSet r = s.executeQuery()) {
                    while (r.next()) {
                        ids.add("o\u001f" + r.getString(1) + "\u001f" + r.getString(2) + "\u001f" + r.getString(4) + "\u001f" + r.getString(9));
                        if (!ACTIVE.equals(r.getString(9))) {
                            continue;
                        }
                        String until = r.getString(8);
                        active.add(new Overlay(r.getString(1), r.getString(2), r.getString(3), r.getString(4), value(r.getString(5)), value(r.getString(6)),
                                LocalDate.parse(r.getString(7)), until == null ? null : LocalDate.parse(until), r.getString(9), r.getString(10),
                                EditLog.instant(r.getTimestamp(11))));
                    }
                }
            }
            try (PreparedStatement s = c.prepareStatement("SELECT kind, entity, path, value, change_id, updated_by, updated_at FROM drishti_owned WHERE kind = ?")) {
                s.setString(1, kind);
                try (ResultSet r = s.executeQuery()) {
                    while (r.next()) {
                        ids.add("w\u001f" + r.getString(2) + "\u001f" + r.getString(3) + "\u001f" + r.getString(5));
                        owned.add(new Owned(r.getString(1), r.getString(2), r.getString(3), value(r.getString(4)), r.getString(5), r.getString(6),
                                EditLog.instant(r.getTimestamp(7))));
                    }
                }
            }
        } catch (SQLException e) {
            throw EditLog.failed("read the write-back rows of " + kind, e);
        }
        active.sort(Comparator.comparing(Overlay::appliedAt).thenComparing(Overlay::changeId));
        return new KindRows(List.copyOf(active), List.copyOf(owned), revision(ids));
    }

    /** The count of a kind's rows and a hash of what identifies them, in a fixed order: the same rows give the same text on any node. */
    static String revision(List<String> ids) {
        if (ids.isEmpty()) {
            return "";
        }
        List<String> sorted = new ArrayList<>(ids);
        java.util.Collections.sort(sorted);
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            for (String id : sorted) {
                md.update(id.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                md.update((byte) '\n');
            }
            return sorted.size() + "-" + java.util.HexFormat.of().formatHex(md.digest(), 0, 8);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------------------------------------------- reads

    /** A record's active overlays, oldest first (a later one on the same path wins). */
    public List<Overlay> overlays(String kind, String entity) {
        if (!any) {
            return List.of();
        }
        String key = Change.keyOf(kind, entity);
        long before = forgotten.get();                       // taken before the write mark is looked at (see writing)
        if (writing.containsKey(key)) {
            return read(kind, entity);
        }
        List<Overlay> got = overlayCache.get(key);
        if (got == null) {                                   // read outside the map's lock; a concurrent reader may read it too
            got = read(kind, entity);
            if (forgotten.get() == before) {                 // nothing was applied meanwhile: safe to keep
                overlayCache.putIfAbsent(key, got);
            }
        }
        return got;
    }

    private List<Overlay> read(String kind, String entity) {
        List<Overlay> out = new ArrayList<>();
        try (Connection c = ds.getConnection();
                PreparedStatement s = c.prepareStatement("SELECT change_id, path, kind, entity, value, source_value, business_date, valid_until, state, by_user, "
                        + "applied_at FROM drishti_overlay WHERE kind = ? AND entity = ? AND state = ?")) {
            s.setString(1, kind);
            s.setString(2, entity);
            s.setString(3, ACTIVE);
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    String until = r.getString(8);
                    out.add(new Overlay(r.getString(1), r.getString(2), r.getString(3), r.getString(4), value(r.getString(5)), value(r.getString(6)),
                            LocalDate.parse(r.getString(7)), until == null ? null : LocalDate.parse(until), r.getString(9), r.getString(10),
                            EditLog.instant(r.getTimestamp(11))));
                }
            }
        } catch (SQLException e) {
            throw EditLog.failed("read the overlays of " + kind + " " + entity, e);
        }
        out.sort(Comparator.comparing(Overlay::appliedAt).thenComparing(Overlay::changeId));
        return List.copyOf(out);
    }

    /** The overlays of a record that hold on {@code date}, one per path (the newest wins). */
    public Map<String, Overlay> on(String kind, String entity, LocalDate date) {
        Map<String, Overlay> out = new LinkedHashMap<>();
        for (Overlay o : overlays(kind, entity)) {
            if (o.validOn(date)) {
                out.put(o.path(), o);
            }
        }
        return out;
    }

    /** A record's owned values. */
    public List<Owned> owned(String kind, String entity) {
        if (!any) {
            return List.of();
        }
        String key = Change.keyOf(kind, entity);
        long before = forgotten.get();                       // taken before the write mark is looked at (see writing)
        List<Owned> cached = writing.containsKey(key) ? null : ownedCache.get(key);
        if (cached != null) {
            return cached;
        }
        {
            List<Owned> out = new ArrayList<>();
            try (Connection c = ds.getConnection();
                    PreparedStatement s = c.prepareStatement("SELECT kind, entity, path, value, change_id, updated_by, updated_at FROM drishti_owned WHERE kind = ? AND entity = ?")) {
                s.setString(1, kind);
                s.setString(2, entity);
                try (ResultSet r = s.executeQuery()) {
                    while (r.next()) {
                        out.add(new Owned(r.getString(1), r.getString(2), r.getString(3), value(r.getString(4)), r.getString(5), r.getString(6),
                                EditLog.instant(r.getTimestamp(7))));
                    }
                }
            } catch (SQLException e) {
                throw EditLog.failed("read the owned values of " + kind + " " + entity, e);
            }
            List<Owned> got = List.copyOf(out);
            if (forgotten.get() == before && !writing.containsKey(key)) {
                ownedCache.putIfAbsent(key, got);
            }
            return got;
        }
    }

    /** A record's version (0: never changed through Drishti). */
    public long version(String key) {
        try (Connection c = ds.getConnection(); PreparedStatement s = c.prepareStatement("SELECT version FROM drishti_edit_version WHERE change_key = ?")) {
            s.setString(1, key);
            try (ResultSet r = s.executeQuery()) {
                return r.next() ? r.getLong(1) : 0;
            }
        } catch (SQLException e) {
            throw EditLog.failed("read a version", e);
        }
    }

    /** The overlays of every record that still differ from the source (the Open overlays report, decision 16.1). */
    public List<Overlay> open(int limit) {
        List<Overlay> out = new ArrayList<>();
        try (Connection c = ds.getConnection();
                PreparedStatement s = c.prepareStatement("SELECT change_id, path, kind, entity, value, source_value, business_date, valid_until, state, by_user, "
                        + "applied_at FROM drishti_overlay WHERE state = ? ORDER BY applied_at DESC LIMIT " + Math.max(1, Math.min(limit, 5_000)))) {
            s.setString(1, ACTIVE);
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    String until = r.getString(8);
                    out.add(new Overlay(r.getString(1), r.getString(2), r.getString(3), r.getString(4), value(r.getString(5)), value(r.getString(6)),
                            LocalDate.parse(r.getString(7)), until == null ? null : LocalDate.parse(until), r.getString(9), r.getString(10),
                            EditLog.instant(r.getTimestamp(11))));
                }
            }
        } catch (SQLException e) {
            throw EditLog.failed("read the open overlays", e);
        }
        return out;
    }

    /** Every overlay a change wrote, in any state (a follower copies them; a withdrawal names their records). */
    public List<Overlay> ofChange(String changeId) {
        List<Overlay> out = new ArrayList<>();
        try (Connection c = ds.getConnection();
                PreparedStatement s = c.prepareStatement("SELECT change_id, path, kind, entity, value, source_value, business_date, valid_until, state, by_user, "
                        + "applied_at FROM drishti_overlay WHERE change_id = ?")) {
            s.setString(1, changeId);
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    String until = r.getString(8);
                    out.add(new Overlay(r.getString(1), r.getString(2), r.getString(3), r.getString(4), value(r.getString(5)), value(r.getString(6)),
                            LocalDate.parse(r.getString(7)), until == null ? null : LocalDate.parse(until), r.getString(9), r.getString(10),
                            EditLog.instant(r.getTimestamp(11))));
                }
            }
        } catch (SQLException e) {
            throw EditLog.failed("read the overlays of " + changeId, e);
        }
        return out;
    }

    /** The owned values a change holds now. */
    public List<Owned> ownedOfChange(String changeId) {
        List<Owned> out = new ArrayList<>();
        try (Connection c = ds.getConnection();
                PreparedStatement s = c.prepareStatement("SELECT kind, entity, path, value, change_id, updated_by, updated_at FROM drishti_owned WHERE change_id = ?")) {
            s.setString(1, changeId);
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    out.add(new Owned(r.getString(1), r.getString(2), r.getString(3), value(r.getString(4)), r.getString(5), r.getString(6),
                            EditLog.instant(r.getTimestamp(7))));
                }
            }
        } catch (SQLException e) {
            throw EditLog.failed("read the owned values of " + changeId, e);
        }
        return out;
    }

    /** Sets an overlay's state as a follower learned it (the primary withdrew it). */
    public void state(Connection c, String changeId, String path, String state) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("UPDATE drishti_overlay SET state = ? WHERE change_id = ? AND path = ?")) {
            s.setString(1, state);
            s.setString(2, changeId);
            s.setString(3, path);
            s.executeUpdate();
        }
    }

    public Optional<Overlay> current(String kind, String entity, String path, LocalDate date) {
        return Optional.ofNullable(on(kind, entity, date).get(path));
    }

    static String json(Object v) {
        try {
            return v == null ? null : JSON.writeValueAsString(v);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("a value that cannot be written: " + e.getMessage(), e);
        }
    }

    static Object value(String json) {
        try {
            return json == null ? null : JSON.readValue(json, Object.class);
        } catch (JsonProcessingException e) {
            return json;
        }
    }
}
