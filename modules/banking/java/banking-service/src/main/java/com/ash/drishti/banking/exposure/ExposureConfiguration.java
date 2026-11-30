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
package com.ash.drishti.banking.exposure;

import com.ash.drishti.kernel.api.view.ViewAugmenter;
import com.ash.drishti.engine.source.SourceRouter;
import com.ash.drishti.identity.AuditLog;
import com.ash.drishti.identity.content.ContentStore;
import com.ash.drishti.server.loads.LoadService;
import com.ash.drishti.server.security.Entitlements;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

/**
 * The exposure engine's beans (EXPOSURE_GUIDE.md), as VaR's: its settings, the service the API answers from, the computed kind
 * {@code exposure-result} (the reactive connector {@code exposure-engine}), the official end-of-day captures (after the data-load signal
 * of an input, and once at start for the newest date), and the exposure figures the netting-set and counterparty pages show.
 */
@Configuration
public class ExposureConfiguration {

    /** The settings: {@code drishti.ccr.exposure.*}, and the ones the banking module owns from {@code drishti.module.banking.*} (the manifest's settings). */
    @Bean
    public ExposureProperties exposureProperties(org.springframework.core.env.Environment env) {
        return com.ash.drishti.banking.ModuleBound.bind(env, "drishti.ccr.exposure", ExposureProperties.class, java.util.Map.ofEntries(java.util.Map.entry("limit-confidence", "exposure.limit-confidence"), java.util.Map.entry("rank-rule", "exposure.rank-rule")));
    }

    @Bean(destroyMethod = "close")
    ExposureService exposureService(ExposureProperties props, SourceRouter router, Entitlements entitlements, ContentStore store,
            ObjectProvider<AuditLog> audit, ObjectProvider<com.ash.drishti.banking.var.VarProperties> varProps,
            ObjectProvider<com.ash.drishti.packs.PackRegistry> packs, ObjectProvider<com.ash.drishti.server.disk.DiskBudget> disk,
            ObjectProvider<com.ash.drishti.engine.time.BusinessDates> businessDates) {
        ExposureLoader loader = new ExposureLoader(router, props, new ExposureTier(props).start().budget(disk.getIfAvailable()));
        com.ash.drishti.banking.var.VarProperties vp = varProps.getIfAvailable();
        if (vp != null) {                                               // the hierarchies VaR builds (2.9.5): the same nodes here
            loader.hierarchies(com.ash.drishti.banking.var.Hierarchies.of(vp, packs::getIfAvailable));
        }
        ExposureService svc = new ExposureService(props, loader, new ExposureAccess(props, entitlements), new ExposureOfficialStore(store),
                audit.getIfAvailable());
        com.ash.drishti.engine.time.BusinessDates bd = businessDates.getIfAvailable();
        svc.calendar(bd == null ? null : bd.calendar());                 // the pinned dates' calendars (VAR_GUIDE.md section 26.8)
        return svc;
    }

    /** The exposure engine as a compute engine (docs/guides/ADMIN_GUIDE.md): off, its dates and caches are released; its API answers 404. */
    @Bean
    public com.ash.drishti.server.engines.BasicEngine exposureComputeEngine(ExposureService svc, ExposureCaches caches) {
        com.ash.drishti.server.engines.BasicEngine eng = new com.ash.drishti.server.engines.BasicEngine("exposure")
                .onStop(() -> caches.purge("all", null))
                .memory(svc::openHeapBytesUsed)
                .dates(() -> svc.loaded().size())
                .threads("drishti-exposure-");
        svc.running(() -> eng.on(() -> svc.props().enabled()));
        return eng;
    }

    /**
     * Readiness waits for the exposure engine's newest date (CD1, drishti.node.readiness.engines): on {@code exposure.route} engine the ccr
     * engine's prepared date, never the in-tree date (i9a heap A1); on in-tree (the rollback) the in-tree newest date opened as before.
     */
    @Bean
    com.ash.drishti.server.node.ReadinessGate exposureNewestDateReady(ExposureService svc, ObjectProvider<ExposureEnginePath> enginePath) {
        com.ash.drishti.server.node.NewestDate inTree = new com.ash.drishti.server.node.NewestDate("exposure",
                com.ash.drishti.server.node.NewestDate.engine(svc::running, () -> svc.loader().latest(), svc::open, svc::refusedNow,
                        d -> svc.loader().version(d), d -> svc.date(d)));
        return com.ash.drishti.server.node.NewestDate.routed(() -> {
            ExposureEnginePath p = enginePath.getIfAvailable();
            return p != null && p.engine(null);
        }, () -> {
            ExposureEnginePath p = enginePath.getIfAvailable();
            return p == null ? null : p.preparing();
        }, inTree);
    }

    /** The exposure engine's caches in Admin, Caches (2.9.7). */
    @Bean
    public ExposureCaches exposureCaches(ExposureService svc, org.springframework.core.env.Environment env) {
        return new ExposureCaches(svc, () -> "engine".equalsIgnoreCase(env.getProperty(ExposureEnginePath.SETTING, "in-tree").trim()));
    }

    /** Explain an exposure figure (kind exposure, the one Explain of THIN_CONSOLE_DESIGN.md section 8.3). */
    @Bean
    com.ash.drishti.kernel.api.explain.Explainer exposureNumberExplainer(ExposureViews views) {
        return new ExposureNumberExplainer(views);
    }

    /** Explain a pre-deal check (kind predeal: the decision, the limit's use, headroom and buckets; EXPOSURE_GUIDE.md section 18.9). */
    @Bean
    com.ash.drishti.kernel.api.explain.Explainer exposurePreDealExplainer(ExposureService svc, com.ash.drishti.banking.RiskLimits limits) {
        return new ExposurePreDealExplainer(new ExposurePreDeal(svc, new ExposureWhatIf(svc), limits));
    }

    @Bean
    ExposureViews exposureViews(ExposureService svc, com.ash.drishti.banking.RiskLimits limits) {
        ExposureViews v = new ExposureViews(svc, limits);
        ExposureResultEngine.install(v);                               // the computed kind exposure-result (the reactive connector exposure-engine)
        return v;
    }

    @Bean(destroyMethod = "close")
    ExposureOfficial exposureOfficial(ExposureService svc, ExposureProperties props, ObjectProvider<LoadService> loads,
            ObjectProvider<com.ash.drishti.engine.source.SourceRegistry> sources, ObjectProvider<ExposureEnginePath> enginePath,
            ObjectProvider<com.ash.drishti.kernel.api.services.Engines> engines) {
        var off = props.official();                                      // a folder or s3://, Delta (the default) or Iceberg (2.9.5)
        ExposureOfficial o = new ExposureOfficial(svc, new ExposurePublisher(com.ash.drishti.banking.official.OfficialSink.of(off.format(),
                off.root(), off.storage(), off.retentionYears(),
                com.ash.drishti.banking.official.OfficialSink.uris("ccr-official", java.util.List.of(ExposurePublisher.NODES, ExposurePublisher.CPTY))), off.jsonl()));
        LoadService l = loads.getIfAvailable();
        if (l != null) {
            l.onReady(r -> o.onLoad(r.kind(), r.businessDate()));          // the data-load signal reloads the date, then captures it
            l.onDeleted(r -> o.onDeleted(r.kind(), r.businessDate()));     // a date deleted from the lake: dropped, never captured
            // the load signal tells the engines at once (the connectors were refreshed by the load before its listeners run): the ones that read the
            // kind look at its data version now, not at their next poll (up to 10 s), so a load is seen within the bar (ENGINE_SPEC 9.3 rule 5)
            l.onReady(r -> engines.ifAvailable(e -> e.inputsChanged(r.kind())));
            l.onDeleted(r -> engines.ifAvailable(e -> e.inputsChanged(r.kind())));
        }
        o.onPublished(() -> {                                           // the exposure-results connector serves the new commit from now on
            sources.ifAvailable(r -> r.written(ExposurePublisher.CPTY));
            engines.ifAvailable(e -> e.inputsChanged(ExposurePublisher.CPTY));
        });
        o.engine(enginePath::getIfAvailable);                           // R2: the record's figures from the ccr engine when exposure.route says so
        return o;
    }

    /** The exposure figures views show (the kernel collects every ViewAugmenter: its own context's beans, a module's through the bridge). */
    @Bean
    ExposureFigures exposureFigures(ExposureService svc, ExposureViews views, ExposureEnginePath engine) {
        return new ExposureFigures(svc, views, engine);
    }

    /** A trade page's Risk links: its exposure. */
    @Bean
    ViewAugmenter exposureTradeLinks(ExposureService svc) {
        return new ExposureTradeLinks(svc);
    }

    /**
     * At start (this context refreshed: the server's, or the module's own when banking loads as a module): the newest date captured
     * officially when it has not been (a lake built while the server was down).
     */
    @EventListener(ContextRefreshedEvent.class)
    void captureNewest(ContextRefreshedEvent e) {
        if (!(e.getApplicationContext().getAutowireCapableBeanFactory() instanceof org.springframework.beans.factory.config.SingletonBeanRegistry r)
                || !r.containsSingleton("exposureService")) {
            return;                                                    // another context's refresh, or the engine not made (lazy)
        }
        ExposureProperties props = e.getApplicationContext().getBean(ExposureProperties.class);
        ExposureService svc = e.getApplicationContext().getBean(ExposureService.class);
        if (!svc.running() || !props.official().enabled() || !props.official().onStart()) {
            return;
        }
        if ("engine".equalsIgnoreCase(e.getApplicationContext().getEnvironment().getProperty(ExposureEnginePath.SETTING, "in-tree").trim())) {
            // i9a heap A2: on exposure.route engine the capture would open the in-tree date at start, which nothing else reads there; the
            // next data-load signal or an asked capture records the date
            org.slf4j.LoggerFactory.getLogger(ExposureConfiguration.class).info("exposure: exposure.route engine: no in-tree date captured at start");
            return;
        }
        e.getApplicationContext().getBean(ExposureOfficial.class).later(() -> svc.loader().latest());
    }
}
