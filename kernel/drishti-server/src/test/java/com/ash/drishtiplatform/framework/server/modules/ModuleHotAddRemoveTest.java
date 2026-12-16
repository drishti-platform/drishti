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
package com.ash.drishtiplatform.framework.server.modules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.ash.drishtiplatform.framework.common.resolution.ModuleHomes;
import com.ash.drishtiplatform.framework.module.runtime.ModuleSet;
import com.ash.drishtiplatform.framework.module.runtime.ModuleSetStore;
import com.ash.drishtiplatform.framework.module.runtime.ModuleSnapshotRestore;
import com.ash.drishtiplatform.framework.module.runtime.ModuleSnapshots;
import com.ash.drishtiplatform.framework.module.runtime.TestModule;
import com.ash.drishtiplatform.framework.packs.ModuleSetPlan;
import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import com.ash.drishtiplatform.framework.server.TestRun;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * A module added to and removed from the running server, no restart (i9f MM06; KERNEL_AND_MODULES.md 4.9), through the real door
 * ({@code POST /api/v1/admin/modules/add | remove}: the coordinator, then the module set service, the one caller of the swap), on the lane's
 * one server context (the swap guard's settings: no new server). The module is a package built here with a jar (a Spring context, a REST
 * controller under its API prefix), a console part and a pack. Asserted: its routes, pack, registry entry, console part, live property and
 * Health appear on add and disappear on remove; its class loader is collected after the remove (a weak reference); the state after the hot add
 * equals a fresh build of the same set (restart equivalence); in-flight requests are waited for, and refuse the remove when they outlast the
 * grace; a module another one requires is refused; requests running during adds and removes never see a server error.
 */
@Tag("kernel")
@ExtendWith(ModuleSnapshotRestore.class)
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false"})
@AutoConfigureMockMvc
class ModuleHotAddRemoveTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired MockMvc mvc;
    @Autowired ConfigurableEnvironment env;
    @Autowired AccessRegistry registry;
    @Autowired ModuleNode node;
    @Autowired ModuleSets sets;
    @Autowired ModuleTraffic traffic;
    @Autowired ModuleSetStore store;
    @Autowired com.ash.drishtiplatform.framework.packs.PackRegistry packs;
    @Autowired com.ash.drishtiplatform.framework.server.placement.PlacementService placement;
    @Autowired org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.identity.SwitchLedger> ledger;
    @Autowired ModuleAccessRows accessRows;
    @Autowired com.ash.drishtiplatform.framework.server.lifecycle.PackReloader reloader;

    private final List<String> added = new ArrayList<>();

    @AfterEach
    void cleanUp() throws Exception {
        System.clearProperty("hotmod.release");
        System.clearProperty(ModuleSets.GRACE_SETTING);
        System.clearProperty(ModuleSets.NOTIFY_SETTING);
        System.setProperty("hotmod.release", "1");
        for (int i = added.size() - 1; i >= 0; i--) {
            String id = added.get(i);
            if (ModuleHomes.current().flatMap(h -> h.home(id)).isPresent()) {
                remove(id, 200);
            }
        }
        System.clearProperty("hotmod.release");
    }

    /** A module package with a slow endpoint (it waits for the system property hotmod.release, at most 20 s), a console part and a pack. */
    private static Path pkg(String id, String requires) {
        String pkg = "test." + id;
        TestModule m = new TestModule(id).functions("[{word: " + id.toUpperCase(java.util.Locale.ROOT) + "}]").spring(pkg + ".HelloConfig, " + pkg + ".SlowApi")
                .javaClass(pkg.replace('.', '/') + "/SlowApi.java", """
                        package %s;
                        @org.springframework.web.bind.annotation.RestController
                        public class SlowApi {
                            @org.springframework.web.bind.annotation.GetMapping("/api/v1/%s/slow")
                            public String slow(@org.springframework.web.bind.annotation.RequestParam(name = "wait", defaultValue = "false") boolean wait) throws InterruptedException {
                                long end = System.currentTimeMillis() + 20_000;
                                while (wait && System.getProperty("hotmod.release") == null && System.currentTimeMillis() < end) {
                                    Thread.sleep(20);
                                }
                                return "slow of %s";
                            }
                        }
                        """.formatted(pkg, id, id))
                .file("packs/" + id + "/pack.yaml", "pack: " + id + "\nname: " + id + "\nversion: 1.0.0\n").manifestLines("packs: [" + id + "]\n");
        if (requires != null) {
            m.requires(requires + ": \">=1.0\"");
        }
        return m.pack(TestRun.dir("hot-" + id + "-" + System.nanoTime()));
    }

    private JsonNode add(Path file, int status) throws Exception {
        return add(file, status, "everyone");
    }

    private JsonNode add(Path file, int status, String entitle) throws Exception {
        MvcResult r = mvc.perform(post("/api/v1/admin/modules/add").contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("file", file.toString(), "reason", "the hot add test", "entitle", entitle)))).andReturn();
        assertThat(r.getResponse().getStatus()).as(r.getResponse().getContentAsString()).isEqualTo(status);
        return JSON.readTree(r.getResponse().getContentAsString());
    }

    private JsonNode remove(String id, int status) throws Exception {
        MvcResult r = mvc.perform(post("/api/v1/admin/modules/remove").contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("module", id, "reason", "the hot remove test")))).andReturn();
        assertThat(r.getResponse().getStatus()).as(r.getResponse().getContentAsString()).isEqualTo(status);
        return JSON.readTree(r.getResponse().getContentAsString());
    }

    private int slow(String id, boolean wait) throws Exception {
        return mvc.perform(get("/api/v1/" + id + "/slow").param("wait", Boolean.toString(wait))).andReturn().getResponse().getStatus();
    }

    @Test
    void anAddedModuleIsThereEverywhereAndARemovedOneIsGoneWithItsClassLoader() throws Exception {
        String id = "hotalpha";
        Path file = pkg(id, null);
        JsonNode a = add(file, 200);
        added.add(id);
        assertThat(a.path("mode").asText()).isEqualTo("applied");
        assertThat(a.path("state").asText()).isEqualTo("active");
        assertThat(sets.available()).isTrue();

        // loaded with its routes, registry entry, live property, pack, console part and admin listing
        assertThat(node.runtime().loaded(id)).as("loaded on this node").isPresent();
        assertThat(slow(id, false)).as("its API answers").isEqualTo(200);
        assertThat(registry.module(id)).as("the access registry").isPresent();
        Path dir = ModuleHomes.current().orElseThrow().dir(id).orElseThrow();
        assertThat(env.getProperty(ModuleHomes.DIR_PROPERTY + id)).as("the live property").isEqualTo(dir.toString());
        assertThat(packs.packs().stream().anyMatch(p -> p.name().equals(id))).as("its pack loaded (problems %s)", packs.problems()).isTrue();
        assertThat(mvc.perform(get("/public/modules/console")).andReturn().getResponse().getContentAsString()).as("the console listing").contains("\"" + id + "\"");
        assertThat(mvc.perform(get("/api/v1/admin/modules")).andReturn().getResponse().getContentAsString()).as("Admin -> Modules").contains("\"" + id + "\"");
        Path placed = ModuleSetPlan.plan(env).added().resolve(file.getFileName());
        assertThat(placed).as("copied into the added folder").exists();

        // restart equivalence: a fresh build of the same set (the start's own function, the documents of the store) is the snapshot now
        ModuleHomes.Snapshot now = ModuleHomes.snapshot().orElseThrow();
        ModuleSetPlan.Next fresh = ModuleSetPlan.build(ModuleSetPlan.plan(env), store.rows(), false);
        assertThat(fresh.homes()).isEqualTo(now.homes());
        assertThat(fresh.set().fingerprint()).isEqualTo(ModuleSnapshots.set(now).map(ModuleSet::fingerprint).orElseThrow());
        assertThat(fresh.boot().modules().keySet()).containsExactlyElementsOf(ModuleSnapshots.boot(now).orElseThrow().modules().keySet());

        WeakReference<ClassLoader> loader = new WeakReference<>(node.runtime().loaded(id).orElseThrow().loader());
        JsonNode r = remove(id, 200);
        added.remove(id);
        assertThat(r.path("state").asText()).isEqualTo("removed");
        assertThat(r.path("message").asText()).doesNotContain("stay in memory");

        // gone everywhere
        assertThat(node.runtime().loaded(id)).isEmpty();
        assertThat(node.entry(id)).isEmpty();
        assertThat(slow(id, false)).as("its API is gone").isEqualTo(404);
        assertThat(registry.module(id)).isEmpty();
        assertThat(env.getProperty(ModuleHomes.DIR_PROPERTY + id)).isNull();
        assertThat(System.getProperty(ModuleHomes.DIR_PROPERTY + id)).isNull();
        assertThat(packs.packs().stream().anyMatch(p -> p.name().equals(id))).as("its pack unloaded").isFalse();
        assertThat(mvc.perform(get("/public/modules/console")).andReturn().getResponse().getContentAsString()).doesNotContain("\"" + id + "\"");
        assertThat(placed).as("deleted from the added folder").doesNotExist();
        for (int i = 0; i < 50 && loader.get() != null; i++) {
            System.gc();
            Thread.sleep(20);
        }
        assertThat(loader.get()).as("the module's class loader was collected").isNull();
        assertThat(node.leaks()).doesNotContainKey(id);
    }

    @Test
    void requestsInsideAreWaitedForAndOneThatOutlastsTheGraceRefusesTheRemove() throws Exception {
        String id = "hotbeta";
        add(pkg(id, null), 200);
        added.add(id);
        // one request inside past the grace: refused in words, the module stays and answers
        CompletableFuture<Integer> inside = CompletableFuture.supplyAsync(() -> call(() -> slow(id, true)));
        await(() -> traffic.inside(id) == 1);
        System.setProperty(ModuleSets.GRACE_SETTING, "1");
        JsonNode refused = remove(id, 409);
        assertThat(refused.toString()).contains("still running").contains("nothing was removed");
        assertThat(node.runtime().loaded(id)).isPresent();
        assertThat(traffic.closed(id)).as("the gate opened again").isFalse();
        assertThat(slow(id, false)).isEqualTo(200);

        // a remove that waits: new requests are refused while the one inside finishes, then it is removed
        System.setProperty(ModuleSets.GRACE_SETTING, "15");
        CompletableFuture<JsonNode> removing = CompletableFuture.supplyAsync(() -> call(() -> remove(id, 200)));
        await(() -> traffic.closed(id));
        MvcResult during = mvc.perform(get("/api/v1/" + id + "/slow")).andReturn();
        assertThat(during.getResponse().getStatus()).isEqualTo(404);
        assertThat(during.getResponse().getContentAsString()).contains("DRS-1025").contains("being removed");
        System.setProperty("hotmod.release", "1");
        assertThat(inside.get(30, TimeUnit.SECONDS)).as("the request inside ran to its end").isEqualTo(200);
        assertThat(removing.get(60, TimeUnit.SECONDS).path("state").asText()).isEqualTo("removed");
        added.remove(id);
        assertThat(node.runtime().loaded(id)).isEmpty();
    }

    @Test
    void aModuleAnotherInstalledOneRequiresIsNotRemoved() throws Exception {
        add(pkg("hotbase", null), 200);
        added.add("hotbase");
        add(pkg("hotuser", "hotbase"), 200);
        added.add("hotuser");
        assertThat(node.runtime().loaded("hotuser")).isPresent();
        JsonNode r = remove("hotbase", 409);
        assertThat(r.toString()).contains("required by hotuser");
        assertThat(node.runtime().loaded("hotbase")).isPresent();
    }

    @Test
    void requestsDuringAddsAndRemovesNeverSeeAServerError() throws Exception {
        AtomicBoolean run = new AtomicBoolean(true);
        ConcurrentLinkedQueue<String> errors = new ConcurrentLinkedQueue<>();
        List<CompletableFuture<Void>> readers = new ArrayList<>();
        for (int t = 0; t < 6; t++) {
            int which = t;
            readers.add(CompletableFuture.runAsync(() -> {
                while (run.get()) {
                    String path = switch (which % 3) {
                        case 0 -> "/api/v1/admin/modules";
                        case 1 -> "/public/modules/console";
                        default -> "/api/v1/hotgamma/slow";
                    };
                    MvcResult res = call(() -> mvc.perform(get(path)).andReturn());
                    int status = res.getResponse().getStatus();
                    if (status >= 500) {
                        errors.add(path + " " + status + " " + call(() -> res.getResponse().getContentAsString()));
                    }
                }
            }));
        }
        try {
            for (int i = 0; i < 4; i++) {
                add(pkg("hotgamma", null), 200);
                added.add("hotgamma");
                remove("hotgamma", 200);
                added.remove("hotgamma");
            }
        } finally {
            run.set(false);
            CompletableFuture.allOf(readers.toArray(CompletableFuture[]::new)).get(60, TimeUnit.SECONDS);
        }
        assertThat(errors).as("no request saw a server error during the changes").isEmpty();
        assertThat(node.leaks()).as("no class loader leaked over the cycles").doesNotContainKey("hotgamma");
        assertThat(sets.last().late()).as("every reader followed the last change").isEmpty();
    }

    // ---- i9f MM06 review fixes: each test fails on 0f8deff3ed -----------------------------------------------------------------------------

    /** Fix 1 (S1): who may use an added module is written before it can serve (default: administrators only), never after the load. */
    @Test
    void theEntitlementRowsAreWrittenBeforeTheModuleCanServe() throws Exception {
        String id = "hotdelta";
        com.ash.drishtiplatform.framework.identity.SwitchLedger l = ledger.getIfAvailable();
        assertThat(l).as("the lane's server has a switch ledger").isNotNull();
        List<String> seen = new java.util.concurrent.CopyOnWriteArrayList<>();
        AtomicBoolean watching = new AtomicBoolean(true);
        l.onChange(entries -> {
            if (watching.get() && entries.stream().anyMatch(e -> id.equals(e.name()) && e.grantee() != null)) {
                seen.add("loaded=" + node.runtime().loaded(id).isPresent() + " document=" + store.row(id).isPresent());
            }
        });
        try {
            add(pkg(id, null), 200, "admins");
            added.add(id);
        } finally {
            watching.set(false);
        }
        assertThat(seen).as("the rows were written while the module could not serve").containsExactly("loaded=false document=false");
        assertThat(l.find(com.ash.drishtiplatform.framework.identity.SwitchLedger.MODULE, id, "role:*")).as("administrators only: role:* off")
                .hasValueSatisfying(e -> assertThat(e.on()).isFalse());
    }

    /** Fix 2 (R1 to R3, E2): an add that fails at each step leaves nothing: no row, no withdrawn row, no file, no grant. */
    @Test
    void anAddThatFailsAtEachStepLeavesNothing() throws Exception {
        Path addedFolder = ModuleSetPlan.plan(env).added();
        com.ash.drishtiplatform.framework.identity.SwitchLedger l = ledger.getIfAvailable();

        // checked before anything is written, as the start checks it: a retired setting the site still sets
        String gone = "hotretired";
        Path retired = new TestModule(gone).functions("[{word: HOTRETIRED}]")
                .manifestLines("settings:\n  items:\n    - {key: depth, type: integer, retired: drishti.hotold.switch, meaning: how deep}\n")
                .pack(TestRun.dir("hot-" + gone + "-" + System.nanoTime()));
        System.setProperty("drishti.hotold.switch", "true");
        try {
            assertThat(add(retired, 409).toString()).contains("drishti.hotold.switch").contains("Nothing was changed");
        } finally {
            System.clearProperty("drishti.hotold.switch");
        }
        assertThat(store.row(gone)).as("no row was written").isEmpty();
        assertThat(addedFolder.resolve(retired.getFileName())).as("the copied file went").doesNotExist();
        assertThat(l.find(com.ash.drishtiplatform.framework.identity.SwitchLedger.MODULE, gone, "role:*")).as("no grant was written").isEmpty();
        assertThat(node.runtime().loaded(gone)).as("it never loaded").isEmpty();

        // the role check of the one access writer, before the module or its document
        Path roles = pkg("hotrole", null);
        assertThat(add(roles, 400, "nosuchrole").toString()).contains("no role 'nosuchrole'");
        assertThat(store.row("hotrole")).isEmpty();
        assertThat(node.runtime().loaded("hotrole")).isEmpty();
        assertThat(addedFolder.resolve(roles.getFileName())).doesNotExist();

        // its own start fails after the document was written: taken back to "no document", the grant written off, the file gone
        String id = "hotboom";
        Path boom = new TestModule(id).functions("[{word: HOTBOOM}]").spring("test." + id + ".Boom").javaClass("test/" + id + "/Boom.java", """
                package test.%s;
                @org.springframework.context.annotation.Configuration
                public class Boom {
                    public Boom() {
                        throw new IllegalStateException("the hot add test's module does not start");
                    }
                }
                """.formatted(id)).pack(TestRun.dir("hot-" + id + "-" + System.nanoTime()));
        assertThat(add(boom, 409).toString()).contains("was not added");
        assertThat(node.runtime().loaded(id)).isEmpty();
        assertThat(store.row(id)).as("the row is back to no document, not a withdrawn row that keeps the id out")
                .hasValueSatisfying(row -> assertThat(ModuleSetStore.unset(row)).isTrue());
        assertThat(ModuleHomes.snapshot().flatMap(ModuleSnapshots::set).map(x -> x.state(id) == ModuleSet.Status.INSTALLED).orElse(false))
                .as("not installed").isFalse();
        assertThat(addedFolder.resolve(boom.getFileName())).doesNotExist();
        assertThat(l.find(com.ash.drishtiplatform.framework.identity.SwitchLedger.MODULE, id, "role:*")).as("the grant the add opened is written off")
                .hasValueSatisfying(e -> assertThat(e.on()).isFalse());
        add(pkg(id, null), 200);                                          // a good build of the id is added: nothing of the failure kept it out
        added.add(id);
        assertThat(node.runtime().loaded(id)).isPresent();
    }

    /** Fix 2 (R2): a fault after the module loaded, whose take-back cannot unload it, never deletes the package of a loaded module. */
    @Test
    void aFaultAfterTheLoadNeverDeletesTheLoadedModulesPackage() throws Exception {
        String id = "hotfault";
        Path file = pkg(id, null);
        Path placed = ModuleSetPlan.plan(env).added().resolve(file.getFileName());
        java.util.concurrent.atomic.AtomicReference<CompletableFuture<Integer>> inside = new java.util.concurrent.atomic.AtomicReference<>();
        ModuleSets faulty = new ModuleSets(env, () -> node, () -> store, traffic, () -> null, () -> accessRows, () -> {
            inside.set(CompletableFuture.supplyAsync(() -> call(() -> slow(id, true))));     // a request into the module, then the fault
            try {
                await(() -> traffic.inside(id) == 1);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            System.setProperty(ModuleSets.GRACE_SETTING, "1");
            throw new IllegalStateException("the ledger is down");
        });
        Throwable t = org.assertj.core.api.Assertions.catchThrowable(() -> faulty.add(new ModuleSetService.Add(id, file.toString(), "everyone",
                "the hot add test", List.of()), "root"));
        added.add(id);
        assertThat(t).hasMessageContaining("the ledger is down");
        assertThat(node.runtime().loaded(id)).as("the take-back could not unload it: a request is inside").isPresent();
        assertThat(placed).as("so its package stays").exists();
        System.setProperty("hotmod.release", "1");
        assertThat(inside.get().get(30, TimeUnit.SECONDS)).isEqualTo(200);
        System.clearProperty(ModuleSets.GRACE_SETTING);
    }

    /** The pack watcher may look while a module is added: its pack is the module's, never written into the administrator's overlay (a restart under the production profile refused a pack no layer had). */
    @Test
    void aModulesPackLoadedByTheWatcherIsNeverRememberedInTheOverlay() throws Exception {
        String id = "hotwatch";
        var overlay = (com.ash.drishtiplatform.framework.server.lifecycle.PackOverlay) org.springframework.test.util.ReflectionTestUtils.getField(reloader, "overlay");   // the reloader's own, built by the host (no bean)
        List<String> before = List.copyOf(overlay.added());
        add(pkg(id, null), 200);
        added.add(id);
        reloader.reconcile("test", "the watcher looks", java.util.Set.of(id));        // the watcher's path: new folders are remembered
        assertThat(overlay.added()).as("the module's pack is not the administrator's").isEqualTo(before);
        remove(id, 200);
        assertThat(overlay.added()).as("after the module's removal, as it was").isEqualTo(before);
    }

    /** Fix 2 (R4) and fix 3 (D4): a remove whose readers do not follow in time unloads nothing and is taken back, the row as it was. */
    @Test
    void aRemoveThatCannotUnloadIsTakenBack() throws Exception {
        String id = "hotstay";
        add(pkg(id, null), 200);
        added.add(id);
        CountDownLatch slowDone = new CountDownLatch(1);
        CountDownLatch letGo = new CountDownLatch(1);
        AtomicBoolean slowOn = new AtomicBoolean(true);
        AutoCloseable slowReader = ModuleHomes.listen("test-slow-reader", (before, after) -> {
            if (slowOn.getAndSet(false)) {
                try {
                    letGo.await(180, TimeUnit.SECONDS);                 // still following until the test lets it go: past every bound
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    slowDone.countDown();
                }
            }
        });
        try {
            System.setProperty(ModuleSets.NOTIFY_SETTING, "1");
            JsonNode r = remove(id, 409);
            assertThat(r.toString()).contains("stays loaded");
            assertThat(node.runtime().loaded(id)).as("nothing was unloaded under a reader that still ran").isPresent();
            assertThat(store.row(id)).as("the row as it was: active").hasValueSatisfying(row -> assertThat(row.removed()).isFalse());
        } finally {
            System.clearProperty(ModuleSets.NOTIFY_SETTING);
            letGo.countDown();
            assertThat(slowDone.await(60, TimeUnit.SECONDS)).isTrue();
            slowReader.close();
        }
        await(() -> ModuleHomes.snapshot().flatMap(ModuleSnapshots::set).map(x -> x.state(id) == ModuleSet.Status.INSTALLED).orElse(false));
        await(() -> call(() -> slow(id, false)) == 200);                  // once the readers followed the take-back, it answers as before
    }

    /**
     * Fix 3 (D1, D2): a follower's reconcile (MM07's path) gates and drains like a remove: a request or a kernel call inside the module
     * refuses it in words and nothing is unloaded.
     */
    @Test
    void aReconcileThatUnloadsGatesAndDrainsLikeARemove() throws Exception {
        String id = "hotfollow";
        add(pkg(id, null), 200);
        added.add(id);
        com.ash.drishtiplatform.api.kernel.ledger.StampedDocument before = store.row(id).orElseThrow();
        System.setProperty(ModuleSets.GRACE_SETTING, "1");
        CompletableFuture<Integer> inside = CompletableFuture.supplyAsync(() -> call(() -> slow(id, true)));
        await(() -> traffic.inside(id) == 1);
        store.remove(id, "another node removed it", "root");              // the row a follower learns by gossip
        Throwable t = org.assertj.core.api.Assertions.catchThrowable(() -> sets.reconcile("a follower", false));
        assertThat(t).hasMessageContaining("still running").hasMessageContaining("nothing was removed");
        assertThat(node.runtime().loaded(id)).isPresent();
        System.setProperty("hotmod.release", "1");
        assertThat(inside.get(30, TimeUnit.SECONDS)).isEqualTo(200);
        System.clearProperty("hotmod.release");

        // a kernel call into the module (the call guard's run) counts the same
        CountDownLatch in = new CountDownLatch(1);
        CountDownLatch out = new CountDownLatch(1);
        CompletableFuture<String> kernelCall = CompletableFuture.supplyAsync(() -> node.guard().run(id,
                com.ash.drishtiplatform.framework.module.runtime.Contributions.Surface.FUNCTION, "a function word", () -> {
                    in.countDown();
                    try {
                        out.await(30, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return "done";
                }));
        assertThat(in.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> sets.reconcile("a follower", false))).hasMessageContaining("still running");
        assertThat(node.runtime().loaded(id)).isPresent();
        out.countDown();
        assertThat(kernelCall.get(30, TimeUnit.SECONDS)).isEqualTo("done");
        System.clearProperty(ModuleSets.GRACE_SETTING);
        store.restore(id, before, "the test puts the row back", "root");
        sets.reconcile("the test", false);
        assertThat(node.runtime().loaded(id)).isPresent();
    }

    /**
     * Review F1 and 4.2: a failed add takes back every access row it wrote, the rows its grant wrote for the module it requires included (that
     * module's role:* row goes back to off, not left on); a later add of the id keeps the rows that are there and says so.
     */
    @Test
    @org.junit.jupiter.api.Timeout(value = 5, unit = TimeUnit.MINUTES)
    void aFailedAddTakesBackEveryRowItWroteTheRequiredModulesIncluded() throws Exception {
        com.ash.drishtiplatform.framework.identity.SwitchLedger l = ledger.getIfAvailable();
        String base = "hotbase";
        add(pkg(base, null), 200, "admins");
        added.add(base);
        assertThat(l.find(com.ash.drishtiplatform.framework.identity.SwitchLedger.MODULE, base, "role:*")).hasValueSatisfying(e -> assertThat(e.on()).isFalse());

        String id = "hotneedy";
        Path boom = new TestModule(id).functions("[{word: HOTNEEDY}]").requires(base + ": \">=1.0\"").spring("test." + id + ".Boom")
                .javaClass("test/" + id + "/Boom.java", """
                        package test.%s;
                        @org.springframework.context.annotation.Configuration
                        public class Boom {
                            public Boom() {
                                throw new IllegalStateException("the hot add test's requiring module does not start");
                            }
                        }
                        """.formatted(id)).pack(TestRun.dir("hot-" + id + "-" + System.nanoTime()));
        List<String> written = new java.util.concurrent.CopyOnWriteArrayList<>();
        AtomicBoolean watching = new AtomicBoolean(true);
        l.onChange(entries -> {
            if (watching.get()) {
                entries.stream().filter(e -> base.equals(e.name()) && "role:*".equals(e.grantee())).forEach(e -> written.add(e.on() ? "on" : "off"));
            }
        });
        try {
            assertThat(add(boom, 409, "everyone").toString()).contains("was not added");
        } finally {
            watching.set(false);
        }
        assertThat(written).as("the grant opened the required module, and the take-back closed it again").containsExactly("on", "off");
        assertThat(l.find(com.ash.drishtiplatform.framework.identity.SwitchLedger.MODULE, base, "role:*")).as("the required module's row as it was: off")
                .hasValueSatisfying(e -> assertThat(e.on()).isFalse());
        assertThat(l.find(com.ash.drishtiplatform.framework.identity.SwitchLedger.MODULE, id, "role:*")).as("the failed module's own row: off")
                .hasValueSatisfying(e -> assertThat(e.on()).isFalse());
        assertThat(node.runtime().loaded(id)).isEmpty();

        // a good build of the id: its rows of the failed add are there, so they are kept and the answer says so
        JsonNode ok = add(pkg(id, base), 200, "everyone");
        added.add(id);
        assertThat(ok.toString()).contains("were kept").contains("Admin -> Modules -> Access");
        assertThat(l.find(com.ash.drishtiplatform.framework.identity.SwitchLedger.MODULE, id, "role:*")).as("nothing was opened by the kept rows' add")
                .hasValueSatisfying(e -> assertThat(e.on()).isFalse());
    }

    /**
     * Review F2: a reconcile whose built set equals the snapshot still unloads a module the snapshot left while its readers were late; that
     * unload is gated and drained like every other (work inside refuses it in words, nothing unloaded), then done once the work ended.
     */
    @Test
    @org.junit.jupiter.api.Timeout(value = 5, unit = TimeUnit.MINUTES)
    void aReconcileOverAnUnchangedSetGatesTheUnloadItStillDoes() throws Exception {
        String id = "hotlate";
        add(pkg(id, null), 200);
        added.add(id);
        CountDownLatch slowDone = new CountDownLatch(1);
        CountDownLatch letGo = new CountDownLatch(1);
        AtomicBoolean slowOn = new AtomicBoolean(true);
        AutoCloseable slowReader = ModuleHomes.listen("test-late-reader", (before, after) -> {
            if (slowOn.getAndSet(false)) {
                try {
                    letGo.await(180, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    slowDone.countDown();
                }
            }
        });
        try {
            System.setProperty(ModuleSets.NOTIFY_SETTING, "1");
            store.remove(id, "another node removed it", "root");          // the row a follower learns by gossip
            ModuleSets.Reconciled r = sets.reconcile("a follower", false);
            assertThat(r.applied().refused()).as("the readers were late: it stays loaded").containsKey(id);
            assertThat(node.runtime().loaded(id)).isPresent();
        } finally {
            System.clearProperty(ModuleSets.NOTIFY_SETTING);
            letGo.countDown();
            assertThat(slowDone.await(60, TimeUnit.SECONDS)).isTrue();
            slowReader.close();
        }
        System.setProperty(ModuleSets.GRACE_SETTING, "1");
        CountDownLatch in = new CountDownLatch(1);
        CountDownLatch out = new CountDownLatch(1);
        CompletableFuture<String> kernelCall = CompletableFuture.supplyAsync(() -> node.guard().run(id,
                com.ash.drishtiplatform.framework.module.runtime.Contributions.Surface.FUNCTION, "a function word", () -> {
                    in.countDown();
                    try {
                        out.await(30, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return "done";
                }));
        assertThat(in.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> sets.reconcile("a plain reconcile", false)))
                .as("the unload of the unchanged set is drained like a remove").hasMessageContaining("still running");
        assertThat(node.runtime().loaded(id)).isPresent();
        out.countDown();
        assertThat(kernelCall.get(30, TimeUnit.SECONDS)).isEqualTo("done");
        System.clearProperty(ModuleSets.GRACE_SETTING);
        sets.reconcile("the work ended", false);
        assertThat(node.runtime().loaded(id)).as("unloaded once nothing ran in it").isEmpty();
        assertThat(traffic.inside(id)).isZero();
    }

    /** Fix 5 (U2) and fix 8 (spec R4): a stream of a removed module ends with the module removed event; placement forgets the module. */
    @Test
    void aStreamEndsWithTheRemovedEventAndPlacementForgetsTheModule() throws Exception {
        String id = "hotlive";
        String pkgName = "test." + id;
        Path file = new TestModule(id).functions("[{word: HOTLIVE}]").spring(pkgName + ".HelloConfig, " + pkgName + ".Live").javaClass(pkgName.replace('.', '/') + "/Live.java", """
                package %s;
                @org.springframework.web.bind.annotation.RestController
                public class Live {
                    @org.springframework.web.bind.annotation.GetMapping(value = "/api/v1/%s/live", produces = "text/event-stream")
                    public org.springframework.web.servlet.mvc.method.annotation.SseEmitter live() throws java.io.IOException {
                        org.springframework.web.servlet.mvc.method.annotation.SseEmitter e = new org.springframework.web.servlet.mvc.method.annotation.SseEmitter(120_000L);
                        e.send(org.springframework.web.servlet.mvc.method.annotation.SseEmitter.event().name("hello").data("hi"));
                        return e;
                    }
                }
                """.formatted(pkgName, id)).pack(TestRun.dir("hot-" + id + "-" + System.nanoTime()));
        add(file, 200);
        added.add(id);
        assertThat(placement.modules()).extracting(com.ash.drishtiplatform.framework.module.runtime.placement.ModuleParts::module).contains(id);
        MvcResult stream = mvc.perform(get("/api/v1/" + id + "/live")).andReturn();
        assertThat(stream.getRequest().isAsyncStarted()).isTrue();
        assertThat(traffic.answers(id)).as("the open stream is counted").isEqualTo(1);
        remove(id, 200);
        added.remove(id);
        assertThat(stream.getResponse().getContentAsString()).contains("event: " + ModuleTraffic.REMOVED_EVENT).contains(id);
        assertThat(traffic.answers(id)).isZero();
        assertThat(placement.modules()).as("placement forgot the removed module").extracting(com.ash.drishtiplatform.framework.module.runtime.placement.ModuleParts::module)
                .doesNotContain(id);
    }

    /** Fix 6 (E3): a start whose documents cannot be read fails closed (only the distribution's required modules load) and says so. */
    @Test
    void aStartWhoseDocumentsCannotBeReadFailsClosed() throws Exception {
        String id = "hotstart";
        add(pkg(id, null), 200);
        added.add(id);
        node.runtime().unload(id, true);                                  // as at a start: not loaded yet
        ModuleSetStore down = new ModuleSetStore(new ModuleSetStore.Ledger() {
            @Override
            public List<? extends com.ash.drishtiplatform.api.kernel.ledger.StampedDocument> entries() {
                throw new IllegalStateException("the override store is down");
            }

            @Override
            public com.ash.drishtiplatform.api.kernel.ledger.StampedDocument set(String scope, String name, String document, boolean removed, String reason,
                    String actor) {
                throw new IllegalStateException("the override store is down");
            }
        });
        try (ModuleSets failing = new ModuleSets(env, () -> node, () -> down, traffic, () -> null, () -> accessRows, () -> null)) {
            failing.start();
            assertThat(node.runtime().loaded(id)).as("a module only a document may hold does not load").isEmpty();
            assertThat(failing.figures().get("startFailed").toString()).contains("the override store is down").contains("required modules");
        }
        sets.reconcile("the documents are back", false);
        assertThat(node.runtime().loaded(id)).isPresent();
    }

    /** Fix 7: the module node's lock is bounded: a change that cannot get it is refused in words, never a wait for ever. */
    @Test
    void theModuleNodesLockIsBounded() throws Exception {
        java.lang.reflect.Field f = ModuleNode.class.getDeclaredField("lock");
        f.setAccessible(true);
        java.util.concurrent.locks.ReentrantLock lock = (java.util.concurrent.locks.ReentrantLock) f.get(node);
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> holder = CompletableFuture.runAsync(() -> {
            lock.lock();
            try {
                held.countDown();
                release.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                lock.unlock();
            }
        });
        try {
            assertThat(held.await(10, TimeUnit.SECONDS)).isTrue();
            node.lockBound(java.time.Duration.ofSeconds(1));
            assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> node.apply(ModuleHomes.snapshot().orElse(null))))
                    .hasMessageContaining("was busy");
        } finally {
            node.lockBound(java.time.Duration.ofSeconds(60));
            release.countDown();
            holder.get(30, TimeUnit.SECONDS);
        }
    }

    private interface Call<T> {
        T run() throws Exception;
    }

    private static <T> T call(Call<T> c) {
        try {
            return c.run();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void await(java.util.function.BooleanSupplier until) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!until.getAsBoolean()) {
            if (System.nanoTime() > end) {
                throw new AssertionError("the condition did not hold within 20 s");
            }
            Thread.sleep(10);
        }
    }
}
