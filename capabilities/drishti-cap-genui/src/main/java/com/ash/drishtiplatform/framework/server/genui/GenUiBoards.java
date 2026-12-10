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
package com.ash.drishtiplatform.framework.server.genui;

import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import javax.sql.DataSource;

/**
 * The board store (design 4.2, 4.4): the Sutra TEXT a user's agent published, never a row of data, in {@code drishti_genui_board} of the
 * identity database, so every node of a cluster answers for every board. One row per version; a board's id is 128 random bits and EVERY
 * read, write and delete is also an owner check: another user's board answers exactly as an unknown one (D8, author only). An ephemeral board
 * expires {@code ttlHours} after its last version ({@link #purgeExpired} removes it; an expired board is already absent to every read); a
 * kept board never does. The cap counts a user's live boards. Plain JDBC, the same statements on SQLite and PostgreSQL; times are epoch
 * milliseconds of the node's clock. The cap is exact on one node (a lock per owner) and can be exceeded by at most one board per other
 * node that publishes for the same user in the same instant.
 */
public final class GenUiBoards {

    /**
     * What a publish or a new version stores.
     *
     * @param keep {@code true} keeps the board, {@code false} makes it ephemeral, {@code null} (not said) leaves a new version as its board is (a new board: ephemeral)
     */
    public record Draft(String name, String sutra, String hash, String question, List<String> tables, List<String> fragments, Boolean keep) {}

    /**
     * One version of a board.
     *
     * @param expiresMs null for a kept board
     */
    public record Board(String id, int version, String owner, String name, String sutra, String hash, String question, List<String> tables,
            List<String> fragments, boolean kept, long createdMs, long updatedMs, Long expiresMs) {}

    private final DataSource ds;
    private final LongSupplier clock;
    private final long ttlMs;
    private final int cap;
    private final int versionsKept;
    private final SecureRandom random = new SecureRandom();
    private final ConcurrentHashMap<String, Object> locks = new ConcurrentHashMap<>();

    public GenUiBoards(DataSource ds, LongSupplier clock, int ttlHours, int cap, int versionsKept) {
        this.ds = ds;
        this.clock = clock;
        this.ttlMs = Math.max(1, ttlHours) * 3_600_000L;
        this.cap = Math.max(1, cap);
        this.versionsKept = Math.max(1, versionsKept);
    }

    public long ttlMinutes() {
        return ttlMs / 60_000L;
    }

    /** A new board, version 1; {@code 429} when the owner has {@code cap} live boards. */
    public Board create(String owner, Draft d) {
        synchronized (locks.computeIfAbsent(owner, k -> new Object())) {
            long now = clock.getAsLong();
            String id = newId();
            return inTx(c -> {
                if (count(c, owner, now) >= cap) {
                    throw new GenUiException(429, "DRS-429", "you have " + cap + " boards: delete one first (drishti.genui.board-cap)");
                }
                Board b = row(id, 1, owner, d, Boolean.TRUE.equals(d.keep()), now, now);
                insert(c, b);
                return b;
            });
        }
    }

    /** The next version of the owner's board; empty when it is not theirs, unknown or expired. */
    public Optional<Board> addVersion(String owner, String id, Draft d) {
        for (int attempt = 0; attempt < 4; attempt++) {
            long now = clock.getAsLong();
            try {
                Optional<Board> out = inTx(c -> {
                    Optional<Board> cur = latest(c, owner, id, now);
                    if (cur.isEmpty()) {
                        return Optional.<Board>empty();
                    }
                    boolean keep = d.keep() == null ? cur.get().kept() : d.keep();
                    if (keep != cur.get().kept()) {                       // a change of keeping is the board's, not one version's: every version follows
                        try (PreparedStatement s = c.prepareStatement("UPDATE drishti_genui_board SET kept = ?, expires_ms = ? WHERE board_id = ? AND owner_user = ?")) {
                            s.setInt(1, keep ? 1 : 0);
                            if (keep) {
                                s.setNull(2, Types.BIGINT);
                            } else {
                                s.setLong(2, now + ttlMs);
                            }
                            s.setString(3, id);
                            s.setString(4, owner);
                            s.executeUpdate();
                        }
                    }
                    Board b = row(id, cur.get().version() + 1, owner, d, keep, cur.get().createdMs(), now);
                    insert(c, b);
                    try (PreparedStatement s = c.prepareStatement("DELETE FROM drishti_genui_board WHERE board_id = ? AND version <= ?")) {
                        s.setString(1, id);
                        s.setInt(2, b.version() - versionsKept);
                        s.executeUpdate();
                    }
                    return Optional.of(b);
                });
                return out;
            } catch (UniqueClash e) {
                // another node wrote the same version first: read again and take the next
            }
        }
        throw new GenUiException(409, "DRS-409", "the board changed while you published: read it and publish again");
    }

    /** The owner's board, the newest version or the given one. */
    public Optional<Board> get(String owner, String id, Integer version) {
        long now = clock.getAsLong();
        return inTx(c -> version == null ? latest(c, owner, id, now) : one(c, owner, id, version, now));
    }

    /** The versions that exist, oldest first; empty for a board that is not the owner's. */
    public List<Integer> versions(String owner, String id) {
        long now = clock.getAsLong();
        return inTx(c -> {
            List<Integer> out = new ArrayList<>();
            if (latest(c, owner, id, now).isEmpty()) {
                return out;
            }
            try (PreparedStatement s = c.prepareStatement("SELECT version FROM drishti_genui_board WHERE board_id = ? AND owner_user = ? ORDER BY version")) {
                s.setString(1, id);
                s.setString(2, owner);
                try (ResultSet r = s.executeQuery()) {
                    while (r.next()) {
                        out.add(r.getInt(1));
                    }
                }
            }
            return out;
        });
    }

    /** The owner's live boards, newest version of each, most recently changed first. */
    public List<Board> list(String owner) {
        long now = clock.getAsLong();
        return inTx(c -> {
            List<Board> out = new ArrayList<>();
            try (PreparedStatement s = c.prepareStatement(SELECT + " WHERE owner_user = ? AND (expires_ms IS NULL OR expires_ms > ?) AND version = "
                    + "(SELECT MAX(x.version) FROM drishti_genui_board x WHERE x.board_id = drishti_genui_board.board_id) ORDER BY updated_ms DESC")) {
                s.setString(1, owner);
                s.setLong(2, now);
                try (ResultSet r = s.executeQuery()) {
                    while (r.next()) {
                        out.add(read(r));
                    }
                }
            }
            return out;
        });
    }

    /** Deletes one version of the owner's board (a version whose audit event could not be written); false when there is none. */
    public boolean deleteVersion(String owner, String id, int version) {
        return inTx(c -> {
            try (PreparedStatement s = c.prepareStatement("DELETE FROM drishti_genui_board WHERE board_id = ? AND owner_user = ? AND version = ?")) {
                s.setString(1, id);
                s.setString(2, owner);
                s.setInt(3, version);
                return s.executeUpdate() > 0;
            }
        });
    }

    /** Deletes every version of the owner's board; false when it is not theirs or unknown. */
    public boolean delete(String owner, String id) {
        long now = clock.getAsLong();
        return inTx(c -> {
            if (latest(c, owner, id, now).isEmpty()) {
                return false;
            }
            try (PreparedStatement s = c.prepareStatement("DELETE FROM drishti_genui_board WHERE board_id = ? AND owner_user = ?")) {
                s.setString(1, id);
                s.setString(2, owner);
                return s.executeUpdate() > 0;
            }
        });
    }

    /** Removes the boards whose time has passed; answers the newest version of each THIS call removed (another node's sweep is not counted twice). */
    public List<Board> purgeExpired() {
        long now = clock.getAsLong();
        return inTx(c -> {
            List<Board> gone = new ArrayList<>();
            try (PreparedStatement s = c.prepareStatement(SELECT + " WHERE expires_ms IS NOT NULL AND expires_ms <= ? AND version = "
                    + "(SELECT MAX(x.version) FROM drishti_genui_board x WHERE x.board_id = drishti_genui_board.board_id)")) {
                s.setLong(1, now);
                try (ResultSet r = s.executeQuery()) {
                    while (r.next()) {
                        gone.add(read(r));
                    }
                }
            }
            List<Board> mine = new ArrayList<>();
            for (Board b : gone) {
                try (PreparedStatement s = c.prepareStatement("DELETE FROM drishti_genui_board WHERE board_id = ? AND expires_ms IS NOT NULL AND expires_ms <= ?")) {
                    s.setString(1, b.id());
                    s.setLong(2, now);
                    if (s.executeUpdate() > 0) {
                        mine.add(b);
                    }
                }
            }
            return mine;
        });
    }

    // ---- statements ---------------------------------------------------------------------------------------------------------

    private static final String SELECT = "SELECT board_id, version, owner_user, name, sutra, sutra_hash, question, table_names, fragments, kept, "
            + "created_ms, updated_ms, expires_ms FROM drishti_genui_board";

    private Board row(String id, int version, String owner, Draft d, boolean keep, long created, long now) {
        return new Board(id, version, owner, d.name(), d.sutra(), d.hash(), d.question() == null ? "" : d.question(), List.copyOf(d.tables()),
                List.copyOf(d.fragments()), keep, created, now, keep ? null : now + ttlMs);
    }

    private static int count(Connection c, String owner, long now) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("SELECT COUNT(DISTINCT board_id) FROM drishti_genui_board WHERE owner_user = ? AND (expires_ms IS NULL OR expires_ms > ?)")) {
            s.setString(1, owner);
            s.setLong(2, now);
            try (ResultSet r = s.executeQuery()) {
                return r.next() ? r.getInt(1) : 0;
            }
        }
    }

    private static void insert(Connection c, Board b) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("INSERT INTO drishti_genui_board (board_id, version, owner_user, name, sutra, sutra_hash, question, "
                + "table_names, fragments, kept, created_ms, updated_ms, expires_ms) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            s.setString(1, b.id());
            s.setInt(2, b.version());
            s.setString(3, b.owner());
            s.setString(4, b.name());
            s.setString(5, b.sutra());
            s.setString(6, b.hash());
            s.setString(7, b.question());
            s.setString(8, String.join("\n", b.tables()));
            s.setString(9, String.join("\n", b.fragments()));
            s.setInt(10, b.kept() ? 1 : 0);
            s.setLong(11, b.createdMs());
            s.setLong(12, b.updatedMs());
            if (b.expiresMs() == null) {
                s.setNull(13, Types.BIGINT);
            } else {
                s.setLong(13, b.expiresMs());
            }
            s.executeUpdate();
        } catch (SQLException e) {
            if (clash(e)) {
                throw new UniqueClash();
            }
            throw e;
        }
    }

    /** The newest version when the board is live: expiry is judged on the newest version only, so an expired board never shows an older version in its place. */
    private static Optional<Board> latest(Connection c, String owner, String id, long now) throws SQLException {
        try (PreparedStatement s = c.prepareStatement(SELECT + " WHERE board_id = ? AND owner_user = ? ORDER BY version DESC LIMIT 1")) {
            s.setString(1, id);
            s.setString(2, owner);
            try (ResultSet r = s.executeQuery()) {
                return r.next() ? Optional.of(read(r)).filter(b -> b.expiresMs() == null || b.expiresMs() > now) : Optional.empty();
            }
        }
    }

    /** One version of a live board (the board's life is its newest version's). */
    private static Optional<Board> one(Connection c, String owner, String id, int version, long now) throws SQLException {
        if (latest(c, owner, id, now).isEmpty()) {
            return Optional.empty();
        }
        try (PreparedStatement s = c.prepareStatement(SELECT + " WHERE board_id = ? AND owner_user = ? AND version = ?")) {
            s.setString(1, id);
            s.setString(2, owner);
            s.setInt(3, version);
            try (ResultSet r = s.executeQuery()) {
                return r.next() ? Optional.of(read(r)) : Optional.empty();
            }
        }
    }

    private static Board read(ResultSet r) throws SQLException {
        long exp = r.getLong(13);
        Long expires = r.wasNull() ? null : exp;
        return new Board(r.getString(1), r.getInt(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6), r.getString(7), split(r.getString(8)),
                split(r.getString(9)), r.getInt(10) != 0, r.getLong(11), r.getLong(12), expires);
    }

    private static List<String> split(String s) {
        return s == null || s.isEmpty() ? List.of() : List.of(s.split("\n"));
    }

    private String newId() {
        byte[] b = new byte[16];
        random.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    /** Whether a path segment can be a board id at all (anything else is "not found" without a query). */
    public static boolean plausibleId(String id) {
        return id != null && id.matches("[A-Za-z0-9_-]{8,64}");
    }

    // ---- transactions -------------------------------------------------------------------------------------------------------

    static boolean clash(SQLException e) {
        String state = e.getSQLState();
        int code = e.getErrorCode();
        return "23505".equals(state) || code == 2067 || code == 1555 || String.valueOf(e.getMessage()).contains("UNIQUE constraint");   // a unique violation only: a NOT NULL fault is not a clash
    }

    private static final class UniqueClash extends RuntimeException {
        UniqueClash() {
            super("version exists", null, false, false);
        }
    }

    private interface Work<T> {
        T run(Connection c) throws SQLException;
    }

    private <T> T inTx(Work<T> w) {
        try (Connection c = ds.getConnection()) {
            c.setAutoCommit(false);
            try {
                T out = w.run(c);
                c.commit();
                return out;
            } catch (SQLException | RuntimeException e) {
                try {
                    c.rollback();
                } catch (SQLException again) {      // the database already rolled it back (SQLite, on a busy timeout): the first error is the one to report
                    e.addSuppressed(again);
                }
                throw e;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("the board store could not be reached: " + e.getMessage(), e);
        }
    }
}
