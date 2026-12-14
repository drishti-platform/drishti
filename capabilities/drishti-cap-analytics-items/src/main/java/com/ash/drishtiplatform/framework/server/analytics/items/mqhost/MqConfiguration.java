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
package com.ash.drishtiplatform.framework.server.analytics.items.mqhost;

import com.ash.drishtiplatform.framework.graph.ReferenceCatalog;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.analytics.host.mq.ConsumerQueries;
import com.ash.drishtiplatform.framework.server.analytics.host.mq.LayerLineage;
import com.ash.drishtiplatform.framework.server.analytics.host.mq.ModelRuntimeImpl;
import com.ash.drishtiplatform.framework.server.analytics.host.mq.MqService;
import com.ash.drishtiplatform.framework.server.analytics.host.mq.PythonMeasureRunner;
import com.ash.drishtiplatform.framework.server.analytics.host.mq.StandingHolders;
import com.ash.drishtiplatform.framework.server.analytics.host.mq.StandingQueries;
import com.ash.drishtiplatform.framework.server.analytics.host.query.BiLiveProperties;
import com.ash.drishtiplatform.framework.server.analytics.host.query.DatasetService;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryProperties;
import com.ash.drishtiplatform.framework.server.analytics.host.query.SourceGateway;
import com.ash.drishtiplatform.framework.server.items.ItemService;
import com.ash.drishtiplatform.framework.server.model.mq.ModelItems;
import com.ash.drishtiplatform.framework.server.model.PackModels;
import com.ash.drishtiplatform.framework.server.model.layer.PackDatasets;
import com.ash.drishtiplatform.framework.server.model.mq.ModelCatalog;
import com.ash.drishtiplatform.framework.server.model.mq.ModelRoles;
import com.ash.drishtiplatform.framework.server.model.mq.MqProperties;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.time.Clock;
import java.util.concurrent.ExecutorService;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The model layer's beans (docs/architecture/ARCHITECTURE.md §28): the pack-generated datasets, the model catalogue, the query language and standing queries. */
@Configuration
@EnableConfigurationProperties({MqProperties.class, com.ash.drishtiplatform.framework.server.analytics.host.plan.PlanProperties.class})
public class MqConfiguration {

    @Bean
    public PackDatasets packDatasets(PackRegistry packs, ReferenceCatalog graph, SourceGateway sources, QueryProperties query, MqProperties props) {
        PackModels models = new PackModels(packs, graph, sources, query.inferSample(), query.inferMinMatch(), kind -> true);
        return new PackDatasets(packs::packs, packs::version, models::describe, graph::kindOfField, kind -> {
            try {
                return sources.plugin("", kind).map(s -> s.manifest().capabilities() != null && s.manifest().capabilities().live()).orElse(false);
            } catch (RuntimeException e) {
                return false;
            }
        }, props.packLive());
    }

    @Bean
    public ModelCatalog modelCatalog(ItemService bi, ModelItems modelItems, DatasetService datasets, PackDatasets packs, MqService mq, com.ash.drishtiplatform.framework.server.model.mq.ReportModels reportModels,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.security.RoleCatalog> roleCatalog) {
        ModelRuntimeImpl runtime = new ModelRuntimeImpl(datasets, mq);
        ModelCatalog catalog = new ModelCatalog(modelItems, runtime, reportModels, packs);
        runtime.catalog(catalog);
        com.ash.drishtiplatform.framework.server.security.RoleCatalog rc = roleCatalog.getIfAvailable();
        if (rc != null) {                                                 // the roles that may use BI (a bi power, or an administrator's), for DRS-9131 and the role picker
            catalog.roles().source(() -> {
                java.util.List<com.ash.drishtiplatform.framework.identity.RoleDefinition> all = rc.all();
                java.util.List<com.ash.drishtiplatform.framework.identity.RoleDefinition> bi0 = all.stream().filter(r -> r.admin() || !r.bi().isEmpty()).toList();
                return (bi0.isEmpty() ? all : bi0).stream().map(r -> new ModelRoles.Role(r.name(), r.description(), r::mayOpen)).toList();
            });
        }
        bi.layerCheck(catalog::gate);
        bi.deleteGuard(i -> "model".equals(i.kind()) ? catalog.deleteHold(i) : "");      // a model is referenced, never owned: kept while consumers read it                                    // publishing a model or a rachana: 2 dataset runs its Check, contract and safeguard
        datasets.attach(new ConsumerQueries(catalog, mq));               // every consumer's question goes through the model query language
        return catalog;
    }

    /** The model layer's items answer the governance lineage and impact ({@code GET /items/{id}/lineage}, {@code /impact}) from the items as they are now. */
    @Bean
    public LayerLineage layerLineage(ModelCatalog catalog, ModelItems bi, com.ash.drishtiplatform.framework.server.model.mq.ReportModels reportModels) {
        return new LayerLineage(catalog, bi, reportModels);
    }

    @Bean
    public MqService mqService(MqProperties props, com.ash.drishtiplatform.framework.server.analytics.host.plan.PlanProperties plan,
            com.ash.drishtiplatform.framework.server.analytics.host.PythonItemSource items,
            com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformRunner runner,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.analytics.host.query.QueryService> queries) {
        MqService mq = new MqService(props, plan);
        mq.python(new PythonMeasureRunner(items, runner));                    // wave B (R8): Python measures in any grouped query; on a site without rupaka they are refused in words (the port's facade)
        com.ash.drishtiplatform.framework.server.analytics.host.query.QueryService q = queries.getIfAvailable();
        if (q != null) {
            mq.capabilities(q::capabilities);                                   // stage 7: the connectors' capability descriptors
        }
        return mq;
    }

    @Bean
    public StandingQueries standingQueries(ModelCatalog catalog, MqService mq, MqProperties props, DatasetService datasets) {
        StandingQueries standing = new StandingQueries(catalog, mq, props, Clock.systemUTC());
        catalog.consumers().source(standing::on);                         // a live subscription reads the model too
        standing.attach(datasets.bus());                                   // wave B: changes are pushed by the generation bus, never polled
        return standing;
    }

    @Bean
    public MqController mqController(ModelCatalog catalog, MqService mq, StandingQueries standing, ItemService bi, Entitlements entitlements, BiLiveProperties live,
            ExecutorService drishtiVirtualExecutor, org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.analytics.host.runs.RunSources> runs,
            org.springframework.beans.factory.ObjectProvider<StandingHolders> holders) {
        return new MqController(catalog, mq, standing, bi, entitlements, live, drishtiVirtualExecutor, runs, holders);
    }
}
