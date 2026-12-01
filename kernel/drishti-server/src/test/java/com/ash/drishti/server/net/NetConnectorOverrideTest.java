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
package com.ash.drishti.server.net;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishti.testkit.ExpectedRed;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Item 17 across Drishti*net (review section 5: "one text for the cluster", O3): a connector edited in Admin on node a is served by node b
 * after one gossip round, and by a again after a restart, with no connector file written on either node. Two real servers in one JVM, each
 * with its own identity database (the gossip carries the override, as it carries the switches). RED until CONN-OVERRIDE (B5): today the edit
 * is a file of node a's connectors folder, and nothing carries it to b.
 */
class NetConnectorOverrideTest {

    static NetNodes cluster;
    static int[] p = NetNodes.PORTS;
    static Path root;

    @BeforeAll
    static void start() throws Exception {
        root = com.ash.drishti.server.TestRun.root().resolve(Path.of("net-it", "override-" + System.nanoTime()));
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

    /** The status and body of a GET on a node; never throws (a node that is down answers "unreachable"), so a wait can poll it. */
    static String get(String node, String path) {
        try {
            var r = cluster.call("GET", cluster.node(node).url() + path, null, "X-Drishti-User", "net-admin");
            return r.statusCode() + " " + r.body();
        } catch (Exception e) {
            return "unreachable " + e;
        }
    }

    static List<String> files(String node) throws Exception {
        Path dir = root.resolve(node);
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> s = Files.walk(dir)) {
            return s.filter(Files::isRegularFile).map(x -> dir.relativize(x).toString()).filter(n -> n.contains("net-docs") && !n.startsWith("identity")).toList();
        }
    }

    @ExpectedRed(blocker = "B5", because = "an Admin connector edit is a file on one node: no override row exists to gossip, and a restart reads the file")
    @Test
    void anEditOnOneNodeIsServedByTheOtherAfterAGossipRoundAndSurvivesARestart() throws Exception {
        Path data = Files.createDirectories(root.resolve("data-net-docs").resolve("2026-10-05"));
        Files.writeString(data.resolve("item.jsonl"), "{\"id\":\"A\"}\n");
        String body = "{\"plugin\":\"file\",\"kinds\":[\"item\"],\"description\":\"net override\",\"settings\":{\"root\":\""
                + root.resolve("data-net-docs").toString().replace("\\", "\\\\") + "\",\"lookback-days\":\"7\"}}";
        var put = cluster.call("PUT", cluster.node("a").url() + "/api/v1/admin/connectors/net-docs", body, "X-Drishti-User", "net-admin",
                "Content-Type", "application/json");
        assertThat(put.statusCode()).as(put.body()).isEqualTo(200);
        assertThat(NetNodes.await(15_000, () -> get("b", "/api/v1/admin/connectors/net-docs").startsWith("200") && get("b", "/api/v1/admin/connectors/net-docs").contains("net override")))
                .as("b serves the edited connector after a gossip round: " + get("b", "/api/v1/admin/connectors/net-docs")).isTrue();
        assertThat(files("a")).as("no connector file on a, no history").isEmpty();
        assertThat(files("b")).as("no connector file on b").isEmpty();

        cluster.stop("b");
        cluster.start("b", p[1]);
        assertThat(NetNodes.await(15_000, () -> get("b", "/api/v1/admin/connectors/net-docs").startsWith("200")))
                .as("b keeps the edit across a restart (it is in its database): " + get("b", "/api/v1/admin/connectors/net-docs")).isTrue();
        assertThat(get("b", "/api/v1/admin/connectors/net-docs")).contains("net override").contains("\"7\"");
        assertThat(files("b")).isEmpty();
    }
}
