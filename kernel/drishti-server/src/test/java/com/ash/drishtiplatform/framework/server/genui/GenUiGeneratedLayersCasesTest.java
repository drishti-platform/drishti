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
package com.ash.drishtiplatform.framework.server.genui;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The generated-path cases every host of generated Sutras runs (Rachana {@code spec/1/genui/generated-layers-cases.json}, packaged with
 * rachana-core as {@code rachana/genui/generated-layers-cases.json}): the server's page rules ({@link GenUiAppPageRules}) give
 * exactly the expected problems of the codes they judge (RGK-210, RGK-211, RGK-134). RGK-212 and RGK-213 are the application check's (the
 * check_code report's ladder, the code permission) and RGK-214 the layers'; their cases are held to "no page-rule problem" here. Read from
 * the class path, else from {@code DRISHTI_RACHANA_HOME}'s spec folder; never skipped: a build without the file fails.
 */
@Tag("kernel")
class GenUiGeneratedLayersCasesTest {

    static final String RESOURCE = "rachana/genui/generated-layers-cases.json";
    static final Set<String> JUDGED = Set.of("RGK-210", "RGK-211", "RGK-134");

    static JsonNode cases() throws IOException {
        try (InputStream in = GenUiGeneratedLayersCasesTest.class.getClassLoader().getResourceAsStream(RESOURCE)) {
            if (in != null) {
                return new ObjectMapper().readTree(in);
            }
        }
        String home = System.getenv("DRISHTI_RACHANA_HOME");
        Path file = home == null ? null : Path.of(home, "spec", "1", "genui", "generated-layers-cases.json");
        assertThat(file).as("the shared cases: on the class path (" + RESOURCE + ", rachana-core) or under DRISHTI_RACHANA_HOME").isNotNull();
        assertThat(file).exists();
        return new ObjectMapper().readTree(Files.readString(file));
    }

    @Test
    void theServersPageRulesGiveTheSharedCasesAnswers() throws IOException {
        JsonNode all = cases().path("cases");
        assertThat(all.size()).isPositive();
        List<String> wrong = new ArrayList<>();
        for (JsonNode c : all) {
            JsonNode ctx = c.path("context");
            List<String> layers = new ArrayList<>();
            ctx.path("layers").forEach(l -> layers.add(l.asText()));
            List<String> offered = null;
            if (ctx.has("offered")) {
                offered = new ArrayList<>();
                for (JsonNode k : ctx.path("offered")) {
                    offered.add(k.asText());
                }
            }
            Set<String> expected = new TreeSet<>();
            c.path("expect").forEach(e -> {
                if (JUDGED.contains(e.path("code").asText())) {
                    expected.add(e.path("code").asText() + " " + e.path("path").asText());
                }
            });
            Set<String> got = new TreeSet<>();
            for (GenUiAppFolder.Problem p : GenUiAppPageRules.check("gen.sutra.yaml", c.path("sutra").asText(), offered, layers.contains("elements"), Set.of())) {
                if (JUDGED.contains(p.code())) {
                    got.add(p.code() + " " + p.path());
                }
            }
            if (!got.equals(expected)) {
                wrong.add(c.path("id").asText() + ": expected " + expected + ", the server says " + got);
            }
        }
        assertThat(wrong).as("cases where the server's page rules differ from the shared file").isEmpty();
    }
}
