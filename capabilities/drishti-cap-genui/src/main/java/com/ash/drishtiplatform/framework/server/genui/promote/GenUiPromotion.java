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
package com.ash.drishtiplatform.framework.server.genui.promote;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.genui.GenUiAppFolder;
import com.ash.drishtiplatform.framework.server.genui.GenUiApps;
import com.ash.drishtiplatform.framework.server.genui.GenUiException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.sql.DataSource;

/**
 * Promotion of an approved application into a module (GenUI guide, promotion). Two steps, both recorded:
 * <ol>
 *   <li><b>Request</b> ({@code request_promotion}): an agent's token with {@code genui:drive}, or a person, asks that an approved version go
 *   into a named module. The request is a proposal; it changes nothing.</li>
 *   <li><b>Export</b>: a person who may approve (and, for a version with code panels, holds {@code genui:code-approve}) takes the approved
 *   version as a folder: its files, its {@code app.lock}, a {@code review.json} (application, version, base, who proposed and decided, when,
 *   the decision's words, the capability; never a row) and the bundles of its code panels by hash. Open requests of that version close as
 *   {@code exported}. The folder goes into {@code apps/<name>/} of the module, the name into {@code apps:} of its {@code module.yaml}
 *   ({@code drishti.py module app-add}), and the module is packed by the one module packager ({@code module pack}) and released the usual
 *   way.</li>
 * </ol>
 * The export is deterministic: the same version gives the same folder (no time of export in it), so the package is byte for byte the same.
 */
public final class GenUiPromotion {

    public static final String REQUESTED = "requested";
    public static final String EXPORTED = "exported";
    public static final String DECLINED = "declined";

    private static final Pattern MODULE = Pattern.compile("[a-z][a-z0-9_-]{0,63}");
    private static final Pattern BUNDLE_NAME = Pattern.compile("sha256:([0-9a-f]{64})");
    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .enable(SerializationFeature.INDENT_OUTPUT);

    /** The text of a code bundle by its name ({@code sha256:<hex>}): the bundle store of the sandbox, when this server has one. */
    public interface Bundles {
        Optional<String> text(String name);

        /** No bundle store on this server: a version with code panels cannot be exported here. */
        Bundles NONE = name -> Optional.empty();
    }

    /** One request as stored. */
    public record Request(String id, String app, String version, String module, String note, String state, String requestedBy, long requestedMs,
            String decidedBy, Long decidedMs, String decision) {
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("app", app);
            m.put("version", version);
            m.put("module", module);
            m.put("note", note);
            m.put("state", state);
            m.put("requested_by", requestedBy);
            m.put("requested_at", Instant.ofEpochMilli(requestedMs).toString());
            if (decidedBy != null) {
                m.put("decided_by", decidedBy);
                m.put("decided_at", Instant.ofEpochMilli(decidedMs).toString());
                m.put("decision", decision);
            }
            return m;
        }
    }

    private final GenUiApps apps;
    private final DataSource ds;
    private final LongSupplier clock;
    private final Bundles bundles;

    public GenUiPromotion(GenUiApps apps, DataSource ds, LongSupplier clock, Bundles bundles) {
        this.apps = apps;
        this.ds = ds;
        this.clock = clock;
        this.bundles = bundles == null ? Bundles.NONE : bundles;
    }

    // ---- request -------------------------------------------------------------------------------------------------------------

    /** Asks that the approved version go into the module; refused when the version is not the approved one the caller may see. */
    public Request request(Principal who, String app, String version, String module, String note) {
        GenUiApps.Version v = approvedVersion(who, app, version);
        String m = module == null ? "" : module.strip();
        if (!MODULE.matcher(m).matches()) {
            throw new GenUiException(400, "DRS-400", "name the module the application goes into (module: lower-case id)");
        }
        String words = note == null ? "" : note.strip();
        if (words.length() > 400) {
            words = words.substring(0, 400);
        }
        Request r = new Request(UUID.randomUUID().toString(), v.app(), v.hash(), m, words, REQUESTED, who.user(), clock.getAsLong(), null, null, null);
        inTx(c -> {
            try (PreparedStatement s = c.prepareStatement("INSERT INTO drishti_genui_app_promotion (request_id, app_name, version_hash, module_id, note, state, "
                    + "requested_by, requested_ms, decided_by, decided_ms, decision) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NULL, NULL, NULL)")) {
                s.setString(1, r.id());
                s.setString(2, r.app());
                s.setString(3, r.version());
                s.setString(4, r.module());
                s.setString(5, r.note());
                s.setString(6, r.state());
                s.setString(7, r.requestedBy());
                s.setLong(8, r.requestedMs());
                s.executeUpdate();
            }
            return null;
        });
        return r;
    }

    /** The requests the caller may see: an approver sees every one, anyone else their own; newest first. */
    public List<Request> requests(Principal who) {
        boolean all = apps.mayDecide(who);
        return inTx(c -> {
            List<Request> out = new ArrayList<>();
            try (PreparedStatement s = c.prepareStatement(SELECT + " ORDER BY requested_ms DESC, request_id")) {
                try (ResultSet r = s.executeQuery()) {
                    while (r.next()) {
                        Request q = read(r);
                        if (all || q.requestedBy().equals(who.user())) {
                            out.add(q);
                        }
                    }
                }
            }
            return out;
        });
    }

    /** An approver declines an open request, with words. */
    public Request decline(Principal who, String id, String words) {
        mayExport(who, false);
        String w = words == null ? "" : words.strip();
        if (w.isEmpty()) {
            throw new GenUiException(400, "DRS-400", "say why the promotion is declined (comment)");
        }
        long now = clock.getAsLong();
        return inTx(c -> {
            Request q = one(c, id).orElseThrow(() -> GenUiException.notFound("promotion request"));
            if (!REQUESTED.equals(q.state())) {
                throw new GenUiException(409, "DRS-409", "the request is " + q.state() + " already");
            }
            close(c, "request_id = ?", List.of(id), DECLINED, who.user(), now, w);
            return new Request(q.id(), q.app(), q.version(), q.module(), q.note(), DECLINED, q.requestedBy(), q.requestedMs(), who.user(), now, w);
        });
    }

    // ---- export --------------------------------------------------------------------------------------------------------------

    /**
     * The approved version as the folder a module ships under {@code apps/<name>/}: path → text (the application's files, {@code app.lock},
     * {@code review.json}, {@code bundles/<hex>.js}). Closes the version's open requests as exported. A person's step (the route is token-never).
     */
    public Map<String, String> export(Principal who, String app, String version) {
        GenUiApps.Version v = approvedVersion(who, app, version);
        mayExport(who, v.usesCode());
        Map<String, String> folder = new TreeMap<>(apps.files(v));
        folder.put(GenUiAppFolder.LOCK, apps.lock(v));
        for (GenUiAppFolder.CodePanel c : v.capability().code()) {
            Matcher m = BUNDLE_NAME.matcher(c.bundle());
            String text = m.matches() ? bundles.text(c.bundle()).orElse(null) : null;
            if (text == null || !m.group(1).equals(GenUiAppFolder.sha256(text))) {
                throw new GenUiException(409, "DRS-409", "the bundle " + c.bundle() + " of code panel " + c.panel() + " is not in this server's bundle store, "
                        + "so the application cannot be exported here");
            }
            folder.put(GenUiPromoted.BUNDLES + m.group(1) + ".js", text);
        }
        folder.put(GenUiPromoted.REVIEW, review(v));
        long now = clock.getAsLong();
        inTx(c -> {
            close(c, "app_name = ? AND version_hash = ? AND state = '" + REQUESTED + "'", List.of(v.app(), v.hash()), EXPORTED, who.user(), now, "exported");
            return null;
        });
        return folder;
    }

    /** The review record: who decided what, when, on which version; the capability. Deterministic; never a row. */
    static String review(GenUiApps.Version v) {
        Map<String, Object> m = new TreeMap<>();
        m.put("review", 1);
        m.put("app", v.app());
        m.put("version", v.hash());
        m.put("base", v.base());
        m.put("state", GenUiApps.APPROVED);
        m.put("author", v.author());
        m.put("proposed_by", v.proposedBy());
        m.put("proposed_at", v.proposedMs() == null ? null : Instant.ofEpochMilli(v.proposedMs()).toString());
        m.put("decided_by", v.decidedBy());
        m.put("decided_at", v.decidedMs() == null ? null : Instant.ofEpochMilli(v.decidedMs()).toString());
        m.put("decision", v.decision());
        m.put("code_review", v.usesCode());
        m.put("capability", v.capability().toMap());
        try {
            return JSON.writeValueAsString(m) + "\n";
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- rules ---------------------------------------------------------------------------------------------------------------

    private GenUiApps.Version approvedVersion(Principal who, String app, String version) {
        GenUiApps.Version v = apps.get(who, app, version).orElseThrow(() -> GenUiException.notFound("version"));
        if (!GenUiApps.APPROVED.equals(v.state())) {
            throw new GenUiException(409, "DRS-409", "only the approved version is promoted; this one is " + v.state());
        }
        return v;
    }

    private void mayExport(Principal who, boolean code) {
        if (!apps.mayDecide(who)) {
            throw new GenUiException(403, "DRS-403", who.user() + " may not approve applications, so may not promote them");
        }
        if (code && !apps.holds(who, GenUiApps.CODE_APPROVER)) {
            throw new GenUiException(403, "DRS-403", "the application has code panels: promoting it needs " + GenUiApps.CODE_APPROVER);
        }
    }

    // ---- statements ----------------------------------------------------------------------------------------------------------

    private static final String SELECT = "SELECT request_id, app_name, version_hash, module_id, note, state, requested_by, requested_ms, decided_by, decided_ms, "
            + "decision FROM drishti_genui_app_promotion";

    private static Optional<Request> one(Connection c, String id) throws SQLException {
        try (PreparedStatement s = c.prepareStatement(SELECT + " WHERE request_id = ?")) {
            s.setString(1, id);
            try (ResultSet r = s.executeQuery()) {
                return r.next() ? Optional.of(read(r)) : Optional.empty();
            }
        }
    }

    private static void close(Connection c, String where, List<String> args, String state, String by, long now, String words) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("UPDATE drishti_genui_app_promotion SET state = ?, decided_by = ?, decided_ms = ?, decision = ? WHERE " + where)) {
            s.setString(1, state);
            s.setString(2, by);
            s.setLong(3, now);
            s.setString(4, words);
            for (int i = 0; i < args.size(); i++) {
                s.setString(5 + i, args.get(i));
            }
            s.executeUpdate();
        }
    }

    private static Request read(ResultSet r) throws SQLException {
        long dm = r.getLong(10);
        Long decided = r.wasNull() ? null : dm;
        return new Request(r.getString(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6), r.getString(7), r.getLong(8),
                r.getString(9), decided, r.getString(11));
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
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("the promotion requests could not be read or written: " + e.getMessage(), e);
        }
    }
}
