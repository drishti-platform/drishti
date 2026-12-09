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
package com.ash.drishtiplatform.framework.server.net;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.identity.PreferenceStore;
import com.ash.drishtiplatform.framework.server.modules.ModuleActivation;
import com.ash.drishtiplatform.framework.server.modules.ModuleEvents;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * L4 of i9f MM07, beside {@link NetUserStateTest}: a person's module activation (the preference document {@code modules/activation}) made on
 * A is on B, B's stream of that person gets the {@code modules} event and nobody else's does; a reset travels; a node that joins is given it.
 * Preferences are per context, so real servers in one JVM may hold two of them (unlike the module set, one holder per JVM).
 */
@Tag("kernel")
@Timeout(value = 5, unit = TimeUnit.MINUTES)
class StateSyncModulesTest {

    static NetNodes cluster;
    static Path root;

    @BeforeAll
    static void start() throws Exception {
        root = com.ash.drishtiplatform.framework.server.TestRun.root().resolve(Path.of("net-it", "activation-" + System.nanoTime()));
        int[] p = NetNodes.PORTS;
        NetNodes.folder(root.resolve("a/net"), p[0], List.of(), List.of(), List.of());
        NetNodes.folder(root.resolve("b/net"), p[1], List.of(), List.of(), List.of(p[0]));
        NetNodes.folder(root.resolve("c/net"), p[2], List.of(), List.of(), List.of(p[1]));
        cluster = new NetNodes(root);
        cluster.start("a", p[0]);
        cluster.start("b", p[1]);
        assertThat(NetNodes.await(10_000, () -> cluster.node("a").net().node().orElseThrow().table().alive().size() == 1)).isTrue();
    }

    @AfterAll
    static void stop() {
        if (cluster != null) {
            cluster.close();
        }
    }

    @Test
    void anActivationMadeOnOneNodeIsOnTheOtherAndOnlyThatPersonsStreamHearsIt() throws Exception {
        assertThat(StateSync.NAMESPACES).contains(ModuleActivation.NS);
        List<ModuleEvents.Changed> heardOnB = new CopyOnWriteArrayList<>();
        AutoCloseable listening = cluster.node("b").bean(ModuleEvents.class).listen(o -> {
            if (o instanceof ModuleEvents.Changed c) {
                heardOnB.add(c);
            }
        });
        try {
            PreferenceStore onA = cluster.node("a").bean(PreferenceStore.class);
            PreferenceStore onB = cluster.node("b").bean(PreferenceStore.class);
            onA.put("rita", ModuleActivation.NS, ModuleActivation.NAME, new ObjectMapper().readTree("{\"on\":[],\"off\":[\"billing\"],\"version\":1}"));
            assertThat(NetNodes.await(3_000, () -> onB.get("rita", ModuleActivation.NS, ModuleActivation.NAME).isPresent())).as("the document travels").isTrue();
            assertThat(NetNodes.await(3_000, () -> heardOnB.stream().anyMatch(c -> "rita".equals(c.user())))).as("B's consoles hear it").isTrue();
            assertThat(heardOnB.stream().filter(c -> "rita".equals(c.user())).allMatch(c -> ModuleEvents.concerns(c, "rita") && !ModuleEvents.concerns(c, "sam")))
                    .as("only rita's stream carries it").isTrue();

            // a reset made on B travels back to A
            assertThat(cluster.node("b").bean(ModuleActivation.class).reset("root", "rita")).isTrue();
            assertThat(NetNodes.await(3_000, () -> onA.get("rita", ModuleActivation.NS, ModuleActivation.NAME).isEmpty())).as("a reset travels").isTrue();

            // a node that joins is given what it does not have
            onA.put("sam", ModuleActivation.NS, ModuleActivation.NAME, new ObjectMapper().readTree("{\"on\":[\"billing\"],\"off\":[],\"version\":1}"));
            cluster.start("c", NetNodes.PORTS[2]);
            PreferenceStore onC = cluster.node("c").bean(PreferenceStore.class);
            assertThat(NetNodes.await(8_000, () -> onC.get("sam", ModuleActivation.NS, ModuleActivation.NAME).isPresent())).isTrue();
        } finally {
            listening.close();
        }
    }
}
