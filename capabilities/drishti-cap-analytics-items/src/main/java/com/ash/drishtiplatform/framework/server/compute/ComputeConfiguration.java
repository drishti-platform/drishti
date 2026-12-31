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
package com.ash.drishtiplatform.framework.server.compute;

import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.ComputeSettings;
import com.ash.drishtiplatform.framework.compute.approval.ApprovalItem;
import com.ash.drishtiplatform.framework.compute.approval.ApprovalStore;
import com.ash.drishtiplatform.framework.compute.approval.Approvals;
import com.ash.drishtiplatform.framework.compute.cluster.PeerTransport;
import com.ash.drishtiplatform.framework.compute.env.Requires;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.server.connectors.ConnectorManager;
import com.ash.drishtiplatform.framework.server.net.RunCluster;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Compute workers wiring (docs/guides/rupaka/README.md): reads {@code config/compute/compute.yaml} ({@code drishti.compute.file}) once
 * at start, keeps approval requests and approved items in the Drishti database (memory without one), audits every decision, fans out over
 * Drishti*net members through {@link RunCluster}, and gates connectors whose files carry {@code requires:}. Off as shipped: no worker starts;
 * approvals still work, so requirements can be reviewed before compute is switched on.
 */
@Configuration(proxyBeanMethods = false)
public class ComputeConfiguration {

    private static final Logger LOG = LoggerFactory.getLogger(ComputeConfiguration.class);

    static Path file(Environment env) {
        return Path.of(env.getProperty("drishti.compute.file", com.ash.drishtiplatform.api.pluginkit.Roots.config("compute/compute.yaml")));
    }

    @Bean
    public ComputeSettings computeSettings(Environment env, ObjectProvider<com.ash.drishtiplatform.framework.server.net.NetService> net) {
        Path data = Path.of(env.getProperty("drishti.data.dir", com.ash.drishtiplatform.api.pluginkit.Roots.data()));
        com.ash.drishtiplatform.framework.server.net.NetService n = net.getIfAvailable();
        String node = n == null ? "" : n.plannedNodeId();
        try {
            ComputeSettings s = ComputeSettings.load(file(env), data, node, env::resolvePlaceholders);
            return s.withPython(com.ash.drishtiplatform.framework.common.support.PythonSetting.interpreter(env::getProperty, System::getenv));
        } catch (IllegalArgumentException e) {
            LOG.error("compute: {} is not usable ({}); compute stays off", file(env), e.getMessage());
            return ComputeSettings.defaults(data);
        }
    }

    @Bean
    public Approvals computeApprovals(ObjectProvider<HikariDataSource> identity, ObjectProvider<AuditLog> audit) {
        HikariDataSource ds = identity.getIfAvailable();
        AuditLog log = audit.getIfAvailable();
        ApprovalStore store = ds == null ? new ApprovalStore.Memory() : new ApprovalStore.Jdbc(ds);
        return new Approvals(store, log == null ? null : log::record, Clock.systemUTC(), 5_000);
    }

    @Bean(destroyMethod = "close")
    public ComputeService computeService(ComputeSettings settings, Approvals approvals, Environment env, ObjectProvider<RunCluster> cluster,
            ObjectProvider<com.ash.drishtiplatform.framework.server.net.NetService> net, ObjectProvider<ConnectorManager> connectors,
            com.ash.drishtiplatform.api.engine.host.process.Supervisor workerSupervisor, com.ash.drishtiplatform.framework.common.support.WorkerCap workerCap) {
        RunCluster c = cluster.getIfAvailable();
        PeerTransport peers = c == null ? PeerTransport.NONE : new NetComputePeers(c);
        com.ash.drishtiplatform.framework.server.net.NetService n = net.getIfAvailable();
        String node = n != null && !n.plannedNodeId().isBlank() ? n.plannedNodeId() : "local";
        Path configDir = file(env).toAbsolutePath().getParent();
        ComputeService service = new ComputeService(settings, node, configDir, approvals, peers, workerSupervisor)
                .workers(workerCap.wrap(workerSupervisor.workersFor("compute", settings.root())));
        try {
            service.start();
        } catch (RuntimeException e) {
            LOG.error("compute: could not start ({}); requests are refused until it is fixed", e.getMessage());
        }
        if (!settings.enabled()) {
            LOG.info("compute: off ({}); requirements can still be approved in Admin -> Compute", settings.origin());
        }
        ConnectorManager m = connectors.getIfAvailable();
        if (m != null) {
            Path base = m.files().dir();
            m.requirementsGate((name, requires, by) -> gate(approvals, base, name, requires, by));
            approvals.onDecision(r -> {
                if (r.subject().startsWith("connector:")) {
                    Thread.ofVirtual().name("compute-recheck").start(m::recheckRequirements);
                }
            });
        }
        return service;
    }

    /** A connector's requirements: approved, or why it stays off (filing the request for approval on the way). */
    static Optional<String> gate(Approvals approvals, Path base, String name, java.util.Map<String, Object> requires, String by) {
        Requires r;
        List<ApprovalItem> items;
        try {
            r = Requires.parse(requires, name + ".yaml");
            items = r.items(base);
        } catch (RuntimeException e) {
            return Optional.of("its requires: block is not usable: " + e.getMessage());
        }
        if (items.isEmpty()) {
            return Optional.empty();
        }
        Approvals.Status s = approvals.request("connector:" + name, items, by);
        return s.approved() ? Optional.empty() : Optional.of(s.words());
    }

    // ------------------------------------------------------------------------------------------------------------ the function catalogue

    /** The one function catalogue (engine API 0.1.6, specification 19.8): the packs' Python functions and the engines' declared functions. */
    @Bean
    public com.ash.drishtiplatform.framework.compute.functions.PythonFunctions pythonFunctions(ComputeService compute, ComputeSettings settings) {
        return new com.ash.drishtiplatform.framework.compute.functions.PythonFunctions(compute, settings.root());
    }

    @Bean
    public com.ash.drishtiplatform.framework.compute.functions.FunctionCatalogue functionCatalogue(com.ash.drishtiplatform.framework.compute.functions.PythonFunctions python,
            com.ash.drishtiplatform.framework.server.security.Entitlements entitlements, ObjectProvider<AuditLog> audit,
            com.ash.drishtiplatform.framework.packs.PackRegistry packs, ObjectProvider<com.ash.drishtiplatform.framework.enginehost.EngineHost> engines,
            com.ash.drishtiplatform.framework.common.Scope scope, ObjectProvider<com.ash.drishtiplatform.framework.compute.functions.WebGet> web) {
        AuditLog log = audit.getIfAvailable();
        PackFunctionsWiring wiring = new PackFunctionsWiring(packs, python);
        com.ash.drishtiplatform.framework.compute.functions.FunctionGate gate = new FunctionsGate(new FunctionsGate.Rules(entitlements::isAdmin,
                entitlements::holds, entitlements::mayPack, ref -> python.list().stream().anyMatch(x -> x.ref().equals(ref)), wiring::people),
                log == null ? null : log::record);
        com.ash.drishtiplatform.framework.compute.functions.FunctionCatalogue catalogue = new com.ash.drishtiplatform.framework.compute.functions.FunctionCatalogue(gate);
        python.catalogue(catalogue);
        catalogue.add(wiring);
        com.ash.drishtiplatform.framework.compute.functions.WebGet broker = web.getIfAvailable();
        if (broker != null) {
            catalogue.add(broker);                                     // host/web-get@1: the live lookup's one way out (LookupConfiguration)
        }
        com.ash.drishtiplatform.framework.enginehost.EngineHost host = engines.getIfAvailable();
        if (host != null) {
            catalogue.add(EngineFunctionsSource.of(host));
            host.functions(h -> catalogue.forEngine(h.id(), id -> h.viewerOf(id).map(v -> new com.ash.drishtiplatform.framework.compute.ComputeRequest.Viewer(
                    v.actor(), List.copyOf(v.roles()), ""))));
        }
        // the registration is process-wide (DrishtiRachana keeps its providers in a static list): it leaves with the context, or every closed context stays reachable through it
        scope.hold(com.ash.drishtiplatform.framework.server.modules.host.RachanaFunctions.registerPlatform("core", new CallFunction(catalogue)));
        return catalogue;
    }

    /** What Admin → Compute shows of the functions, and its two actions. */
    @Bean
    public com.ash.drishtiplatform.framework.compute.functions.FunctionsAdmin functionsAdmin(com.ash.drishtiplatform.framework.compute.functions.FunctionCatalogue catalogue,
            com.ash.drishtiplatform.framework.compute.functions.PythonFunctions python) {
        return new com.ash.drishtiplatform.framework.compute.functions.FunctionsAdmin(catalogue, python);
    }

    /** The health figure {@code functions}: a pack's functions that are off make Health DEGRADED (compute off is not a fault). */
    @Bean
    public com.ash.drishtiplatform.framework.compute.functions.FunctionsHealth functionsHealth(com.ash.drishtiplatform.framework.compute.functions.FunctionCatalogue catalogue,
            ComputeService compute) {
        return new com.ash.drishtiplatform.framework.compute.functions.FunctionsHealth(catalogue, compute, Clock.systemUTC());
    }

    /** The frame service (Polars in the {@code frames} pool, or the Java engine): started once compute has started; holds no per-user state. */
    @Bean(initMethod = "start")
    public com.ash.drishtiplatform.framework.compute.frames.FrameService computeFrameService(ComputeService compute) {
        return new com.ash.drishtiplatform.framework.compute.frames.FrameService(compute);
    }

    /** The host's frames for engines (engine API 0.1.11, specification 19.9): every engine's {@code context.frames()} runs through the frame service. */
    @Bean
    public com.ash.drishtiplatform.framework.compute.frames.EngineFrames engineFrames(com.ash.drishtiplatform.framework.compute.frames.FrameService frames,
            ComputeService compute, ObjectProvider<AuditLog> audit, ObjectProvider<com.ash.drishtiplatform.framework.enginehost.EngineHost> engines) {
        AuditLog log = audit.getIfAvailable();
        com.ash.drishtiplatform.framework.compute.frames.EngineFrames out = new com.ash.drishtiplatform.framework.compute.frames.EngineFrames(frames, compute,
                log == null ? null : log::record);
        com.ash.drishtiplatform.framework.enginehost.EngineHost host = engines.getIfAvailable();
        if (host != null) {
            host.frames(h -> out.forEngine(h.id(), id -> h.viewerOf(id).map(v -> new com.ash.drishtiplatform.framework.compute.ComputeRequest.Viewer(
                    v.actor(), List.copyOf(v.roles()), ""))));
        }
        return out;
    }

    /** Table steps over the Data Protocol (PROTOCOL 6.7): the live tables' protocol host runs a query's {@code frame} through the frame service for the caller. */
    @Bean
    public com.ash.drishtiplatform.framework.server.live.FrameQuery frameQuery(com.ash.drishtiplatform.framework.compute.frames.FrameService frames,
            ObjectProvider<AuditLog> audit) {
        AuditLog log = audit.getIfAvailable();
        return new com.ash.drishtiplatform.framework.server.live.FrameQuery(frames, log == null ? null : log::record,
                com.ash.drishtiplatform.framework.server.live.FrameQuery.Limits.DEFAULTS);
    }

    /** The health figure {@code frames}: a missing or failing Polars makes Health DEGRADED when compute is on and the setting is not java. */
    @Bean
    public com.ash.drishtiplatform.framework.compute.frames.FramesHealth framesHealth(com.ash.drishtiplatform.framework.compute.frames.FrameService frames,
            ComputeService compute) {
        return new com.ash.drishtiplatform.framework.compute.frames.FramesHealth(frames, compute);
    }

    /** The owners the permission family {@code functions:} may name: the packs that declare functions and the engines that declare some. */
    @Bean
    public Object functionsPermissionFamily(com.ash.drishtiplatform.framework.server.security.RoleCatalog roles,
            com.ash.drishtiplatform.framework.compute.functions.FunctionCatalogue catalogue) {
        roles.registerFamily("functions:", () -> catalogue.list().stream().map(FunctionInfo::owner).collect(java.util.stream.Collectors.toSet()));
        return new Object();
    }
}
