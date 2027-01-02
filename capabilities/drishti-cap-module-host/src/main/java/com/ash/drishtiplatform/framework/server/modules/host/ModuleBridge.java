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

import com.ash.drishtiplatform.api.compute.ComputeEngine;
import com.ash.drishtiplatform.api.extension.Extensions;
import com.ash.drishtiplatform.framework.engine.source.ComputedKindSource;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.api.kernel.ai.AiToolProvider;
import com.ash.drishtiplatform.api.kernel.approvals.ApprovalSource;
import com.ash.drishtiplatform.api.kernel.capacity.CapacityFigures;
import com.ash.drishtiplatform.api.kernel.data.KindProvider;
import com.ash.drishtiplatform.api.kernel.explain.Explainer;
import com.ash.drishtiplatform.api.kernel.function.FunctionProvider;
import com.ash.drishtiplatform.api.kernel.health.HealthFigures;
import com.ash.drishtiplatform.api.kernel.official.OfficialResults;
import com.ash.drishtiplatform.api.analytics.preview.PivotSourceProvider;
import com.ash.drishtiplatform.api.kernel.view.ViewAugmenter;
import com.ash.drishtiplatform.api.kernel.vocabulary.DomainVocabulary;
import com.ash.drishtiplatform.framework.module.runtime.Contributions;
import com.ash.drishtiplatform.framework.module.runtime.LoadedModule;
import com.ash.drishtiplatform.framework.server.engines.EngineRegistry;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.function.BiFunction;
import java.util.function.Supplier;

/**
 * The registration bridge (docs/architecture/KERNEL_AND_MODULES.md section 12.3): every object of a loaded module that is of one of the
 * kernel's extension types, from its child context's own beans and from the {@link ServiceLoader} entries of its jars, is made visible to
 * the kernel's collection point for that type, and recorded in {@link Contributions} with the action that withdraws it at the unload step
 * the design gives the surface. A failure to add one fails the module's start (what was added is withdrawn).
 */
final class ModuleBridge {

    /** One extension type: the surface it is, and how the kernel takes an object of it in (returns the withdrawal). */
    record Port<T>(Class<T> type, Contributions.Surface surface, BiFunction<String, T, Runnable> attach) {
    }

    private final List<Port<?>> ports = new ArrayList<>();
    private Supplier<SourceRegistry> sources = () -> null;
    private final ModuleCallGuard guard;
    private final Map<String, ModuleExecutorsImpl> executors = new java.util.concurrent.ConcurrentHashMap<>();

    /** The module's executors (one a module, made on first ask: its context takes them as a bean before it starts). */
    ModuleExecutorsImpl executors(String module) {
        return executors.computeIfAbsent(module, ModuleExecutorsImpl::new);
    }

    /** The figures of the module's executors; none when it has none. */
    List<ModuleExecutorsImpl.Figures> figures(String module) {
        ModuleExecutorsImpl e = executors.get(module);
        return e == null ? List.of() : e.figures();
    }

    /** The module is being removed: its executors take nothing new and their tasks are told to stop, {@code bound} in all (spec R4). */
    List<String> cancel(String module, java.time.Duration bound) {
        ModuleExecutorsImpl e = executors.get(module);
        return e == null ? List.of() : e.cancel(bound);
    }

    /** The module disconnects: its executors are stopped (their tasks interrupted) and forgotten. */
    void disconnect(String module) {
        ModuleExecutorsImpl e = executors.remove(module);
        if (e != null) {
            e.close();
        }
    }

    ModuleBridge(Supplier<SourceRegistry> sources, Supplier<EngineRegistry> engines) {
        this(sources, engines, (m, p) -> Map.of(), () -> null, new ModuleCallGuard(ModuleCallGuard.Settings.defaults()));
    }

    /**
     * @param settings the settings a module's connector extension starts with ({@code module-dir}: its installed folder, {@code data-dir}:
     *                 its own data folder), by module
     * @param budget   the server's memory budget, which a module's engine caches join ({@link com.ash.drishtiplatform.framework.server.caches.CacheGroup}); null
     *                 for none
     * @param guard    the module call guard: what the kernel takes from a module goes in through its guarded view
     */
    ModuleBridge(Supplier<SourceRegistry> sources, Supplier<EngineRegistry> engines, BiFunction<String, com.ash.drishtiplatform.api.SourcePlugin, Map<String, String>> settings,
            Supplier<com.ash.drishtiplatform.framework.server.caches.MemoryBudget> budget, ModuleCallGuard guard) {
        this.guard = guard;
        // a computed kind (the kernel API's KindProvider) and a connector extension (the plugin API's SourcePlugin), one way: a type the
        // site's connector files name (those connectors start with it), else a source routed under its own name (a VCF reader), while the
        // module is loaded
        port(KindProvider.class, Contributions.Surface.KIND_PROVIDER,
                (m, k) -> required(sources, "the source registry").attachExtension(
                        new ComputedKindSource(k, p -> guard.guard(m, Contributions.Surface.KIND_PROVIDER, KindProvider.class, p)), Map.of()));
        port(com.ash.drishtiplatform.api.SourcePlugin.class, Contributions.Surface.KIND_PROVIDER,
                (m, p) -> required(sources, "the source registry").attachExtension(p, settings.apply(m, p)));
        this.sources = sources;
        port(FunctionProvider.class, Contributions.Surface.FUNCTION, (m, f) -> RachanaFunctions.register(m, f, guard));
        port(ComputeEngine.class, Contributions.Surface.SPI, (m, e) -> required(engines, "the engine registry").attach(e, listed(m, e.id())));
        port(com.ash.drishtiplatform.framework.server.caches.CacheGroup.class, Contributions.Surface.SPI, (m, g) -> join(budget.get(), g));
        // the kernel's own extension points a first-party module reaches through its allowance: collected live (Extensions) by the kernel
        live(com.ash.drishtiplatform.framework.server.node.ReadinessGate.class, Contributions.Surface.SPI);
        live(com.ash.drishtiplatform.framework.server.node.Drainable.class, Contributions.Surface.SPI);
        live(com.ash.drishtiplatform.framework.server.caches.CacheReport.Owner.class, Contributions.Surface.SPI);
        live(com.ash.drishtiplatform.lake.inbox.ReadyRule.class, Contributions.Surface.SPI);
        live(ApprovalSource.class, Contributions.Surface.SPI);
        live(HealthFigures.class, Contributions.Surface.SPI);           // objects of the module: withdrawn before its loader is checked (step 4, not 9)
        live(CapacityFigures.class, Contributions.Surface.SPI);
        live(Explainer.class, Contributions.Surface.SPI);
        live(ViewAugmenter.class, Contributions.Surface.SPI);
        // a module's pivot sources: offered and served only to a person entitled to the module (ModulePivotSources), the one rule for every module
        port(PivotSourceProvider.class, Contributions.Surface.SPI, (m, o) -> Extensions.add(PivotSourceProvider.class, m,
                ModulePivotSources.gate(m, guard.guard(m, Contributions.Surface.SPI, PivotSourceProvider.class, o), () -> entitled.get())));
        live(DomainVocabulary.class, Contributions.Surface.GLOSSARY);
        live(OfficialResults.class, Contributions.Surface.SPI);
        live(AiToolProvider.class, Contributions.Surface.AI_TOOL);
        live(com.ash.drishtiplatform.api.kernel.home.HomeTable.class, Contributions.Surface.SPI);       // a module's own home tables and measure sources (ROLE_HOME_SUTRAS.md 2):
        live(com.ash.drishtiplatform.api.kernel.home.MeasureSource.class, Contributions.Surface.SPI);   // the Homes ask Extensions when they need one
        live(com.ash.drishtiplatform.api.kernel.home.FactSource.class, Contributions.Surface.SPI);      // an engine's answers for the Home facts (F12)
    }

    /** The module's own catalogue entry of an engine ({@code META-INF/drishti/engines.yaml} in its jars), or null. */
    private static com.ash.drishtiplatform.framework.server.engines.EngineCatalogue.Entry listed(String module, String engine) {
        return CATALOGUES.getOrDefault(module, Map.of()).get(engine);
    }

    /** The modules' engine catalogues while they connect (read from the module's loader in {@link #connect}). */
    private static final Map<String, Map<String, com.ash.drishtiplatform.framework.server.engines.EngineCatalogue.Entry>> CATALOGUES =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** A module's engine caches join the budget; the withdrawal takes exactly the members joining added out again. */
    private static Runnable join(com.ash.drishtiplatform.framework.server.caches.MemoryBudget b, com.ash.drishtiplatform.framework.server.caches.CacheGroup g) {
        if (b == null) {
            return () -> { };
        }
        java.util.Set<String> before = b.memberNames();
        g.join(b);
        java.util.Set<String> added = new java.util.HashSet<>(b.memberNames());
        added.removeAll(before);
        return () -> added.forEach(b::leave);
    }

    private <T> void port(Class<T> type, Contributions.Surface surface, BiFunction<String, T, Runnable> attach) {
        ports.add(new Port<>(type, surface, attach));
    }

    private volatile Supplier<java.util.function.BiPredicate<com.ash.drishtiplatform.api.kernel.security.Principal, String>> entitled = () -> null;

    /** The server's rule "this person may use this module" ({@link ModulePivotSources}); until given, a module's pivot sources are offered to nobody. */
    void entitled(Supplier<java.util.function.BiPredicate<com.ash.drishtiplatform.api.kernel.security.Principal, String>> rule) {
        this.entitled = rule == null ? () -> null : rule;
    }

    private volatile Supplier<List<ModuleSpi>> spiBeans = List::of;
    private boolean spisAdded;

    /** The extension types other packages give as {@link ModuleSpi} beans: asked once, at the first connect (or the first list of types). */
    void spis(Supplier<List<ModuleSpi>> beans) {
        this.spiBeans = beans == null ? List::of : beans;
    }

    private synchronized void addSpis() {
        if (!spisAdded) {
            spisAdded = true;
            spiBeans.get().forEach(x -> live(x.type(), x.surface()));
        }
    }

    /** A type whose collection point reads {@link Extensions}. */
    private <T> void live(Class<T> type, Contributions.Surface surface) {
        port(type, surface, (m, o) -> Extensions.add(type, m, guard.guard(m, surface, type, o)));
    }

    private static <T> T required(Supplier<T> s, String what) {
        T t = s.get();
        if (t == null) {
            throw new IllegalStateException(what + " is not running on this server");
        }
        return t;
    }

    /** The extension types the bridge knows, by simple name (Health and the developer guide list them). */
    List<String> types() {
        addSpis();
        return ports.stream().map(p -> p.type().getSimpleName()).toList();
    }

    /** Connects every contribution of the module; returns how many. A failure withdraws what this call added and is thrown. */
    int connect(LoadedModule m, Contributions contributions) {
        addSpis();
        List<Runnable> added = new ArrayList<>();
        if (m.loader() != null) {
            try (java.io.InputStream in = m.loader().getResourceAsStream(com.ash.drishtiplatform.framework.server.engines.EngineCatalogue.MODULE_RESOURCE)) {
                if (in != null) {
                    CATALOGUES.put(m.id(), com.ash.drishtiplatform.framework.server.engines.EngineCatalogue.moduleEntries(in));
                }
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(m.id() + ": " + com.ash.drishtiplatform.framework.server.engines.EngineCatalogue.MODULE_RESOURCE + " does not read", e);
            }
        }
        try {
            int n = 0;
            if (m.loader() != null) {                // its classes by name for the kernel (a pack's reactive engine), until it leaves
                Runnable w = com.ash.drishtiplatform.framework.common.ModuleLoaders.add(m.loader());
                added.add(w);
                contributions.add(m.id(), Contributions.Surface.SPI, "class loader " + m.id(), m.loader(), w);
                Runnable kinds = ModuleHostKinds.register(m.id(), m.loader());     // its host kinds (META-INF/drishti/host-kinds.yaml), Rachana 1.4
                if (kinds != null) {
                    added.add(kinds);
                    contributions.add(m.id(), Contributions.Surface.SPI, "host kinds " + m.id(), m.loader(), kinds);
                }
            }
            for (Port<?> p : ports) {
                n += connect(m, contributions, p, added);
            }
            SourceRegistry reg = sources.get();
            if (reg != null) {
                reg.retryFailed();                   // a connector that named the module's engine or type starts now
            }
            return n;
        } catch (RuntimeException | LinkageError e) {
            for (int i = added.size() - 1; i >= 0; i--) {
                try {
                    added.get(i).run();
                } catch (RuntimeException ignored) {
                    // the unload's own withdrawal retries it
                }
            }
            throw e;
        } finally {
            CATALOGUES.remove(m.id());
        }
    }

    private <T> int connect(LoadedModule m, Contributions contributions, Port<T> p, List<Runnable> added) {
        int n = 0;
        for (T o : found(m, p.type())) {
            Runnable w = p.attach().apply(m.id(), o);
            added.add(w);
            contributions.add(m.id(), p.surface(), p.type().getSimpleName() + " " + o.getClass().getName(), o.getClass().getClassLoader(), w);
            n++;
        }
        return n;
    }

    /** The module's own objects of a type: its context's beans (not the kernel's, its parent's), then its jars' service entries. */
    static <T> List<T> found(LoadedModule m, Class<T> type) {
        Map<Object, Boolean> seen = new IdentityHashMap<>();
        List<T> out = new ArrayList<>();
        if (m.context() != null) {
            for (T bean : m.context().getBeanFactory().getBeansOfType(type, false, true).values()) {
                if (seen.put(bean, true) == null) {
                    out.add(bean);
                }
            }
        }
        if (m.loader() != null) {
            for (T o : ServiceLoader.load(type, m.loader())) {
                if (o.getClass().getClassLoader() == m.loader() && out.stream().noneMatch(x -> x.getClass() == o.getClass())) {
                    out.add(o);
                }
            }
        }
        return out;
    }
}
