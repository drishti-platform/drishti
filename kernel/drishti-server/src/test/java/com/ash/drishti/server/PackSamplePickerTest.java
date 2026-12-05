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
package com.ash.drishti.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishti.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * R6, the designer's sample for a pack Sutra ({@code POST /builder/designs/{id}/samples {pack: true}}): the first record of the pack's own samples
 * from the folder {@code pack.yaml} names (a module's {@code testdata/<pack>/samples}; a pack that extends another reads that one's); and, when an
 * installed module brings none, the first record of the Sutra's kind in the lake that the signed-in person may read (their row rule applied), kept
 * as a reference.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.security.roles.designer.kinds[0]=trade",
        "drishti.security.roles.desk-b.kinds[0]=trade", "drishti.security.roles.desk-b.rows.trade=DESK = 'B'",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/pack-picker-${random.uuid}/identity.db",
        "drishti.builder.designs.dir=${drishti.test.dir}/pack-picker-files-${random.uuid}"})
@AutoConfigureMockMvc
class PackSamplePickerTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Path ROOT = root();
    private static final Path MODULE = ROOT.resolve("modules/pk");

    private static final String SUTRA = """
            rachana: 1.2
            sutra: %s
            version: 1
            match: { kind: trade, where: "$.SOURCE_SYSTEM == '%s' && $.PRODUCT_TYPE == 'SWAP'", priority: 900 }
            title: { id: $.TRADE_ID }
            panels:
              - { id: notes, kind: markdown, text: hi }
            """;

    @DynamicPropertySource
    static void dirs(DynamicPropertyRegistry r) {
        r.add("drishti.rachana.dirs", () -> String.join(",", MODULE.resolve("packs/inmod/sutras").toString(), MODULE.resolve("packs/child/sutras").toString(),
                MODULE.resolve("packs/bare/sutras").toString()));
        r.add("drishti.sources.plugins.demo.settings.dirs", () -> ROOT.resolve("lake").toString());       // the lake the install reads: not the module's test data
    }

    /** A module {@code pk} with three packs: inmod (names its samples), child (extends inmod, names none), bare (names none, as an install's). */
    private static Path root() {
        try {
            Path r = TestRun.temp("drishti-pack-picker-");
            Path m = r.resolve("modules/pk");
            Files.createDirectories(m);
            Files.writeString(m.resolve("module.yaml"), "id: pk\n");
            pack(m, "inmod", "pack: inmod\nsamples: ${module.dir}/testdata/inmod/samples\n", "pk-inmod", "PKSYS");
            pack(m, "child", "pack: child\nextends: [inmod]\n", "pk-child", "PKSYS");
            pack(m, "bare", "pack: bare\n", "pk-bare", "LAKESYS");
            Path samples = Files.createDirectories(m.resolve("testdata/inmod/samples"));
            Files.writeString(samples.resolve("trade.jsonl"), """
                    {"TRADE_ID":"PK-1","SOURCE_SYSTEM":"PKSYS","PRODUCT_TYPE":"FUTURE"}
                    {"TRADE_ID":"PK-2","SOURCE_SYSTEM":"PKSYS","PRODUCT_TYPE":"SWAP"}
                    """);
            Files.writeString(samples.resolve("catalog.jsonl"), "{\"kind\":\"trade\",\"id\":\"PK-1\"}\n{\"kind\":\"trade\",\"id\":\"PK-2\"}\n");
            Path lake = Files.createDirectories(r.resolve("lake"));
            Files.writeString(lake.resolve("trade.jsonl"), """
                    {"TRADE_ID":"LK-1","SOURCE_SYSTEM":"LAKESYS","PRODUCT_TYPE":"FUTURE","DESK":"B"}
                    {"TRADE_ID":"LK-2","SOURCE_SYSTEM":"LAKESYS","PRODUCT_TYPE":"SWAP","DESK":"A"}
                    {"TRADE_ID":"LK-3","SOURCE_SYSTEM":"LAKESYS","PRODUCT_TYPE":"SWAP","DESK":"B"}
                    """);
            Files.writeString(lake.resolve("catalog.jsonl"), "{\"kind\":\"trade\",\"id\":\"LK-1\"}\n{\"kind\":\"trade\",\"id\":\"LK-2\"}\n{\"kind\":\"trade\",\"id\":\"LK-3\"}\n");
            return r;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void pack(Path module, String name, String yaml, String sutra, String system) throws IOException {
        Path p = Files.createDirectories(module.resolve("packs/" + name + "/sutras"));
        Files.writeString(module.resolve("packs/" + name + "/pack.yaml"), yaml);
        Files.writeString(p.resolve(sutra + ".v1.sutra.yaml"), SUTRA.formatted(sutra, system));
    }

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;

    private String as(String user, String role) {
        return "Bearer " + tokens.mint(user, List.of(role), 300);
    }

    private ResultActions call(String method, String url, String who, String body) throws Exception {
        var b = "GET".equals(method) ? get(java.net.URI.create(url)) : post(java.net.URI.create(url));
        b.header("Authorization", who);
        if (body != null) {
            b.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(b);
    }

    private JsonNode ok(ResultActions r) throws Exception {
        return JSON.readTree(r.andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString());
    }

    /** Opens a design of the Sutra, asks for its pack sample and returns the sample names and types the design holds. */
    private List<String> picked(String who, String base) throws Exception {
        String id = ok(call("POST", "/api/v1/builder/designs", who, "{\"kind\":\"trade\",\"base\":\"" + base + "@1\"}")).path("id").asText();
        JsonNode d = ok(call("POST", "/api/v1/builder/designs/" + id + "/samples", who, "{\"pack\":true}"));
        List<String> out = new ArrayList<>();
        d.path("samples").forEach(s -> out.add(s.path("name").asText() + "|" + s.path("type").asText()));
        return out;
    }

    @Test
    void aPacksFirstMatchingSampleComesFromTheFolderItsPackYamlNames() throws Exception {
        assertThat(picked(as("pk-a", "designer"), "pk-inmod")).containsExactly("pack sample PK-2|document");        // PK-1 is a FUTURE: the match does not hold
    }

    @Test
    void aPackThatExtendsAnotherReadsTheSamplesOfThePackItExtends() throws Exception {
        assertThat(picked(as("pk-b", "designer"), "pk-child")).containsExactly("pack sample PK-2|document");
    }

    @Test
    void anInstallWithNoTestDataTakesTheFirstRecordOfTheKindThePersonMayReadAsAReference() throws Exception {
        // bare names no samples: the lake's first LAKESYS swap the person may read; desk A is LK-2, but desk-b may see only desk B
        assertThat(picked(as("pk-c", "designer"), "pk-bare")).containsExactly("trade LK-2|ref");
        assertThat(picked(as("pk-d", "desk-b"), "pk-bare")).containsExactly("trade LK-3|ref");
    }
}
