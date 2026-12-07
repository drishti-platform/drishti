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
package com.ash.drishti.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishti.testkit.ModuleFaultDmod;
import com.ash.drishti.testkit.ModuleFixtures;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.Timeout;

/**
 * The cluster rollout of the module set over real JVMs (i9f MM07, KERNEL_AND_MODULES.md section 4.11.10): two lean nodes ({@code -Xmx512m},
 * the lean distribution whose base set is empty, features off, no engines), each with its own work, data folder and identity database, so a
 * document reaches the other node only by gossip; both read the one shared lake. The cluster is made by files, as an install has them
 * ({@link PackagedServer#startNode}). Module folders: each node's own {@code modules/}, one folder both name, and each node's added folder.
 * The fixture package is the {@code faultok} module of the packaged add test; another build of it is made by repacking it here.
 *
 * <p>Cases in order, each leaving the set as it found it: P1 an add of a package both nodes offer goes staged then loaded on both; P2 the access
 * rows are written once, by the node asked; P3 a node without the file holds the add as staged in words, and an add asked of that node once
 * the file is there goes; P4 a node with another build waits for the file, both hashes in the words, and a remove withdraws the staged add;
 * P5 a remove asked of the other node unloads everywhere, and a package in a node's added folder goes on that node only with the removed row;
 * P6 a node down during an add loads it when it comes back; P7 a node down during a remove unloads it when it comes back; P8 both sides of a
 * partition change one module: the newer change wins on both, the losing node's audit says so; P9 two administrators at once end with one
 * document and one set of rows on both nodes. Every case ends with both nodes level on the same set. The owner's ratchet: own-test-servers.txt
 * lists this class ({@code restart}); it runs alone as one heavy.sh job.
 */
@Tag("kernel")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@Timeout(value = 25, unit = TimeUnit.MINUTES)
class ModuleClusterRolloutTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("module-cluster-rollout");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String ID = ModuleFaultDmod.NEIGHBOUR;
    private static final String SECRET = "module-cluster-rollout-test-key-0123456789abcdef";
    private static final Duration BOUND = Duration.ofSeconds(90);

    static Path lake;
    static Path shared;
    static Path build;
    static Path other;
    static final Map<String, Integer> PORTS = new LinkedHashMap<>();
    static final Map<String, PackagedServer> NODES = new LinkedHashMap<>();
    static final List<String> HEAPS = new ArrayList<>();
    static long t0;

    @BeforeAll
    static void cluster() throws Exception {
        t0 = System.nanoTime();
        System.out.println("[module-cluster-rollout] start " + java.time.LocalTime.now() + "; load " + load() + "; " + memory());
        PackagedServer.deleteTree(FOLDER);
        lake = PackagedServer.sharedLake();
        shared = Files.createDirectories(FOLDER.resolve("shared-modules"));
        Path offered = Files.createDirectories(FOLDER.resolve("offered"));
        build = ModuleFaultDmod.build(offered).stream().filter(p -> p.getFileName().toString().startsWith(ID + "-")).findFirst().orElseThrow();
        other = repack(build, FOLDER.resolve("other"));
        PORTS.put("n1", PackagedServer.freePort());
        PORTS.put("n2", PackagedServer.freePort());
        start("n1");
        start("n2");
        awaitLevel();
    }

    @AfterAll
    static void stop() throws Exception {
        for (PackagedServer s : NODES.values()) {
            s.close();
        }
        System.out.println("[module-cluster-rollout] heap after a full collection per node (MB): " + HEAPS + "; the class took "
                + TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - t0) + " s; load " + load());
        PackagedServer.deleteTree(FOLDER);
    }

    // ---- the cases ------------------------------------------------------------------------------------------------------------------

    @Test
    @Order(1)
    void p1AnAddOfAPackageBothNodesOfferIsStagedThenLoadedOnBoth() throws Exception {
        Files.copy(build, shared.resolve(build.getFileName()), StandardCopyOption.REPLACE_EXISTING);
        JsonNode a = add("n1", Map.of("module", ID, "reason", "P1", "entitle", "admins"));
        assertThat(a.path("state").asText()).as(a.toString()).isEqualTo("active");
        awaitLoaded("n1", true);
        awaitLoaded("n2", true);
        awaitLevel();
        assertThat(fingerprints()).as("the same set on both nodes").hasSize(1);
        assertThat(node("n2").get("/api/v1/admin/health").toString()).as("n2's Health shows its follower").contains("\"follow\"").contains("\"passes\"");
    }

    @Test
    @Order(2)
    void p2TheAccessRowsAreWrittenOnceByTheNodeAsked() throws Exception {
        assertThat(audit("n1", "module-deny")).as("n1 wrote the access row of the add (administrators only)").isNotEmpty();
        assertThat(audit("n2", "module-deny")).as("n2, a follower, wrote no access row").isEmpty();
        assertThat(audit("n2", "module-add")).as("nor an audit line of the change").isEmpty();
        awaitTrue(() -> access("n2").path("rows").asBoolean(false), "n2 holds the row");
        assertThat(access("n2").path("everyone").asBoolean()).as("role:* off on n2 too").isFalse();
        remove("n1", ID, "P2 cleans up");
        awaitLoaded("n1", false);
        awaitLoaded("n2", false);
        Files.delete(shared.resolve(build.getFileName()));
        awaitLevel();
    }

    @Test
    @Order(3)
    void p3ANodeWithoutTheFileHoldsTheAddAsStagedAndAnAddAskedOfItGoesOnceTheFileIsThere() throws Exception {
        Path own1 = node("n1").work().resolve("modules").resolve(build.getFileName());
        Files.copy(build, own1, StandardCopyOption.REPLACE_EXISTING);
        awaitTrue(() -> available("n1").contains(ID), "n1 offers it");
        JsonNode a = add("n1", Map.of("module", ID, "reason", "P3", "entitle", "everyone"));
        assertThat(a.path("state").asText()).as(a.toString()).isEqualTo("staged");
        assertThat(a.path("message").asText()).startsWith(ID + " 1.0.0 is staged, not loaded anywhere.")
                .contains("n2 is waiting for the file (content hash ").contains("copy the package into one of its module folders, then run module add "
                        + ID + " again");
        assertThat(loaded("n1")).as("staged loads nothing").isFalse();
        Path own2 = node("n2").work().resolve("modules").resolve(build.getFileName());
        Files.copy(build, own2, StandardCopyOption.REPLACE_EXISTING);
        JsonNode go = add("n2", Map.of("module", ID, "reason", "P3 again"));
        assertThat(go.path("state").asText()).as(go.toString()).isEqualTo("active");
        awaitLoaded("n1", true);
        awaitLoaded("n2", true);
        awaitLevel();
        remove("n2", ID, "P3 cleans up");
        awaitLoaded("n1", false);
        Files.delete(own1);
        Files.delete(own2);
        awaitLevel();
    }

    @Test
    @Order(4)
    void p4ANodeWithAnotherBuildWaitsForTheFileAndARemoveWithdrawsTheStagedAdd() throws Exception {
        Path own1 = node("n1").work().resolve("modules").resolve(build.getFileName());
        Path own2 = node("n2").work().resolve("modules").resolve(other.getFileName());
        Files.copy(build, own1, StandardCopyOption.REPLACE_EXISTING);
        Files.copy(other, own2, StandardCopyOption.REPLACE_EXISTING);
        awaitTrue(() -> available("n1").contains(ID) && available("n2").contains(ID), "both offer a build");
        JsonNode a = add("n1", Map.of("module", ID, "reason", "P4", "entitle", "everyone"));
        assertThat(a.path("state").asText()).as(a.toString()).isEqualTo("staged");
        assertThat(a.path("message").asText()).contains("n2 is waiting for the file").contains("this node offers " + ID + " 1.0.1")
                .contains("the module set names 1.0.0");
        assertThat(loaded("n2")).as("never the other build").isFalse();
        JsonNode r = remove("n1", ID, "P4 withdraws the staged add");
        assertThat(r.path("message").asText()).contains("was staged and is withdrawn: nothing was loaded on any node");
        Files.delete(own1);
        Files.delete(own2);
        awaitLevel();
    }

    @Test
    @Order(5)
    void p5ARemoveAskedOfTheOtherNodeUnloadsEverywhereAndAnAddedPackageGoesWithTheRemovedRow() throws Exception {
        // n1 adds by file (copied into its added folder); n2 has the same package in its own added folder (an operator put it there)
        Path added2 = Files.createDirectories(node("n2").work().resolve("data/modules/added")).resolve(build.getFileName());
        Files.copy(build, added2, StandardCopyOption.REPLACE_EXISTING);
        Path offered = Files.createDirectories(FOLDER.resolve("p5")).resolve(build.getFileName());
        Files.copy(build, offered, StandardCopyOption.REPLACE_EXISTING);
        JsonNode a = add("n1", Map.of("file", offered.toString(), "reason", "P5", "entitle", "everyone"));
        assertThat(a.path("state").asText()).as(a.toString()).isEqualTo("active");
        Path added1 = node("n1").work().resolve("data/modules/added").resolve(build.getFileName());
        assertThat(added1).exists();
        awaitLoaded("n2", true);
        JsonNode r = remove("n2", ID, "P5");
        assertThat(r.path("state").asText()).as(r.toString()).isEqualTo("removed");
        awaitLoaded("n1", false);
        assertThat(added2).as("the asked node deletes its added package with the removed row").doesNotExist();
        awaitTrue(() -> !Files.exists(added1), "n1 deletes its added package when it applies the removed row");
        awaitLevel();
    }

    @Test
    @Order(6)
    void p6ANodeDownDuringAnAddLoadsItWhenItComesBack() throws Exception {
        Files.copy(build, shared.resolve(build.getFileName()), StandardCopyOption.REPLACE_EXISTING);
        stopNode("n2");
        JsonNode a = add("n1", Map.of("module", ID, "reason", "P6", "entitle", "everyone"));
        assertThat(a.path("state").asText()).as("a dead member is not waited for: " + a).isEqualTo("active");
        assertThat(a.path("message").asText()).contains("n2 is down: it loads " + ID + " when it comes back");
        start("n2");
        awaitLoaded("n2", true);
        awaitLevel();
    }

    @Test
    @Order(7)
    void p7ANodeDownDuringARemoveUnloadsItWhenItComesBack() throws Exception {
        stopNode("n2");
        JsonNode r = remove("n1", ID, "P7");
        assertThat(r.path("state").asText()).as(r.toString()).isEqualTo("removed");
        assertThat(r.path("message").asText()).contains("n2 is down and will unload " + ID + " when it returns");
        start("n2");                                                    // its stored rows still say active: it starts with the module, then follows
        awaitLoaded("n2", false);
        awaitLevel();
    }

    @Test
    @Order(8)
    void p8BothSidesOfAPartitionChangeOneModuleAndTheNewerWinsOnBoth() throws Exception {
        add("n1", Map.of("module", ID, "reason", "P8 before", "entitle", "everyone"));
        awaitLoaded("n2", true);
        awaitLevel();
        stopNode("n1");
        remove("n2", ID, "P8: n2 removes it while n1 is away");      // n1 is down: not waited for
        stopNode("n2");
        start("n1");
        remove("n1", ID, "P8: n1 removes it too");                    // n1 still holds it; its own change, later
        JsonNode again = add("n1", Map.of("module", ID, "reason", "P8: n1 adds it again", "entitle", "everyone"));
        assertThat(again.path("state").asText()).as(again.toString()).isEqualTo("active");
        start("n2");
        awaitLoaded("n2", true);                                       // the newer change (n1's add) wins on n2
        awaitLoaded("n1", true);
        awaitLevel();
        assertThat(fingerprints()).hasSize(1);
        awaitTrue(() -> !audit("n2", "module-superseded").isEmpty(), "the losing node's audit line");
        assertThat(audit("n2", "module-superseded").get(0)).contains("was replaced by the add").contains("on n1");
        remove("n1", ID, "P8 cleans up");
        awaitLoaded("n2", false);
        awaitLevel();
    }

    @Test
    @Order(9)
    void p9TwoAdministratorsAtOnceEndWithOneDocumentAndOneSetOfRows() throws Exception {
        CompletableFuture<PackagedServer.Answer> on1 = CompletableFuture.supplyAsync(() -> exchange("n1", "/api/v1/admin/modules/add",
                Map.of("module", ID, "reason", "P9 n1", "entitle", "admins")));
        CompletableFuture<PackagedServer.Answer> on2 = CompletableFuture.supplyAsync(() -> exchange("n2", "/api/v1/admin/modules/add",
                Map.of("module", ID, "reason", "P9 n2", "entitle", "everyone")));
        List<PackagedServer.Answer> answers = List.of(on1.get(5, TimeUnit.MINUTES), on2.get(5, TimeUnit.MINUTES));
        System.out.println("[module-cluster-rollout] P9 answers: " + answers.stream().map(x -> x.status() + " " + x.text()).toList());
        assertThat(answers).as("at least one administrator's add went").anyMatch(x -> x.status() == 200);
        // whichever wins, both nodes end on one set: loaded on both, level, one fingerprint, the same row
        add("n1", Map.of("module", ID, "reason", "P9 resumes whatever is staged"), true);
        awaitLoaded("n1", true);
        awaitLoaded("n2", true);
        awaitLevel();
        assertThat(fingerprints()).hasSize(1);
        awaitTrue(() -> access("n1").equals(access("n2")) && access("n1").path("rows").asBoolean(false), "one set of rows on both nodes");
        remove("n1", ID, "P9 cleans up");
        awaitLoaded("n2", false);
        Files.delete(shared.resolve(build.getFileName()));
        awaitLevel();
    }

    // ---- the cluster ----------------------------------------------------------------------------------------------------------------

    static PackagedServer node(String n) {
        return NODES.get(n);
    }

    static void start(String n) throws Exception {
        Path work = FOLDER.resolve(n);
        Files.createDirectories(work.resolve("modules"));
        Map<String, String> o = new LinkedHashMap<>();
        o.put(PackagedServer.XMX, "512m");
        o.put(PackagedServer.MODULES_HOME, work.resolve("modules") + "," + shared);
        o.put("DRISHTI_NET_SECRET", SECRET);
        o.put("DRISHTI_MODULES_STAGE_SECONDS", "20");
        o.put("DRISHTI_MODULES_UNLOAD_GRACE_SECONDS", "5");
        o.put("DRISHTI_MODULES_STAGE_POLL_SECONDS", "2");
        PackagedServer s = "n1".equals(n) ? PackagedServer.startNode(work, lake, n, PORTS.get(n), null, 0, o)
                : PackagedServer.startNode(work, lake, n, PORTS.get(n), "n1", PORTS.get("n1"), o);
        NODES.put(n, s);
        HEAPS.add(n + "=" + s.heapAfterGcMb());
    }

    static void stopNode(String n) throws Exception {
        PackagedServer s = NODES.remove(n);
        if (s != null) {
            s.close();
        }
    }

    static JsonNode add(String n, Map<String, String> body) throws Exception {
        return add(n, body, false);
    }

    static JsonNode add(String n, Map<String, String> body, boolean anyAnswer) throws Exception {
        PackagedServer.Answer a = exchange(n, "/api/v1/admin/modules/add", body);
        if (!anyAnswer) {
            assertThat(a.status()).as(a.text()).isEqualTo(200);
        }
        return a.json();
    }

    static JsonNode remove(String n, String id, String reason) throws Exception {
        PackagedServer.Answer a = exchange(n, "/api/v1/admin/modules/remove", Map.of("module", id, "reason", reason));
        assertThat(a.status()).as(a.text()).isEqualTo(200);
        return a.json();
    }

    static PackagedServer.Answer exchange(String n, String path, Map<String, String> body) {
        try {
            return node(n).exchange("POST", path, JSON.writeValueAsString(body));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static boolean loaded(String n) throws Exception {
        return node(n).send("GET", "/api/v1/" + ID + "/call").status() == 200;
    }

    static void awaitLoaded(String n, boolean want) throws Exception {
        awaitTrue(() -> loaded(n) == want, n + (want ? " loads " : " unloads ") + ID);
    }

    static List<String> available(String n) throws Exception {
        List<String> out = new ArrayList<>();
        node(n).get("/api/v1/admin/modules/available").path("available").forEach(x -> out.add(x.path("id").asText()));
        return out;
    }

    /** The module's row of Admin -> Modules -> Access on a node (entitled, denied, everyone, rows), without the node-local fields. */
    static JsonNode access(String n) throws Exception {
        for (JsonNode m : node(n).get("/api/v1/admin/modules/access").path("modules")) {
            if (ID.equals(m.path("id").asText())) {
                com.fasterxml.jackson.databind.node.ObjectNode o = JSON.createObjectNode();
                for (String f : List.of("entitled", "denied", "everyone", "rows")) {
                    o.set(f, m.path(f));
                }
                return o;
            }
        }
        return JSON.createObjectNode();
    }

    /** The audit lines of the module on a node whose action is {@code action}, as text. */
    static List<String> audit(String n, String action) throws Exception {
        List<String> out = new ArrayList<>();
        for (JsonNode e : node(n).get("/api/v1/admin/audit?limit=500&subject=module/" + ID)) {
            if (action.equals(e.path("action").asText())) {
                out.add(e.path("detail").asText());
            }
        }
        return out;
    }

    /** Both nodes are level (applied = the rows held), on the same rows, as each says in its own Admin -> Modules. */
    static void awaitLevel() throws Exception {
        awaitTrue(() -> {
            for (PackagedServer s : NODES.values()) {
                JsonNode nodes = s.get("/api/v1/admin/modules").path("nodes");
                if (nodes.size() != NODES.size()) {
                    return false;
                }
                for (JsonNode x : nodes) {
                    if (!x.path("level").asBoolean(false)) {
                        return false;
                    }
                }
            }
            return true;
        }, "both nodes level");
    }

    /** The module set fingerprints the nodes report. */
    static java.util.Set<String> fingerprints() throws Exception {
        java.util.Set<String> out = new java.util.TreeSet<>();
        for (JsonNode x : node("n1").get("/api/v1/admin/modules").path("nodes")) {
            out.add(x.path("fingerprint").asText());
        }
        return out;
    }

    interface Check {
        boolean holds() throws Exception;
    }

    static void awaitTrue(Check c, String what) throws Exception {
        long end = System.nanoTime() + BOUND.toNanos();
        Exception last = null;
        while (System.nanoTime() < end) {
            try {
                if (c.holds()) {
                    return;
                }
            } catch (Exception e) {
                last = e;
            }
            Thread.sleep(500);
        }
        throw new AssertionError("not within " + BOUND.toSeconds() + " s: " + what + (last == null ? "" : " (" + last + ")"));
    }

    /** Another build of the package (another content hash): the same module repacked at version 1.0.1. */
    static Path repack(Path dmod, Path out) throws Exception {
        Path src = Files.createDirectories(out.resolve("src"));
        List<Path> jars = new ArrayList<>();
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(dmod.toFile())) {
            for (var e : java.util.Collections.list(z.entries())) {
                if (e.isDirectory()) {
                    continue;
                }
                String name = e.getName();
                if (name.equals("module.yaml")) {
                    Files.writeString(src.resolve("module.yaml"), new String(z.getInputStream(e).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
                            .replace("version: 1.0.0", "version: 1.0.1"));
                } else if (name.endsWith(".jar")) {
                    Path j = Files.createDirectories(out.resolve("jars")).resolve(Path.of(name).getFileName().toString());
                    Files.write(j, z.getInputStream(e).readAllBytes());
                    jars.add(j);
                }
            }
        }
        return ModuleFixtures.pack(src, jars, Files.createDirectories(out.resolve("dist")));
    }

    static String load() {
        try {
            return Files.readString(Path.of("/proc/loadavg")).strip();
        } catch (Exception e) {
            return "?";
        }
    }

    static String memory() {
        try (Stream<String> s = Files.lines(Path.of("/proc/meminfo"))) {
            return s.filter(l -> l.startsWith("MemAvailable")).findFirst().orElse("?").replaceAll("\\s+", " ");
        } catch (Exception e) {
            return "?";
        }
    }
}
