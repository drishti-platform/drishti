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
 * Compute workers wiring (docs/guides/bi/README.md): reads {@code config/compute/compute.yaml} ({@code drishti.compute.file}) once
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
    public com.ash.drishtiplatform.framework.compute.functions.FunctionCatalogue functionCatalogue(ComputeService compute, ComputeSettings settings,
            com.ash.drishtiplatform.framework.server.security.Entitlements entitlements, ObjectProvider<AuditLog> audit,
            com.ash.drishtiplatform.framework.packs.PackRegistry packs, ObjectProvider<com.ash.drishtiplatform.framework.enginehost.EngineHost> engines) {
        AuditLog log = audit.getIfAvailable();
        com.ash.drishtiplatform.framework.compute.functions.PythonFunctions python = new com.ash.drishtiplatform.framework.compute.functions.PythonFunctions(
                compute, settings.root());
        PackFunctionsWiring wiring = new PackFunctionsWiring(packs, python);
        com.ash.drishtiplatform.framework.compute.functions.FunctionGate gate = new com.ash.drishtiplatform.framework.compute.functions.FunctionGate() {
            @Override
            public boolean may(com.ash.drishtiplatform.framework.compute.ComputeRequest.Viewer v, FunctionInfo f) {
                if (v.user().equals("pack:" + f.owner())) {
                    return true;                                    // a pack's own code
                }
                com.ash.drishtiplatform.api.kernel.security.Principal p = new com.ash.drishtiplatform.api.kernel.security.Principal(v.user(), v.roles(), null);
                if (wiring.kind().equals(kindOf(f, python))) {
                    return wiring.people(f.ref()) && entitlements.mayPack(p, f.owner()) && entitlements.holds(p, "functions:" + f.owner());
                }
                return entitlements.isAdmin(p) || entitlements.holds(p, "functions:" + f.owner());
            }

            @Override
            public void audit(com.ash.drishtiplatform.framework.compute.ComputeRequest.Viewer v, String ref, String outcome, long millis) {
                if (log != null) {
                    log.record(v.user(), "function-call", ref, outcome + " " + millis + " ms");
                }
            }
        };
        com.ash.drishtiplatform.framework.compute.functions.FunctionCatalogue catalogue = new com.ash.drishtiplatform.framework.compute.functions.FunctionCatalogue(gate);
        python.catalogue(catalogue);
        catalogue.add(wiring);
        com.ash.drishtiplatform.framework.enginehost.EngineHost host = engines.getIfAvailable();
        if (host != null) {
            catalogue.add(new EngineFunctionsSource(host));
            host.functions(h -> catalogue.forEngine(h.id(), id -> h.viewerOf(id).map(v -> new com.ash.drishtiplatform.framework.compute.ComputeRequest.Viewer(
                    v.actor(), List.copyOf(v.roles()), ""))));
        }
        com.ash.drishtiplatform.framework.rachana.DrishtiRachana.addFunctions("core", new CallFunction(catalogue));
        return catalogue;
    }

    private static String kindOf(FunctionInfo f, com.ash.drishtiplatform.framework.compute.functions.PythonFunctions python) {
        return python.list().stream().anyMatch(x -> x.ref().equals(f.ref())) ? "python" : "engine";
    }

    /** The owners the permission family {@code functions:} may name: the packs that declare functions and the engines that declare some. */
    @Bean
    public Object functionsPermissionFamily(com.ash.drishtiplatform.framework.server.security.RoleCatalog roles,
            com.ash.drishtiplatform.framework.compute.functions.FunctionCatalogue catalogue) {
        roles.registerFamily("functions:", () -> catalogue.list().stream().map(FunctionInfo::owner).collect(java.util.stream.Collectors.toSet()));
        return new Object();
    }
}
