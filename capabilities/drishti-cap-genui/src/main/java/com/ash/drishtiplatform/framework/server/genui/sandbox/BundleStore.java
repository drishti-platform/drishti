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
package com.ash.drishtiplatform.framework.server.genui.sandbox;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongSupplier;
import javax.sql.DataSource;

/**
 * The bundle store (L3 contract 1.0, section 6.3): one script per bundle, named {@code sha256:} + the lower-case hex of SHA-256 over its bytes
 * exactly as submitted, immutable, in {@code drishti_genui_bundle} of the identity database (every node of a cluster reads the same). Each
 * pass of {@code check_code} is recorded as {@code (bundle, declaration hash, checker version)} in {@code drishti_genui_bundle_check}: the
 * frame service serves a bundle only for a declaration it passed with. A stored bundle is served only inside a frame document; no route
 * answers its text.
 */
public final class BundleStore {

    /** One accepted bundle. */
    public record Stored(String name, String text, String author, long storedMs) {}

    private final DataSource ds;
    private final LongSupplier clock;

    public BundleStore(DataSource ds, LongSupplier clock) {
        this.ds = ds;
        this.clock = clock;
    }

    /** {@code sha256:} + hex over the UTF-8 bytes. */
    public static String name(String text) {
        return "sha256:" + hex(text.getBytes(StandardCharsets.UTF_8));
    }

    static String hex(byte[] bytes) {
        return com.ash.drishtiplatform.tools.codec.Hashes.sha256Hex(bytes);
    }

    /** Records a bundle (if new) and its pass for one declaration (if new). Only the caller that holds a passing check calls this. */
    public void put(String text, String declarationHash, String checker, String author) {
        put(text, declarationHash, checker, author, Map.of());
    }

    /**
     * Records a bundle (if new) and its pass for one declaration (if new), with the facts {@code check_code} reported of it (addendum A3: the
     * names the ladder and the review read, never a value), as canonical JSON.
     */
    public void put(String text, String declarationHash, String checker, String author, Map<String, Object> facts) {
        String name = name(text);
        long now = clock.getAsLong();
        try (Connection c = ds.getConnection()) {
            c.setAutoCommit(false);
            try {
                if (!exists(c, "SELECT 1 FROM drishti_genui_bundle WHERE bundle = ?", name, null)) {
                    try (PreparedStatement s = c.prepareStatement("INSERT INTO drishti_genui_bundle (bundle, body, author_user, stored_ms) VALUES (?, ?, ?, ?)")) {
                        s.setString(1, name);
                        s.setString(2, text);
                        s.setString(3, author);
                        s.setLong(4, now);
                        s.executeUpdate();
                    }
                }
                if (!exists(c, "SELECT 1 FROM drishti_genui_bundle_check WHERE bundle = ? AND declaration = ?", name, declarationHash)) {
                    try (PreparedStatement s = c.prepareStatement("INSERT INTO drishti_genui_bundle_check (bundle, declaration, checker, checked_ms, facts) VALUES (?, ?, ?, ?, ?)")) {
                        s.setString(1, name);
                        s.setString(2, declarationHash);
                        s.setString(3, checker);
                        s.setLong(4, now);
                        s.setString(5, com.ash.drishtiplatform.rachana.app.CodeDeclarations.json(com.ash.drishtiplatform.rachana.app.CodeDeclarations.sortKeys(
                                facts == null ? Map.of() : facts)));
                        s.executeUpdate();
                    }
                }
                c.commit();
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("the bundle store could not be reached: " + e.getMessage(), e);
        }
    }

    /** The stored bundle of that name, when its text still hashes to its name. */
    public Optional<Stored> get(String name) {
        try (Connection c = ds.getConnection(); PreparedStatement s = c.prepareStatement("SELECT body, author_user, stored_ms FROM drishti_genui_bundle WHERE bundle = ?")) {
            s.setString(1, name);
            try (ResultSet r = s.executeQuery()) {
                if (!r.next()) {
                    return Optional.empty();
                }
                String text = r.getString(1);
                return name(text).equals(name) ? Optional.of(new Stored(name, text, r.getString(2), r.getLong(3))) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("the bundle store could not be reached: " + e.getMessage(), e);
        }
    }

    /** The facts recorded with the pass of the bundle for that declaration (canonical JSON), when there is one. */
    public Optional<String> facts(String name, String declarationHash) {
        try (Connection c = ds.getConnection(); PreparedStatement s = c.prepareStatement("SELECT facts FROM drishti_genui_bundle_check WHERE bundle = ? AND declaration = ?")) {
            s.setString(1, name);
            s.setString(2, declarationHash);
            try (ResultSet r = s.executeQuery()) {
                return r.next() ? Optional.ofNullable(r.getString(1)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("the bundle store could not be reached: " + e.getMessage(), e);
        }
    }

    /** The checker name recorded for a pass the containment harness stored without {@code check_code} (harness mode only). */
    public static final String HARNESS = "harness";

    /** The checker of the pass recorded for the bundle with that declaration, when there is one. */
    public Optional<String> checker(String name, String declarationHash) {
        try (Connection c = ds.getConnection(); PreparedStatement s = c.prepareStatement("SELECT checker FROM drishti_genui_bundle_check WHERE bundle = ? AND declaration = ?")) {
            s.setString(1, name);
            s.setString(2, declarationHash);
            try (ResultSet r = s.executeQuery()) {
                return r.next() ? Optional.ofNullable(r.getString(1)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("the bundle store could not be reached: " + e.getMessage(), e);
        }
    }

    /** Whether a pass of {@code check_code} is recorded for the bundle with that declaration. */
    public boolean passed(String name, String declarationHash) {
        try (Connection c = ds.getConnection()) {
            return exists(c, "SELECT 1 FROM drishti_genui_bundle_check WHERE bundle = ? AND declaration = ?", name, declarationHash);
        } catch (SQLException e) {
            throw new IllegalStateException("the bundle store could not be reached: " + e.getMessage(), e);
        }
    }

    private static boolean exists(Connection c, String sql, String a, String b) throws SQLException {
        try (PreparedStatement s = c.prepareStatement(sql)) {
            s.setString(1, a);
            if (b != null) {
                s.setString(2, b);
            }
            try (ResultSet r = s.executeQuery()) {
                return r.next();
            }
        }
    }
}
