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
package com.ash.drishtiplatform.framework.server.bi;

import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.engine.time.BusinessDates;
import com.ash.drishtiplatform.framework.graph.ReferenceCatalog;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.identity.bi.BiStore;
import com.ash.drishtiplatform.framework.server.analytics.host.query.AnalyticEngine;
import com.ash.drishtiplatform.framework.server.bi.gov.ImpactAnalyzer;
import com.ash.drishtiplatform.framework.server.analytics.host.query.BiLiveProperties;
import com.ash.drishtiplatform.framework.server.analytics.host.query.BiRefreshProperties;
import com.ash.drishtiplatform.framework.server.analytics.host.query.DuckDbEngine;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryProperties;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryService;
import com.ash.drishtiplatform.framework.server.analytics.host.query.SourceGateway;
import com.ash.drishtiplatform.framework.server.bi.report.BiReportController;
import com.ash.drishtiplatform.framework.server.bi.report.BiReportProperties;
import com.ash.drishtiplatform.framework.server.bi.report.BiReportService;
import com.ash.drishtiplatform.framework.server.loads.LoadService;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import com.ash.drishtiplatform.framework.server.analytics.host.query.ConnectorSource;
import com.ash.drishtiplatform.framework.server.analytics.host.query.DatasetRefresher;
import com.ash.drishtiplatform.framework.server.analytics.host.query.DatasetService;
import com.ash.drishtiplatform.framework.server.analytics.host.query.FrameService;
import com.ash.drishtiplatform.framework.server.analytics.host.query.ServerSourceGateway;

/**
 * Rupaka phase 2: the beans of the dataset query engine (ARCHITECTURE.md §28 › Rūpaka: the original design and every phase as built, sections 6 and 7). The engine is an embedded DuckDB and starts its
 * connection on the first query, so a server that never runs a BI query pays nothing.
 */
@Configuration
@EnableConfigurationProperties({QueryProperties.class, BiReportProperties.class, BiLiveProperties.class, BiRefreshProperties.class,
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
            com.ash.drishtiplatform.framework.server.analytics.host.query.ExecProperties exec) {
        QueryService q = new QueryService(props, live, engine, sources, Clock.systemUTC());
        q.exec(exec);                                                          // wave B: fragment pools and breakers per connector, work classes, budgets
        return q;
    }

    /** The BI store (its layers) in the disk budget: capped by {@code drishti.bi.query.store-max-gb}, freed by its retention. */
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

    /** The one Python runtime (bi/NOTEBOOK_AND_PYTHON.md section 19): every Python run of BI, tables and the Notebook, on the compute pool {@code python}; also the Transform runner. */
    @Bean
    public com.ash.drishtiplatform.framework.server.bi.python.PythonRuns pythonRuns(com.ash.drishtiplatform.framework.compute.ComputeService compute, BiReportProperties report,
            com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformProperties props, org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.identity.AuditLog> audit) {
        return new com.ash.drishtiplatform.framework.server.bi.python.PythonRuns(compute, report, props, audit.getIfAvailable());
    }

    @Bean(destroyMethod = "close")
    public com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformService transformService(com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformProperties props,
            com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformRunner runner, QueryProperties query, ImpactAnalyzer impact) {
        com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformService service = new com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformService(props, runner,
                java.nio.file.Path.of(query.storeDir()).toAbsolutePath().resolve("transform"), Clock.systemUTC());
        impact.learnedColumns(service::learned);
        return service;
    }

    @Bean
    public FrameService frameService(BiService bi, QueryService queries, com.ash.drishtiplatform.framework.server.bi.python.PythonItems pythonItems,
            com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformService transforms, com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformProperties props, Entitlements entitlements,
            DatasetService datasets, DatasetRefresher refresher) {
        FrameService frames = new FrameService(queries, pythonItems, transforms, props, entitlements);
        datasets.attach(frames);
        refresher.attach(frames);
        return frames;
    }

    @Bean
    public DatasetService datasetService(BiService bi, QueryService queries, QueryProperties props, Entitlements entitlements, SecurityProperties security, UserService users,
            AuditLog audit, PackRegistry packs, ReferenceCatalog graph, SourceGateway sources, LoadService loads) {
        DatasetService service = new DatasetService(bi, queries, props, entitlements, security, users, audit, packs, graph, sources);
        loads.onReady(service::onLoad);                                  // a data-load signal rebuilds exactly the date it names
        loads.onDeleted(service::onLoad);                                // a date deleted from the lake (lake delete): its layers go too
        return service;
    }

    @Bean(destroyMethod = "close")
    public DatasetRefresher datasetRefresher(QueryService queries, DatasetService datasets, BiRefreshProperties props, BusinessDates dates, AuditLog audit,
            org.springframework.core.env.Environment env, QueryProperties queryProps) {
        DatasetRefresher refresher = new DatasetRefresher(queries, datasets::published, props, com.ash.drishtiplatform.tools.concurrent.RetryPolicy.of(env::getProperty, "bi"), dates, Clock.systemUTC(),
                audit, true, java.nio.file.Path.of(queryProps.storeDir()).resolve("refresh").resolve("state.json"));
        datasets.attach(refresher);
        return refresher;
    }

    @Bean
    public DatasetController datasetController(DatasetService datasets, BiService bi) {
        return new DatasetController(datasets, bi);
    }

    @Bean
    public BiReportService biReportService(BiService bi, DatasetService datasets, BiReportProperties props, com.ash.drishtiplatform.framework.server.bi.python.PythonItems pythonItems) {
        BiReportService reports = new BiReportService(bi, datasets, props);
        reports.pythonItems(pythonItems);
        return reports;
    }

    @Bean
    public com.ash.drishtiplatform.framework.server.bi.python.PythonItems pythonItems(BiService bi, BiReportProperties props) {
        return new com.ash.drishtiplatform.framework.server.bi.python.PythonItems(bi, props);
    }

    @Bean
    public com.ash.drishtiplatform.framework.server.bi.python.PythonFrames pythonFrames(com.ash.drishtiplatform.framework.server.bi.mq.ModelCatalog catalog, com.ash.drishtiplatform.framework.server.analytics.host.mq.MqService mq,
            BiReportService reports) {
        return new com.ash.drishtiplatform.framework.server.bi.python.PythonFrames(catalog, mq, reports);
    }

    @Bean
    public com.ash.drishtiplatform.framework.server.bi.python.PythonTestRuns pythonTestRuns(com.ash.drishtiplatform.framework.server.bi.python.PythonRuns runs, com.ash.drishtiplatform.framework.server.bi.python.PythonFrames frames,
            com.ash.drishtiplatform.framework.server.bi.python.PythonItems items, BiService bi) {
        com.ash.drishtiplatform.framework.server.bi.python.PythonTestRuns tests = new com.ash.drishtiplatform.framework.server.bi.python.PythonTestRuns(runs, frames);
        bi.pythonTestGate((p, item) -> items.failingTests(p, item, tests));     // publishing a Python item runs its own tests on the pool
        return tests;
    }

    @Bean
    public com.ash.drishtiplatform.framework.server.bi.python.PythonController pythonController(com.ash.drishtiplatform.framework.server.bi.python.PythonItems items, com.ash.drishtiplatform.framework.server.bi.python.PythonRuns runs,
            com.ash.drishtiplatform.framework.server.bi.python.PythonFrames frames, com.ash.drishtiplatform.framework.server.bi.python.PythonTestRuns tests, BiService bi, BiReportService reports,
            com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformProperties transform) {
        return new com.ash.drishtiplatform.framework.server.bi.python.PythonController(items, runs, frames, tests, bi, reports, transform);
    }

    @Bean
    public BiReportController biReportController(BiReportService reports, BiLiveProperties live, java.util.concurrent.ExecutorService drishtiVirtualExecutor,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.analytics.host.runs.RunSources> runs) {
        return new BiReportController(reports, live, drishtiVirtualExecutor, runs);
    }

    @Bean
    public com.ash.drishtiplatform.framework.server.bi.board.BiBoardService biBoardService(BiService bi, BiReportService reports) {
        return new com.ash.drishtiplatform.framework.server.bi.board.BiBoardService(bi, reports);
    }

    @Bean
    public com.ash.drishtiplatform.framework.server.bi.theme.ThemeService biThemeService(BiService bi, BiReportService reports) {
        com.ash.drishtiplatform.framework.server.bi.theme.ThemeService themes = new com.ash.drishtiplatform.framework.server.bi.theme.ThemeService(bi);
        reports.themes(themes);                                                  // a report's theme item, resolved for its viewer (R6)
        return themes;                                                           // its controller (ThemeController) is a scanned @RestController
    }

    @Bean
    public com.ash.drishtiplatform.framework.server.bi.board.BiBoardController biBoardController(com.ash.drishtiplatform.framework.server.bi.board.BiBoardService boards) {
        return new com.ash.drishtiplatform.framework.server.bi.board.BiBoardController(boards);
    }

    @Bean
    public com.ash.drishtiplatform.framework.server.bi.ai.BiAiService biAiService(com.ash.drishtiplatform.ai.api.llm.LLMFactory gateway, com.ash.drishtiplatform.framework.server.ai.AiProperties ai,
            com.ash.drishtiplatform.framework.server.bi.ai.BiAiProperties props, BiService bi, BiReportService reports, DatasetService datasets, AuditLog audit) {
        return new com.ash.drishtiplatform.framework.server.bi.ai.BiAiService(gateway.gateway().factory(java.time.Duration.ofSeconds(props.timeoutSeconds())), ai, props, bi, reports,
                datasets, audit);
    }

    @Bean
    public com.ash.drishtiplatform.framework.server.bi.ai.BiAiCopilot biAiCopilot(com.ash.drishtiplatform.framework.server.bi.ai.BiAiService service) {
        return new com.ash.drishtiplatform.framework.server.bi.ai.BiAiCopilot(service);
    }

    @Bean
    public com.ash.drishtiplatform.framework.server.bi.ai.BiAiController biAiController(com.ash.drishtiplatform.framework.server.bi.ai.BiAiService service, com.ash.drishtiplatform.framework.server.bi.ai.BiAiCopilot copilot) {
        return new com.ash.drishtiplatform.framework.server.bi.ai.BiAiController(service, copilot);
    }

    @Bean
    public ConnectorSource connectorSource(org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.connectors.ConnectorManager> connectors,
            com.ash.drishtiplatform.framework.server.security.Entitlements entitlements) {
        return new ConnectorSource(connectors.getIfAvailable(), entitlements);
    }

    @Bean
    public BiGovernance biGovernance(BiService bi, BiStore store, BiAccess access, ImpactAnalyzer impact, BiGovProperties gov, PackRegistry packs, DatasetService datasets,
            ConnectorSource sources) {
        return new BiGovernance(bi, store, access, impact, gov, packs, datasets, sources);
    }

    @Bean
    public ExpectedValueRunner expectedValueRunner(BiService bi, DatasetService datasets, BiReportService reports, AuditLog audit) {
        bi.drawCheck(reports::errors);                                  // propose, approve and publish refuse a report that cannot be drawn
        ExpectedValueRunner runner = new ExpectedValueRunner(bi, datasets, reports, audit);
        bi.testGate(runner::failures);                                   // publishing runs the item's tests (docs/guides/bi/README.md › Reports: the YAML, the visuals and how they behave, section 14)
        return runner;
    }

    @Bean
    public BiGovController biGovController(BiGovernance gov, BiBundles bundles, BiService bi, ExpectedValueRunner tests) {
        return new BiGovController(gov, bundles, bi, tests);
    }
}
