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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Item 8 of i9c across Drishti*net: a setting approved in Admin on node a is a row of {@code drishti_override} that node b serves after one
 * gossip round (the rows travel with the switches), b keeps it across a restart, a reset on b reaches a, and no {@code application.local.yaml}
 * is written on either node. Two real servers in one JVM, each with its own identity database.
 */
@Tag("kernel")
class NetSettingOverrideTest {

    static NetNodes cluster;
    static int[] p = NetNodes.PORTS;
    static Path root;
    static final String API = "/api/v1/admin/settings/proposals";

    @BeforeAll
    static void start() throws Exception {
        root = com.ash.drishtiplatform.framework.server.TestRun.root().resolve(Path.of("net-it", "setting-" + System.nanoTime()));
        NetNodes.folder(root.resolve("a/net"), p[0], List.of(), List.of(), List.of(p[1]));
        NetNodes.folder(root.resolve("b/net"), p[1], List.of(), List.of(), List.of(p[0]));
        cluster = new NetNodes(root);
        cluster.start("a", p[0]);
        cluster.start("b", p[1]);
        assertThat(NetNodes.await(15_000, () -> alive("a") == 1 && alive("b") == 1)).as("a and b see each other").isTrue();
    }

    @AfterAll
    static void stop() {
        if (cluster != null) {
            cluster.close();
        }
    }

    static long alive(String node) {
        return cluster.node(node).net().node().map(n -> n.table().alive().size()).orElse(0);
    }

    static String call(String method, String node, String path, String body, String user) {
        try {
            var r = body == null ? cluster.call(method, cluster.node(node).url() + path, null, "X-Drishti-User", user)
                    : cluster.call(method, cluster.node(node).url() + path, body, "X-Drishti-User", user, "Content-Type", "application/json");
            return r.statusCode() + " " + r.body();
        } catch (Exception e) {
            return "unreachable " + e;
        }
    }

    static String rows(String node) {
        return call("GET", node, API + "/overrides?area=console", null, "net-admin");
    }

    static List<String> localFiles() throws Exception {
        try (Stream<Path> s = Files.walk(root)) {
            return s.filter(Files::isRegularFile).map(x -> root.relativize(x).toString()).filter(n -> n.contains("application.local")).toList();
        }
    }

    @Test
    void anApprovedSettingIsServedByTheOtherNodeAfterAGossipRoundSurvivesARestartAndAResetTravelsToo() throws Exception {
        String made = call("POST", "a", API, "{\"key\":\"ui.net-sample\",\"area\":\"console\",\"value\":\"seven\",\"was\":\"\",\"reason\":\"cluster test\"}", "net-admin");
        assertThat(made).startsWith("200");
        String id = made.replaceAll("(?s).*\"id\":\"([^\"]+)\".*", "$1");
        assertThat(call("POST", "a", API + "/" + id + "/approve", "{}", "net-admin-2")).startsWith("200");
        assertThat(NetNodes.await(15_000, () -> rows("b").contains("ui.net-sample") && rows("b").contains("seven"))).as("b serves the row: " + rows("b")).isTrue();

        cluster.stop("b");
        cluster.start("b", p[1]);
        assertThat(NetNodes.await(15_000, () -> rows("b").contains("seven"))).as("b keeps the row across a restart: " + rows("b")).isTrue();

        String reset = call("POST", "b", API + "/overrides/reset", "{\"area\":\"console\",\"key\":\"ui.net-sample\",\"reason\":\"cluster test\"}", "net-admin");
        assertThat(reset).startsWith("200");
        assertThat(rows("b")).as("a reset is a proposal: still in force until a second administrator approves").contains("seven");
        String rid = reset.replaceAll("(?s).*\"id\":\"([^\"]+)\".*", "$1");
        assertThat(call("POST", "b", API + "/" + rid + "/approve", "{}", "net-admin-2")).startsWith("200");
        assertThat(NetNodes.await(15_000, () -> !rows("a").contains("ui.net-sample"))).as("a learns the reset: " + rows("a")).isTrue();
        assertThat(localFiles()).as("no application.local.yaml on either node").isEmpty();
    }
}
