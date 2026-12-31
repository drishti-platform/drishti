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
package com.ash.drishtiplatform.framework.server.lakes.maintain;

import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.server.loads.LoadForwarding;
import com.ash.drishtiplatform.framework.server.loads.LoadService;
import com.ash.drishtiplatform.framework.server.memlake.LakeTablesController;
import com.ash.drishtiplatform.framework.server.net.PeerCalls;
import com.ash.drishtiplatform.framework.server.placement.PlacementService;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.api.engine.host.process.Supervisor;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Lake maintenance on the server: the service (settings and history under {@code drishti.data.dir}, the tools of the installation named by
 * {@code drishti.home}, the node's one worker supervisor over {@code drishti.python}) with its 30-second schedule tick, and the admin
 * endpoints. Which node runs the schedules in a cluster is placement's singleton rule: the first live node by name.
 */
@Configuration
public class LakeMaintenanceConfiguration {

    static final String SINGLETON = "lake-maintenance.schedules";

    /** The service, its schedules on the node's scheduler. */
    @Bean(destroyMethod = "stop")
    public LakeMaintenanceService lakeMaintenanceService(Environment env, Supervisor workerSupervisor, ObjectProvider<LoadService> loads,
            ObjectProvider<PeerCalls> peers, ObjectProvider<PlacementService> placement,
            ObjectProvider<com.ash.drishtiplatform.framework.jobs.JobService> jobs) {
        Path root = java.util.Optional.ofNullable(env.getProperty(com.ash.drishtiplatform.api.pluginkit.Roots.HOME)).filter(s -> !s.isBlank()).map(Path::of)
                .orElseGet(com.ash.drishtiplatform.api.pluginkit.Roots::home);
        LoadForwarding forwarding = new LoadForwarding(peers.getIfAvailable());
        LakeMaintenanceService.Signals signals = (pack, body, by) -> {
            LoadService l = loads.getIfAvailable();
            if (l == null) {
                throw new IllegalStateException("this server takes no data-load signals");
            }
            LoadService.Outcome o = l.announce(pack, body, by.user());
            if (!o.duplicate()) {
                forwarding.forward(pack, body, by);
            }
            return Map.of("duplicate", o.duplicate());
        };
        LakeMaintenanceService s = new LakeMaintenanceService(Path.of(env.getProperty("drishti.data.dir", com.ash.drishtiplatform.api.pluginkit.Roots.data())), root, workerSupervisor,
                new LakeMaintenanceService.Tables() {
                    @Override
                    public List<Map<String, Object>> figures() {
                        return LakeTablesController.localTables(true);
                    }

                    @Override
                    public List<Map<String, Object>> places() {
                        return LakeTablesController.localTables(false);
                    }
                }, signals, () -> {
                    PlacementService p = placement.getIfAvailable();
                    return p == null || p.ownsSingleton(SINGLETON);
                });
        s.scheduleOn(jobs.getIfAvailable(), SINGLETON);
        return s;
    }

    /** {@code /api/v1/admin/lakes/maintenance}: administrators only. */
    @Bean
    public LakeMaintenanceController lakeMaintenanceController(LakeMaintenanceService service, Entitlements entitlements, ObjectProvider<AuditLog> audit) {
        return new LakeMaintenanceController(service, entitlements, audit.getIfAvailable());
    }
}
