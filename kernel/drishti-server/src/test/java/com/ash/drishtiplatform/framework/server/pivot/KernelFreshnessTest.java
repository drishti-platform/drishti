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
package com.ash.drishtiplatform.framework.server.pivot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.ash.drishtiplatform.api.kernel.services.Kernel;
import com.ash.drishtiplatform.framework.server.ConnectorFixtures;
import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Staleness end to end (i10b): a file connector whose {@code stale-after} is 0s is behind as soon as it has files, so the kernel API's
 * (preview) {@code Freshness.staleSince(kind)} gives the time of its newest file and the server's pivot answer carries it as {@code marks.staleSince}.
 * A kind none serves says nothing.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.connectors-dir=${drishti.test.dir}/connectors/kernel-freshness", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db"})
@AutoConfigureMockMvc
class KernelFreshnessTest {

    static Path root;

    static {
        ConnectorFixtures.copy("kernel-freshness");
    }

    @DynamicPropertySource
    static void lake(DynamicPropertyRegistry r) throws Exception {
        root = com.ash.drishtiplatform.framework.server.TestRun.temp("drishti-kernel-freshness-lake");
        Path f = root.resolve("2026-10-08").resolve("trade.jsonl");
        Files.createDirectories(f.getParent());
        Files.write(f, List.of("{\"id\":\"L-1\",\"desk\":\"DESK-A\",\"notional\":10.0}", "{\"id\":\"L-2\",\"desk\":\"DESK-B\",\"notional\":20.0}"), StandardCharsets.UTF_8);
        r.add("test-connectors.late-lake.root", () -> root.toString());
    }

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired Kernel kernel;
    final ObjectMapper json = new ObjectMapper();

    @Test
    void aStaleSourceIsBehindForTheKernelApiAndTheMarksSayHowLong() throws Exception {
        Instant newest = Files.getLastModifiedTime(root.resolve("2026-10-08").resolve("trade.jsonl")).toInstant();
        assertThat(com.ash.drishtiplatform.api.kernel.preview.Freshness.of(kernel).staleSince("trade")).as("the oldest last update among the stale sources of the kind").hasValueSatisfying(s -> assertThat(s.toEpochMilli()).isEqualTo(newest.toEpochMilli()));
        assertThat(com.ash.drishtiplatform.api.kernel.preview.Freshness.of(kernel).staleSince("no-such-kind")).isEmpty();
        var res = mvc.perform(post("/api/v1/pivot/chart").header("Authorization", "Bearer " + tokens.mint("drishti-dev-admin", List.of("admin"), 300))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("view", Map.of("source", "trade", "rows", List.of("desk"),
                        "values", List.of(Map.of("measure", "count()", "as", "n"))), "chart", Map.of("kind", "bar"))))).andReturn();
        assertThat(res.getResponse().getStatus()).as(res.getResponse().getContentAsString()).isEqualTo(200);
        JsonNode marks = json.readTree(res.getResponse().getContentAsString()).path("marks");
        assertThat(marks.path("staleSince").asLong()).as("the mark: epoch milliseconds").isEqualTo(newest.toEpochMilli());
        assertThat(marks.path("count").asLong()).isPositive();
    }
}
