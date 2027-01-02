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
package com.ash.drishtiplatform.framework.server.modules.host;

import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.api.kernel.module.DrishtiModule;
import com.ash.drishtiplatform.framework.module.runtime.Contributions;
import com.ash.drishtiplatform.framework.module.runtime.LoadedModule;
import com.ash.drishtiplatform.framework.server.engines.EngineRegistry;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * The kernel's part of a loaded module beyond its routes (docs/architecture/KERNEL_AND_MODULES.md sections 2.3 and 12.3), called by the
 * module host ({@code ModuleNode}): when a module starts, its provider beans go through the registration bridge to the kernel's collection
 * points and its entry ({@link DrishtiModule}) is started with the kernel's {@link com.ash.drishtiplatform.api.kernel.module.ModuleContext}; when it
 * stops, the entry is stopped (the bridge's withdrawals run in the unload's own steps, from the registry of contributions).
 */
public final class ModuleWiring {

    private static final Logger LOG = LoggerFactory.getLogger(ModuleWiring.class);

    private final ModuleBridge bridge;
    private final ModuleCallGuard guard;
    private final Supplier<SourceRouter> router;
    private final Supplier<AuditLog> audit;
    private final ConfigurableEnvironment env;
    private final Path dataDir;
    private final Map<String, List<DrishtiModule>> entries = new ConcurrentHashMap<>();
    /** Each loaded module's folders, for its connector extensions' settings ({@code module-dir}, {@code data-dir}). */
    private final Map<String, Map<String, String>> folders = new ConcurrentHashMap<>();

    public ModuleWiring(Supplier<SourceRegistry> sources, Supplier<EngineRegistry> engines, Supplier<SourceRouter> router, Supplier<AuditLog> audit,
            ConfigurableEnvironment env) {
        this(sources, engines, router, audit, env, () -> null);
    }

    /** As above, with the server's memory budget (a module's engine caches join it). */
    public ModuleWiring(Supplier<SourceRegistry> sources, Supplier<EngineRegistry> engines, Supplier<SourceRouter> router, Supplier<AuditLog> audit,
            ConfigurableEnvironment env, Supplier<com.ash.drishtiplatform.framework.server.caches.MemoryBudget> budget) {
        this.router = router;
        this.audit = audit;
        this.env = env;
        this.dataDir = Path.of(env == null ? com.ash.drishtiplatform.api.pluginkit.Roots.data() : env.getProperty("drishti.data.dir", com.ash.drishtiplatform.api.pluginkit.Roots.data())).toAbsolutePath().normalize();
        ModuleFolders.upgrade(dataDir, k -> env == null ? System.getenv(k) : env.getProperty(k));   // folders of old module ids move once, or the start is refused
        this.guard = new ModuleCallGuard(ModuleCallGuard.Settings.of(env));
        this.bridge = new ModuleBridge(sources, engines, (id, p) -> folders.getOrDefault(id, Map.of()), budget, guard);
    }

    /** The module call guard: what a module contributes is seen through it (docs/architecture/MICROKERNEL.md section 3). */
    public ModuleCallGuard guard() {
        return guard;
    }

    private volatile Supplier<com.ash.drishtiplatform.api.kernel.services.Kernel> kernel = () -> null;

    /** The typed kernel services a started module's {@code ModuleContext.kernel()} answers. */
    public ModuleWiring kernel(Supplier<com.ash.drishtiplatform.api.kernel.services.Kernel> services) {
        this.kernel = services == null ? () -> null : services;
        return this;
    }

    private volatile Supplier<ModuleNoticesDoor> notices = () -> null;

    /**
     * The kernel's notice service a started module raises its declared notices through: each module's context gets a bean of
     * {@link com.ash.drishtiplatform.api.kernel.preview.Notices} bound to it, asked for the service at each raise (refused, {@code ACT-503}, while
     * there is none).
     */
    public ModuleWiring notices(Supplier<ModuleNoticesDoor> door) {
        this.notices = door == null ? () -> null : door;
        return this;
    }

    /** The {@code Notices} of one module: the door asked at each raise, so a service that comes up after the module is still reached. */
    com.ash.drishtiplatform.api.kernel.preview.Notices noticesOf(String module) {
        return (kind, to, fields) -> {
            ModuleNoticesDoor d = notices.get();
            return (d == null ? com.ash.drishtiplatform.api.kernel.preview.Notices.NONE : d.forModule(module)).raise(kind, to, fields);
        };
    }

    private volatile Supplier<com.ash.drishtiplatform.framework.server.bindings.BindingService> bindings = () -> null;

    /** The data gate a loaded module's declared needs join (its manifest's {@code data: {needs: …}}), withdrawn when it stops. */
    public ModuleWiring bindings(Supplier<com.ash.drishtiplatform.framework.server.bindings.BindingService> gate) {
        this.bindings = gate == null ? () -> null : gate;
        return this;
    }

    private volatile ModulePython python;

    /**
     * The compute service a module's Python compute joins (its manifest's {@code python:} section), and whether the module's {@code compute}
     * part is placed on this node (true for a module that declares no such part).
     */
    public ModuleWiring python(Supplier<com.ash.drishtiplatform.framework.compute.ComputeService> compute, java.util.function.Predicate<LoadedModule> computeHere) {
        return python(compute, computeHere, null);
    }

    /** As above, with the probe of this node's one Python (the {@code PY} check of {@code python.host-requires}); null: not checked. */
    public ModuleWiring python(Supplier<com.ash.drishtiplatform.framework.compute.ComputeService> compute, java.util.function.Predicate<LoadedModule> computeHere,
            java.util.function.Function<java.util.Collection<String>, com.ash.drishtiplatform.framework.module.runtime.HostLibraries.Probe> probe) {
        this.python = compute == null ? null : new ModulePython(compute, dataDir, computeHere, probe);
        return this;
    }

    /** What this node's Python has of the libraries a module declares (name to version, empty text: missing); empty when none declared. */
    public java.util.Map<String, String> hostLibraries(String module) {
        ModulePython py = python;
        return py == null ? java.util.Map.of() : py.hostVersions(module);
    }

    private volatile Supplier<com.ash.drishtiplatform.framework.rachana.SutraRegistry> sutras = () -> null;

    /** The Sutra registry the sections of a module's manifest ({@code sections:}) are added to the kind's pages through. */
    public ModuleWiring sutras(Supplier<com.ash.drishtiplatform.framework.rachana.SutraRegistry> registry) {
        this.sutras = registry == null ? () -> null : registry;
        return this;
    }

    /** The extension types other packages give as {@link ModuleSpi} beans. */
    public ModuleWiring spis(Supplier<java.util.List<ModuleSpi>> beans) {
        bridge.spis(beans);
        return this;
    }

    /**
     * The server's entitlements: a module's pivot sources are offered only to a person entitled to the module; with none, to nobody
     * ({@link ModulePivotSources}).
     */
    public ModuleWiring entitlements(Supplier<com.ash.drishtiplatform.framework.server.security.Entitlements> entitlements) {
        bridge.entitled(() -> {
            com.ash.drishtiplatform.framework.server.security.Entitlements e = entitlements == null ? null : entitlements.get();
            return e == null ? null : e::mayModule;
        });
        return this;
    }

    private volatile Supplier<com.ash.drishtiplatform.framework.server.lifecycle.PackReloader> packs = () -> null;
    private volatile Supplier<com.ash.drishtiplatform.framework.server.feeds.ModuleFeedRefresh> feedRefresh = () -> null;

    /** The server's scheduler of module refreshes ({@code feeds.refresh}): a module that declares one arms its timer when it loads. */
    public ModuleWiring feeds(Supplier<com.ash.drishtiplatform.framework.server.feeds.ModuleFeedRefresh> refresh) {
        this.feedRefresh = refresh;
        return this;
    }

    /** Arms the module's refresh timer (feeds.refresh) on this server's scheduler; a disabled one is only listed. */
    private void refresh(LoadedModule module) {
        com.ash.drishtiplatform.framework.server.feeds.ModuleFeedRefresh f = feedRefresh.get();
        com.ash.drishtiplatform.framework.module.runtime.DmodManifest.FeedRefresh r = module.manifest() == null ? null : module.manifest().feedRefresh();
        if (f == null || r == null) {
            return;
        }
        java.util.List<com.ash.drishtiplatform.framework.server.feeds.ModuleFeedRefresh.Engine> engines = new java.util.ArrayList<>();
        module.candidate().functionsFile().ifPresent(ff -> ff.rows("engines").forEach(row -> {
            Object kind = row.get("kind");
            if (kind != null) {
                engines.add(new com.ash.drishtiplatform.framework.server.feeds.ModuleFeedRefresh.Engine(String.valueOf(row.get("name")), String.valueOf(row.get("entry")), String.valueOf(kind)));
            }
        }));
        List<String> kinds = r.kinds();
        if (kinds.isEmpty()) {                       // all: the kinds the module's engines produce, never the inputs it provides
            kinds = engines.stream().map(com.ash.drishtiplatform.framework.server.feeds.ModuleFeedRefresh.Engine::kind).distinct().toList();
        }
        f.arm(new com.ash.drishtiplatform.framework.server.feeds.ModuleFeedRefresh.Spec(module.id(), module.manifest().title() == null ? module.id() : module.manifest().title(),
                r.at(), r.days(), kinds, r.enabled(), engines));
    }

    /** The pack loader a site's content module's packs load through when it starts (its manifest's {@code packs: {list}}). */
    public ModuleWiring packs(Supplier<com.ash.drishtiplatform.framework.server.lifecycle.PackReloader> reloader) {
        this.packs = reloader == null ? () -> null : reloader;
        return this;
    }

    /** The extension types the bridge connects, by simple name. */
    public List<String> types() {
        return bridge.types();
    }

    private final Map<String, List<String>> defaults = new ConcurrentHashMap<>();

    /**
     * Before the module's context is made: the defaults of its engines ({@code engines/<id>.yaml} in its own folder, as the server's own
     * engines ship theirs in its jar) join the server's settings last, so a site's {@code config/engines/<id>.yaml} and every other setting win, and
     * the module's context sees the same. Taken out again when it stops.
     */
    public void preparing(com.ash.drishtiplatform.framework.module.runtime.ModuleCandidate c, org.springframework.context.support.GenericApplicationContext ctx) {
        ctx.getBeanFactory().registerSingleton("drishtiModuleExecutors", bridge.executors(c.id()));   // its named, bounded threads (kernel API 0.7)
        ctx.getBeanFactory().registerSingleton("drishtiModuleNotices", noticesOf(c.id()));          // its own notices, bound to its id
        ClassLoader loader = ctx.getClassLoader();
        if (env == null || !(loader instanceof com.ash.drishtiplatform.framework.module.runtime.ModuleClassLoader ml)) {
            return;
        }
        // a module loaded after the start: a retired name of its settings set by the site refuses it, as the start would have
        com.ash.drishtiplatform.framework.packs.module.RetiredNames.refuse(com.ash.drishtiplatform.framework.packs.module.ModuleSettingsEnvironmentPostProcessor.retired(env, c.dir()));
        List<String> names = new ArrayList<>();
        try {
            org.springframework.core.io.support.PathMatchingResourcePatternResolver r = new org.springframework.core.io.support.PathMatchingResourcePatternResolver(ml);
            org.springframework.boot.env.YamlPropertySourceLoader yaml = new org.springframework.boot.env.YamlPropertySourceLoader();
            // the module's own engines folder (engines/<id>.yaml in its folder, the module layout), then any a jar still carries
            java.util.List<org.springframework.core.io.Resource> found = new ArrayList<>();
            java.util.Set<String> own = new java.util.HashSet<>();
            java.nio.file.Path engines = c.dir().resolve("engines");
            if (java.nio.file.Files.isDirectory(engines)) {
                try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.list(engines)) {
                    files.filter(f -> f.getFileName().toString().endsWith(".yaml")).sorted().forEach(f -> {
                        found.add(new org.springframework.core.io.FileSystemResource(f));
                        own.add(f.getFileName().toString());
                    });
                }
            }
            for (org.springframework.core.io.Resource jar : r.getResources("classpath*:engines/*.yaml")) {
                if (!own.contains(jar.getFilename())) {      // the module's own file of that name is its copy; the class path's (another jar's) is not
                    found.add(jar);
                }
            }
            for (org.springframework.core.io.Resource res : found) {
                String name = com.ash.drishtiplatform.framework.server.engines.EngineSwitches.moduleCopy(c.id(), res.getFilename());
                Map<String, Object> flat = new java.util.LinkedHashMap<>();
                for (org.springframework.core.env.PropertySource<?> ps : yaml.load(name, res)) {
                    if (ps instanceof org.springframework.core.env.EnumerablePropertySource<?> e) {
                        for (String k : e.getPropertyNames()) {
                            Object v = e.getProperty(k);
                            flat.putIfAbsent(k, v == null ? null : String.valueOf(v));   // plain strings: nothing of the module's loader kept
                        }
                    }
                }
                org.springframework.core.env.MapPropertySource ps = new org.springframework.core.env.MapPropertySource(name, flat);
                boolean mine = own.contains(res.getFilename()) && res instanceof org.springframework.core.io.FileSystemResource;
                place(env.getPropertySources(), ps, res.getFilename(), mine);
                place(ctx.getEnvironment().getPropertySources(), ps, res.getFilename(), mine);
                names.add(name);
                siteFile(res.getFilename(), yaml, names, ctx, ps.getName());
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(c.id() + ": its engines' defaults do not read", e);
        }
        defaults.put(c.id(), names);
    }

    /**
     * Adds a module's shipped engine file to the settings. A file in the module's own {@code engines/} folder goes just above the class path's
     * shipped copy of the same file (another jar's, the Risk engine's), so the module's own copy wins; any other goes last, below everything.
     */
    public static void place(org.springframework.core.env.MutablePropertySources sources, org.springframework.core.env.PropertySource<?> ps, String file,
                      boolean own) {
        if (own) {
            for (org.springframework.core.env.PropertySource<?> held : sources) {
                if (held.getName().replace('\\', '/').contains("class path resource [engines/" + file + "]")) {
                    sources.addBefore(held.getName(), ps);
                    return;
                }
            }
        }
        sources.addLast(ps);
    }

    /**
     * The site's own copy of a module engine's file ({@code config/engines/<file>}, DRISHTI_ENGINES_DIR): the kernel's application.yaml names no
     * module engine, so the module host reads the site's file for each engine file its module ships. It joins just above the module's shipped
     * copy (the site's file wins over it), named as Spring names an imported file so Admin, Engines still calls it an engine file. A file the environment
     * already holds (the kernel's engine files, the ones application.yaml imports) is never added again: the site's edits stay above the jar's copy.
     */
    private void siteFile(String file, org.springframework.boot.env.YamlPropertySourceLoader yaml, List<String> names,
                          org.springframework.context.support.GenericApplicationContext ctx, String shippedName) throws java.io.IOException {
        String dir = env.resolvePlaceholders("${DRISHTI_ENGINES_DIR:${drishti.site.dir:${drishti.config.dir:${drishti.home}/config}}/engines}");
        java.nio.file.Path f = java.nio.file.Path.of(dir).resolve(file);
        if (dir.contains("${") || !java.nio.file.Files.isRegularFile(f)) {
            return;
        }
        String where = f.toAbsolutePath().toString().replace('\\', '/');
        // the kernel's own engine files (and the ones application.yaml imports) already hold the site's file at its place above the jar's: never added again
        for (org.springframework.core.env.PropertySource<?> held : env.getPropertySources()) {
            if (held.getName().replace('\\', '/').contains(where)) {
                return;
            }
        }
        String name = "Config resource 'file [" + where + "]' via location 'optional:file:" + f + "'";
        Map<String, Object> flat = new java.util.LinkedHashMap<>();
        for (org.springframework.core.env.PropertySource<?> ps : yaml.load(name, new org.springframework.core.io.FileSystemResource(f))) {
            if (ps instanceof org.springframework.core.env.EnumerablePropertySource<?> e) {
                for (String k : e.getPropertyNames()) {
                    Object v = e.getProperty(k);
                    flat.putIfAbsent(k, v == null ? null : String.valueOf(v));
                }
            }
        }
        org.springframework.core.env.MapPropertySource site = new org.springframework.core.env.MapPropertySource(name, flat);
        env.getPropertySources().addBefore(shippedName, site);
        ctx.getEnvironment().getPropertySources().addBefore(shippedName, site);
        names.add(name);
    }

    /** The entries of {@code id} started by {@link #started}, while it is loaded; none otherwise. */
    public List<DrishtiModule> entries(String id) {
        return List.copyOf(entries.getOrDefault(id, List.of()));
    }

    /** A module started: its contributions connected, then its entry started. A failure fails the module's start (nothing stays). */
    public void started(LoadedModule module, Contributions contributions) {
        ModulePython hostCheck = python;
        if (hostCheck != null) {
            hostCheck.check(module);                          // the PY refusal comes first: nothing of the module is connected to a node that cannot run it
        }
        Map<String, String> where = new java.util.LinkedHashMap<>();
        if (module.candidate() != null && module.candidate().dir() != null) {
            where.put("module-dir", module.candidate().dir().toAbsolutePath().toString());
        }
        where.put("data-dir", ModuleFolders.folder(dataDir.resolve("modules"), module.id()).toString());
        folders.put(module.id(), Map.copyOf(where));
        int n = bridge.connect(module, contributions);
        if (module.manifest() != null && module.manifest().api() != null && module.manifest().api().prefix() != null) {
            String prefix = "/api/v1/" + module.manifest().api().prefix();
            contributions.add(module.id(), Contributions.Surface.ROUTE, "call guard of " + prefix, null, guard.routes(module.id(), prefix));
        }
        operations(module, contributions);
        List<DrishtiModule> started = new ArrayList<>();
        try {
            for (DrishtiModule m : ModuleBridge.found(module, DrishtiModule.class)) {
                m.start(new KernelModuleContext(module.id(), router, audit, ModuleFolders.folder(dataDir.resolve("modules"), module.id()), env, kernel));
                started.add(m);
            }
        } catch (RuntimeException | LinkageError e) {
            started.forEach(ModuleWiring::stopQuietly);
            throw e;
        }
        entries.put(module.id(), started);
        needs(module);
        packs(module);
        sections(module);
        refresh(module);
        ModulePython py = python;
        if (py != null) {
            try {
                py.install(module, contributions);
                contributions.add(module.id(), Contributions.Surface.PYTHON_PATH, "host libraries of " + module.id(), null, () -> py.withdrawn(module.id()));
            } catch (RuntimeException e) {
                started.forEach(ModuleWiring::stopQuietly);
                entries.remove(module.id());
                py.withdrawn(module.id());
                throw e;
            }
        }
        LOG.info("module {}: {} contributions connected, {} entr{} started", module.id(), n, started.size(), started.size() == 1 ? "y" : "ies");
    }

    /**
     * The module's operations ({@code @Operation} on the beans of its own child context) join the kernel's registry, and are withdrawn
     * with its routes, first, when it unloads (KERNEL_AND_MODULES.md section 2.3). Two of one name stop its start.
     */
    private static void operations(LoadedModule module, Contributions contributions) {
        if (module.context() == null || module.context().getParent() == null) {
            return;
        }
        module.context().getParent().getBeanProvider(com.ash.drishtiplatform.framework.server.modules.host.OperationRegistry.class).ifAvailable(r -> {
            Runnable w = r.register(module.id(), module.context());
            contributions.add(module.id(), Contributions.Surface.ROUTE, "operations of " + module.id(), null, w);
        });
    }

    /** Unload step 7, before its context closes: the module's entry stops. */
    public void stopping(LoadedModule module) {
        com.ash.drishtiplatform.framework.server.bindings.BindingService gate = bindings.get();
        if (gate != null) {
            gate.withdrawNeeds(module.id());
        }
        folders.remove(module.id());
        com.ash.drishtiplatform.framework.server.feeds.ModuleFeedRefresh feeds = feedRefresh.get();
        if (feeds != null) {
            feeds.cancel(module.id());                        // gated, unloaded or switched off: its timer goes with it
        }
        com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().withdraw(module.id());
        reread();
        List<DrishtiModule> started = entries.remove(module.id());
        if (started != null) {
            started.forEach(ModuleWiring::stopQuietly);
        }
        List<String> names = defaults.remove(module.id());
        if (names != null && env != null) {
            names.forEach(env.getPropertySources()::remove);
        }
        guard.forget(module.id());
        bridge.disconnect(module.id());
    }

    /**
     * The module is being removed and its requests have drained (i9f MM06, spec R4): its jobs (the tasks of its executors) are told to stop at
     * once and given {@code bound} in all, and its Python runs are cancelled with its pool. Answers what was cancelled and what still ran at the
     * bound, in words. Its streams were closed before the drain; its feeds (connector extensions) go with its contributions at the unload.
     */
    public List<String> cancelWork(String module, java.time.Duration bound) {
        List<String> out = new ArrayList<>();
        List<String> still = bridge.cancel(module, bound);
        still.forEach(s -> out.add("still running after " + bound.toSeconds() + " s: " + s));
        ModulePython py = python;
        if (py != null && py.cancel(module)) {
            out.add("its Python runs were cancelled with its pool " + com.ash.drishtiplatform.framework.module.runtime.PythonPart.poolName(module));
        }
        return out;
    }

    /** The figures of the module's executors (name, kind, threads, active, queued, completed): what its card shows; none for a module not loaded. */
    public List<ModuleExecutorsImpl.Figures> executors(String id) {
        return bridge.figures(id);
    }

    /** A site's content module brings its packs: loaded now if not yet (at start the pack loader enabled them already). */
    private void packs(LoadedModule module) {
        com.ash.drishtiplatform.framework.server.lifecycle.PackReloader reloader = packs.get();
        if (reloader == null || module.manifest() == null || module.manifest().firstPartyClaim()
                || !(module.manifest().section("packs") instanceof Map<?, ?> p) || !(p.get("list") instanceof List<?> list)) {
            return;
        }
        try {
            List<String> now = reloader.loadModulePacks(module.id(), list.stream().map(String::valueOf).toList());
            if (!now.isEmpty()) {
                LOG.info("module {}: packs {} loaded", module.id(), now);
            }
        } catch (RuntimeException e) {
            LOG.warn("module {}: its packs did not load: {}", module.id(), e.getMessage());
        }
    }

    /** The module's sections (manifest {@code sections:}): each fragment is shown on the Sutras of its kind, while the module runs. */
    private void sections(LoadedModule module) {
        com.ash.drishtiplatform.framework.module.runtime.ModuleCandidate c = module.candidate();
        if (c == null || c.dir() == null || !(c.manifest().section("sections") instanceof List<?> list) || list.isEmpty()) {
            return;
        }
        try {
            for (Object o : list) {
                if (o instanceof Map<?, ?> m && m.get("kind") != null && m.get("fragment") != null) {
                    java.nio.file.Path f = c.dir().resolve(String.valueOf(m.get("fragment"))).normalize();
                    if (f.startsWith(c.dir().normalize()) && java.nio.file.Files.isRegularFile(f)) {
                        com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().contribute(module.id(), String.valueOf(m.get("kind")),
                                java.nio.file.Files.readString(f, java.nio.charset.StandardCharsets.UTF_8), f.getFileName().toString());
                    }
                }
            }
            reread();
            LOG.info("module {}: {} section(s) joined the pages of their kinds", module.id(), list.size());
        } catch (java.io.IOException | RuntimeException e) {
            LOG.warn("module {}: its sections did not load: {}", module.id(), e.getMessage());
        }
    }

    private void reread() {
        com.ash.drishtiplatform.framework.rachana.SutraRegistry r = sutras.get();
        if (r != null) {
            r.reload();
        }
    }

    /** The module's needs file (verified at V7) joins the data gate, so a function of it whose need is unserved is switched off. */
    private void needs(LoadedModule module) {
        com.ash.drishtiplatform.framework.server.bindings.BindingService gate = bindings.get();
        com.ash.drishtiplatform.framework.module.runtime.ModuleCandidate c = module.candidate();
        if (gate == null || c == null) {
            return;
        }
        Object file = c.manifest().section("data") instanceof Map<?, ?> d ? d.get("needs") : null;
        if (file == null || String.valueOf(file).isBlank()) {
            return;
        }
        com.ash.drishtiplatform.framework.packs.bindings.DataNeeds n = com.ash.drishtiplatform.framework.packs.bindings.DataNeeds.of(module.id(), c.yaml(String.valueOf(file), "V7"));
        gate.moduleNeeds(module.id(), n);
        if (!n.needs().isEmpty()) {
            LOG.info("module {}: {} data need{} joined the data gate", module.id(), n.needs().size(), n.needs().size() == 1 ? "" : "s");
        }
    }

    private static void stopQuietly(DrishtiModule m) {
        try {
            m.stop();
        } catch (RuntimeException e) {
            LOG.warn("module {}: its entry did not stop cleanly: {}", m.id(), e.toString());
        }
    }
}
