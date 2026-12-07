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

import com.ash.drishti.api.resolution.ModuleHomes;
import com.ash.drishti.identity.OverrideStore;
import com.ash.drishti.kernel.api.ledger.StampedDocument;
import com.ash.drishti.module.runtime.ModuleSetDocument;
import com.ash.drishti.module.runtime.ModuleSetStore;
import com.ash.drishti.module.runtime.ModuleSnapshotRestore;
import com.ash.drishti.module.runtime.TestModule;
import com.ash.drishti.packs.ModuleSetPlan;
import com.ash.drishti.server.TestRun;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * L3 of i9f MM07 on the one in-JVM server (alone: no other member, so every wait answers at once): an add goes {@code staged} then
 * {@code active} with the file's SHA-256 filled and the access rows written before {@code active}; a remove goes {@code leaving} then the
 * removed row; an add of a leaving id is refused; a staged add is resumed by {@code module add <id>}; a follower's pass writes nothing; the
 * {@code modules} event comes from the follower's pass, once per change.
 */
@Tag("kernel")
@ExtendWith(ModuleSnapshotRestore.class)
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false"})
@AutoConfigureMockMvc
@Timeout(value = 5, unit = TimeUnit.MINUTES)
class ModuleSetsLifecycleTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired MockMvc mvc;
    @Autowired ConfigurableEnvironment env;
    @Autowired ModuleNode node;
    @Autowired ModuleSets sets;
    @Autowired ModuleTraffic traffic;
    @Autowired ModuleSetStore store;
    @Autowired OverrideStore overrides;
    @Autowired ModuleEvents events;
    @Autowired ModuleAccessRows accessRows;
    @Autowired org.springframework.beans.factory.ObjectProvider<com.ash.drishti.identity.SwitchLedger> ledger;

    private final List<String> added = new ArrayList<>();

    @AfterEach
    void cleanUp() throws Exception {
        for (int i = added.size() - 1; i >= 0; i--) {
            String id = added.get(i);
            if (ModuleHomes.current().flatMap(h -> h.home(id)).isPresent()) {
                post("/api/v1/admin/modules/remove", Map.of("module", id, "reason", "the lifecycle test"));
            }
        }
    }

    private static Path pkg(String id) {
        return new TestModule(id).functions("[{word: " + id.toUpperCase(java.util.Locale.ROOT) + "}]")
                .file("packs/" + id + "/pack.yaml", "pack: " + id + "\nname: " + id + "\nversion: 1.0.0\n").manifestLines("packs: [" + id + "]\n")
                .pack(TestRun.dir("life-" + id + "-" + System.nanoTime()));
    }

    private MvcResult post(String path, Map<String, String> body) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(body))).andReturn();
    }

    private JsonNode ok(MvcResult r) throws Exception {
        assertThat(r.getResponse().getStatus()).as(r.getResponse().getContentAsString()).isEqualTo(200);
        return JSON.readTree(r.getResponse().getContentAsString());
    }

    /** The states the module's rows went through, as the override store told them. */
    private List<String> watch(String id, AtomicBoolean on) {
        List<String> seen = new CopyOnWriteArrayList<>();
        overrides.onChange(docs -> docs.stream().filter(d -> on.get() && OverrideStore.MODULE.equals(d.scope()) && id.equals(d.name()))
                .forEach(d -> seen.add(d.removed() ? (ModuleSetStore.unset(d) ? "unset" : "removed") : ModuleSetDocument.read(d.document()).state().word())));
        return seen;
    }

    @Test
    void anAddGoesStagedThenActiveAndARemoveLeavingThenRemoved() throws Exception {
        String id = "lifealpha";
        AtomicBoolean on = new AtomicBoolean(true);
        List<String> seen = watch(id, on);
        List<String> rowsAt = new CopyOnWriteArrayList<>();
        ledger.getIfAvailable().onChange(entries -> {
            if (on.get() && entries.stream().anyMatch(e -> id.equals(e.name()))) {
                rowsAt.add(store.row(id).map(r -> ModuleSetDocument.read(r.document()).state().word()).orElse("none"));
            }
        });
        Path file = pkg(id);
        JsonNode a = ok(post("/api/v1/admin/modules/add", Map.of("file", file.toString(), "reason", "the lifecycle test", "entitle", "admins")));
        added.add(id);
        assertThat(a.toString()).contains("is installed");
        assertThat(seen).containsExactly("staged", "active");
        assertThat(rowsAt).as("the access rows are written once, before the document is active").containsExactly("staged");
        ModuleSetDocument doc = ModuleSetDocument.read(store.row(id).orElseThrow().document());
        assertThat(doc.sha256()).as("the file's SHA-256 is filled (a peer checks a pulled file by it)").matches("[0-9a-f]{64}");
        assertThat(doc.sha256()).isEqualTo(sha256(ModuleSetPlan.plan(env).added().resolve(file.getFileName())));
        assertThat(doc.contentHash()).matches("[0-9a-f]{64}");

        seen.clear();
        ok(post("/api/v1/admin/modules/remove", Map.of("module", id, "reason", "the lifecycle test")));
        on.set(false);
        assertThat(seen).containsExactly("leaving", "removed");
        assertThat(node.runtime().loaded(id)).isEmpty();
        assertThat(ModuleSetPlan.plan(env).added().resolve(file.getFileName())).as("the copied package goes with the removed row").doesNotExist();
    }

    @Test
    void anAddOfALeavingIdIsRefusedAndAStagedAddIsResumedByItsId() throws Exception {
        String id = "lifebeta";
        Path file = pkg(id);
        ok(post("/api/v1/admin/modules/add", Map.of("file", file.toString(), "reason", "the lifecycle test", "entitle", "everyone")));
        added.add(id);
        StampedDocument active = store.row(id).orElseThrow();
        ModuleSetDocument d = ModuleSetDocument.read(active.document());

        // a leaving document (another node's removal under way): an add is refused in words
        store.put(new ModuleSetDocument(id, d.version(), d.contentHash(), d.sha256(), ModuleSetDocument.State.LEAVING, d.entitle(), "", "root"), "test", "root");
        MvcResult refused = post("/api/v1/admin/modules/add", Map.of("module", id, "reason", "the lifecycle test"));
        assertThat(refused.getResponse().getStatus()).isEqualTo(409);
        assertThat(refused.getResponse().getContentAsString()).contains("finish the removal first");

        // a staged document (an add whose wait ran out): module add by its id resumes and goes
        store.put(new ModuleSetDocument(id, d.version(), d.contentHash(), d.sha256(), ModuleSetDocument.State.STAGED, d.entitle(), "", "root"), "test", "root");
        sets.reconcile("the test", false);
        JsonNode resumed = ok(post("/api/v1/admin/modules/add", Map.of("module", id, "reason", "the lifecycle test")));
        assertThat(resumed.toString()).contains("is installed");
        assertThat(ModuleSetDocument.read(store.row(id).orElseThrow().document()).state()).isEqualTo(ModuleSetDocument.State.ACTIVE);
        assertThat(node.runtime().loaded(id)).isPresent();
    }

    @Test
    void aFollowersPassWritesNothingAndTheModulesEventComesFromThePassOnce() throws Exception {
        String id = "lifegamma";
        List<ModuleEvents.Changed> heard = new CopyOnWriteArrayList<>();
        AutoCloseable listening = events.listen(o -> {
            if (o instanceof ModuleEvents.Changed c && c.user() == null && c.modules().isEmpty()) {   // the set event (role rows name their ids)
                heard.add(c);
            }
        });
        try {
            ok(post("/api/v1/admin/modules/add", Map.of("file", pkg(id).toString(), "reason", "the lifecycle test", "entitle", "everyone")));
            added.add(id);
            await(() -> !heard.isEmpty());
            Thread.sleep(1_500);
            assertThat(heard).as("one event, from the follower's pass, for the one change").hasSize(1);
        } finally {
            listening.close();
        }

        // a follower's pass over a row another node wrote: no write to the store, the ledger or the audit
        AtomicInteger writes = new AtomicInteger();
        com.ash.drishti.identity.SwitchLedger l = ledger.getIfAvailable();
        int ledgerBefore = l.entries().size();
        long ledgerVersion = l.version();
        ModuleSetStore counting = new ModuleSetStore(new ModuleSetStore.Ledger() {
            @Override
            public List<? extends StampedDocument> entries() {
                return overrides.entries();
            }

            @Override
            public StampedDocument set(String scope, String name, String document, boolean removed, String reason, String actor) {
                writes.incrementAndGet();
                return overrides.set(scope, name, document, removed, reason, actor);
            }
        });
        overrides.set(OverrideStore.MODULE, id, "", true, "another node removed it", "root");     // the row a follower learns by gossip
        ModuleSets follower = new ModuleSets(env, () -> node, () -> counting, traffic, () -> null, () -> accessRows, () -> null);
        follower.follow("the module set changed");
        await(() -> node.runtime().loaded(id).isEmpty());
        assertThat(writes.get()).as("a follower writes no document").isZero();
        assertThat(l.version()).as("nor a ledger row").isEqualTo(ledgerVersion);
        assertThat(l.entries()).hasSize(ledgerBefore);
    }

    private static String sha256(Path p) throws Exception {
        return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(p)));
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
