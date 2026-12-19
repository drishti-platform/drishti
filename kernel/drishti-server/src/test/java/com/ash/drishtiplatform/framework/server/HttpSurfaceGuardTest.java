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
package com.ash.drishtiplatform.framework.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.lake.tck.TestRoots;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The HTTP surface guard (API 1.0, i12 C4): the routes the server's OpenAPI document lists under {@code /api/v1} are compared with the
 * pinned surface of the drishti-api artefact on the class path ({@link HttpSurface}). A {@code stable} route removed or renamed fails, and
 * so does a route with no line. The routes served are written to {@code target/http-surface/routes.txt} first, the input of
 * {@code python tools/api_surface.py --write}. No network, no running server: the document comes from this booted test context. The
 * context holds every route the product ships only while this module's capabilities are the shipped application's: the second test keeps
 * the two lists equal.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false"})
@AutoConfigureMockMvc
class HttpSurfaceGuardTest {
    static final Set<String> METHODS = Set.of("get", "put", "post", "delete", "patch");

    @Autowired MockMvc mvc;

    @Test
    void theServedRoutesKeepThePublishedSurface() throws Exception {
        String doc = mvc.perform(get("/api/docs")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        Set<String> served = new TreeSet<>();
        Iterator<Map.Entry<String, JsonNode>> paths = new ObjectMapper().readTree(doc).path("paths").fields();
        while (paths.hasNext()) {
            Map.Entry<String, JsonNode> p = paths.next();
            if (!p.getKey().startsWith("/api/v1/")) {
                continue;
            }
            p.getValue().fieldNames().forEachRemaining(m -> {
                if (METHODS.contains(m)) {
                    served.add(m.toUpperCase(java.util.Locale.ROOT) + " " + p.getKey());
                }
            });
        }
        assertThat(served).as("the OpenAPI document lists the /api/v1 routes").contains("GET /api/v1/version");
        Path out = Path.of(System.getProperty("lake.module.root"), "target", "http-surface", "routes.txt");   // tools/api_surface.py reads it there
        Files.createDirectories(out.getParent());
        Files.writeString(out, String.join("\n", served) + "\n", StandardCharsets.UTF_8);

        String pin = HttpSurface.read(getClass().getClassLoader());
        assertThat(pin).as("the drishti-api artefact on the class path carries " + HttpSurface.RESOURCE + " (drishti-api 1.0 or later)").isNotNull();
        assertThat(HttpSurface.problems(HttpSurface.parse(pin), served)).as("the published HTTP surface (drishti-api spec/http/surface-1.0.txt)").isEmpty();
    }

    /** The {@code drishti-cap-*} artefacts of this module's pom and of {@code packaging/drishti-app}'s are one list, so no shipped route is unguarded. */
    @Test
    void theGuardedCapabilitiesAreTheShippedOnes() throws Exception {
        Set<String> here = capabilities(Path.of(TestRoots.module(), "pom.xml"));
        assertThat(here).as("this module names capabilities").isNotEmpty();
        assertThat(here).as("kernel/drishti-server's drishti-cap-* = packaging/drishti-app's").isEqualTo(capabilities(Path.of(TestRoots.repo(), "packaging", "drishti-app", "pom.xml")));
    }

    private static Set<String> capabilities(Path pom) throws java.io.IOException {
        Set<String> out = new TreeSet<>();
        Matcher m = Pattern.compile("<artifactId>(drishti-cap-[a-z0-9-]+)</artifactId>").matcher(Files.readString(pom, StandardCharsets.UTF_8));
        while (m.find()) {
            out.add(m.group(1));
        }
        return out;
    }
}
