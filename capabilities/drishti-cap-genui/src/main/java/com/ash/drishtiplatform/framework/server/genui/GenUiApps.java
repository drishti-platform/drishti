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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.LongSupplier;
import javax.sql.DataSource;

/**
 * The application store and its lifecycle (GenUI design section 7; S15-7). An application is a folder of text ({@link GenUiAppFolder}); every
 * version is immutable and named by the hash of its content, lock included. A version moves {@code draft → proposed → approved → retired}:
 *
 * <ul>
 *   <li><b>draft</b>: stored by an author; only the author sees it (another person's draft answers as an unknown one).</li>
 *   <li><b>proposed</b>: its author asks for review; the author and the approvers see it. A proposal is refused when the application has an
 *       approved version and the base is not that version (a stale base): the reviewer would read a diff against the wrong version. While no
 *       version is approved (none yet, or the approved one retired) any draft may be proposed.</li>
 *   <li><b>approved</b>: a second person decides (four eyes: neither the author nor the proposer may approve, whenever sign-in is on; for a
 *       version that uses the code layer always, and only someone with the code-approver permission). Approval is refused when the approved
 *       version changed since the proposal (stale again); the version it replaces becomes <b>retired</b>. Readers who hold the application's
 *       {@code requires} see the approved version.</li>
 *   <li>A rejection or a withdrawal returns a proposal to draft with the words said; an approver may retire the approved version.</li>
 * </ul>
 *
 * Names, hashes and states live in {@code drishti_genui_app} and {@code drishti_genui_app_version}, the text in {@code drishti_genui_app_file}
 * of the identity database (SQLite by default, PostgreSQL in a cluster; the same statements on both, no migration). Nothing here is cached per
 * person: every answer is read for the caller from the database.
 */
public final class GenUiApps {

    public static final String DRAFT = "draft";
    public static final String PROPOSED = "proposed";
    public static final String APPROVED = "approved";
    public static final String RETIRED = "retired";
    /** The permission that lets a person author a version that uses the code layer. */
    public static final String CODE_AUTHOR = "genui:code";
    /** The permission that lets an approver decide a version that uses the code layer. */
    public static final String CODE_APPROVER = "genui:code-approve";

    /** The person's rights, as the services every screen uses decide them. */
    public interface Rights {
        boolean signInOn();

        boolean mayAuthor(Principal p);

        boolean mayApprove(Principal p);

        boolean holds(Principal p, String permission);
    }

    /** One version as stored. */
    public record Version(String app, String hash, String base, String author, String state, GenUiAppFolder.Capability capability, String note, long createdMs,
            String proposedBy, Long proposedMs, String decidedBy, Long decidedMs, String decision) {

        public boolean usesCode() {
            return capability.layers().contains(GenUiLayers.CODE);
        }

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("app", app);
            m.put("version", hash);
            m.put("base", base);
            m.put("state", state);
            m.put("author", author);
            m.put("note", note);
            m.put("created_at", java.time.Instant.ofEpochMilli(createdMs).toString());
            if (proposedBy != null) {
                m.put("proposed_by", proposedBy);
                m.put("proposed_at", java.time.Instant.ofEpochMilli(proposedMs).toString());
            }
            if (decidedBy != null) {
                m.put("decided_by", decidedBy);
                m.put("decided_at", java.time.Instant.ofEpochMilli(decidedMs).toString());
                m.put("decision", decision);
            }
            m.put("capability", capability.toMap());
            return m;
        }
    }

    private final DataSource ds;
    private final LongSupplier clock;
    private final Rights rights;
    private final GenUiAppCheck check;

    public GenUiApps(DataSource ds, LongSupplier clock, Rights rights, GenUiAppCheck check) {
        this.ds = ds;
        this.clock = clock;
        this.rights = rights;
        this.check = check;
    }

    public GenUiAppCheck checker() {
        return check;
    }

    // ---- storing a draft -----------------------------------------------------------------------------------------------------

    /**
     * Stores a checked folder as a draft of the caller. {@code base} is the version it was made from: null while the application has no approved
     * version (a new name, a second draft before any approval, a name whose approved version was retired, a name another author holds only in a
     * draft the caller cannot see); otherwise a version the caller can see. The same folder stored again by its author answers the version that
     * exists; sent with another base the caller can see, that draft takes the new base (a draft made before the first approval can then be proposed).
     */
    public Version store(Principal who, GenUiAppCheck.Result checked, String base, String note) {
        if (!rights.mayAuthor(who)) {
            throw new GenUiException(403, "DRS-403", who.user() + " is not an author: a role with author may store applications");
        }
        if (!checked.ok()) {
            throw new IllegalArgumentException("only a checked folder is stored");
        }
        GenUiAppFolder.Folder f = checked.folder();
        if (f.capability().layers().contains(GenUiLayers.CODE) && !rights.holds(who, CODE_AUTHOR)) {
            throw new GenUiException(403, "RGK-214", "this application uses the code layer: storing it needs the permission " + CODE_AUTHOR);
        }
        String name = f.capability().name();
        long now = clock.getAsLong();
        return inTx(c -> {
            Optional<String[]> app = app(c, name);
            Optional<Version> same = version(c, name, checked.hash());
            if (same.isPresent()) {
                Version had = same.get();
                if (had.state().equals(DRAFT) && samePerson(had.author(), who.user())) {
                    // one's own draft sent again from a newer base (review S15 R1 2.7): the draft takes that base, or it would stay stale for ever
                    if (base != null && !base.equals(had.base())) {
                        if (version(c, name, base).filter(v -> visible(who, v)).isEmpty()) {
                            throw GenUiException.notFound("base version");
                        }
                        update(c, "UPDATE drishti_genui_app_version SET base_hash = ? WHERE app_name = ? AND version_hash = ? AND state = ?", base, name, had.hash(), DRAFT);
                        touch(c, name, now);
                        return version(c, name, had.hash()).orElse(had);
                    }
                    return had;
                }
                if (!had.state().equals(DRAFT) && visible(who, had)) {
                    return had;
                }
                throw new GenUiException(409, "DRS-409", "a version with exactly this content exists: change something and store again");
            }
            if (app.isEmpty()) {
                if (base != null) {
                    throw GenUiException.notFound("base version");
                }
                try (PreparedStatement s = c.prepareStatement("INSERT INTO drishti_genui_app (app_name, owner_user, approved_hash, created_ms, updated_ms) VALUES (?, ?, NULL, ?, ?)")) {
                    s.setString(1, name);
                    s.setString(2, who.user());
                    s.setLong(3, now);
                    s.setLong(4, now);
                    s.executeUpdate();
                } catch (SQLException e) {
                    if (GenUiBoards.clash(e)) {
                        throw new GenUiException(409, "DRS-409", "another person stored the application '" + name + "' at the same moment: read it and store again");
                    }
                    throw e;
                }
            } else if (base == null) {
                if (app.get()[1] != null) {
                    throw new GenUiException(409, "DRS-409", "the application '" + name + "' has an approved version: a new version names the version it was made from (base)");
                }
                // No approved version (none yet, another author's unseen draft, or the approved one was retired): a draft starts from nothing, as the first.
            } else {
                if (version(c, name, base).filter(v -> visible(who, v)).isEmpty()) {
                    throw GenUiException.notFound("base version");
                }
            }
            Version v = new Version(name, checked.hash(), base, who.user(), DRAFT, f.capability(), note == null ? "" : note, now, null, null, null, null, null);
            insert(c, v, f.files(), checked.lock());
            touch(c, name, now);
            return v;
        });
    }

    // ---- reading -------------------------------------------------------------------------------------------------------------

    /** Whether the person may see the version (see the class comment); a version they may not see answers as an unknown one. */
    public boolean visible(Principal who, Version v) {
        return switch (v.state()) {
            case DRAFT -> samePerson(v.author(), who.user());
            case PROPOSED, RETIRED -> samePerson(v.author(), who.user()) || rights.mayApprove(who);
            case APPROVED -> mayOpen(who, v) || samePerson(v.author(), who.user()) || rights.mayApprove(who);
            default -> false;
        };
    }

    /** A reader may open an approved application when they hold every permission it requires. */
    public boolean mayOpen(Principal who, Version v) {
        return v.capability().requires().stream().allMatch(r -> rights.holds(who, r));
    }

    /** Whether the person may decide versions (an approver), as the lifecycle asks. */
    public boolean mayDecide(Principal who) {
        return rights.mayApprove(who);
    }

    /** Whether sign-in is on (four eyes compare people only then, except for the code layer). */
    public boolean signInOn() {
        return rights.signInOn();
    }

    /** Whether the person holds the permission (a page's {@code requires}). */
    public boolean holds(Principal who, String permission) {
        return rights.holds(who, permission);
    }

    /** One version the caller may see. */
    public Optional<Version> get(Principal who, String app, String hash) {
        if (!plausible(app, hash)) {
            return Optional.empty();
        }
        return inTx(c -> version(c, app, hash)).filter(v -> visible(who, v));
    }

    /** The approved version of an application, when the caller may open it (with AI off as on: it is text the painter runs). */
    public Optional<Version> approved(Principal who, String app) {
        if (!plausible(app, null)) {
            return Optional.empty();
        }
        return inTx(c -> {
            Optional<String[]> a = app(c, app);
            return a.isEmpty() || a.get()[1] == null ? Optional.<Version>empty() : version(c, app, a.get()[1]);
        }).filter(v -> mayOpen(who, v));
    }

    /** The files of a version (the caller has seen the version), sorted by path, without the lock. */
    public Map<String, String> files(Version v) {
        Map<String, String> all = inTx(c -> files(c, v.app(), v.hash()));
        all.remove(GenUiAppFolder.LOCK);
        return all;
    }

    /**
     * The files of a version as the person may read them: a page whose {@code requires} they lack is left out (gate GB, promote condition 2:
     * the same on {@code apps/{app}}, {@code versions/{hash}}, the diff and a driven session).
     */
    public Map<String, String> filesFor(Principal who, Version v) {
        Map<String, String> all = files(v);
        for (GenUiAppFolder.Page p : v.capability().pages()) {
            if (p.requires() != null && !rights.holds(who, p.requires())) {
                all.remove(p.file());
            }
        }
        return all;
    }

    /** The lock of a version. */
    public String lock(Version v) {
        return inTx(c -> files(c, v.app(), v.hash())).getOrDefault(GenUiAppFolder.LOCK, "");
    }

    /** The versions of an application the caller may see, newest first. */
    public List<Version> versions(Principal who, String app) {
        if (!plausible(app, null)) {
            return List.of();
        }
        return inTx(c -> {
            List<Version> out = new ArrayList<>();
            try (PreparedStatement s = c.prepareStatement(SELECT + " WHERE app_name = ? ORDER BY created_ms DESC, version_hash")) {
                s.setString(1, app);
                try (ResultSet r = s.executeQuery()) {
                    while (r.next()) {
                        out.add(read(r));
                    }
                }
            }
            return out;
        }).stream().filter(v -> visible(who, v)).toList();
    }

    /** Every application in which the caller sees a version: name → the versions they see, newest first. */
    public Map<String, List<Version>> list(Principal who) {
        List<Version> all = inTx(c -> {
            List<Version> out = new ArrayList<>();
            try (PreparedStatement s = c.prepareStatement(SELECT + " ORDER BY app_name, created_ms DESC, version_hash")) {
                try (ResultSet r = s.executeQuery()) {
                    while (r.next()) {
                        out.add(read(r));
                    }
                }
            }
            return out;
        });
        Map<String, List<Version>> out = new TreeMap<>();
        for (Version v : all) {
            if (visible(who, v)) {
                out.computeIfAbsent(v.app(), k -> new ArrayList<>()).add(v);
            }
        }
        return out;
    }

    /** The approved version's hash now, or null. */
    public String approvedHash(String app) {
        return inTx(c -> app(c, app).map(a -> a[1]).orElse(null));
    }

    // ---- the lifecycle -------------------------------------------------------------------------------------------------------

    /** The author proposes their draft; refused on a stale base, and when a layer it uses is not usable now. */
    public Version propose(Principal who, String app, String hash, String note) {
        if (!rights.mayAuthor(who)) {
            throw new GenUiException(403, "DRS-403", who.user() + " is not an author");
        }
        Version cur = get(who, app, hash).orElseThrow(() -> GenUiException.notFound("version"));
        if (!cur.state().equals(DRAFT) || !samePerson(cur.author(), who.user())) {
            throw new GenUiException(409, "DRS-409", "only its author proposes a draft; this version is " + cur.state());
        }
        if (cur.usesCode() && !rights.holds(who, CODE_AUTHOR)) {
            throw new GenUiException(403, "RGK-214", "this version uses the code layer: proposing it needs the permission " + CODE_AUTHOR);
        }
        layersNow(who, cur);
        long now = clock.getAsLong();
        return inTx(c -> {
            String approved = app(c, app).map(a -> a[1]).orElse(null);
            if (!fresh(approved, cur.base())) {
                throw stale(app, approved);
            }
            int n = update(c, "UPDATE drishti_genui_app_version SET state = ?, proposed_by = ?, proposed_ms = ?, decided_by = NULL, decided_ms = NULL, decision = NULL"
                    + (note == null || note.isBlank() ? "" : ", note = ?") + " WHERE app_name = ? AND version_hash = ? AND state = ?",
                    note == null || note.isBlank() ? new Object[] {PROPOSED, who.user(), now, app, hash, DRAFT} : new Object[] {PROPOSED, who.user(), now, note, app, hash, DRAFT});
            if (n == 0) {
                throw new GenUiException(409, "DRS-409", "the version changed while you proposed it: read it again");
            }
            touch(c, app, now);
            return version(c, app, hash).orElseThrow();
        });
    }

    /** A second person approves; four eyes, stale base and layers judged again here, at the moment of the decision. */
    public Version approve(Principal who, String app, String hash, String comment) {
        if (!rights.mayApprove(who)) {
            throw new GenUiException(403, "DRS-403", who.user() + " may not approve applications");
        }
        Version cur = get(who, app, hash).orElseThrow(() -> GenUiException.notFound("version"));
        if (!cur.state().equals(PROPOSED)) {
            throw new GenUiException(409, "DRS-409", "only a proposed version is approved; this one is " + cur.state());
        }
        if (cur.usesCode() && !rights.holds(who, CODE_APPROVER)) {
            throw new GenUiException(403, "DRS-403", "this version uses the code layer: it is approved by a code approver (permission " + CODE_APPROVER + ")");
        }
        if ((rights.signInOn() || cur.usesCode()) && (samePerson(cur.author(), who.user()) || samePerson(cur.proposedBy(), who.user()))) {
            throw new GenUiException(403, "DRS-4003", "four eyes: " + who.user() + " made or proposed this version and cannot approve it");
        }
        layersNow(who, cur);
        long now = clock.getAsLong();
        return inTx(c -> {
            String approved = app(c, app).map(a -> a[1]).orElse(null);
            if (!fresh(approved, cur.base())) {
                throw stale(app, approved);
            }
            int n = update(c, "UPDATE drishti_genui_app SET approved_hash = ?, updated_ms = ? WHERE app_name = ? AND "
                    + (approved == null ? "approved_hash IS NULL" : "approved_hash = ?"),
                    approved == null ? new Object[] {hash, now, app} : new Object[] {hash, now, app, approved});
            if (n == 0) {
                throw stale(app, null);
            }
            if (approved != null) {
                update(c, "UPDATE drishti_genui_app_version SET state = ? WHERE app_name = ? AND version_hash = ? AND state = ?", RETIRED, app, approved, APPROVED);
            }
            n = update(c, "UPDATE drishti_genui_app_version SET state = ?, decided_by = ?, decided_ms = ?, decision = ? WHERE app_name = ? AND version_hash = ? AND state = ?",
                    APPROVED, who.user(), now, comment == null ? "" : comment, app, hash, PROPOSED);
            if (n == 0) {
                throw new GenUiException(409, "DRS-409", "the proposal changed while you decided: read it again");
            }
            return version(c, app, hash).orElseThrow();
        });
    }

    /** An approver rejects a proposal with words; it returns to its author as a draft. */
    public Version reject(Principal who, String app, String hash, String comment) {
        if (!rights.mayApprove(who)) {
            throw new GenUiException(403, "DRS-403", who.user() + " may not decide applications");
        }
        if (comment == null || comment.isBlank()) {
            throw GenUiException.bad("say why the proposal is rejected");
        }
        return back(who, app, hash, comment.strip(), false);
    }

    /** The author withdraws their proposal; it returns to draft. */
    public Version withdraw(Principal who, String app, String hash) {
        return back(who, app, hash, "withdrawn", true);
    }

    private Version back(Principal who, String app, String hash, String words, boolean authorOnly) {
        Version cur = get(who, app, hash).orElseThrow(() -> GenUiException.notFound("version"));
        if (!cur.state().equals(PROPOSED)) {
            throw new GenUiException(409, "DRS-409", "only a proposed version goes back to draft; this one is " + cur.state());
        }
        if (authorOnly && !samePerson(cur.author(), who.user())) {
            throw new GenUiException(403, "DRS-403", "only its author withdraws a proposal");
        }
        long now = clock.getAsLong();
        return inTx(c -> {
            int n = update(c, "UPDATE drishti_genui_app_version SET state = ?, decided_by = ?, decided_ms = ?, decision = ? WHERE app_name = ? AND version_hash = ? AND state = ?",
                    DRAFT, who.user(), now, words, app, hash, PROPOSED);
            if (n == 0) {
                throw new GenUiException(409, "DRS-409", "the proposal changed meanwhile: read it again");
            }
            return version(c, app, hash).orElseThrow();
        });
    }

    /** An approver retires the approved version: the application is no longer served. */
    public Version retire(Principal who, String app, String comment) {
        if (!rights.mayApprove(who)) {
            throw new GenUiException(403, "DRS-403", who.user() + " may not retire applications");
        }
        long now = clock.getAsLong();
        return inTx(c -> {
            String approved = app(c, app).map(a -> a[1]).orElse(null);
            if (approved == null) {
                throw GenUiException.notFound("approved application");
            }
            int n = update(c, "UPDATE drishti_genui_app SET approved_hash = NULL, updated_ms = ? WHERE app_name = ? AND approved_hash = ?", now, app, approved);
            if (n == 0) {
                throw stale(app, null);
            }
            update(c, "UPDATE drishti_genui_app_version SET state = ?, decided_by = ?, decided_ms = ?, decision = ? WHERE app_name = ? AND version_hash = ?",
                    RETIRED, who.user(), now, comment == null || comment.isBlank() ? "retired" : comment.strip(), app, approved);
            return version(c, app, approved).orElseThrow();
        });
    }

    /** The author deletes their own draft (no other state is ever deleted: history stays); an application left with no version goes too. */
    public boolean deleteDraft(Principal who, String app, String hash) {
        Version cur = get(who, app, hash).orElse(null);
        if (cur == null || !cur.state().equals(DRAFT) || !samePerson(cur.author(), who.user())) {
            return false;
        }
        return inTx(c -> {
            int n = update(c, "DELETE FROM drishti_genui_app_version WHERE app_name = ? AND version_hash = ? AND state = ?", app, hash, DRAFT);
            if (n > 0) {
                update(c, "DELETE FROM drishti_genui_app_file WHERE app_name = ? AND version_hash = ?", app, hash);
                update(c, "DELETE FROM drishti_genui_app WHERE app_name = ? AND approved_hash IS NULL AND NOT EXISTS "
                        + "(SELECT 1 FROM drishti_genui_app_version v WHERE v.app_name = drishti_genui_app.app_name)", app);
            }
            return n > 0;
        });
    }

    private void layersNow(Principal who, Version v) {
        Map<String, String> stored = inTx(c -> files(c, v.app(), v.hash()));
        List<GenUiAppFolder.Problem> p = check.layerProblemsOf(stored);
        if (!p.isEmpty()) {
            throw new GenUiException(422, "RGK-214", p.get(0).message() + " (" + p.get(0).file() + ")");
        }
        // X1: every version is compiled again at this step where the server compiles; elements and code only where it does
        if (check.compiles() || v.capability().layers().contains(GenUiLayers.ELEMENTS) || v.usesCode()) {
            List<GenUiAppFolder.Problem> c = check.compileProblemsOf(who, stored);
            if (!c.isEmpty()) {
                GenUiAppFolder.Problem first = c.get(0);
                throw new GenUiException(422, first.code(), first.message() + (first.file().isEmpty() ? "" : " (" + first.file() + ")"));
            }
        }
    }

    private static GenUiException stale(String app, String approved) {
        return new GenUiException(409, "DRS-4091", "stale base: the approved version of '" + app + "' is now " + (approved == null ? "none" : approved)
                + "; make a new version from it and propose that");
    }

    /**
     * Whether a version made from {@code base} may be decided while {@code approved} is served: always while nothing is served (the reviewer reads
     * it against nothing, whatever draft or retired version it grew from), otherwise only when it was made from the approved version.
     */
    static boolean fresh(String approved, String base) {
        return approved == null || approved.equals(base);
    }

    /** One person, however the name is spelled (as sign-in and the Sutra approvals compare them). */
    static boolean samePerson(String a, String b) {
        return com.ash.drishtiplatform.framework.server.governance.SutraGovernance.same(a, b);
    }

    public static boolean plausible(String app, String hash) {
        return app != null && GenUiAppFolder.NAME.matcher(app).matches() && (hash == null || hash.matches("[0-9a-f]{64}"));
    }

    // ---- statements ----------------------------------------------------------------------------------------------------------

    private static final String SELECT = "SELECT app_name, version_hash, base_hash, author_user, state, capability, note, created_ms, proposed_by, proposed_ms, "
            + "decided_by, decided_ms, decision FROM drishti_genui_app_version";

    private static Optional<String[]> app(Connection c, String name) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("SELECT owner_user, approved_hash FROM drishti_genui_app WHERE app_name = ?")) {
            s.setString(1, name);
            try (ResultSet r = s.executeQuery()) {
                return r.next() ? Optional.of(new String[] {r.getString(1), r.getString(2)}) : Optional.empty();
            }
        }
    }

    private static Optional<Version> version(Connection c, String app, String hash) throws SQLException {
        try (PreparedStatement s = c.prepareStatement(SELECT + " WHERE app_name = ? AND version_hash = ?")) {
            s.setString(1, app);
            s.setString(2, hash);
            try (ResultSet r = s.executeQuery()) {
                return r.next() ? Optional.of(read(r)) : Optional.empty();
            }
        }
    }

    private static Map<String, String> files(Connection c, String app, String hash) throws SQLException {
        Map<String, String> out = new TreeMap<>();
        try (PreparedStatement s = c.prepareStatement("SELECT path, body FROM drishti_genui_app_file WHERE app_name = ? AND version_hash = ?")) {
            s.setString(1, app);
            s.setString(2, hash);
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    out.put(r.getString(1), r.getString(2));
                }
            }
        }
        return out;
    }

    private static void insert(Connection c, Version v, Map<String, String> files, String lock) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("INSERT INTO drishti_genui_app_version (app_name, version_hash, base_hash, author_user, state, capability, note, "
                + "created_ms, proposed_by, proposed_ms, decided_by, decided_ms, decision) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NULL, NULL, NULL, NULL, NULL)")) {
            s.setString(1, v.app());
            s.setString(2, v.hash());
            if (v.base() == null) {
                s.setNull(3, Types.VARCHAR);
            } else {
                s.setString(3, v.base());
            }
            s.setString(4, v.author());
            s.setString(5, v.state());
            s.setString(6, v.capability().toJson());
            s.setString(7, v.note());
            s.setLong(8, v.createdMs());
            s.executeUpdate();
        }
        Map<String, String> all = new TreeMap<>(files);
        all.put(GenUiAppFolder.LOCK, lock);
        try (PreparedStatement s = c.prepareStatement("INSERT INTO drishti_genui_app_file (app_name, version_hash, path, body) VALUES (?, ?, ?, ?)")) {
            for (Map.Entry<String, String> e : all.entrySet()) {
                s.setString(1, v.app());
                s.setString(2, v.hash());
                s.setString(3, e.getKey());
                s.setString(4, e.getValue());
                s.addBatch();
            }
            s.executeBatch();
        }
    }

    private static void touch(Connection c, String app, long now) throws SQLException {
        update(c, "UPDATE drishti_genui_app SET updated_ms = ? WHERE app_name = ?", now, app);
    }

    private static int update(Connection c, String sql, Object... args) throws SQLException {
        try (PreparedStatement s = c.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) {
                Object a = args[i];
                if (a instanceof Long l) {
                    s.setLong(i + 1, l);
                } else {
                    s.setString(i + 1, (String) a);
                }
            }
            return s.executeUpdate();
        }
    }

    private static Version read(ResultSet r) throws SQLException {
        long pm = r.getLong(10);
        Long proposed = r.wasNull() ? null : pm;
        long dm = r.getLong(12);
        Long decided = r.wasNull() ? null : dm;
        return new Version(r.getString(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), GenUiAppFolder.Capability.fromJson(r.getString(6)),
                r.getString(7), r.getLong(8), r.getString(9), proposed, r.getString(11), decided, r.getString(13));
    }

    // ---- transactions --------------------------------------------------------------------------------------------------------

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
                } catch (SQLException again) {
                    e.addSuppressed(again);
                }
                throw e;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("the application store could not be reached: " + e.getMessage(), e);
        }
    }
}
