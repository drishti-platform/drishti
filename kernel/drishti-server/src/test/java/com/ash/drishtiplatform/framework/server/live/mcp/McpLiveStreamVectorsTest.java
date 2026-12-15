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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.net.JarURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The nine shared vectors of Rachana's live tables from MCP streams ({@code spec/1/vectors/mcp-streams}, read from the {@code rachana-conformance-cases}
 * jar: the one copy, never copied here): each is a recorded transcript of SAJHA's streaming tools and the patches, rows, feed states and epochs the
 * adapter must give. The Python adapter passes the same files, so the two adapters are one mapping.
 */
@Tag("kernel")
class McpLiveStreamVectorsTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String DIR = "spec/1/vectors/mcp-streams";

    /** The vectors in the jar, by name (source-order.json is a ranking of sources, not a transcript). */
    static Map<String, JsonNode> vectors() throws IOException {
        URL dir = McpLiveStreamVectorsTest.class.getClassLoader().getResource(DIR);
        assertThat(dir).as("the conformance cases jar carries " + DIR).isNotNull();
        Map<String, JsonNode> out = new LinkedHashMap<>();
        List<String> names = new ArrayList<>();
        if ("jar".equals(dir.getProtocol())) {
            JarURLConnection c = (JarURLConnection) dir.openConnection();
            for (JarEntry e : Collections.list(c.getJarFile().entries())) {
                if (e.getName().startsWith(DIR + "/") && e.getName().endsWith(".json")) {
                    names.add(e.getName());
                }
            }
        } else {
            try (var s = java.nio.file.Files.list(java.nio.file.Path.of(java.net.URI.create(dir.toString())))) {
                s.filter(p -> p.toString().endsWith(".json")).forEach(p -> names.add(DIR + "/" + p.getFileName()));
            }
        }
        java.util.Collections.sort(names);
        for (String n : names) {
            try (InputStream in = McpLiveStreamVectorsTest.class.getClassLoader().getResourceAsStream(n)) {
                out.put(n.substring(n.lastIndexOf('/') + 1, n.length() - ".json".length()), JSON.readTree(in));
            }
        }
        return out;
    }

    /** Replays a script: each call must be the next scripted one, an error entry throws. */
    static final class Scripted implements McpLiveStream.Tools {
        final JsonNode script;
        int i;

        Scripted(JsonNode script) {
            this.script = script;
        }

        @Override
        @SuppressWarnings("unchecked")
        public Map<String, Object> call(String tool, Map<String, Object> arguments) throws Exception {
            if (McpLiveStream.CLOSE_TOOL.equals(tool) && (i >= script.size() || !McpLiveStream.CLOSE_TOOL.equals(script.get(i).get("tool").asText()))) {
                return Map.of();                     // the host closes a subscription it will not use (an oversized state view): not part of the shared vectors
            }
            assertThat(i).as("unscripted call " + tool).isLessThan(script.size());
            JsonNode step = script.get(i++);
            assertThat(tool).as("call " + i).isEqualTo(step.get("tool").asText());
            if (step.has("error")) {
                throw new IllegalStateException(step.get("error").asText());
            }
            return JSON.convertValue(step.get("result"), LinkedHashMap.class);
        }
    }

    private static List<String> texts(JsonNode n) {
        List<String> out = new ArrayList<>();
        if (n != null) {
            n.forEach(x -> out.add(x.asText()));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static McpLiveStream make(Scripted tools, JsonNode cfg) {
        Map<String, Object> args = cfg.has("arguments") ? JSON.convertValue(cfg.get("arguments"), LinkedHashMap.class) : Map.of();
        McpLiveStream.Config c = McpLiveStream.Config.of(cfg.get("tool").asText(), args, texts(cfg.get("key")), texts(cfg.get("columns")), 1.0, 30.0);
        if (cfg.has("tail")) {
            c = new McpLiveStream.Config(c.tool(), c.arguments(), c.key(), c.columns(), cfg.get("tail").asInt(), c.waitMs(), c.poll(), c.pollFloor(), c.backoffMax(),
                    c.backoffAfter(), c.staleAfter(), c.offRetry(), c.linger());
        }
        return new McpLiveStream(tools, c, null, () -> 0.0, null);
    }

    /** A patch as the vectors write it: only the members it has. */
    private static JsonNode asJson(McpLiveStream.Patch p) {
        if (p == null) {
            return JSON.nullNode();
        }
        Map<String, Object> m = new LinkedHashMap<>();
        if (!p.update().isEmpty()) {
            m.put("update", p.update());
        }
        if (!p.add().isEmpty()) {
            m.put("add", p.add());
        }
        if (!p.remove().isEmpty()) {
            m.put("remove", p.remove());
        }
        return JSON.valueToTree(m);
    }

    @Test
    void everyVectorOfTheJarGivesTheSamePatchesRowsStatesAndEpochs() throws Exception {
        Map<String, JsonNode> all = vectors();
        assertThat(all.keySet()).containsExactly("appending-table", "expired-subscription-reopens", "gap-retention-resync", "log-reset-resync",
                "open-read-tombstone-duplicate", "snapshot-too-big", "source-error-and-recovery", "source-order", "tool-unknown-is-off");
        int ran = 0;
        for (Map.Entry<String, JsonNode> v : all.entrySet()) {
            if ("source-order".equals(v.getKey())) {
                continue;
            }
            JsonNode vec = v.getValue();
            Scripted tools = new Scripted(vec.get("script"));
            McpLiveStream s = make(tools, vec.get("config"));
            for (JsonNode step : vec.get("steps")) {
                JsonNode exp = step.get("expect");
                String at = v.getKey() + " " + step.get("do").asText();
                if ("snapshot".equals(step.get("do").asText())) {
                    if (exp.has("error")) {
                        assertThatThrownBy(s::snapshot).as(at).isInstanceOfSatisfying(McpLiveStream.FeedException.class,
                                e -> assertThat(e.code()).isEqualTo(exp.get("error").get("code").asText()))
                                .hasMessageContaining(exp.get("error").get("contains").asText());
                        continue;
                    }
                    assertThat((JsonNode) JSON.valueToTree(s.snapshot())).as(at).isEqualTo(exp.get("rows"));
                } else {
                    assertThat(asJson(s.readOnce())).as(at).isEqualTo(exp.get("patch"));
                }
                if (exp.has("feed")) {
                    assertThat(s.feed().state()).as(at + " feed").isEqualTo(exp.get("feed").asText());
                }
                if (exp.has("reason_contains")) {
                    assertThat(s.feed().reason()).as(at + " reason").contains(exp.get("reason_contains").asText());
                }
                if (exp.has("epoch")) {
                    assertThat(s.epoch()).as(at + " epoch").isEqualTo(exp.get("epoch").asInt());
                }
                if ("read".equals(step.get("do").asText()) && exp.has("rows")) {
                    assertThat((JsonNode) JSON.valueToTree(s.rows())).as(at + " rows").isEqualTo(exp.get("rows"));
                }
            }
            assertThat(tools.i).as(v.getKey() + ": every scripted call was made").isEqualTo(vec.get("script").size());
            ran++;
        }
        assertThat(ran).isEqualTo(8);
    }
}
