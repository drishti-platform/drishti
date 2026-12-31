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
package com.ash.drishtiplatform.framework.server.sources;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.data.TableScope;
import com.ash.drishtiplatform.framework.common.sources.SourceRoots;
import com.ash.drishtiplatform.framework.identity.content.ContentStore;
import com.ash.drishtiplatform.framework.tables.catalog.PersonalTables;
import com.ash.drishtiplatform.framework.tables.def.ColumnDef;
import com.ash.drishtiplatform.framework.tables.def.TableDef;
import com.ash.drishtiplatform.framework.tables.def.TableName;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The declared-entry store: tables a person (or, for a shared table, an administrator) declared over files under an approved source root. Rows
 * live in the content store ({@code declared/personal/<owner>/<name>}, {@code declared/shared/<name>}), so every node of a cluster sees them. It
 * is the {@link PersonalTables} of the server: asked for one owner, it answers that owner's entries only.
 *
 * <p>Every file is reached through {@link SourceRoots#resolve} (permission per root, then the path guard); the store holds a path, never a handle,
 * and checks it again at every read. Types are declared at declare time and kept; a refresh compares the file with them ({@link Drift}): a new
 * column is offered, a removed or retyped one marks the table drifted, and the columns affected leave the table's definition, so a query that uses
 * one is refused as an unknown column while the rest of the table still runs; the words name the column.
 */
public final class DeclaredTables implements PersonalTables {

    private static final Logger LOG = LoggerFactory.getLogger(DeclaredTables.class);
    private static final String PERSONAL = "declared/personal/";
    private static final String SHARED = "declared/shared/";
    private static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final ContentStore content;
    private final Supplier<SourceRoots> roots;
    private final Clock clock;
    private final long maxFileBytes;
    private final long maxUserBytes;

    /**
     * @param roots the roots as they are now (read at every call, so an administrator's change shows at once)
     * @param maxFileBytes the largest file one entry may point at (0: no limit); decision D8 default 200 MB
     * @param maxUserBytes the most bytes of files one person's personal entries may point at (0: no limit); D8 default 2 GB
     */
    public DeclaredTables(ContentStore content, Supplier<SourceRoots> roots, Clock clock, long maxFileBytes, long maxUserBytes) {
        this.content = content;
        this.roots = roots;
        this.clock = clock;
        this.maxFileBytes = maxFileBytes;
        this.maxUserBytes = maxUserBytes;
    }

    /** What a refresh found. */
    public record Refresh(DeclaredEntry entry, Drift drift, List<String> words, boolean fileChanged) {}

    // ---- inspect and preview --------------------------------------------------------------------------------------------

    /** Reads a file under a root the caller may declare under: proposed columns and a typed preview of the first {@code rows} rows. */
    public FileInspection inspect(SourceRoots.Access who, String root, String path, int rows) {
        SourceRoots r = roots.get();
        TableFiles.Listing l = TableFiles.list(r, who, root, path);
        return FileInspector.inspect(l, r.resolve(who, root, ""), root, maxFileBytes, rows, Map.of());
    }

    /**
     * The first {@code rows} rows of a declared table's file, cast to its declared types. Re-checks the scope against {@code user} (a personal table
     * is its owner's alone), the caller's permission and the path.
     */
    public FileInspection preview(SourceRoots.Access who, String user, TableScope scope, String name, int rows) {
        DeclaredEntry e = require(user, scope, name);
        SourceRoots r = roots.get();
        TableFiles.Listing l = TableFiles.list(r, who, e.root(), e.path());
        return FileInspector.inspect(l, r.resolve(who, e.root(), ""), e.root(), maxFileBytes, rows, e.columns());
    }

    // ---- declare, read, delete --------------------------------------------------------------------------------------------

    /**
     * Declares a table over a file. A personal table needs a signed-in {@code user} who is the scope's owner; a shared one needs an administrator.
     *
     * @param types the person's edits: column name to declared type; a column not named keeps the type found; a name the file lacks is refused
     * @param replace true to replace an entry of that name (an edit); false to refuse a name already declared
     */
    public DeclaredEntry declare(SourceRoots.Access who, String user, TableScope scope, String name, String root, String path, Map<String, String> types,
            String says, boolean replace) {
        checkName(scope, name);
        if (scope.isShared() && !who.admin()) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, "only an administrator publishes a shared table; declare a personal one instead");
        }
        if (scope.isPersonal() && !scope.owner().equals(user)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, "a personal table is declared by its owner only");
        }
        if (scope.isShared() && com.ash.drishtiplatform.framework.common.sources.UploadSpace.ROOT.equals(root)) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "a shared table cannot read from an upload space (it is one person's alone): declare a personal table, or ask an administrator for a source root");
        }
        String key = key(scope, name);
        ContentStore.Item existing = content.get(key).orElse(null);
        if (existing != null && !replace) {
            throw new DrishtiException(ErrorCode.PROPOSAL_CONFLICT, "'" + (scope.isShared() ? name : TableScope.personalId(name)) + "' is declared already; edit it, or choose another name");
        }
        FileInspection seen = inspect(who, root, path, 0);
        Map<String, String> columns = seen.types();
        Map<String, String> edits = types == null ? Map.of() : types;
        for (Map.Entry<String, String> t : edits.entrySet()) {
            if (!columns.containsKey(t.getKey())) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + path + "' has no column '" + t.getKey() + "' (its columns: " + columns.keySet() + ")");
            }
            if (!ColumnDef.TYPES.contains(t.getValue())) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "column '" + t.getKey() + "': '" + t.getValue() + "' is not a type (one of " + new java.util.TreeSet<>(ColumnDef.TYPES) + ")");
            }
            columns.put(t.getKey(), t.getValue());
        }
        if (scope.isPersonal() && maxUserBytes > 0 && !com.ash.drishtiplatform.framework.common.sources.UploadSpace.ROOT.equals(root)) {   // the upload space has its own quota
            long others = bytesOf(scope.owner(), existing == null ? null : name);
            if (others + seen.size() > maxUserBytes) {
                throw new DrishtiException(ErrorCode.PAYLOAD_TOO_LARGE, "your declared files would total " + ((others + seen.size()) / 1_048_576) + " MB; the limit per person is "
                        + (maxUserBytes / 1_048_576) + " MB: delete a table you no longer use");
            }
        }
        String now = clock.instant().toString();
        // the fingerprint holds the schema the FILE has; the entry's columns hold what the person declared
        DeclaredEntry e = new DeclaredEntry(name, scope.owner(), root, path, seen.format(), columns,
                Fingerprint.of(seen.size(), seen.modified(), seen.types()), Drift.NONE, says, user, existing == null ? now : created(existing, now), now);
        write(key, e, existing == null ? null : existing.version());
        return e;
    }

    private static String created(ContentStore.Item existing, String fallback) {
        try {
            return read(existing).declaredAt();
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    /**
     * The personal tables of {@code user} that read the file {@code name} of the upload space (by its name or by a glob that matches it), as
     * {@code personal:<name>}: what a delete or a retention pass checks first.
     */
    public List<String> usersOfUpload(String user, String name) {
        List<String> out = new java.util.ArrayList<>();
        java.nio.file.Path file = java.nio.file.Path.of(name);
        for (DeclaredEntry e : entries(TableScope.personal(user))) {
            if (!com.ash.drishtiplatform.framework.common.sources.UploadSpace.ROOT.equals(e.root()) || e.path() == null) {
                continue;
            }
            boolean hit = e.path().equals(name);
            if (!hit && com.ash.drishtiplatform.framework.common.sources.SourceRoots.firstGlob(e.path()) >= 0) {
                try {
                    hit = file.getFileSystem().getPathMatcher("glob:" + e.path()).matches(file);
                } catch (IllegalArgumentException ex) {
                    hit = false;
                }
            }
            if (hit || e.path().isEmpty() || e.path().equals(".")) {
                out.add(TableScope.personalId(e.name()));
            }
        }
        return out;
    }

    /** One entry of {@code scope} as {@code user} may see it, or a refusal in words (another person's personal table is refused, never looked up). */
    public DeclaredEntry get(String user, TableScope scope, String name) {
        return require(user, scope, name);
    }

    /** The entries of {@code scope} (every shared one, or one person's) as {@code user} may see them, by name; another person's personal scope is refused. */
    public List<DeclaredEntry> list(String user, TableScope scope) {
        visible(user, scope);
        return entries(scope);
    }

    /** The scope against the user: a personal scope is its owner's alone. Every way in goes through here. */
    private static void visible(String user, TableScope scope) {
        if (!scope.visibleTo(user)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, "a personal table is its owner's alone");
        }
    }

    private List<DeclaredEntry> entries(TableScope scope) {
        List<DeclaredEntry> out = new ArrayList<>();
        for (String k : content.list(prefix(scope))) {
            if (scope.isPersonal() && k.indexOf('/', prefix(scope).length()) >= 0) {
                continue;
            }
            content.get(k).ifPresent(it -> {
                try {
                    out.add(read(it));
                } catch (RuntimeException e) {
                    LOG.warn("declared entry {} is unreadable and skipped: {}", k, e.getMessage());
                }
            });
        }
        return out;
    }

    /** Deletes an entry (the file is never touched). False when there was none. */
    public boolean delete(SourceRoots.Access who, String user, TableScope scope, String name) {
        checkName(scope, name);
        if (scope.isShared() ? !who.admin() : !scope.owner().equals(user)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, scope.isShared() ? "only an administrator deletes a shared table" : "a personal table is deleted by its owner only");
        }
        return content.deleteLatest(key(scope, name));
    }

    // ---- fingerprint, refresh, drift --------------------------------------------------------------------------------------------

    /** The state of the file against the fingerprint: {@code current}, {@code changed} (size or time moved) or {@code missing}. No schema is read. */
    public String state(SourceRoots.Access who, String user, TableScope scope, String name) {
        DeclaredEntry e = require(user, scope, name);
        TableFiles.Listing l;
        try {
            l = TableFiles.list(roots.get(), who, e.root(), e.path());
        } catch (DrishtiException ex) {
            if (ex.errorCode() == ErrorCode.ENTITY_NOT_FOUND) {
                return "missing";
            }
            throw ex;
        }
        return l.size() == e.fingerprint().size() && l.modified() == e.fingerprint().modified() ? "current" : "changed";
    }

    /**
     * Reads the file again and compares it with the declared columns. With {@code accept} false the entry keeps its declared columns and records what
     * differs (a new column is offered, a removed or retyped one drifts the table); with {@code accept} true the entry takes the file's columns as they
     * are now and the drift clears. Only the owner of a personal table (an administrator for a shared one) refreshes it.
     */
    public Refresh refresh(SourceRoots.Access who, String user, TableScope scope, String name, boolean accept) {
        checkName(scope, name);
        if (scope.isShared() ? !who.admin() : !scope.owner().equals(user)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, scope.isShared() ? "only an administrator refreshes a shared table" : "a personal table is refreshed by its owner only");
        }
        String key = key(scope, name);
        ContentStore.Item it = content.get(key).orElseThrow(() -> notFound(scope, name));
        DeclaredEntry e = read(it);
        FileInspection seen = inspect(who, e.root(), e.path(), 0);
        Fingerprint now = Fingerprint.of(seen.size(), seen.modified(), seen.types());
        boolean fileChanged = e.fingerprint().fileChanged(now);
        Drift d = Drift.between(e.columns(), seen.types());
        DeclaredEntry out;
        if (accept) {
            out = e.with(seen.types(), now, Drift.NONE, clock.instant().toString());
        } else if (!now.schemaChanged(e.fingerprint()) && d.none()) {
            out = e.with(e.columns(), now, Drift.NONE, clock.instant().toString());       // same schema: only size or time moved
        } else {
            out = e.with(e.columns(), e.fingerprint(), d, clock.instant().toString());      // the fingerprint is kept until the change is accepted
        }
        write(key, out, it.version());
        return new Refresh(out, out.drift(), out.driftWords(), fileChanged);
    }

    // ---- PersonalTables --------------------------------------------------------------------------------------------

    /** The personal tables of {@code owner}, each as {@code personal:<name>}: nobody else's. A drifted column is not in the definition. */
    @Override
    public List<TableDef> tables(String owner) {
        if (owner == null || owner.isBlank()) {
            return List.of();
        }
        List<TableDef> out = new ArrayList<>();
        for (DeclaredEntry e : entries(TableScope.personal(owner))) {
            out.add(toTable(e));
        }
        return out;
    }

    /** Changes whenever one of {@code owner}'s entries is declared, edited, refreshed or deleted (the content store's versions). */
    @Override
    public String stamp(String owner) {
        if (owner == null || owner.isBlank()) {
            return "0";
        }
        StringBuilder sb = new StringBuilder();
        for (String k : content.list(prefix(TableScope.personal(owner)))) {
            sb.append(k).append('=').append(content.get(k).map(ContentStore.Item::version).orElse("-")).append(';');
        }
        return Integer.toHexString(sb.toString().hashCode());
    }

    /** The shared entries as the tables an administrator published (named {@code <domain>.<name>}). */
    public List<TableDef> sharedTables() {
        List<TableDef> out = new ArrayList<>();
        entries(TableScope.SHARED).forEach(e -> out.add(toTable(e)));
        return out;
    }

    /** An entry as a table definition over the file: a lake source ({@code lake: <root>, table: <path>}), the declared columns minus the drifted ones. */
    static TableDef toTable(DeclaredEntry e) {
        Map<String, ColumnDef> cols = new LinkedHashMap<>();
        List<String> refused = e.drift().refusedColumns();
        e.columns().forEach((n, t) -> {
            if (!refused.contains(n)) {
                cols.put(n, ColumnDef.ofPath(n, "$." + n, t));
            }
        });
        Map<String, Object> about = new LinkedHashMap<>();
        about.put("title", e.name());
        about.put("declared", Map.of("root", e.root(), "path", e.path(), "format", e.format(), "fingerprint", e.fingerprint().schema()));
        if (e.drifted()) {
            about.put("drift", e.driftWords());
        }
        TableDef.Source from = new TableDef.Source(null, null, null, e.root(), e.path(), null, null, null, null, null, null);
        return new TableDef(e.id(), null, about, from, null, null, cols, List.of(), null, e.says(), null, null, null, null, null, null, null, false);
    }

    // ---- keys and rows --------------------------------------------------------------------------------------------

    private static void checkName(TableScope scope, String name) {
        boolean ok = scope.isShared() ? TableName.isTable(name) : TableName.isPersonal(TableScope.personalId(name));
        if (!ok) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, scope.isShared() ? "'" + name + "' is not a table name: <domain>.<name>, lower case, letters, digits and underscores"
                    : "'" + name + "' is not a name for a personal table: lower case, letters, digits and underscores, starting with a letter");
        }
    }

    /** A user's name as one key segment: anything but letters, digits, dot, dash and underscore is written as %XX of its UTF-8 bytes. */
    static String segment(String user) {
        StringBuilder sb = new StringBuilder();
        for (byte b : user.getBytes(StandardCharsets.UTF_8)) {
            char c = (char) (b & 0xff);
            if (c < 128 && (Character.isLetterOrDigit(c) || c == '-' || c == '_' || (c == '.' && sb.length() > 0))) {
                sb.append(c);
            } else {
                sb.append('%').append(String.format("%02X", b & 0xff));
            }
        }
        return sb.toString();
    }

    private static String prefix(TableScope scope) {
        return scope.isShared() ? SHARED : PERSONAL + segment(scope.owner()) + "/";
    }

    private static String key(TableScope scope, String name) {
        return prefix(scope) + name;
    }

    private DeclaredEntry require(String user, TableScope scope, String name) {
        visible(user, scope);
        checkName(scope, name);
        return content.get(key(scope, name)).map(DeclaredTables::read).orElseThrow(() -> notFound(scope, name));
    }

    private static DrishtiException notFound(TableScope scope, String name) {
        return new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no declared table '" + (scope.isShared() ? name : TableScope.personalId(name)) + "'");
    }

    private long bytesOf(String owner, String exceptName) {
        long sum = 0;
        for (DeclaredEntry e : entries(TableScope.personal(owner))) {
            if (!e.name().equals(exceptName)) {
                sum += e.fingerprint().size();
            }
        }
        return sum;
    }

    private void write(String key, DeclaredEntry e, String expectedVersion) {
        try {
            content.put(key, JSON.writeValueAsBytes(e), expectedVersion);
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static DeclaredEntry read(ContentStore.Item it) {
        try {
            return JSON.readValue(it.bytes(), DeclaredEntry.class);
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("a declared entry cannot be read: " + ex.getMessage(), ex);
        }
    }
}
