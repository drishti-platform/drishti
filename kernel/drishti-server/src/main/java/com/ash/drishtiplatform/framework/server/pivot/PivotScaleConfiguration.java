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

import com.ash.drishtiplatform.framework.server.analytics.host.pivot.PivotScale;
import com.ash.drishtiplatform.framework.server.analytics.host.pivot.PivotScaleProperties;
import com.ash.drishtiplatform.engines.analytics.cluster.ClusterRoute;
import com.ash.drishtiplatform.engines.analytics.core.PivotCore;
import com.ash.drishtiplatform.engines.analytics.functions.Sketches;
import com.ash.drishtiplatform.engines.analytics.rollup.AggregateAwareness;
import com.ash.drishtiplatform.engines.analytics.rollup.RollupDef;
import com.ash.drishtiplatform.engines.analytics.rollup.RollupSource;
import com.ash.drishtiplatform.engines.analytics.rollup.Rollups;
import com.ash.drishtiplatform.engines.analytics.rollup.TabularRollupSource;
import com.ash.drishtiplatform.engines.analytics.scale.Progressive;
import com.ash.drishtiplatform.engines.analytics.scale.ScalePolicy;
import com.ash.drishtiplatform.engines.analytics.scale.ScanRates;
import com.ash.drishtiplatform.api.analytics.preview.PivotProvider;
import com.ash.drishtiplatform.api.analytics.preview.Viewer;
import com.ash.drishtiplatform.engines.analytics.sql.SampledResolver;
import com.ash.drishtiplatform.engines.analytics.sql.TabularProvider;
import com.ash.drishtiplatform.framework.server.net.PeerCalls;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * The pivot engine's scale (bi/PIVOT.md, scale; ARCHITECTURE.md section 26.6): the sketches' settings, exact or ≈ by size and request, the
 * rollups of partial states with their refresh on load (each rollup's source version checked every {@code refresh-seconds}; a new version
 * merges the new files' states), aggregate awareness, the cluster's scatter and gather of partial states over Drishti*net, sampled first
 * answers and measured scan rates; all as hooks on the one {@link PivotCore}. Nothing here aggregates.
 */
@Configuration
@EnableConfigurationProperties(PivotScaleProperties.class)
public class PivotScaleConfiguration {

    private static final Logger LOG = LoggerFactory.getLogger(PivotScaleConfiguration.class);

    @Bean(destroyMethod = "close")
    public PivotScale pivotScale(PivotCore core, PivotScaleProperties props, ObjectProvider<PeerCalls> peerCalls, ObjectMapper json, Environment env) {
        Sketches.settings(props.sketchSettings());
        Map<String, RollupSource> sources = new LinkedHashMap<>();
        for (PivotProvider p : core.providers()) {
            if (p instanceof TabularProvider tp) {
                sources.put(p.id(), new TabularRollupSource(tp, new Viewer(PivotScale.SYSTEM.user(), PivotScale.SYSTEM)));
            }
        }
        String dir = props.rollups().dir();
        Path rollupDir = dir == null || dir.isBlank() ? Path.of(env.getProperty("drishti.data.dir", com.ash.drishtiplatform.framework.common.support.Roots.data()), "pivot", "rollups") : Path.of(dir);
        // the engine writes the rollup files with the tools' FileReplace, which knows no site-folder policy: the framework's write policy is applied here, to the folder
        com.ash.drishtiplatform.framework.common.support.Roots.guardWrite(rollupDir);
        Rollups rollups = new Rollups(sources, rollupDir);
        for (Map<String, Object> d : props.definitions()) {
            try {
                rollups.define(RollupDef.parse(d));
            } catch (RuntimeException e) {
                LOG.warn("pivot rollup {} not defined: {}", d.get("id"), e.getMessage());
            }
        }
        AggregateAwareness awareness = new AggregateAwareness(rollups, props.adviseAfterScans());
        PeerCalls calls = peerCalls.getIfAvailable();
        ClusterRoute cluster = new ClusterRoute(PivotScale.peers(calls, json), props.clusterSettings(), sources, Executors.newVirtualThreadPerTaskExecutor());
        ScanRates rates = new ScanRates(cluster::nodes);
        core.hooks(new ScalePolicy(props.approximateAboveRows()));
        if (props.rollupsEnabled()) {
            core.hooks(awareness);                           // rollups first: a covering rollup answers before any node is asked
        }
        core.hooks(cluster);
        core.hooks(SampledResolver.hook());
        core.hooks(rates);
        Progressive progressive = new Progressive(core, props.progressiveSettings());
        ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "drishti-pivot-rollup-check");
            t.setDaemon(true);
            return t;
        });
        if (props.rollupsEnabled()) {
            int every = props.refreshSeconds();
            timer.scheduleWithFixedDelay(() -> {
                try {
                    rollups.refreshAllLater();
                } catch (RuntimeException e) {
                    LOG.debug("pivot rollup check: {}", e.getMessage());
                }
            }, every, every, java.util.concurrent.TimeUnit.SECONDS);
        }
        return new PivotScale(rollups, awareness, progressive, rates, cluster, sources, timer);
    }
}
