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

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import javax.sql.DataSource;

/**
 * The mounts of code panels (addendum A2 to the L3 contract, Q1 and Q2): one row per {@code mid} a {@code mount} minted, with the person it
 * was minted for and when it ends, in {@code drishti_genui_sandbox_mount} of the identity database. The frame service takes a row once
 * ({@code served_ms} set by one conditional update), so a token is used once on every node of a cluster, not only on the node that serves it,
 * and the person behind a token's {@code sub} is known without the token naming them. A row holds names only; rows past their end are removed
 * at the next mount.
 */
public final class MountLedger {

    /** One mount: its person and the four names. */
    public record Mount(String mid, String user, String app, String version, String page, String panel, long expiresMs) {}

    /** How long an ended row is kept (for a late replay to answer "used" rather than "unknown"). */
    static final long KEEP_MS = 10 * 60_000L;

    private final DataSource ds;

    public MountLedger(DataSource ds) {
        this.ds = ds;
    }

    public void record(Mount m, long nowMs) {
        try (Connection c = ds.getConnection()) {
            try (PreparedStatement s = c.prepareStatement("DELETE FROM drishti_genui_sandbox_mount WHERE expires_ms < ?")) {
                s.setLong(1, nowMs - KEEP_MS);
                s.executeUpdate();
            }
            try (PreparedStatement s = c.prepareStatement("INSERT INTO drishti_genui_sandbox_mount (mid, user_name, app_name, version, page, panel, created_ms, expires_ms, served_ms) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, NULL)")) {
                s.setString(1, m.mid());
                s.setString(2, m.user());
                s.setString(3, m.app());
                s.setString(4, m.version());
                s.setString(5, m.page());
                s.setString(6, m.panel());
                s.setLong(7, nowMs);
                s.setLong(8, m.expiresMs());
                s.executeUpdate();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("the mount could not be recorded: " + e.getMessage(), e);
        }
    }

    /** The mount, if known. */
    public Optional<Mount> get(String mid) {
        try (Connection c = ds.getConnection(); PreparedStatement s = c.prepareStatement(
                "SELECT user_name, app_name, version, page, panel, expires_ms FROM drishti_genui_sandbox_mount WHERE mid = ?")) {
            s.setString(1, mid);
            try (ResultSet r = s.executeQuery()) {
                return r.next() ? Optional.of(new Mount(mid, r.getString(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getLong(6))) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("the mount could not be read: " + e.getMessage(), e);
        }
    }

    /** Takes the mount for its one frame: true once, false when it was taken before (on any node). */
    public boolean take(String mid, long nowMs) {
        try (Connection c = ds.getConnection(); PreparedStatement s = c.prepareStatement(
                "UPDATE drishti_genui_sandbox_mount SET served_ms = ? WHERE mid = ? AND served_ms IS NULL")) {
            s.setLong(1, nowMs);
            s.setString(2, mid);
            return s.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new IllegalStateException("the mount could not be taken: " + e.getMessage(), e);
        }
    }
}
