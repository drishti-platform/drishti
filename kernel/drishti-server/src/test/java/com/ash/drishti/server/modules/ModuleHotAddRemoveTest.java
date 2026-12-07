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
package com.ash.drishti.server.modules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.ash.drishti.api.resolution.ModuleHomes;
import com.ash.drishti.module.runtime.ModuleSet;
import com.ash.drishti.module.runtime.ModuleSetStore;
import com.ash.drishti.module.runtime.ModuleSnapshotRestore;
import com.ash.drishti.module.runtime.ModuleSnapshots;
import com.ash.drishti.module.runtime.TestModule;
import com.ash.drishti.packs.ModuleSetPlan;
import com.ash.drishti.registry.AccessRegistry;
import com.ash.drishti.server.TestRun;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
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
    @Autowired com.ash.drishti.packs.PackRegistry packs;

    private final List<String> added = new ArrayList<>();

    @AfterEach
    void cleanUp() throws Exception {
        System.clearProperty("hotmod.release");
        System.clearProperty(ModuleSets.GRACE_SETTING);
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
        MvcResult r = mvc.perform(post("/api/v1/admin/modules/add").contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("file", file.toString(), "reason", "the hot add test", "entitle", "everyone")))).andReturn();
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
                    int status = call(() -> mvc.perform(get(path)).andReturn().getResponse().getStatus());
                    if (status >= 500) {
                        errors.add(path + " " + status);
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
