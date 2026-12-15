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
package com.ash.drishtiplatform.framework.server.live.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.ash.drishtiplatform.lake.tck.TestRoots;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Drishti kinds never go through an MCP server (A6 D6): no feed of any shipped or test MCP server file ({@code mcp/*.yaml} and {@code *.yaml.example}
 * under the repository) is named as a kind of the data contracts, and the MCP feed classes name nothing of the kind sources, so a kind table can
 * never be read from {@code McpLiveStream}. A kind has one door (the router); SAJHA's tools are for data Drishti does not hold.
 */
@Tag("kernel")
class McpKindsGuardTest {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    private static Path root() {
        return Path.of(TestRoots.module()).getParent().getParent();
    }

    /** The Drishti AI checkout (DRISHTI_AI_HOME, else the sibling folder drishti-ai), where the shipped MCP server examples live. */
    private static Path aiHome() {
        String env = System.getenv("DRISHTI_AI_HOME");
        return env != null && !env.isBlank() ? Path.of(env) : root().getParent().resolve("drishti-ai");
    }

    private static String norm(String s) {
        return s.toLowerCase(Locale.ROOT).replace('_', '-');
    }

    private static List<Path> walk(Path dir) throws IOException {
        try (Stream<Path> s = Files.walk(dir)) {
            return s.filter(Files::isRegularFile).filter(p -> !p.toString().contains("/target/") && !p.toString().contains("/node_modules/") && !p.toString().contains("/.git/")).toList();
        }
    }

    /** The kinds of the data contracts: the stem of every {@code <kind>.contract.yaml}. */
    static Set<String> kinds() throws IOException {
        Set<String> out = new HashSet<>();
        for (Path p : walk(root())) {
            String n = p.getFileName().toString();
            if (n.endsWith(".contract.yaml")) {
                out.add(norm(n.substring(0, n.length() - ".contract.yaml".length())));
            }
        }
        return out;
    }

    @Test
    void noFeedOfAnyMcpFileIsNamedAsAKind() throws IOException {
        Set<String> kinds = kinds();
        assertThat(kinds).as("the contracts are found").hasSizeGreaterThan(20).contains("bond");
        List<String> files = new ArrayList<>();
        List<String> bad = new ArrayList<>();
        Path ai = aiHome();
        List<Path> scanned = new ArrayList<>(walk(root()));
        if (Files.isDirectory(ai.resolve("config/mcp"))) {
            scanned.addAll(walk(ai.resolve("config/mcp")));          // the shipped examples live in the Drishti AI checkout
        }
        for (Path p : scanned) {
            String n = p.getFileName().toString();
            boolean mcpFile = p.getParent() != null && "mcp".equals(p.getParent().getFileName().toString()) && (n.endsWith(".yaml") || n.endsWith(".yml") || n.endsWith(".yaml.example"));
            if (!mcpFile) {
                continue;
            }
            files.add(p.startsWith(root()) ? root().relativize(p).toString() : "config/mcp/" + n);
            JsonNode tables = YAML.readTree(Files.readString(p)).path("streams").path("tables");
            tables.fieldNames().forEachRemaining(t -> {
                if (kinds.contains(norm(t))) {
                    bad.add(p.getFileName() + ": streams.tables." + t + " is a Drishti kind");
                }
            });
        }
        if (Files.isDirectory(ai.resolve("config/mcp"))) {
            assertThat(files).as("the shipped example of the Drishti AI checkout is scanned").contains("config/mcp/sajha-streams.yaml.example");
        }
        assertThat(bad).isEmpty();
    }

    @Test
    void theMcpFeedClassesNameNothingOfTheKindSources() throws IOException {
        Path dir = root().resolve("capabilities/drishti-cap-live-tables/src/main/java/com/ash/drishtiplatform/framework/server/live/mcp");
        List<Path> sources = walk(dir).stream().filter(p -> p.toString().endsWith(".java")).toList();
        assertThat(sources).hasSizeGreaterThanOrEqualTo(4);
        List<String> bad = new ArrayList<>();
        for (Path p : sources) {
            String code = Files.readString(p);
            for (String banned : List.of("KindStream", "KindSnapshot", "KindBindings", "KindRows", "SourceRouter", "EntityDocument", "LiveSources")) {
                if (code.contains(banned)) {
                    bad.add(p.getFileName() + " names " + banned);
                }
            }
        }
        assertThat(bad).as("an MCP feed never reads or writes a Drishti kind").isEmpty();
    }
}
