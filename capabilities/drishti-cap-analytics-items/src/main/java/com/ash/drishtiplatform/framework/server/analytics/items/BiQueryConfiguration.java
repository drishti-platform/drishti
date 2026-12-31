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
package com.ash.drishtiplatform.framework.server.analytics.items;

import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.engine.time.BusinessDates;
import com.ash.drishtiplatform.framework.graph.ReferenceCatalog;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.analytics.host.query.AnalyticEngine;
import com.ash.drishtiplatform.framework.server.analytics.host.query.BiLiveProperties;
import com.ash.drishtiplatform.framework.server.analytics.host.query.BiRefreshProperties;
import com.ash.drishtiplatform.framework.server.analytics.host.query.ConnectorSource;
import com.ash.drishtiplatform.framework.server.analytics.host.query.DatasetRefresher;
import com.ash.drishtiplatform.framework.server.analytics.host.query.DatasetService;
import com.ash.drishtiplatform.framework.server.analytics.host.query.DuckDbEngine;
import com.ash.drishtiplatform.framework.server.analytics.host.query.FrameService;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryProperties;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryService;
import com.ash.drishtiplatform.framework.server.analytics.host.query.ServerSourceGateway;
import com.ash.drishtiplatform.framework.server.analytics.host.query.SourceGateway;
import com.ash.drishtiplatform.framework.server.items.ItemService;
import com.ash.drishtiplatform.framework.server.model.mq.ModelItems;
import com.ash.drishtiplatform.framework.server.loads.LoadService;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Rupaka phase 2: the beans of the dataset query engine (ARCHITECTURE.md §28 › Rūpaka: the original design and every phase as built, sections 6 and 7). The engine is an embedded DuckDB and starts its
 * connection on the first query, so a server that never runs a BI query pays nothing.
 */
@Configuration
@EnableConfigurationProperties({QueryProperties.class, BiLiveProperties.class, BiRefreshProperties.class,
        com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformProperties.class, com.ash.drishtiplatform.framework.server.analytics.host.query.ExecProperties.class})
public class BiQueryConfiguration {

    @Bean(destroyMethod = "close")
    public AnalyticEngine biEngine(QueryProperties props) {
        return new DuckDbEngine(props);
    }

    @Bean
    public SourceGateway biSources(SourceRegistry registry, SourceRouter router, BusinessDates dates, QueryProperties props, com.ash.drishtiplatform.framework.engine.live.TopicHub hub) {
        return new ServerSourceGateway(registry, router, dates, props, hub);
    }

    @Bean(destroyMethod = "close")      // stops its live-table and retention threads with the context (the engine closes twice, harmlessly)
    public QueryService biQueries(QueryProperties props, BiLiveProperties live, AnalyticEngine engine, SourceGateway sources,
            com.ash.drishtiplatform.framework.server.analytics.host.query.ExecProperties exec,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.jobs.JobService> jobs) {
        QueryService q = new QueryService(props, live, engine, sources, Clock.systemUTC());
        q.exec(exec);
        q.scheduleTrim(jobs.getIfAvailable());                                 // the store's retention: a second after the start, then every ten minutes                                                          // wave B: fragment pools and breakers per connector, work classes, budgets
        return q;
    }

    /** The BI store (its layers) in the disk budget: capped by {@code drishti.analytics.query.store-max-gb}, freed by its retention. */
    @Bean
    public com.ash.drishtiplatform.framework.server.disk.DiskBudget.Folder biStoreFolder(org.springframework.beans.factory.ObjectProvider<QueryService> bi) {
        return new com.ash.drishtiplatform.framework.server.analytics.host.query.BiStoreFolder(bi);
    }

    /** BI's rows of Admin, Caches. */
    @Bean
    public com.ash.drishtiplatform.framework.server.analytics.host.query.BiCaches biCaches(QueryService q) {
        return new com.ash.drishtiplatform.framework.server.analytics.host.query.BiCaches(q);
    }

    /** BI's query-result cache joins the budget's {@code engine.answers} pool (each keeps its own limit when smaller). */
    @Bean
    @org.springframework.core.annotation.Order(org.springframework.core.Ordered.LOWEST_PRECEDENCE)
    public com.ash.drishtiplatform.framework.server.caches.CacheGroup biCacheGroup(QueryService q) {
        return b -> {
            if (q.resultCache() != null) {
                b.join("engine.answers", com.ash.drishtiplatform.framework.server.caches.MemoryBudget.of("bi.results", q.resultCache(), q.props().cacheMaxBytes()));
            }
        };
    }

    /** The one Python runtime (rupaka/NOTEBOOK_AND_PYTHON.md section 19): every Python run of BI, tables and the Notebook, on the compute pool {@code python}; also the Transform runner. */
    @Bean(destroyMethod = "close")
    public com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformService transformService(com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformProperties props,
            com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformRunner runner, QueryProperties query) {
        com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformService service = new com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformService(props, runner,
                java.nio.file.Path.of(query.storeDir()).toAbsolutePath().resolve("transform"), Clock.systemUTC());
        return service;
    }

    @Bean
    public FrameService frameService(ItemService bi, QueryService queries, com.ash.drishtiplatform.framework.server.analytics.host.PythonItemSource pythonItems,
            com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformService transforms, com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformProperties props, Entitlements entitlements,
            DatasetService datasets, DatasetRefresher refresher) {
        FrameService frames = new FrameService(queries, pythonItems, transforms, props, entitlements);
        datasets.attach(frames);
        refresher.attach(frames);
        return frames;
    }

    @Bean
    public DatasetService datasetService(ModelItems bi, QueryService queries, QueryProperties props, Entitlements entitlements, SecurityProperties security, UserService users,
            AuditLog audit, PackRegistry packs, ReferenceCatalog graph, SourceGateway sources, LoadService loads,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.security.ViewAudit> views) {
        DatasetService service = new DatasetService(bi, queries, props, entitlements, security, users, audit, packs, graph, sources);
        service.viewAudit(views.getIfAvailable(com.ash.drishtiplatform.framework.server.security.ViewAudit::off));
        loads.onReady(service::onLoad);                                  // a data-load signal rebuilds exactly the date it names
        loads.onDeleted(service::onLoad);                                // a date deleted from the lake (lake delete): its layers go too
        return service;
    }

    /** The freshness push of hot memory: each {@code hot.refreshed} event moves the standing queries that read the refreshed table's date (no hot memory, no listener). */
    @Bean
    public com.ash.drishtiplatform.framework.server.analytics.host.query.HotRefreshNotices hotRefreshNotices(QueryService queries, DatasetService datasets,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.hot.HotMemoryConfiguration.HotNode> hot) {
        var notices = new com.ash.drishtiplatform.framework.server.analytics.host.query.HotRefreshNotices(queries.bus(), datasets::published, key -> queries.layers().generation(key));
        com.ash.drishtiplatform.framework.server.hot.HotMemoryConfiguration.HotNode node = hot.getIfAvailable();
        if (node != null) {
            node.service().onRefreshed(notices::onRefreshed);
        }
        return notices;
    }

    @Bean(destroyMethod = "close")
    public DatasetRefresher datasetRefresher(QueryService queries, DatasetService datasets, BiRefreshProperties props, BusinessDates dates, AuditLog audit,
            org.springframework.core.env.Environment env, QueryProperties queryProps,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.jobs.JobService> jobs) {
        DatasetRefresher refresher = new DatasetRefresher(queries, datasets::published, props, com.ash.drishtiplatform.tools.concurrent.RetryPolicy.of("drishti.retry", env::getProperty, "bi"), dates, Clock.systemUTC(),
                audit, java.nio.file.Path.of(queryProps.storeDir()).resolve("refresh").resolve("state.json"));
        refresher.scheduleOn(jobs.getIfAvailable());
        datasets.attach(refresher);
        return refresher;
    }

    @Bean
    public DatasetController datasetController(DatasetService datasets, ItemService bi) {
        return new DatasetController(datasets, bi);
    }

    @Bean
    public ConnectorSource connectorSource(org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.connectors.ConnectorManager> connectors,
            com.ash.drishtiplatform.framework.server.security.Entitlements entitlements) {
        return new ConnectorSource(connectors.getIfAvailable(), entitlements);
    }
}
