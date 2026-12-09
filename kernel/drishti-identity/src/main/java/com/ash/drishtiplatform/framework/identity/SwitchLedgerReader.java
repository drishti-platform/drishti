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
package com.ash.drishtiplatform.framework.identity;

import com.ash.drishtiplatform.framework.common.resolution.SwitchSnapshot;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Reads the switch ledger ({@code drishti_switch}) once, with plain JDBC and a {@code SELECT} only (i9b lane C): before the server's
 * context exists ({@code SwitchLedgerBoot}), and for the command line and tools that run with no server ({@code resolve --json}). The
 * same database settings as the identity pool ({@link IdentityProperties#databaseUrl()} and its user and password).
 *
 * <p>SQLite: the file is opened read-only and never created; a missing file or table is an empty ledger (a fresh site). The server keeps
 * the file in WAL mode, so this read never waits for a running server's writes. PostgreSQL: one short connection. A database that cannot
 * be read is an {@link Unreadable} in words: it never falls back to the switch files.
 */
public final class SwitchLedgerReader {

    /** The ledger's database could not be read: the start, or the command, stops here. */
    public static final class Unreadable extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        Unreadable(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private static final String SELECT = "SELECT scope, name, grantee, enabled, reason, actor, stamp, node, updated_at FROM drishti_switch";

    private SwitchLedgerReader() {
    }

    /** The ledger on the identity database {@code props} names, read for the node {@code node}. */
    public static SwitchSnapshot read(IdentityProperties props, String node) {
        return read(props.databaseUrl(), props.databaseUser(), props.databasePassword(), node);
    }

    public static SwitchSnapshot read(String url, String user, String password, String node) {
        String where = where(url);
        Properties p = new Properties();
        if (url.startsWith("jdbc:sqlite:")) {
            Path file = Path.of(url.substring("jdbc:sqlite:".length()).replaceFirst("\\?.*$", ""));
            if (!Files.isRegularFile(file)) {
                return new SwitchSnapshot(node, where, List.of());          // a fresh site: nothing switched yet, and nothing created
            }
            p.setProperty("open_mode", "1");                                // SQLITE_OPEN_READONLY: never creates, never writes
            p.setProperty("busy_timeout", "10000");
        } else {
            if (user != null && !user.isBlank()) {
                p.setProperty("user", user);
            }
            if (password != null && !password.isBlank()) {
                p.setProperty("password", password);
            }
            p.setProperty("connectTimeout", "5");
            p.setProperty("socketTimeout", "10");
            p.setProperty("loginTimeout", "5");
            p.setProperty("readOnly", "true");
        }
        try (Connection c = DriverManager.getConnection(url, p)) {
            if (!hasTable(c)) {
                return new SwitchSnapshot(node, where, List.of());
            }
            List<SwitchSnapshot.Entry> out = new ArrayList<>();
            try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(SELECT)) {
                while (rs.next()) {
                    out.add(new SwitchSnapshot.Entry(rs.getString(1), rs.getString(2), rs.getString(3), enabled(rs.getObject(4)), rs.getString(5),
                            rs.getString(6), rs.getLong(7), rs.getString(8), instant(rs.getObject(9))));
                }
            }
            return new SwitchSnapshot(node, where, out, overrides(c));
        } catch (SQLException e) {
            throw new Unreadable("the switch ledger in " + where + " cannot be read (" + e.getMessage() + "). The server does not start on the"
                    + " switch files instead: make the database reachable, or correct drishti.identity.database-url, -user and -password", e);
        }
    }

    /** The Admin-edited documents ({@code drishti_override}), read in the same pass: none when the table is not there yet (an older database). */
    private static List<SwitchSnapshot.Document> overrides(Connection c) throws SQLException {
        if (!hasTable(c, "drishti_override")) {
            return List.of();
        }
        List<SwitchSnapshot.Document> out = new ArrayList<>();
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery("SELECT scope, name, document, removed FROM drishti_override")) {
            while (rs.next()) {
                out.add(new SwitchSnapshot.Document(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4) != 0));
            }
        }
        return out;
    }

    private static boolean hasTable(Connection c) throws SQLException {
        return hasTable(c, "drishti_switch");
    }

    private static boolean hasTable(Connection c, String table) throws SQLException {
        for (String name : new String[] {table, table.toUpperCase(java.util.Locale.ROOT)}) {
            try (ResultSet t = c.getMetaData().getTables(null, null, name, null)) {
                if (t.next()) {
                    return true;
                }
            }
        }
        return false;
    }

    /** {@code enabled}: 1 or true on, 0 or false off, -1 a reset (no opinion). SQLite keeps an integer; PostgreSQL a boolean. */
    static Boolean enabled(Object v) {
        if (v instanceof Boolean b) {
            return b;
        }
        if (v instanceof Number n) {
            return n.intValue() < 0 ? null : n.intValue() != 0;
        }
        if (v == null) {
            return null;
        }
        String s = v.toString().strip();
        if ("-1".equals(s)) {
            return null;
        }
        return "1".equals(s) || "true".equalsIgnoreCase(s) || "t".equalsIgnoreCase(s);
    }

    /** {@code updated_at} as the driver gives it; null when it cannot be read (it only informs). */
    static Instant instant(Object v) {
        if (v instanceof Timestamp t) {
            return t.toInstant();
        }
        if (v instanceof OffsetDateTime o) {
            return o.toInstant();
        }
        if (v instanceof Number n) {
            return Instant.ofEpochMilli(n.longValue());
        }
        if (v == null) {
            return null;
        }
        String s = v.toString().strip();
        try {
            return Instant.parse(s);
        } catch (RuntimeException notIso) {
            try {
                return LocalDateTime.parse(s.replace(' ', 'T')).toInstant(ZoneOffset.UTC);
            } catch (RuntimeException notLocal) {
                try {
                    return Instant.ofEpochMilli(Long.parseLong(s));
                } catch (NumberFormatException notMillis) {
                    return null;
                }
            }
        }
    }

    /** The URL for messages: never its query, which may carry a password. */
    static String where(String url) {
        if (url.startsWith("jdbc:sqlite:")) {
            return url.substring("jdbc:sqlite:".length()).replaceFirst("\\?.*$", "");
        }
        return url.replaceFirst("\\?.*$", "").replaceFirst("//[^/@]*@", "//");
    }
}
