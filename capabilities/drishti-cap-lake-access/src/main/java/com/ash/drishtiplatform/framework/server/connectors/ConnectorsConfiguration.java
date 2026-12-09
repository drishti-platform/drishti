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
package com.ash.drishtiplatform.framework.server.connectors;

import com.ash.drishtiplatform.framework.engine.source.ConnectionProbe;
import com.ash.drishtiplatform.framework.engine.source.SettingCatalogue;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.engine.source.SourcesProperties;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.packs.ConnectorFiles;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import java.nio.file.Path;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.ConfigurableEnvironment;

/** Admin &rarr; Connectors: the connector folder, the plugin settings catalogue, and the manager that applies file changes live. */
@Configuration(proxyBeanMethods = false)
public class ConnectorsConfiguration {

    @Bean
    public ConnectorFiles connectorFiles(SourcesProperties props, org.springframework.core.env.Environment env) {
        return new ConnectorFiles(Path.of(props.connectorsDir()), Path.of(env.getProperty("drishti.data.dir", com.ash.drishtiplatform.framework.common.support.Roots.data()), "connectors"));
    }

    @Bean
    public SettingCatalogue settingCatalogue(ConnectionProbe probe) {
        return new SettingCatalogue(probe.discovered());
    }

    @Bean
    public ConnectorFileDrift connectorFileDrift(ConnectorFiles files, ConnectorManager manager,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.net.DigestService> digests,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.net.RunCluster> cluster) {
        ConnectorFileDrift d = new ConnectorFileDrift(files, digests::getIfAvailable, cluster::getIfAvailable);
        manager.fileDrift(d);
        return d;
    }

    /** When the server is ready: the digest carries this node's connector files, for Admin, Health's comparison across nodes. */
    @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    public void publishConnectorFiles(org.springframework.boot.context.event.ApplicationReadyEvent e) {
        var ctx = e.getApplicationContext();
        ConnectorFileDrift drift = ctx.getBean(ConnectorFileDrift.class);
        ctx.getBeanProvider(com.ash.drishtiplatform.framework.server.net.DigestService.class).ifAvailable(d -> d.service(ConnectorFileDrift.SERVICE, drift::wire));
    }

    /** The connector edits an earlier release kept in the content store and this node never folded into files (its marker is absent). */
    static List<String> storeEdits(ConnectorFiles files, com.ash.drishtiplatform.framework.identity.content.ContentStore store) {
        if (java.nio.file.Files.exists(files.stateDir().resolve("overlay-folded.txt"))) {
            return List.of();                                   // folded by the earlier release on this node: nothing is left
        }
        try {
            return store.list("config/connectors/").stream().filter(k -> k.endsWith(".yaml"))
                    .map(k -> k.substring("config/connectors/".length(), k.length() - 5)).filter(n -> !n.contains("/")).sorted().toList();
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    @Bean(destroyMethod = "stopWatching")
    public ConnectorManager connectorManager(ConnectorFiles files, SourceRegistry registry, SourcesProperties props, PackRegistry packs,
            ConfigurableEnvironment env, SettingCatalogue catalogue, ConnectionProbe probe, AuditLog audit,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.identity.content.ContentStore> store,
            com.ash.drishtiplatform.framework.identity.SwitchLedger ledger, com.ash.drishtiplatform.framework.identity.OverrideStore overrides,
            org.springframework.beans.factory.ObjectProvider<WriteCheck> writeCheck) {
        // Test connection: the dates listed per kind and the wait for a source (drishti.packs.deploy.probe-dates and probe-timeout-seconds)
        ConnectorManager m = new ConnectorManager(files, overrides, registry, props, packs, env, catalogue, probe,
                env.getProperty("drishti.packs.deploy.probe-dates", Integer.class, 3), env.getProperty("drishti.packs.deploy.probe-timeout-seconds", Integer.class, 30));
        m.writeCheck(writeCheck.getIfAvailable());
        // the connector switches are switch-ledger entries (i9b lane C): one learned from a peer, or written by another server on a shared
        // database, is applied here at once; a change made here is applied by the change itself
        m.switchboard(com.ash.drishtiplatform.framework.server.switches.Switchboard.of(ledger, com.ash.drishtiplatform.framework.server.net.NodeKey.of(env)));
        ledger.onChange(moved -> moved.stream().filter(e -> com.ash.drishtiplatform.framework.identity.SwitchLedger.CONNECTOR.equals(e.scope()) && !e.node().equals(ledger.node()))
                .map(com.ash.drishtiplatform.framework.identity.SwitchLedger.Entry::name).distinct().forEach(m::switched));
        // an Admin edit learned from a peer (or written by another server on a shared database) is applied here at once, like a switch
        overrides.onChange(moved -> {
            if (moved.stream().anyMatch(d -> com.ash.drishtiplatform.framework.identity.OverrideStore.CONNECTOR.equals(d.scope()) && !d.node().equals(ledger.node()))) {
                m.scan();
            }
        });
        // the server writes no connector file at start (KERNEL_AND_MODULES.md section 18.5): an edit an earlier release kept in the content
        // store is not applied; Health lists it, to be saved in Admin -> Connectors
        store.stream().findFirst().ifPresent(s -> m.storeLeftovers(storeEdits(files, s)));
        m.startWatching();
        return m;
    }
}
