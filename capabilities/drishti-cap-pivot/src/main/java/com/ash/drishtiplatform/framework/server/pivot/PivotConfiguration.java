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
package com.ash.drishtiplatform.framework.server.pivot;

import com.ash.drishtiplatform.framework.server.analytics.host.pivot.KindSources;
import com.ash.drishtiplatform.framework.server.analytics.host.pivot.PanelSources;
import com.ash.drishtiplatform.framework.server.analytics.host.pivot.DatasetLayers;
import com.ash.drishtiplatform.framework.server.analytics.host.pivot.PivotSettings;
import com.ash.drishtiplatform.framework.server.analytics.host.pivot.PivotViews;
import com.ash.drishtiplatform.framework.server.analytics.host.pivot.PivotCellComments;
import com.ash.drishtiplatform.framework.server.analytics.host.pivot.RachanaFigures;
import com.ash.drishtiplatform.framework.engine.pivot.PivotProperties;
import com.ash.drishtiplatform.api.analytics.preview.PivotSourceProvider;
import com.ash.drishtiplatform.engines.analytics.cache.StateCache;
import com.ash.drishtiplatform.engines.analytics.core.PivotCore;
import com.ash.drishtiplatform.api.analytics.preview.PivotProvider;
import com.ash.drishtiplatform.engines.analytics.sql.DuckDbExecutor;
import com.ash.drishtiplatform.engines.analytics.sql.TabularProvider;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.identity.content.ContentStore;
import com.ash.drishtiplatform.framework.server.admission.AdmissionGate;
import com.ash.drishtiplatform.framework.server.admission.Work;
import com.ash.drishtiplatform.framework.server.data.DataViewService;
import com.ash.drishtiplatform.framework.server.edition.EditionCommands;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The pivot engine's beans (rupaka/PIVOT.md): the node's DuckDB executor, the tabular provider over the Data view's tables, the risk-measure provider
 * when the risk-measure engine runs here (a module's cube when its engine runs too, rupaka/PIVOT_SCALE_AND_CUBES.md#7-the-mr-cube-preset), the partial-state cache in the one memory budget ({@code pivot.states}), busy protection, and saved views.
 * The engine itself is the analytics engine's {@link PivotCore} (engine-analytics); nothing here aggregates.
 */
@Configuration
public class PivotConfiguration {

    /** The partial-state cache's name in Admin → Caches and the one memory budget. */
    public static final String CACHE = "pivot.states";

    /** The partial-state cache as a Caffeine cache (byte-weighed), so the memory budget can see and trim it. */
    public static final class States implements StateCache {
        final Cache<String, Object[]> cache;

        States(long maxBytes) {
            this.cache = Caffeine.newBuilder().maximumWeight(maxBytes).weigher((String k, Object[] v) -> (int) Math.min(Integer.MAX_VALUE,
                    (long) v[1])).recordStats().build();
        }

        @Override
        public Object get(String key) {
            Object[] v = cache.getIfPresent(key);
            return v == null ? null : v[0];
        }

        @Override
        public void put(String key, Object value, long bytes) {
            cache.put(key, new Object[] {value, bytes + 64L + 2L * key.length()});
        }

        @Override
        public long bytes() {
            return cache.policy().eviction().map(e -> e.weightedSize().orElse(0L)).orElse(0L);
        }

        @Override
        public long entries() {
            return cache.estimatedSize();
        }

        @Override
        public void clear() {
            cache.invalidateAll();
        }

        public Cache<String, Object[]> caffeine() {
            return cache;
        }
    }

    @Bean(destroyMethod = "close")
    public DuckDbExecutor pivotExecutor(PivotProperties props) {
        return new DuckDbExecutor(PivotSettings.executor(props));
    }

    @Bean
    public KindSources pivotKindSources(DataViewService data, SourceRouter router, Entitlements entitlements, EditionCommands edition,
            PivotProperties props, ObjectProvider<com.ash.drishtiplatform.framework.engine.search.SearchProperties> search,
            ObjectProvider<com.ash.drishtiplatform.framework.server.analytics.host.query.DatasetService> datasets, ObjectProvider<com.ash.drishtiplatform.framework.server.analytics.host.query.QueryService> queries) {
        KindSources k = new KindSources(data, router, entitlements, edition, props, search.getIfAvailable());
        k.layers(new DatasetLayers(datasets, queries));
        return k;
    }

    /** A panel's rows (a table or ladder whose Sutra says pivot:) as a source: the old Pivot tab's place, on the engine. */
    @Bean
    public PanelSources pivotPanelSources(com.ash.drishtiplatform.framework.engine.ViewPipeline pipeline, Entitlements entitlements, PivotProperties props) {
        return new PanelSources(pipeline, entitlements, props.stageKeep());
    }

    /** Virtual tables as sources ({@code table:<domain>.<name>}, rupaka/PIVOT.md section 7a). */
    @Bean
    public TableSources pivotTableSources(com.ash.drishtiplatform.framework.server.tables.TablesService tables, Entitlements entitlements, PivotProperties props) {
        return new TableSources(tables, entitlements, props.stageKeep());
    }

    /** The Data view's tables, the virtual tables and the panels' rows, one resolver for the tabular provider. */
    static com.ash.drishtiplatform.engines.analytics.sql.TabularSource.Resolver both(KindSources kinds, PanelSources panels, TableSources tables) {
        return new com.ash.drishtiplatform.engines.analytics.sql.TabularSource.Resolver() {
            @Override
            public java.util.Map<String, String> sources(com.ash.drishtiplatform.api.analytics.preview.Viewer v) {
                java.util.Map<String, String> out = new java.util.LinkedHashMap<>(kinds.sources(v));
                if (tables != null) {
                    out.putAll(tables.sources(v));
                }
                return out;
            }

            @Override
            public boolean serves(String source) {
                return panels.serves(source) || tables != null && tables.serves(source) || kinds.serves(source);
            }

            @Override
            public com.ash.drishtiplatform.engines.analytics.sql.TabularSource open(com.ash.drishtiplatform.api.analytics.preview.Viewer v, String source, String date) {
                if (panels.serves(source)) {
                    return panels.open(v, source, date);
                }
                return tables != null && tables.serves(source) ? tables.open(v, source, date) : kinds.open(v, source, date);
            }
        };
    }

    @Bean
    public States pivotStates(PivotProperties props) {
        return new States((long) props.cacheMb() << 20);
    }

    /** The pivot's states join the budget's {@code engine.answers} pool (each keeps its own limit when smaller). */
    @Bean
    @org.springframework.core.annotation.Order(org.springframework.core.Ordered.LOWEST_PRECEDENCE - 1)
    public com.ash.drishtiplatform.framework.server.caches.CacheGroup pivotCacheGroup(States states, PivotProperties props) {
        return b -> b.join("engine.answers", com.ash.drishtiplatform.framework.server.caches.MemoryBudget.of(CACHE, states.caffeine(), (long) props.cacheMb() << 20));
    }

    @Bean
    public PivotCore pivotCore(PivotProperties props, DuckDbExecutor exec, KindSources kinds, PanelSources panels, ObjectProvider<TableSources> tables,
            States states, ObjectProvider<PivotSourceProvider> contributed, ObjectProvider<AdmissionGate> gate) {
        List<PivotProvider> providers = new ArrayList<>();
        contributed.orderedStream().map(PivotSourceProvider::provider).filter(java.util.Objects::nonNull).forEach(providers::add);   // a module's own sources first
        providers.add(new TabularProvider(exec, both(kinds, panels, tables.getIfAvailable())));
        PivotCore core = new PivotCore(providers, states, PivotSettings.core(props));
        AdmissionGate g = gate.getIfAvailable();
        if (g != null) {
            core.admission((viewer, what) -> g.admit(Work.PIVOT_VIEW, viewer.user(), what));
        }
        return core;
    }

    /** True when an engine runs here ({@code dflt} without the registry: tests and tools that start no engines). */
    public static boolean running(ObjectProvider<com.ash.drishtiplatform.framework.server.engines.EngineRegistry> engines, String id, boolean dflt) {
        com.ash.drishtiplatform.framework.server.engines.EngineRegistry r = engines.getIfAvailable();
        return r == null ? dflt : !r.known(id) || r.running(id);
    }

    /**
     * The pivot engine as a compute engine (docs/guides/ADMIN_GUIDE.md, {@code config/engines/pivot.yaml}): off, its API answers
     * 404 DRS-1020, the PIVOT word, the menu entry, Help pages and the CLI's pivot commands are gone, and its partial states and staged
     * tables are released.
     */
    @Bean
    public com.ash.drishtiplatform.framework.server.engines.BasicEngine pivotComputeEngine(States states, KindSources kinds, PanelSources panels, DuckDbExecutor exec,
            ObjectProvider<PivotLiveConfiguration.Live> live, ObjectProvider<TableSources> tables) {
        return new com.ash.drishtiplatform.framework.server.engines.BasicEngine("pivot").onStop(() -> {
            PivotLiveConfiguration.Live l = live.getIfAvailable();
            if (l != null) {
                l.pivots().clear();                            // every live view ended, its stream told why
            }
            states.clear();
            kinds.release(exec);
            panels.release(exec);
            TableSources t = tables.getIfAvailable();
            if (t != null) {
                t.release(exec);
            }
        }).memory(states::bytes);
    }

    @Bean
    public PivotViews pivotViews(ContentStore store) {
        return new PivotViews(store);
    }

    /** Cell comments, kept with a saved view's versions. */
    @Bean
    public PivotCellComments pivotCellComments(PivotViews views) {
        return new PivotCellComments(views, java.time.Clock.systemUTC());
    }

    /**
     * Rachana's {@code measure(...)} and {@code cell(...)} answered by this server's pivot engine (docs/architecture/ARCHITECTURE.md part 3); while the
     * pivot engine is switched off they are refused with the reason.
     */
    @Bean
    public RachanaFigures rachanaFigures(PivotCore core, PivotViews views, ObjectProvider<com.ash.drishtiplatform.framework.server.engines.EngineRegistry> engines,
            com.ash.drishtiplatform.framework.common.Scope scope) {
        RachanaFigures figures = new RachanaFigures(core, views, () -> {
            com.ash.drishtiplatform.framework.server.engines.EngineRegistry r = engines.getIfAvailable();
            return r == null || !r.known("pivot") || r.running("pivot");
        }, () -> {                                                   // the person of the request being answered (the web layer's, so the capability holds none)
            org.springframework.web.context.request.RequestAttributes a = org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
            return a != null && a.getAttribute(com.ash.drishtiplatform.api.kernel.security.Principal.ATTRIBUTE,
                    org.springframework.web.context.request.RequestAttributes.SCOPE_REQUEST) instanceof com.ash.drishtiplatform.api.kernel.security.Principal p ? p : null;
        });
        scope.hold(com.ash.drishtiplatform.engines.analytics.rachana.EngineFunctions.figures(figures));
        return figures;
    }
}
