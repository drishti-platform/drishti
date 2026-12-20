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

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A row rule on the nodes of a running cluster (KERNEL_AND_MODULES.md section 19.10): A and B have the pack, each in its own folder, C has no pack and lets
 * the others answer. A rule added, tightened and removed in the pack's file holds for the next request on every node that has read the file, also for a
 * person who asks through C, and no node starts again.
 */
@Tag("kernel")
class NetRowRulesClusterTest {

    private static final String SECRET = "a-test-token-secret-of-at-least-32-bytes";
    private static final TokenVerifier TOKENS = new TokenVerifier(SECRET, 30);
    private static final String ROLE = "\n  task-reader: { kinds: [task], raw: true%s }\n";
    /** VND-BRIGHT's. */
    private static final String HIDDEN = "TSK-1002";
    /** VND-ACME's. */
    private static final String SHOWN = "TSK-1005";
    private static final String RAW = "/api/v1/entities/task/%s/raw";
    private static final String PAGE = "/api/v1/views/task/%s";

    static NetNodes cluster;
    static Path root;
    static String manifest;
    static Set<Thread> before;

    @BeforeAll
    static void start() throws Exception {
        before = gossip();
        root = com.ash.drishtiplatform.framework.server.TestRun.root().resolve(Path.of("net-it", "row-rules-" + System.nanoTime()));
        Path from = Path.of(System.getProperty("lake.module.root")).resolve("src/test/resources/workplan/packs/workplan");
        for (String node : List.of("a", "b")) {
            try (Stream<Path> files = Files.walk(from)) {
                for (Path f : files.toList()) {
                    Path to = root.resolve(node).resolve("packs/workplan").resolve(from.relativize(f).toString());
                    if (Files.isDirectory(f)) {
                        Files.createDirectories(to);
                    } else {
                        Files.copy(f, to);
                    }
                }
            }
        }
        Files.createDirectories(root.resolve("c/packs"));
        manifest = Files.readString(from.resolve("pack.yaml"));
        assertThat(manifest).contains("\nroles:\n");
        rule("a", "");
        rule("b", "");
        int[] p = NetNodes.PORTS;
        NetNodes.folder(root.resolve("a/net"), p[0], List.of(), List.of(), List.of());
        NetNodes.folder(root.resolve("b/net"), p[1], List.of(), List.of(), List.of(p[0]));
        NetNodes.folder(root.resolve("c/net"), p[2], List.of(), List.of(), List.of(p[0]));
        cluster = new NetNodes(root);
        for (int i = 0; i < 3; i++) {
            String node = List.of("a", "b", "c").get(i);
            cluster.start(node, p[i], "--drishti.packs.dir=" + root.resolve(node).resolve("packs"), "--drishti.packs.extra-dirs=",
                    "--drishti.packs.enabled=" + ("c".equals(node) ? "" : "workplan"), "--drishti.packs.watch=poll", "--drishti.packs.poll=200ms",
                    "--drishti.packs.reload-debounce=100ms", "--drishti.security.enabled=true", "--drishti.security.secret=" + SECRET,
                    "--drishti.security.registered-users-only=false");
        }
        assertThat(NetNodes.await(15_000, () -> List.of("a", "b", "c").stream()
                .allMatch(n -> cluster.node(n).bean(com.ash.drishtiplatform.framework.server.net.DigestService.class).table().nodes().size() == 3))).as("three nodes").isTrue();
    }

    @AfterAll
    static void stop() throws InterruptedException {
        if (cluster != null) {
            cluster.close();
        }
        assertThat(NetNodes.await(20_000, () -> gossip().stream().noneMatch(t -> !before.contains(t)))).as("no thread of the three nodes is left: " + gossip()).isTrue();
    }

    private static Set<Thread> gossip() {
        return Thread.getAllStackTraces().keySet().stream().filter(t -> t.getName().startsWith("drishti-net-gossip")).collect(java.util.stream.Collectors.toSet());
    }

    /** The node's pack with this row rule in its role. */
    private static void rule(String node, String rows) throws IOException {
        Files.writeString(root.resolve(node).resolve("packs/workplan/pack.yaml"), manifest.replace("\nroles:\n", "\nroles:" + ROLE.formatted(rows)));
    }

    private static int status(String node, String path, String id) {
        try {
            var r = cluster.call("GET", cluster.node(node).url() + path.formatted(id), null, "Authorization", "Bearer " + TOKENS.mint("ann", List.of("task-reader"), 300));
            assertThat(r.statusCode() < 400 || !r.body().matches("(?s).*12,?500.*")).as("a refusal tells the hidden estimate: " + r.body()).isTrue();
            return r.statusCode();
        } catch (IOException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void until(String what, java.util.function.BooleanSupplier ok) throws InterruptedException {
        assertThat(NetNodes.await(15_000, ok)).as(what).isTrue();
    }

    /** What the node answers now: the page of the two tasks and the raw document of the one the first rule shows. */
    private static List<Integer> answers(String node) {
        return List.of(status(node, PAGE, SHOWN), status(node, PAGE, HIDDEN), status(node, RAW, SHOWN));
    }

    @Test
    void aRuleAddedTightenedAndRemovedHoldsOnEveryNodeWhileTheyRun() throws Exception {
        var started = List.of("a", "b", "c").stream().map(n -> cluster.node(n).ctx().getStartupDate()).toList();
        for (String n : List.of("a", "b", "c")) {
            until(n + " shows every task", () -> answers(n).equals(List.of(200, 200, 200)));
        }

        String acme = ", rows: { task: \"VENDOR = 'VND-ACME'\" }";
        rule("a", acme);
        until("added on a", () -> answers("a").equals(List.of(200, 404, 403)));
        assertThat(answers("b")).as("b reads its own folder: until the pack is there too, b answers by the rule it has").isEqualTo(List.of(200, 200, 200));
        rule("b", acme);
        until("added on b", () -> answers("b").equals(List.of(200, 404, 403)));
        until("asked through c", () -> answers("c").equals(List.of(200, 404, 403)));

        String none = ", rows: { task: \"VENDOR = 'VND-ACME' and TASK_ID = 'TSK-0'\" }";
        rule("a", none);
        rule("b", none);
        for (String n : List.of("a", "b", "c")) {
            until("tightened on " + n, () -> answers(n).equals(List.of(404, 404, 403)));
        }

        rule("a", "");
        rule("b", "");
        for (String n : List.of("a", "b", "c")) {
            until("removed on " + n, () -> answers(n).equals(List.of(200, 200, 200)));
        }
        assertThat(List.of("a", "b", "c").stream().map(n -> cluster.node(n).ctx().getStartupDate()).toList()).as("no node started again").isEqualTo(started);
    }
}
