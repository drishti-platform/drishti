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
package com.ash.drishtiplatform.framework.server.placement;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.module.runtime.placement.ModuleParts;
import com.ash.drishtiplatform.framework.module.runtime.placement.PartClass;
import com.ash.drishtiplatform.framework.server.data.ArrowIpcWriter;
import com.ash.drishtiplatform.framework.server.net.NetNodes;
import com.ash.drishtiplatform.framework.server.net.NetService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Module placement on a three-node test cluster (KERNEL_AND_MODULES.md section 4.11.9): nothing placed runs nowhere; a plan is refused
 * when heavy work would go everywhere, applied only by a second administrator, refused when the cluster changed, and reaches every member
 * without a restart; heavy requests through every node compute only on the placed node; the singleton owner is agreed and fails over only
 * inside its placement; with no placed node up the part is unavailable, never run elsewhere. Today's in-process modules stay on every node.
 */
@Tag("kernel")
class PlacementClusterTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static NetNodes cluster;
    static final int[] P = NetNodes.PORTS;

    /** The sample module's compute endpoint, on every node: it counts what it ran. */
    @RestController
    public static class SampleCompute {
        final AtomicInteger ran = new AtomicInteger();
        final NetService net;

        public SampleCompute(NetService net) {
            this.net = net;
        }

        @GetMapping("/api/v1/sample/compute/{x}")
        public Map<String, Object> compute(@PathVariable String x) {
            ran.incrementAndGet();
            return Map.of("ranOn", net.nodeId(), "x", x);
        }

        /** A table answer as an Arrow stream (binary: not UTF-8), the same bytes on every node; answered only to {@code Accept: arrow}. */
        @GetMapping(value = "/api/v1/sample/compute/table/{n}", produces = ArrowIpcWriter.ARROW)
        public byte[] table(@PathVariable int n) {
            return arrowTable(n);
        }

        /** The same table streamed batch by batch (chunked, no Content-Length), as every Arrow answer of the server is sent. */
        @GetMapping(value = "/api/v1/sample/compute/streamed/{n}")
        public org.springframework.http.ResponseEntity<Object> streamed(@PathVariable int n) {
            return org.springframework.http.ResponseEntity.ok().contentType(org.springframework.http.MediaType.parseMediaType(ArrowIpcWriter.ARROW))
                    .header("Cache-Control", "no-store").header("Vary", "Accept").body(ArrowIpcWriter.stream(columns(n), n));
        }

        /** A streamed answer that fails in its second batch (a cell of the wrong type at row 70,000): broken off, never ended. */
        @GetMapping(value = "/api/v1/sample/compute/broken")
        public org.springframework.http.ResponseEntity<Object> broken() {
            Object[] bad = new Object[70_001];
            java.util.Arrays.fill(bad, "ok");
            bad[70_000] = 42L;
            return org.springframework.http.ResponseEntity.ok().contentType(org.springframework.http.MediaType.parseMediaType(ArrowIpcWriter.ARROW))
                    .body(ArrowIpcWriter.stream(List.of(new ArrowIpcWriter.Column("x", ArrowIpcWriter.Kind.TEXT, bad)), bad.length));
        }
    }

    static byte[] arrowTable(int n) {
        return ArrowIpcWriter.write(columns(n), n);
    }

    static List<ArrowIpcWriter.Column> columns(int n) {
        Object[] desk = new Object[n];
        Object[] pnl = new Object[n];
        for (int i = 0; i < n; i++) {
            desk[i] = i % 3 == 0 ? null : "DESK-" + (i % 7);
            pnl[i] = i % 5 == 0 ? null : -1.0e9 + i * 0.37;
        }
        return List.of(new ArrowIpcWriter.Column("desk", ArrowIpcWriter.Kind.TEXT, desk), new ArrowIpcWriter.Column("pnl", ArrowIpcWriter.Kind.FLOAT64, pnl));
    }

    /** A GET read as bytes (an Arrow answer), as a browser asks for it. */
    static HttpResponse<byte[]> bytes(String node, String path, String accept) throws Exception {
        return bytes(node, path, accept, java.net.http.HttpClient.Version.HTTP_2);
    }

    /** As {@link #bytes(String, String, String)}, over HTTP/1.1 or HTTP/2 ({@code h2c}: the server's port speaks both). */
    static HttpResponse<byte[]> bytes(String node, String path, String accept, java.net.http.HttpClient.Version version) throws Exception {
        return java.net.http.HttpClient.newBuilder().version(version).build().send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(cluster.node(node).url() + path))
                .header("X-Drishti-User", "reader").header("Accept", accept).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    static final ModuleParts SAMPLE = ModuleParts.of("sample", "1.0.0", "sample", List.of(
            new ModuleParts.Part("api", PartClass.LIGHT, 0, List.of()), new ModuleParts.Part("compute", PartClass.HEAVY, 1024, List.of("compute")),
            new ModuleParts.Part("feeds", PartClass.FEED, 0, List.of("feeds"))));

    @BeforeAll
    static void start() throws Exception {
        Path root = com.ash.drishtiplatform.framework.server.TestRun.root().resolve(Path.of("net-it", "placement-" + System.nanoTime()));
        NetNodes.folder(root.resolve("a/net"), P[0], List.of("web"), List.of(), List.of());
        NetNodes.folder(root.resolve("b/net"), P[1], List.of("heavy", "web"), List.of(), List.of(P[0]));
        NetNodes.folder(root.resolve("c/net"), P[2], List.of(), List.of(), List.of(P[0]));
        java.nio.file.Files.writeString(root.resolve("c/net/routing.yaml"), "peer-protocol: http1\n");   // a forwards to b over HTTP/2, c over HTTP/1.1
        cluster = new NetNodes(root);
        for (int i = 0; i < 3; i++) {
            cluster.start(String.valueOf((char) ('a' + i)), P[i], List.of(SampleCompute.class), "--drishti.placement.refresh-seconds=1");
        }
        assertThat(NetNodes.await(30_000, () -> List.of("a", "b", "c").stream().allMatch(n -> alive(n) == 2))).as("three members").isTrue();
        List.of("a", "b", "c").forEach(n -> placement(n).declare(SAMPLE));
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

    static PlacementService placement(String node) {
        return cluster.node(node).bean(PlacementService.class);
    }

    static String id(String node) {
        return cluster.node(node).net().nodeId();
    }

    static HttpResponse<String> call(String node, String method, String path, Object body, String user) throws Exception {
        return cluster.call(method, cluster.node(node).url() + path, body == null ? null : JSON.writeValueAsString(body), "X-Drishti-User", user);
    }

    static String owner(String node, String part) {
        return placement(node).matrix().part("sample", part).orElseThrow().owner();
    }

    static boolean call503(String node) {
        try {
            HttpResponse<String> r = call(node, "GET", "/api/v1/sample/compute/9", null, "reader");
            return r.statusCode() == 503 && r.body().contains("DRS-1032") && r.body().contains("unavailable");
        } catch (Exception e) {
            return false;
        }
    }

    @Test
    void placementHonouredHeavyWorkStaysPutAndTheSingletonFailsOverInsideItsPlacement() throws Exception {
        // no all-nodes default: nothing placed runs nowhere, and the matrix says so
        JsonNode m = JSON.readTree(call("a", "GET", "/api/v1/admin/cluster/modules", null, "admin-one").body());
        assertThat(m.path("problems").toString()).contains("sample is not placed");
        assertThat(m.path("parts").findValues("status").stream().map(JsonNode::asText)).contains("not-placed");
        assertThat(m.path("nodes")).hasSize(3);
        HttpResponse<String> nowhere = call("c", "GET", "/api/v1/sample/compute/1", null, "reader");
        assertThat(nowhere.statusCode()).isEqualTo(503);
        assertThat(nowhere.body()).contains("DRS-1032");
        // today's in-process modules: on every node
        if (m.path("parts").findValues("status").stream().anyMatch(s -> s.asText().equals("in-process"))) {
            assertThat(m.path("parts").findParents("status").stream().filter(r -> r.path("status").asText().equals("in-process"))
                    .allMatch(r -> r.path("placed").size() == 3)).isTrue();
        }

        // heavy work on every node is refused without allow-all
        HttpResponse<String> wide = call("a", "POST", "/api/v1/admin/cluster/placement/plans",
                Map.of("placement", "modules: { sample: { parts: { compute: { roles: [all] } } } }", "reason", "too wide"), "admin-one");
        assertThat(wide.statusCode()).isEqualTo(422);
        assertThat(wide.body()).contains("DRS-1030", "allow-all");

        // plan, four eyes, apply: every member has it within seconds, no restart
        String yaml = "modules:\n  sample:\n    parts:\n      api: { roles: [web] }\n      compute: { roles: [heavy], max-nodes: 1 }\n"
                + "      feeds: { nodes: [" + id("a") + ", " + id("c") + "] }\n";
        JsonNode plan = JSON.readTree(call("a", "POST", "/api/v1/admin/cluster/placement/plans", Map.of("placement", yaml, "reason", "first placement"),
                "admin-one").body());
        String pid = plan.path("id").asText();
        assertThat(plan.path("state").asText()).isEqualTo("proposed");
        HttpResponse<String> self = call("a", "POST", "/api/v1/admin/cluster/placement/plans/" + pid + "/apply", Map.of(), "admin-one");
        assertThat(self.statusCode()).isEqualTo(403);
        assertThat(self.body()).contains("DRS-2007");
        assertThat(call("a", "POST", "/api/v1/admin/cluster/placement/plans/" + pid + "/apply", Map.of("comment", "ok"), "admin-two").statusCode())
                .isEqualTo(200);
        assertThat(NetNodes.await(15_000, () -> List.of("a", "b", "c").stream().allMatch(n -> placement(n).current().version() == 1)))
                .as("every member adopts version 1").isTrue();

        // heavy requests through each node compute on b only; a and c forward, never compute
        for (String via : List.of("a", "b", "c")) {
            for (int i = 0; i < 5; i++) {
                HttpResponse<String> r = call(via, "GET", "/api/v1/sample/compute/" + i, null, "reader");
                assertThat(r.statusCode()).as(via + ": " + r.body()).isEqualTo(200);
                assertThat(JSON.readTree(r.body()).path("ranOn").asText()).isEqualTo(id("b"));
                assertThat(r.headers().firstValue(PlacementGuardFilter.HEADER)).contains(id("b"));
            }
        }
        assertThat(cluster.node("b").bean(SampleCompute.class).ran.get()).isEqualTo(15);

        // an Arrow answer forwarded through a and c is byte for byte the answer b gives directly, with its content type
        HttpResponse<byte[]> direct = bytes("b", "/api/v1/sample/compute/table/70000", ArrowIpcWriter.ARROW);
        assertThat(direct.statusCode()).isEqualTo(200);
        assertThat(direct.body()).isEqualTo(arrowTable(70_000));
        assertThat(ArrowIpcWriter.complete(direct.body())).as("a whole stream").isTrue();
        for (String via : List.of("a", "c")) {
            HttpResponse<byte[]> f = bytes(via, "/api/v1/sample/compute/table/70000", ArrowIpcWriter.ARROW);
            assertThat(f.statusCode()).as(via).isEqualTo(200);
            assertThat(f.headers().firstValue("Content-Type")).as(via).hasValueSatisfying(t -> assertThat(t).startsWith(ArrowIpcWriter.ARROW));
            assertThat(f.headers().firstValue(PlacementGuardFilter.HEADER)).contains(id("b"));
            assertThat(f.body()).as(via + ": forwarded bytes equal the direct answer").isEqualTo(direct.body());
        }
        // a streamed answer (chunked, two batches) forwarded: the same bytes, its own headers
        HttpResponse<byte[]> streamed = bytes("b", "/api/v1/sample/compute/streamed/70000", ArrowIpcWriter.ARROW);
        assertThat(streamed.statusCode()).isEqualTo(200);
        assertThat(streamed.headers().firstValue("Content-Length")).isEmpty();
        assertThat(streamed.body()).isEqualTo(arrowTable(70_000));
        assertThat(ArrowIpcWriter.complete(streamed.body())).isTrue();
        for (String via : List.of("a", "c")) {
            HttpResponse<byte[]> f = bytes(via, "/api/v1/sample/compute/streamed/70000", ArrowIpcWriter.ARROW);
            assertThat(f.body()).as(via).isEqualTo(streamed.body());
            assertThat(f.headers().firstValue("Cache-Control")).as(via).contains("no-store");
            // Vary names header fields, compared without case (the container may merge and lower-case the names, as with its accept-encoding)
            assertThat(java.util.Arrays.stream(String.join(",", f.headers().allValues("Vary")).split(",")).map(v -> v.trim().toLowerCase(java.util.Locale.ROOT)))
                    .as(via).contains("accept");
        }
        // a zero-row answer is a whole stream too, forwarded byte for byte
        HttpResponse<byte[]> none = bytes("b", "/api/v1/sample/compute/table/0", ArrowIpcWriter.ARROW);
        assertThat(none.statusCode()).isEqualTo(200);
        assertThat(ArrowIpcWriter.complete(none.body())).isTrue();
        for (String via : List.of("a", "c")) {
            assertThat(bytes(via, "/api/v1/sample/compute/table/0", ArrowIpcWriter.ARROW).body()).as(via).isEqualTo(none.body());
        }
        // an answer that fails half way has no end-of-stream marker: asked directly the caller gets an error (HTTP/1.1 breaks the chunked body off)
        // or a body that is not whole (HTTP/2 ends the stream cleanly), never a valid shorter table
        for (java.net.http.HttpClient.Version v : java.net.http.HttpClient.Version.values()) {
            try {
                HttpResponse<byte[]> cut = bytes("b", "/api/v1/sample/compute/broken", ArrowIpcWriter.ARROW, v);
                assertThat(ArrowIpcWriter.complete(cut.body())).as(v + ": the body of a broken answer is not whole").isFalse();
            } catch (java.io.IOException e) {
                // broken off: the caller is told
            }
        }
        // forwarded, through a (peers over HTTP/2) and c (peers over HTTP/1.1): 503 DRS-1032 in words, where it ran, and no Arrow byte
        for (String via : List.of("a", "c")) {
            HttpResponse<byte[]> brokenVia = bytes(via, "/api/v1/sample/compute/broken", ArrowIpcWriter.ARROW);
            String text = new String(brokenVia.body(), java.nio.charset.StandardCharsets.UTF_8);
            assertThat(brokenVia.statusCode()).as(via + ": " + text).isEqualTo(503);
            assertThat(brokenVia.headers().firstValue("Content-Type")).as(via).hasValueSatisfying(t -> assertThat(t).contains("json"));
            assertThat(JSON.readTree(text).path("code").asText()).as(via).isEqualTo("DRS-1032");
            assertThat(brokenVia.headers().firstValue(PlacementGuardFilter.HEADER)).as(via).contains(id("b"));
        }
        assertThat(cluster.node("a").bean(SampleCompute.class).ran.get()).isZero();
        assertThat(cluster.node("c").bean(SampleCompute.class).ran.get()).isZero();

        // the matrix through the API: c holds neither the API nor the compute of sample
        JsonNode after = JSON.readTree(call("c", "GET", "/api/v1/admin/cluster/modules", null, "admin-one").body());
        assertThat(after.path("parts").findParents("part").stream().filter(r -> r.path("module").asText().equals("sample") && !r.path("part").asText().equals("feeds"))
                .allMatch(r -> r.path("cells").path(id("c")).asText().equals("NOT_PLACED"))).isTrue();

        // one singleton owner, agreed by every node: the first live placed node by name
        String first = id("a").compareTo(id("c")) < 0 ? "a" : "c";
        String second = first.equals("a") ? "c" : "a";
        assertThat(List.of("a", "b", "c").stream().map(n -> owner(n, "feeds")).distinct().toList()).containsExactly(id(first));

        // a plan computed before the cluster changed is refused
        String stale = JSON.readTree(call("a", "POST", "/api/v1/admin/cluster/placement/plans", Map.of("placement", yaml, "reason", "again"),
                "admin-one").body()).path("id").asText();
        placement("a").declare(ModuleParts.of("other", "0.1.0", "other", List.of(new ModuleParts.Part("api", PartClass.LIGHT, 0, List.of()))));
        HttpResponse<String> refused = call("a", "POST", "/api/v1/admin/cluster/placement/plans/" + stale + "/apply", Map.of(), "admin-two");
        assertThat(refused.statusCode()).isEqualTo(409);
        assertThat(refused.body()).contains("DRS-1031");
        placement("a").forget("other");

        // a plan nobody applies is closed: only its proposer withdraws it, a second administrator rejects it; a closed plan is never applied
        String pl = "/api/v1/admin/cluster/placement/plans/";
        String toWithdraw = JSON.readTree(call("a", "POST", "/api/v1/admin/cluster/placement/plans", Map.of("placement", yaml, "reason", "to withdraw"), "admin-one").body()).path("id").asText();
        String toReject = JSON.readTree(call("a", "POST", "/api/v1/admin/cluster/placement/plans", Map.of("placement", yaml, "reason", "to reject"), "admin-one").body()).path("id").asText();
        HttpResponse<String> notYours = call("a", "POST", pl + toWithdraw + "/withdraw", null, "admin-two");
        assertThat(notYours.statusCode()).isEqualTo(403);
        assertThat(notYours.body()).contains("DRS-2007");
        assertThat(call("a", "POST", pl + toReject + "/reject", Map.of("comment", "no"), "admin-one").statusCode()).as("its proposer withdraws, never rejects").isEqualTo(403);
        JsonNode withdrawn = JSON.readTree(call("a", "POST", pl + toWithdraw + "/withdraw", null, "admin-one").body());
        assertThat(withdrawn.path("state").asText()).isEqualTo("withdrawn");
        JsonNode rejected = JSON.readTree(call("a", "POST", pl + toReject + "/reject", Map.of("comment", "not this week"), "admin-two").body());
        assertThat(rejected.path("state").asText()).isEqualTo("rejected");
        assertThat(rejected.path("comment").asText()).isEqualTo("not this week");
        HttpResponse<String> again = call("a", "POST", pl + toWithdraw + "/withdraw", null, "admin-one");
        assertThat(again.statusCode()).isEqualTo(409);
        assertThat(again.body()).contains("DRS-2006");
        assertThat(call("a", "POST", pl + toReject + "/apply", Map.of(), "admin-two").statusCode()).as("a rejected plan is not applied").isGreaterThanOrEqualTo(400);
        assertThat(call("a", "POST", pl + "no-such-plan/reject", null, "admin-two").statusCode()).isEqualTo(404);
        assertThat(call("a", "GET", "/api/v1/admin/audit", null, "admin-one").body()).contains("placement-withdrawn", "placement-rejected");
        // reload reads the placement again from its file and answers the matrix
        JsonNode reloaded = JSON.readTree(call("a", "POST", "/api/v1/admin/cluster/placement/reload", null, "admin-one").body());
        assertThat(reloaded.path("parts").size()).isPositive().isEqualTo(JSON.readTree(call("a", "GET", "/api/v1/admin/cluster/modules", null, "admin-one").body()).path("parts").size());

        // the feeds owner stops: the other placed node takes over on every node, never b (up, but not placed)
        String next = id(second);
        cluster.stop(first);
        assertThat(NetNodes.await(20_000, () -> next.equals(owner(second, "feeds")) && next.equals(owner("b", "feeds"))))
                .as(second + " owns the feeds, as b and " + second + " agree").isTrue();
        // b stops too: compute is unavailable, never run on the node left
        cluster.stop("b");
        assertThat(NetNodes.await(20_000, () -> call503(second))).as("compute unavailable through " + second).isTrue();
        assertThat(cluster.node(second).bean(SampleCompute.class).ran.get()).isZero();
    }
}
