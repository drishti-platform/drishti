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
package com.ash.drishtiplatform.framework.server.live;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.server.edit.EditRuntime;
import com.ash.drishtiplatform.framework.server.edit.EditableFields;
import com.ash.drishtiplatform.framework.server.live.mcp.McpFeedHealth;
import com.ash.drishtiplatform.framework.server.live.mcp.McpFeeds;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.rachana.SutraException;
import com.ash.drishtiplatform.rachana.live.LiveTables;
import com.ash.drishtiplatform.rachana.live.spi.LiveStream;
import com.ash.drishtiplatform.rachana.live.spi.SnapshotSource;
import com.ash.drishtiplatform.rachana.model.Form;
import com.ash.drishtiplatform.rachana.table.LiveTableSpec;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Drishti's live tables (LIVE_TABLES 11, the switch-over): Rachana's engine ({@code rachana-live}) with Drishti's adapter: every kind's
 * snapshot through the bindings ({@link KindSnapshot}) and its {@code live:} binding as the stream ({@link KindStream}); the
 * {@link DrishtiAuthoriser} over the entitlements (row rules, masks, the edit power, the site's switches); the audit log as the
 * {@code AuditSink}; the write-back as the {@code ChangeSink} ({@link DrishtiChangeSink}, Rachana's outbox not installed). Declarations are
 * each module's {@code blotters/*.live.yaml} and the site's {@code config/blotters}, read with Drishti's profile keys (kind, query, links,
 * edit roles, save, editable-by) and checked against the formats and the kinds' data contracts; a kind without a declaration has a default
 * one from its search or promoted columns ({@code kind-<kind>}), declared in code on first use. Mounted on the Data Protocol by
 * {@link LiveTablesController}. A FORM's result and the search page's are queries on tables declared in code ({@link FormResults},
 * their sources in {@link LiveSources}). The one engine of live tables, blotters and FORM results.
 */
@Configuration(proxyBeanMethods = false)
public class DrishtiLiveTables {

    private static final Logger LOG = LoggerFactory.getLogger(DrishtiLiveTables.class);

    /** Drishti's profile keys of a declaration. */
    public static final Set<String> PROFILE_KEYS = LiveTableSpec.PROFILE_KEYS;

    /** The name of a kind's default declaration. */
    public static String defaultName(String kind) {
        String id = "kind-" + kind.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9-]", "-");
        return id.length() > 63 ? id.substring(0, 63) : id;
    }

    @Bean(destroyMethod = "close")
    public LiveTables liveTables(SourceRouter router, com.ash.drishtiplatform.framework.engine.search.StructuredSearch search,
            com.ash.drishtiplatform.framework.engine.search.SearchProperties searchProps, com.ash.drishtiplatform.framework.engine.command.Mnemonics mnemonics, EditableFields fields,
            ObjectProvider<EditRuntime> edits, Entitlements entitlements, ObjectProvider<com.ash.drishtiplatform.framework.identity.AuditLog> auditLog,
            com.ash.drishtiplatform.rachana.format.Formats formats, com.ash.drishtiplatform.framework.packs.PackRegistry packs,
            ObjectProvider<com.ash.drishtiplatform.framework.server.switches.CommandCatalog> catalog, LiveSources sources, KindBindings bindings, Environment env,
            com.ash.drishtiplatform.framework.common.Scope scope, McpFeeds mcp) {
        LiveTables.Options o = LiveTables.Options.DEFAULTS.withFlushMs(env.getProperty("drishti.live-sets.flush-ms", Long.class, 50L))
                .withWindowCapacity(env.getProperty("drishti.live-sets.window-capacity", Integer.class, 5_000))
                .withMaxSnapshotRows(env.getProperty("drishti.live-sets.default-max-rows", Integer.class, 250_000));
        Map<String, LiveTableSpec> specs = new java.util.concurrent.ConcurrentHashMap<>();
        LiveTables lt = new LiveTables(new LiveTables.Resolver() {
            @Override
            public SnapshotSource snapshot(String name) {
                if (sources.expired(name)) {
                    throw LiveSources.expiredError(name);              // a search's table whose source left: never read as a kind of its name
                }
                if (McpFeeds.names(name)) {                        // an MCP feed (snapshot: mcp:<table>): the third source behind the same SPI
                    return mcp.snapshot(name, keyOf(specs, name), columnsOf(specs, name));
                }
                // a table declared in code (a FORM's result) reads its kind as its source says: the day, whole or by columns, the members
                return sources.get(name).<SnapshotSource>map(x -> new KindSnapshot(x.kind(), bindings, List.of(com.ash.drishtiplatform.framework.engine.search.SearchFilter.KEY),
                        x.at(), x.whole(), x.peers(), null, true)).orElseGet(() -> new KindSnapshot(name, bindings, keyOf(specs, name)));
            }

            @Override
            public LiveStream stream(String name) {
                if (sources.expired(name)) {
                    throw LiveSources.expiredError(name);
                }
                if (McpFeeds.names(name)) {
                    return mcp.stream(name, keyOf(specs, name), columnsOf(specs, name));
                }
                return sources.get(name).<LiveStream>map(x -> new KindStream(x.kind(), bindings, List.of(com.ash.drishtiplatform.framework.engine.search.SearchFilter.KEY),
                        x.peerStream())).orElseGet(() -> new KindStream(name, bindings, keyOf(specs, name), null, versionOf(specs, name)));
            }
        }, o, Clock.systemUTC());
        EditRuntime rt = edits.getIfAvailable();
        Set<String> off = new java.util.HashSet<>();
        for (String s : env.getProperty("drishti.live-sets.edits-off", "").split(",")) {
            if (!s.isBlank()) {
                off.add(s.strip());
            }
        }
        DrishtiAuthoriser authoriser = new DrishtiAuthoriser(specs::get, rights(entitlements, rt, off));
        lt.authoriser(authoriser);
        AUTHORISERS.put(lt, authoriser);
        COLUMNS.put(lt, new LiveColumns(authoriser, specs::get, bindings, snapshot -> sources.get(snapshot).isEmpty() && !McpFeeds.names(snapshot) && !sources.expired(snapshot), lt));
        com.ash.drishtiplatform.framework.identity.AuditLog a = auditLog.getIfAvailable();
        if (a != null) {
            lt.audit(e -> audit(a, e));
        }
        if (rt != null) {
            lt.sink(new DrishtiChangeSink(specs::get, (p, body) -> rt.service().submit(p, body), id -> rt.service().known(id)));
        }
        // the declarations: each module's blotters folder, then the site's (a site file of the same name replaces the module's)
        Predicate<String> on = com.ash.drishtiplatform.framework.server.modules.DomainFolders.on(env);
        Path site = Path.of(env.getProperty("drishti.live-sets.dir", Path.of(env.getRequiredProperty("drishti.config.dir"), "blotters").toString()));
        Map<Path, String> folders = folders(com.ash.drishtiplatform.framework.packs.distribution.Distributions.homes(env), site, on);
        Map<String, List<String>> byModule = new java.util.concurrent.ConcurrentHashMap<>();     // the names each module's folder declared
        java.util.Set<String> siteNames = java.util.concurrent.ConcurrentHashMap.newKeySet();
        for (Map.Entry<Path, String> dir : folders.entrySet()) {
            List<String> names = declareFolder(lt, specs, dir.getKey(), formats::has, kind -> contractFields(packs, kind));
            if (dir.getValue() != null) {
                byModule.put(dir.getValue(), names);
            } else {
                siteNames.addAll(names);
            }
        }
        // the module set changed (i9f MM06): an added module's blotters are declared, a removed module's leave (their streams end)
        FOLLOWERS.put(lt, () -> {
            Map<Path, String> now = folders(com.ash.drishtiplatform.framework.packs.distribution.Distributions.homes(env), null, on);
            java.util.Set<String> ids = new java.util.HashSet<>(now.values());
            for (String gone : List.copyOf(byModule.keySet())) {
                if (!ids.contains(gone)) {
                    byModule.remove(gone).stream().filter(n -> !siteNames.contains(n)).forEach(n -> release(lt, specs, n));
                }
            }
            now.forEach((dir, id) -> {
                if (!byModule.containsKey(id)) {
                    byModule.put(id, declareFolder(lt, specs, dir, n -> !siteNames.contains(n), formats::has, kind -> contractFields(packs, kind)));
                }
            });
        });
        fields.addSource(() -> rules(specs.values()));
        DefaultTables defaults = new DefaultTables(lt, specs, kind -> {
            List<String> narrow = catalog.getIfAvailable() == null ? List.of()
                    : catalog.getObject().listRule(kind).map(r -> r.requires()).orElse(List.of());
            Optional<LiveTableSpec> own = defaultSpec(kind, searchProps.columnsOf(kind), router.columnar(kind), mnemonics.codeFor(kind), "id", narrow);
            return own.isPresent() ? own : defaultSpec(kind, contractColumns(packs, kind), Set.of(), mnemonics.codeFor(kind), "id", narrow);
        });
        DEFAULTS.put(lt, defaults);
        SPECS.put(lt, specs);
        scope.hold(() -> {                                             // their values reach the context, and so their key: they leave with it
            FOLLOWERS.remove(lt);
            AUTHORISERS.remove(lt);
            COLUMNS.remove(lt);
            DEFAULTS.remove(lt);
            SPECS.remove(lt);
        });
        sources.onEvict(name -> release(lt, specs, name));
        return lt;
    }

    /**
     * One live table event as an audit record: the caller (the person, never null: a write without one is refused before it is made), the
     * event, the subject {@code <table>:<key>} (a write's: {@code <table>:<change id>}) and the reason, with the change id and the columns
     * it changed, so a write's record and the write-back's {@code edit-submitted} record of the same change share its id.
     */
    static void audit(com.ash.drishtiplatform.framework.identity.AuditLog a, Map<String, Object> e) {
        Object caller = e.get("caller");
        String who = caller instanceof com.ash.drishtiplatform.api.kernel.security.Principal p ? p.user() : caller == null ? "-" : String.valueOf(caller);
        Object change = e.get("change");
        Object key = e.get("key") != null ? e.get("key") : change;
        StringBuilder detail = new StringBuilder(e.get("reason") == null ? "" : String.valueOf(e.get("reason")));
        if (change != null) {
            detail.append(detail.isEmpty() ? "" : "; ").append("change ").append(change);
            if (e.get("columns") instanceof java.util.Collection<?> cols && !cols.isEmpty()) {
                detail.append(" (").append(String.join(", ", cols.stream().map(String::valueOf).toList())).append(")");
            }
        }
        a.record(who, "live-" + e.get("event"), e.get("table") + (key == null ? "" : ":" + key), detail.toString());
    }

    /** The module set changed (i9f MM06): an added module's blotters are declared, a removed one's released. */
    @Bean
    @org.springframework.core.annotation.Order(2)
    public com.ash.drishtiplatform.framework.server.modules.ModuleSetFollower liveTablesFollower() {
        return new com.ash.drishtiplatform.framework.server.modules.ModuleSetFollower() {
            @Override
            public String name() {
                return "live-tables";
            }

            @Override
            public void modulesChanged() {
                DrishtiLiveTables.modulesChanged();
            }
        };
    }

    /** The sources of the tables declared in code (a FORM's result), by name. */
    /** The MCP feeds of the live tables (a third source: SAJHA streaming tools through the AI layer's gateway); every feed is off unless a server file turns it on. */
    @Bean(destroyMethod = "close")
    public McpFeeds mcpFeeds(ObjectProvider<com.ash.drishtiplatform.ai.api.McpGateway> gateway, Environment env) {
        return new McpFeeds(() -> gateway.getIfAvailable(), env.getProperty("drishti.mcp.enabled", Boolean.class, false));
    }

    @Bean
    public McpFeedHealth mcpFeedHealth(McpFeeds feeds) {
        return new McpFeedHealth(feeds);
    }

    @Bean
    public LiveSources liveSources() {
        return new LiveSources();
    }

    /** The bindings of every kind through the source router, for the tables declared in code. */
    @Bean
    public KindBindings kindBindings(SourceRouter router, com.ash.drishtiplatform.framework.engine.search.StructuredSearch search, Environment env) {
        return routerBindings(router, search, Duration.ofSeconds(env.getProperty("drishti.live-sets.store-timeout-seconds", Long.class, 120L)));
    }

    /** Each engine's follower of the module set (its module blotters declared and released). */
    static final Map<LiveTables, Runnable> FOLLOWERS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** The module set changed (i9f MM06, a listener of the module snapshot): every engine's module declarations follow it. */
    public static void modulesChanged() {
        List<Runnable> all;
        synchronized (FOLLOWERS) {
            all = List.copyOf(FOLLOWERS.values());
        }
        all.forEach(Runnable::run);
    }

    /** Declares every declaration file of a folder; the names declared. */
    static List<String> declareFolder(LiveTables lt, Map<String, LiveTableSpec> specs, Path dir, Predicate<String> formats,
            Function<String, Optional<Set<String>>> contract) {
        return declareFolder(lt, specs, dir, n -> true, formats, contract);
    }

    /** As above, declaring only the names {@code allowed} lets through (a site file of the same name keeps its own). */
    static List<String> declareFolder(LiveTables lt, Map<String, LiveTableSpec> specs, Path dir, Predicate<String> allowed, Predicate<String> formats,
            Function<String, Optional<Set<String>>> contract) {
        List<String> names = new java.util.ArrayList<>();
        if (!Files.isDirectory(dir)) {
            return names;
        }
        try (var files = Files.list(dir)) {
            for (Path f : files.filter(p -> p.getFileName().toString().endsWith(LiveTableSpec.SUFFIX)).sorted().toList()) {
                Map<String, LiveTableSpec> before = Map.copyOf(specs);
                declare(lt, specs, f, formats, contract, allowed);
                specs.forEach((k, v) -> {
                    if (before.get(k) != v) {
                        names.add(k);
                    }
                });
            }
        } catch (IOException e) {
            LOG.warn("live tables: {} could not be listed: {}", dir, e.getMessage());
        }
        return names;
    }

    /** The declarations one engine's authoriser and write-back know, by name. */
    static final Map<LiveTables, Map<String, LiveTableSpec>> SPECS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** Declares a table made in code (a FORM's result): known to the authoriser and the write-back as a file's declaration is. */
    public static void declare(LiveTables lt, LiveTableSpec spec) {
        Map<String, LiveTableSpec> specs = SPECS.get(lt);
        if (specs != null) {
            specs.put(spec.name(), spec);
        }
        lt.declare(spec);
    }

    /**
     * A search's table whose source left {@link LiveSources} (the cap): its declaration leaves the authoriser and the write-back, and its open
     * table is closed (with its rows, its members' reads and its stream), so a later read answers "expired, run the search again" and the cap
     * bounds what is kept. Rachana's {@code LiveTables.undeclare} takes the declaration out: its streams end with an expired gap and a later
     * read answers {@code 404 rdp.table.unknown} with {@code expired: true}.
     */
    static boolean release(LiveTables lt, Map<String, LiveTableSpec> specs, String name) {
        specs.remove(name);
        return lt.undeclare(name);
    }

    /** The read by columns of one engine's tables (a frame query reads a plain kind table as its store's typed arrays). */
    static final Map<LiveTables, ColumnAccess> COLUMNS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** The read by columns of the engine's tables, or null when it has none. */
    static ColumnAccess columns(LiveTables lt) {
        return COLUMNS.get(lt);
    }

    /** The authoriser of one engine. */
    static final Map<LiveTables, DrishtiAuthoriser> AUTHORISERS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** Why a person may not edit a table (the site's switches, their rights), or null when they may or it cannot be told. */
    public static String readOnly(LiveTables lt, String name, com.ash.drishtiplatform.api.kernel.security.Principal p) {
        DrishtiAuthoriser a = AUTHORISERS.get(lt);
        if (a == null) {
            return null;
        }
        try {
            return a.view(p, name).readOnlyReason();
        } catch (com.ash.drishtiplatform.rachana.live.spi.Authoriser.Refusal e) {
            return e.getMessage();
        }
    }

    /** The live tables a person may not read (/live/<name>), each with the authoriser's words (DoorGate): a link to one is drawn disabled. */
    @Bean
    public com.ash.drishtiplatform.framework.identity.DoorGate liveDoors(LiveTables lt) {
        return p -> closed(lt, p);
    }

    /** {@link #liveDoors}: every declared table the authoriser refuses the person, as a closed address. */
    static List<com.ash.drishtiplatform.framework.identity.DoorGate.Closed> closed(LiveTables lt, com.ash.drishtiplatform.api.kernel.security.Principal p) {
        DrishtiAuthoriser a = AUTHORISERS.get(lt);
        if (a == null || p == null) {
            return List.of();
        }
        List<com.ash.drishtiplatform.framework.identity.DoorGate.Closed> out = new java.util.ArrayList<>();
        for (LiveTableSpec spec : lt.specs()) {
            try {
                a.view(p, spec.name());
            } catch (com.ash.drishtiplatform.rachana.live.spi.Authoriser.Refusal e) {
                out.add(new com.ash.drishtiplatform.framework.identity.DoorGate.Closed("/live/" + spec.name(), false,
                        e.getMessage() == null || e.getMessage().isBlank() ? "you may not read this table: ask your administrator" : e.getMessage()));
            }
        }
        return out;
    }

    /** The kinds' default declarations of one engine (made on first use). */
    static final Map<LiveTables, DefaultTables> DEFAULTS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** A kind's default declaration, declared on first use; empty when the kind has no column to show. */
    public static Optional<String> defaultTable(LiveTables lt, String kind) {
        DefaultTables d = DEFAULTS.get(lt);
        return d == null ? Optional.empty() : d.of(kind);
    }

    /** The declaration of a table, or null. */
    public static LiveTableSpec spec(LiveTables lt, String name) {
        return lt.specs().stream().filter(s -> s.name().equals(name)).findFirst().orElse(null);
    }

    record DefaultTables(LiveTables lt, Map<String, LiveTableSpec> specs, Function<String, Optional<LiveTableSpec>> make) {
        Optional<String> of(String kind) {
            String name = defaultName(kind);
            if (specs.containsKey(name)) {
                return Optional.of(name);
            }
            synchronized (this) {
                if (!specs.containsKey(name)) {
                    Optional<LiveTableSpec> s = make.apply(kind);
                    if (s.isEmpty()) {
                        return Optional.empty();
                    }
                    specs.put(name, s.get());
                    lt.declare(s.get());
                }
            }
            return Optional.of(name);
        }
    }

    static void declare(LiveTables lt, Map<String, LiveTableSpec> specs, Path f, Predicate<String> formats,
            Function<String, Optional<Set<String>>> contract) {
        declare(lt, specs, f, formats, contract, n -> true);
    }

    private static void declare(LiveTables lt, Map<String, LiveTableSpec> specs, Path f, Predicate<String> formats,
            Function<String, Optional<Set<String>>> contract, Predicate<String> allowed) {
        try {
            LiveTableSpec s = LiveTableSpec.read(Files.readString(f), f.getFileName().toString(), PROFILE_KEYS, formats);
            if (!allowed.test(s.name())) {
                return;                                                  // a site file of the same name keeps its declaration
            }
            List<String> more = problems(s, formats, contract);
            if (!more.isEmpty()) {
                LOG.warn("live tables: {} is set aside: {}", f, String.join("; ", more));
                ASIDE.put(f.getFileName().toString(), more);
                return;
            }
            specs.put(s.name(), s);
            lt.declare(s);
        } catch (SutraException e) {
            LOG.warn("live tables: {} is set aside: {}", f, e.problems());
            ASIDE.put(f.getFileName().toString(), e.problems().stream().map(String::valueOf).toList());
        } catch (IOException e) {
            LOG.warn("live tables: {} could not be read: {}", f, e.getMessage());
        }
    }

    /** The declarations set aside at load, by file (Admin lists them). */
    public static final Map<String, List<String>> ASIDE = new java.util.concurrent.ConcurrentHashMap<>();

    /** The {@code rowVersion} column of the table that reads the kind (null: none declared). */
    private static String versionOf(Map<String, LiveTableSpec> specs, String kind) {
        for (LiveTableSpec s : specs.values()) {
            if (s.snapshot().equals(kind)) {
                return s.version();
            }
        }
        return null;
    }

    /** The columns of the table that reads the source (an MCP feed's rows hold exactly these). */
    private static List<String> columnsOf(Map<String, LiveTableSpec> specs, String source) {
        for (LiveTableSpec s : specs.values()) {
            if (s.snapshot().equals(source)) {
                return s.columns().stream().map(LiveTableSpec.Column::name).toList();
            }
        }
        return List.of();
    }

    private static List<String> keyOf(Map<String, LiveTableSpec> specs, String kind) {
        for (LiveTableSpec s : specs.values()) {
            if (s.snapshot().equals(kind)) {
                return s.key();
            }
        }
        return List.of("id");
    }

    /** Each module's blotters folder (in the folder its boot gave it, when the module is on) and the site's folder last. */
    static Map<Path, String> folders(com.ash.drishtiplatform.framework.common.resolution.ModuleHomes homes, Path site, Predicate<String> moduleOn) {
        Map<Path, String> out = new LinkedHashMap<>();
        for (com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.Home h : homes.homes().values()) {
            if (moduleOn.test(h.id()) && Files.isDirectory(h.dir().resolve("blotters"))) {
                out.put(h.dir().resolve("blotters"), h.id());
            }
        }
        if (site != null) {
            out.put(site, null);
        }
        return out;
    }

    /** What decides what a person sees: roles and embedding app, masks, administrator. */
    static String signature(Entitlements entitlements, com.ash.drishtiplatform.api.kernel.security.Principal p) {
        return p.securitySignature() + "|masks=" + entitlements.masks(p) + "|admin=" + entitlements.isAdmin(p);
    }

    /** Drishti's rights over a person: the entitlements, the write-back's settings and the site's switches. */
    static DrishtiAuthoriser.Rights rights(Entitlements entitlements, EditRuntime rt, Set<String> editsOff) {
        return new DrishtiAuthoriser.Rights() {
            @Override
            public boolean mayOpen(com.ash.drishtiplatform.api.kernel.security.Principal p, String kind) {
                return entitlements.mayOpenKind(p, kind);        // its rows are read under the person's row rule (rows, below)
            }

            @Override
            public String signature(com.ash.drishtiplatform.api.kernel.security.Principal p) {
                return DrishtiLiveTables.signature(entitlements, p);
            }

            @Override
            public DrishtiAuthoriser.RowRule rows(com.ash.drishtiplatform.api.kernel.security.Principal p, String kind) {
                return entitlements.rowRule(p, kind).map(r -> new DrishtiAuthoriser.RowRule(r.text(), row -> r.test(DataNode.of(row)), r)).orElse(null);
            }

            @Override
            public boolean masksValues(com.ash.drishtiplatform.api.kernel.security.Principal p) {
                return entitlements.masksValues(p);
            }

            @Override
            @SuppressWarnings("unchecked")
            public UnaryOperator<Map<String, Object>> redact(com.ash.drishtiplatform.api.kernel.security.Principal p) {
                if (!entitlements.masks(p)) {
                    return null;
                }
                UnaryOperator<DataNode> r = entitlements.redactor(p);
                return row -> (Map<String, Object>) r.apply(DataNode.of(row)).unwrap();
            }

            @Override
            public boolean masked(com.ash.drishtiplatform.api.kernel.security.Principal p, String field) {
                return entitlements.masked(p, field);
            }

            @Override
            public String readOnly(com.ash.drishtiplatform.api.kernel.security.Principal p, LiveTableSpec spec) {
                if (rt == null || !rt.settings().enabled()) {
                    return "editing is off on this server (edit.enabled in config/edit/edit.yaml)";
                }
                if (editsOff.contains(spec.name())) {
                    return "the site switched this table's edits off (drishti.live-sets.edits-off)";
                }
                Form form = form(spec);
                if (form != null && "source".equals(form.save().target()) && form.save().connector() != null) {
                    Optional<String> why = rt.writes().unusable(form.save().connector(), form.save().command(),
                            form.save().kind() != null ? form.save().kind() : DrishtiAuthoriser.kind(spec));
                    if (why.isPresent()) {
                        return why.get();
                    }
                }
                if (!entitlements.mayEdit(p)) {
                    return p.user() + " does not hold the edit power";
                }
                if (!entitlements.mayOpen(p, DrishtiAuthoriser.kind(spec))) {
                    return entitlements.limited(p, DrishtiAuthoriser.kind(spec)) ? Entitlements.limitedWords(DrishtiAuthoriser.kind(spec))
                            : p.user() + " may not open " + DrishtiAuthoriser.kind(spec) + " records";
                }
                return null;
            }

            @Override
            public List<String> formRoles(com.ash.drishtiplatform.api.kernel.security.Principal p) {
                return entitlements.formRoles(p);
            }
        };
    }

    /** The most records a past day's table lists when no source keeps the day whole. */
    static final int LIST_MAX = 250_000;

    /** The bindings of every kind through the source router. */
    static KindBindings routerBindings(SourceRouter router, com.ash.drishtiplatform.framework.engine.search.StructuredSearch search, Duration budget) {
        ReadFailures failures = new ReadFailures();
        return new KindBindings() {
            @Override
            public ReadFailures failures() {
                return failures;
            }

            @Override
            public Map<String, String> titles(String kind, AsOf at) {
                Map<String, String> out = new HashMap<>();
                for (var h : router.list(kind, "", LIST_MAX, budget, at == null ? AsOf.LATEST : at,
                        new com.ash.drishtiplatform.rachana.bind.SourceFailures()).hits()) {
                    if (h.title() != null && !h.title().isBlank() && !h.title().equals(h.ref().id())) {
                        out.put(h.ref().id(), h.title());
                    }
                }
                return out;
            }

            @Override
            public Optional<Store> store(String kind) {
                return router.columnar(kind).isEmpty() ? Optional.empty() : Optional.of(routerStore(router, kind, budget));
            }

            @Override
            public boolean documents(String kind, Consumer<com.ash.drishtiplatform.api.EntityDocument> sink) throws Exception {
                if (router.documents(kind, AsOf.LATEST, sink)) {
                    return true;
                }
                // a kind no reader lists whole: its records as its search finds them
                var r = search.run(com.ash.drishtiplatform.framework.engine.search.SearchQuery.pick(kind + " limit " + com.ash.drishtiplatform.framework.engine.search.SearchQuery.MAX_LIMIT),
                        AsOf.LATEST, d -> d);
                for (var row : r.rows()) {
                    var d = router.fetch(row.ref(), AsOf.LATEST).get(30, java.util.concurrent.TimeUnit.SECONDS);
                    if (d != null) {
                        sink.accept(d);
                    }
                }
                return true;
            }

            @Override
            public Map<String, DataNode> fetch(String kind, Collection<String> ids) {
                return fetch(kind, ids, AsOf.LATEST);
            }

            @Override
            public Optional<Store> store(String kind, AsOf at) {
                return router.columnar(kind).isEmpty() ? Optional.empty() : Optional.of(routerStore(router, kind, budget, at));
            }

            @Override
            public boolean documents(String kind, AsOf at, Consumer<com.ash.drishtiplatform.api.EntityDocument> sink) throws Exception {
                if (at == null || at.isLatest()) {
                    return documents(kind, sink);
                }
                java.util.concurrent.atomic.AtomicInteger given = new java.util.concurrent.atomic.AtomicInteger();
                router.documents(kind, at, d -> {
                    given.incrementAndGet();
                    sink.accept(d);
                });
                if (given.get() > 0) {
                    return true;
                }
                // a day no source keeps whole (carried from an earlier day, as the search reads it): its records listed, then fetched
                var hits = router.list(kind, "", LIST_MAX, budget, at, new com.ash.drishtiplatform.rachana.bind.SourceFailures()).hits();
                router.fetchAll(hits.stream().map(h -> h.ref()).toList(), budget, at, new com.ash.drishtiplatform.rachana.bind.SourceFailures())
                        .values().forEach(sink);
                return true;
            }

            @Override
            public Map<String, DataNode> fetch(String kind, Collection<String> ids, AsOf at) {
                Map<String, DataNode> out = new HashMap<>();
                router.fetchAll(ids.stream().map(id -> EntityRef.of(kind, id)).toList(), budget, at).forEach((ref, d) -> {
                    if (d != null && !d.deleted()) {
                        out.put(ref.id(), d.data());
                    }
                });
                return out;
            }

            @Override
            public AutoCloseable subscribe(String kind, Consumer<com.ash.drishtiplatform.api.EntityDocument> listener) {
                com.ash.drishtiplatform.api.Subscription s = router.subscribeKind(kind, listener);
                return s::close;
            }

            @Override
            public List<String> paused(String kind) {
                return router.livePaused(kind);
            }
        };
    }

    /** A kind's durable store as a table pages it: its lake columns projected, records fetched by id, the router's data version. */
    static KindBindings.Store routerStore(SourceRouter router, String kind, Duration budget) {
        return routerStore(router, kind, budget, AsOf.LATEST);
    }

    /** The same at a business date: the lake read as of that day (its time travel). */
    static KindBindings.Store routerStore(SourceRouter router, String kind, Duration budget, AsOf at) {
        return new KindBindings.Store() {
            @Override
            public String version() {
                return router.dataVersion(kind, at).orElse("");
            }

            @Override
            public Optional<com.ash.drishtiplatform.api.ColumnSet> columns(List<String> fields) throws Exception {
                return router.columns(kind, fields, at, budget);
            }

            @Override
            public boolean project(List<String> fields, KindBindings.Projection sink) throws Exception {
                Optional<com.ash.drishtiplatform.api.ColumnSet> cs = columns(fields);
                if (cs.isEmpty()) {
                    return false;
                }
                com.ash.drishtiplatform.api.ColumnSet c = cs.get();
                for (int i = 0; i < c.size(); i++) {
                    Object[] v = new Object[fields.size()];
                    for (int j = 0; j < v.length; j++) {
                        v[j] = c.value(fields.get(j), i);
                    }
                    sink.row(c.ids()[i], v);
                }
                return true;
            }

            @Override
            public boolean column(String field) {
                return router.columnar(kind).contains(field);
            }

            @Override
            public Map<String, DataNode> fetch(Collection<String> ids) {
                Map<String, DataNode> out = new HashMap<>();
                router.fetchAll(ids.stream().map(id -> EntityRef.of(kind, id)).toList(), budget, at).forEach((ref, d) -> {
                    if (d != null && !d.deleted()) {
                        out.put(ref.id(), d.data());
                    }
                });
                return out;
            }
        };
    }

    // ---- declarations ------------------------------------------------------------------------------------------------

    /** The field Rachana adds to an edit form that names no key: the row is the table's key, not a form field. */
    static final String ROW_KEY = "row_key";

    /** The write-back form of a declaration's {@code edit:}, or null for a read-only table. */
    public static Form form(LiveTableSpec spec) {
        if (spec.edit() == null) {
            return null;
        }
        Map<String, Object> checked = new LinkedHashMap<>(spec.edit());   // as Rachana checks it: the row's key is the table's, not a field
        if (!checked.containsKey("key") && checked.get("fields") instanceof List<?> fl) {
            List<Object> withKey = new ArrayList<>(fl);
            withKey.add(Map.of("id", ROW_KEY, "type", "text", "readonly", true));
            checked.put("fields", withKey);
            checked.put("key", ROW_KEY);
        }
        return Form.fromOption(checked).orElse(null);
    }

    /** The write-back's rules for the editable fields of the declarations (the form {@code live:<table>}, panel {@code edit}). */
    public static List<EditableFields.Rule> rules(Collection<LiveTableSpec> specs) {
        List<EditableFields.Rule> out = new ArrayList<>();
        for (LiveTableSpec s : specs) {
            Form f = form(s);
            if (f == null) {
                continue;
            }
            String kind = DrishtiAuthoriser.kind(s);
            String saveKind = f.save() != null && f.save().kind() != null ? f.save().kind() : kind;
            for (Form.Field fd : f.fields()) {
                if (ROW_KEY.equals(fd.id()) || fd.recordField() == null || fd.recordField().isBlank()) {
                    continue;                                 // the row's key: the table names the record
                }
                out.add(new EditableFields.Rule(saveKind, kind, DrishtiChangeSink.formName(s.name()), DrishtiChangeSink.PANEL, null, f, fd));
            }
        }
        return out;
    }

    /**
     * A declaration's problems beyond what Rachana checks (docs/guides/USER_GUIDE.md, Live results and blotters: The declaration): every named format is known, every
     * column is in the kind's data contract (when the kind has one), a link is a path of this console, an editable table's form names where
     * its changes go ({@code save:}) and every editable field binds a record field the write-back may set.
     */
    @SuppressWarnings("unchecked")
    public static List<String> problems(LiveTableSpec spec, Predicate<String> formatKnown, Function<String, Optional<Set<String>>> contract) {
        List<String> out = new ArrayList<>();
        boolean mcpSnapshot = McpFeeds.names(spec.snapshot());
        boolean mcpStream = McpFeeds.names(spec.stream());
        if (mcpSnapshot != mcpStream) {
            out.add("an MCP feed is named by both snapshot: and stream: (mcp:<feed>); only one of them does");
        } else if (mcpSnapshot && !spec.snapshot().equals(spec.stream())) {
            out.add("snapshot: " + spec.snapshot() + " and stream: " + spec.stream() + " name different feeds");
        }
        for (LiveTableSpec.Column c : spec.columns()) {
            if (c.fmt() != null && !formatKnown.test(c.fmt())) {
                out.add("format " + c.fmt() + " is not a named format of formats.yaml");
            }
        }
        Optional<Set<String>> known = contract.apply(DrishtiAuthoriser.kind(spec));
        if (known.isPresent()) {
            for (LiveTableSpec.Column c : spec.columns()) {
                String top = c.name().contains(".") ? c.name().substring(0, c.name().indexOf('.')) : c.name();
                if (!known.get().contains(top) && !"id".equals(top) && !KindRows.BUSINESS_DATE.equals(top)) {
                    out.add("field " + c.name() + " is not in the " + DrishtiAuthoriser.kind(spec) + " data contract");
                }
            }
        }
        if (spec.profile().get("links") instanceof List<?> links) {
            for (Object l : links) {
                if (l instanceof Map<?, ?> lm && lm.get("href") != null && !String.valueOf(lm.get("href")).startsWith("/")) {
                    out.add("link " + lm.get("label") + ": href is a path of this console (/...), not '" + lm.get("href") + "'");
                } else if (!(l instanceof Map<?, ?> lm2) || lm2.get("label") == null || lm2.get("href") == null) {
                    out.add("a link is { label, href }");
                }
            }
        }
        if (spec.edit() != null) {
            Form f = form(spec);
            if (f == null) {
                out.add("edit: is not a form the write-back reads");
            } else if (f.save() == null) {
                out.add("edit: needs save: (target, command, approval) for the changes to go anywhere");
            }
        }
        return out;
    }

    /**
     * A kind's default declaration (a bare mnemonic): its search columns, else its promoted columns, up to twelve; keyed by the record's
     * id ({@code keyColumn}); read-only; titled by its mnemonic; narrowed when its contract says it is never listed whole. Empty when there
     * is no column to show.
     */
    public static Optional<LiveTableSpec> defaultSpec(String kind, List<String> keyColumns, Set<String> promoted, String code, String keyColumn,
            List<String> narrow) {
        LinkedHashSet<String> fields = new LinkedHashSet<>();
        (keyColumns == null ? List.<String>of() : keyColumns).forEach(c -> fields.add(c.startsWith("$.") ? c.substring(2) : c));
        if (fields.isEmpty() && promoted != null) {
            promoted.stream().filter(c -> !c.equals("id") && !c.equals("doc") && !c.equals(KindRows.BUSINESS_DATE)).sorted().forEach(fields::add);
        }
        if (fields.isEmpty()) {
            return Optional.empty();
        }
        List<Map<String, Object>> columns = new ArrayList<>();
        columns.add(Map.of("name", keyColumn, "label", "Id"));
        fields.stream().filter(f -> !f.equals(keyColumn)).limit(12).forEach(f -> columns.add(Map.of("name", f, "label",
                com.ash.drishtiplatform.framework.server.data.FieldLabels.label(f))));
        List<String> narrowed = narrow == null ? List.of() : narrow.stream().map(n -> n.startsWith("$.") ? n.substring(2) : n).toList();
        for (String f : narrowed) {                       // a narrowing field is a column (Rachana refuses a 'narrow' that names none): shown even past the first twelve
            if (columns.stream().noneMatch(c -> c.get("name").equals(f))) {
                columns.add(Map.of("name", f, "label", com.ash.drishtiplatform.framework.server.data.FieldLabels.label(f)));
            }
        }
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("rachana", 1);
        doc.put("live-table", defaultName(kind));
        doc.put("title", code == null ? kind : code);
        doc.put("kind", kind);
        doc.put("snapshot", kind);
        doc.put("stream", kind);
        doc.put("key", keyColumn);
        doc.put("columns", columns);
        if (!narrowed.isEmpty()) {
            doc.put("narrow", Map.of("any-of", narrowed));
        }
        return Optional.of(LiveTableSpec.of(doc, PROFILE_KEYS, f -> true));
    }

    /** A default declaration with the default 5-argument form (no narrowing). */
    public static Optional<LiveTableSpec> defaultSpec(String kind, List<String> keyColumns, Set<String> promoted, String code, String keyColumn) {
        return defaultSpec(kind, keyColumns, promoted, code, keyColumn, List.of());
    }

    /** The top-level fields of a kind's data contract; empty when no loaded pack has one. */
    static Optional<Set<String>> contractFields(com.ash.drishtiplatform.framework.packs.PackRegistry packs, String kind) {
        return contract(packs, kind).flatMap(DrishtiLiveTables::contractFields);
    }

    /** The top-level fields of one contract file ({@code fields} and {@code nested}); empty when it cannot be read or names none. */
    static Optional<Set<String>> contractFields(Path file) {
        return com.ash.drishtiplatform.framework.packs.ContractFiles.read(file).flatMap(DrishtiLiveTables::contractFields);   // a parse error is logged there
    }

    private static Optional<Set<String>> contractFields(JsonNode n) {
        Set<String> out = new LinkedHashSet<>();
        n.path("fields").forEach(x -> out.add(x.path("name").asText()));
        n.path("nested").fieldNames().forEachRemaining(name -> out.add(name.replace("[]", "")));
        return out.isEmpty() ? Optional.empty() : Optional.of(out);
    }

    /** A kind's columns from its data contract: its key fields, its date column when the data has one, then its fields in order. */
    static List<String> contractColumns(com.ash.drishtiplatform.framework.packs.PackRegistry packs, String kind) {
        return contract(packs, kind).map(DrishtiLiveTables::columnsOf).orElse(List.of());
    }

    static List<String> columnsOf(JsonNode n) {
        Set<String> out = new LinkedHashSet<>();
        n.path("key").forEach(x -> out.add(x.asText()));
        Set<String> named = new LinkedHashSet<>();
        n.path("fields").forEach(x -> named.add(x.path("name").asText()));
        if (n.hasNonNull("dated-by") && (KindRows.BUSINESS_DATE.equals(n.path("dated-by").asText()) || named.contains(n.path("dated-by").asText()))) {
            out.add(n.path("dated-by").asText());
        }
        out.addAll(named);
        out.removeIf(String::isBlank);
        return new ArrayList<>(out);
    }

    private static Optional<JsonNode> contract(com.ash.drishtiplatform.framework.packs.PackRegistry packs, String kind) {
        for (com.ash.drishtiplatform.framework.packs.Pack p : packs.packs()) {
            if (!p.kinds().contains(kind) || p.dir() == null) {
                continue;
            }
            Path f = p.dir().resolve("contracts").resolve(kind + ".contract.yaml");
            if (Files.isRegularFile(f)) {
                return com.ash.drishtiplatform.framework.packs.ContractFiles.read(f);   // one that does not parse is logged there, naming the file
            }
        }
        return Optional.empty();
    }
}
