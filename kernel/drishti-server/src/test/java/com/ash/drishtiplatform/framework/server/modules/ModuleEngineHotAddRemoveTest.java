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

import com.ash.drishtiplatform.framework.enginehost.EngineHost;
import com.ash.drishtiplatform.framework.enginehost.HostedEngine;
import com.ash.drishtiplatform.framework.module.runtime.ModuleSnapshotRestore;
import com.ash.drishtiplatform.framework.module.runtime.TestModule;
import com.ash.drishtiplatform.framework.server.TestRun;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * The hosted engines follow the module set on a running server, through the real door ({@code POST /api/v1/admin/modules/add | remove}) with
 * the server's own engine registry: an engine whose file did not come or go keeps running when a module is added or removed; an engine whose
 * file comes, leaves and comes again is started, shut down and started again, and its switch acts on the engine that runs now.
 */
@Tag("kernel")
@ExtendWith(ModuleSnapshotRestore.class)
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.engine-lib.path=${drishti.test.dir}/hot-engine-lib", "drishti.engines.dir=${drishti.test.dir}/hot-engine-files"})
@AutoConfigureMockMvc
class ModuleEngineHotAddRemoveTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    /** Its file is the site's: there when the server starts, so the engine registry lists it as it lists every engine of a start. */
    private static final String AT_START = "group-totals";
    /** Its file comes with the module. */
    private static final String OF_MODULE = "wmean";

    @Autowired MockMvc mvc;
    @Autowired EngineHost host;
    @Autowired com.ash.drishtiplatform.framework.server.engines.EngineRegistry registry;

    private static String file(String id, String input, String kind) {
        return """
                drishti:
                  engines:
                    %s:
                      enabled: true
                      inputs:
                        %s: { kinds: [ %s ] }
                      access:
                        visibility: row-rules
                """.formatted(id, input, kind);
    }

    private static Path siteFile() {
        return TestRun.root().resolve("hot-engine-files").resolve(AT_START + ".yaml");
    }

    @BeforeAll
    static void engines() throws Exception {
        Path lib = Files.createDirectories(TestRun.root().resolve("hot-engine-lib"));
        Files.copy(Path.of(System.getProperty("engine.sample.jar")), lib.resolve("engine-sample-1.0.0.jar"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        Files.createDirectories(siteFile().getParent());
        Files.writeString(siteFile(), file(AT_START, "items", "item"));
    }

    @Test
    void theEnginesFollowTheModuleSet() throws Exception {
        awaitState(AT_START, "running");
        assertThat(registry.known(AT_START)).as("listed by the server's engine registry since the start").isTrue();
        HostedEngine atStart = host.require(AT_START);
        Path plain = new TestModule("hotplain").functions("[{word: HOTPLAIN}]").pack(TestRun.dir("hot-plain-" + System.nanoTime()));
        Path brings = new TestModule("hotengine").functions("[{word: HOTENGINE}]")
                .manifestLines("compute:\n  engines:\n    - {id: " + OF_MODULE + ", required: true, version: \">=1.0\"}\n")
                .file("engines/" + OF_MODULE + ".yaml", file(OF_MODULE, "observations", "observation")).pack(TestRun.dir("hot-engine-" + System.nanoTime()));

        // a module that brings no engine comes and goes: the engines keep running, the same ones
        add(plain);
        assertThat(state(AT_START)).as("a module without engines was added").isEqualTo("running");
        assertThat(host.require(AT_START)).isSameAs(atStart);

        // a module with an engine comes, goes and comes again
        add(brings);
        awaitState(OF_MODULE, "running");
        remove("hotengine");
        assertThat(state(OF_MODULE)).as("its file left with the module").isEqualTo("not configured");
        add(brings);
        awaitState(OF_MODULE, "running");
        switchOffAndOn(OF_MODULE);                                       // listed with the engine switches from its arrival, not from the next start
        mvc.perform(get("/api/v1/admin/engines")).andExpect(r -> assertThat(r.getResponse().getContentAsString()).contains("\"" + OF_MODULE + "\""));
        remove("hotengine");
        assertThat(host.require(AT_START)).as("no change of another module touched it").isSameAs(atStart);
        assertThat(state(AT_START)).isEqualTo("running");

        // the file of an engine the registry lists since the start leaves and comes again (the module of the start, removed and added)
        Files.delete(siteFile());
        remove("hotplain");
        assertThat(state(AT_START)).as("its file left").isEqualTo("not configured");
        Files.writeString(siteFile(), file(AT_START, "items", "item"));
        add(plain);
        awaitState(AT_START, "running");
        assertThat(host.require(AT_START)).isNotSameAs(atStart);
        switchOffAndOn(AT_START);
        remove("hotplain");
    }

    /** Admin's switch acts on the engine that runs now. */
    private void switchOffAndOn(String id) throws Exception {
        for (boolean on : new boolean[] {false, true}) {
            registry.apply(java.util.List.of(new com.ash.drishtiplatform.framework.server.engines.EngineRegistry.Change(id, on)), "the engine test", "root", false, false);
            awaitState(id, on ? "running" : "off");
        }
    }

    private void add(Path file) throws Exception {
        change("add", Map.of("file", file.toString(), "reason", "the engine test", "entitle", "everyone"));
    }

    private void remove(String id) throws Exception {
        change("remove", Map.of("module", id, "reason", "the engine test"));
    }

    private void change(String what, Map<String, String> body) throws Exception {
        MvcResult r = mvc.perform(post("/api/v1/admin/modules/" + what).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body))).andReturn();
        assertThat(r.getResponse().getStatus()).as(r.getResponse().getContentAsString()).isEqualTo(200);
    }

    private String state(String id) {
        return host.engine(id).map(HostedEngine::state).orElse("unknown");
    }

    private void awaitState(String id, String wanted) throws Exception {
        long end = System.nanoTime() + java.time.Duration.ofSeconds(30).toNanos();
        while (!wanted.equals(state(id)) && System.nanoTime() < end) {
            Thread.sleep(50);
        }
        assertThat(state(id)).as("%s; Admin, Engines says: %s", host.engine(id).map(HostedEngine::words).orElse(""),
                mvc.perform(get("/api/v1/admin/engines/host")).andReturn().getResponse().getContentAsString()).isEqualTo(wanted);
    }
}
