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

import com.ash.drishti.rachana.SutraRegistry;
import com.ash.drishti.server.security.TokenVerifier;
import com.ash.lake.tck.TestRoots;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/**
 * H2: a screen whose inline table, record and tabs panels became uses of the Rachana Core fragments draws exactly what the inline
 * panels drew. The Sutras as they were are kept under {@code src/test/resources/sutra-next-h2/<pack>/<name>.sutra.yaml} (version 99,
 * so they replace the converted ones when set beside them); the view of each kind's first committed sample is read with the converted
 * Sutra, then with the old one, for a reader who sees everything and for one whose role masks fields, and the two compared with the
 * moment and the layout's name left out. A panel key that was absent or null before and is empty now is reported, never silently let by.
 */
abstract class H2PanelEquivalence {

    static final Set<String> VOLATILE = Set.of("fingerprint", "layout", "fetchedAt", "generation", "builtAt", "tookMs", "elapsedMs", "servedBy", "timings", "phone", "requestId");   // requestId: a compute panel's per-call correlation id
    static final ObjectMapper JSON = new ObjectMapper();
    /** Old Sutras of kinds with no committed sample to draw, each with why (i9: draw a derived kind from an id its source names). */
    static final Map<String, String> UNDRAWN = Map.of(
            "gleif/lei-group.sutra.yaml", "derived from lei-entity, no sample of its own",
            "gleif/lei-browse.sutra.yaml", "a lei-group screen: derived from lei-entity, no sample of its own",
            "gleif/lei-country.sutra.yaml", "derived from lei-entity, no sample of its own",
            "gleif/lei-countries.sutra.yaml", "a lei-country screen: derived from lei-entity, no sample of its own",
            "us-equities/price-history.sutra.yaml", "live prices only, internal use: no data is shipped",
            "world-economy/country-group.sutra.yaml", "derived from the economies, no sample of its own",
            "market-data/equity-beta.sutra.yaml", "computed when asked (the reactive equity-analytics connector), no sample of its own",
            "trading/book-desk.sutra.yaml", "a portfolio-trades page, derived from the trades: no sample of its own");

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired SutraRegistry sutras;

    /** The packs whose old Sutras (folders of sutra-next-h2) this test proves. */
    abstract List<String> packs();

    static Path site(String name) throws Exception {
        Path site = TestRun.root().resolve(Path.of("h2-" + name, "sutras"));
        Files.createDirectories(site);
        try (var s = Files.list(site)) {
            for (Path f : s.toList()) {
                Files.delete(f);
            }
        }
        return site;
    }

    abstract Path siteDir();

    private static final Pattern KIND = Pattern.compile("(?m)^match:\\s*\\{\\s*kind:\\s*([\\w-]+)");

    /** The first committed sample id of each kind of a pack. */
    static Map<String, String> samples(String pack) throws Exception {
        Map<String, String> first = new LinkedHashMap<>();
        try (var w = Files.walk(Path.of(TestRoots.repo()), 8)) {
            for (Path c : w.filter(p -> p.endsWith(Path.of(pack, "samples", "catalog.jsonl")) && !p.toString().contains("/target/")).toList()) {
                for (String line : Files.readAllLines(c)) {
                    if (!line.isBlank()) {
                        JsonNode e = JSON.readTree(line);
                        first.putIfAbsent(e.path("kind").asText(), e.path("id").asText());
                    }
                }
            }
        }
        return first;
    }

    /** The old Sutras: file name -> {kind, text}. */
    List<String[]> olds() throws Exception {
        List<String[]> out = new ArrayList<>();
        for (String pack : packs()) {
            Path dir = Path.of(TestRoots.repo(), "testing", "drishti-modules-it", "src", "test", "resources", "sutra-next-h2", pack)   /* this module's own folder: lake.module.root names the server's */;
            if (!Files.isDirectory(dir)) {
                continue;
            }
            Map<String, String> sample = samples(pack);
            try (var s = Files.list(dir)) {
                for (Path f : s.sorted().toList()) {
                    String text = Files.readString(f);
                    Matcher m = KIND.matcher(text);
                    String kind = m.find() ? m.group(1) : f.getFileName().toString().replace(".sutra.yaml", "");
                    out.add(new String[] {pack, f.getFileName().toString(), kind, sample.getOrDefault(kind, ""), f.toString()});
                }
            }
        }
        return out;
    }

    /** The view once its links are resolved: a link still being resolved says {@code pending} and is asked again (at most 10 s). */
    JsonNode read(String kind, String id, String role) throws Exception {
        JsonNode v = readOnce(kind, id, role);
        for (int i = 0; i < 40 && v.toString().contains("\"status\":\"pending\""); i++) {
            Thread.sleep(250);
            v = readOnce(kind, id, role);
        }
        return v;
    }

    JsonNode readOnce(String kind, String id, String role) throws Exception {
        var r = mvc.perform(get("/api/v1/views/" + kind + "/" + id).header("Authorization", "Bearer " + tokens.mint("u-" + role, List.of(role), 300)))
                .andReturn().getResponse();
        String body = r.getContentAsString(StandardCharsets.UTF_8);
        assertThat(r.getStatus()).as("GET /api/v1/views/" + kind + "/" + id + " as " + role + ": " + body.substring(0, Math.min(400, body.length())))
                .isEqualTo(200);
        return JSON.readTree(body);
    }

    static JsonNode normal(JsonNode n, boolean dropNulls) {
        if (n instanceof ObjectNode o) {
            for (Iterator<String> it = o.fieldNames(); it.hasNext(); ) {
                String f = it.next();
                if (VOLATILE.contains(f) || dropNulls && o.get(f).isNull()) {
                    it.remove();
                }
            }
            o.forEach(c -> normal(c, dropNulls));
        } else if (n != null && n.isArray()) {
            n.forEach(c -> normal(c, dropNulls));
        }
        return n;
    }

    /** The paths where two answers differ, each with both values (inline before, converted after). */
    static void paths(String at, JsonNode a, JsonNode b, List<String> out) {
        if (a != null && b != null && a.isObject() && b.isObject()) {
            java.util.Set<String> keys = new java.util.TreeSet<>();
            a.fieldNames().forEachRemaining(keys::add);
            b.fieldNames().forEachRemaining(keys::add);
            keys.forEach(k -> paths(at + "." + k, a.get(k), b.get(k), out));
        } else if (a != null && b != null && a.isArray() && b.isArray() && a.size() == b.size()) {
            for (int i = 0; i < a.size(); i++) {
                paths(at + "[" + i + "]", a.get(i), b.get(i), out);
            }
        } else if (a == null || !a.equals(b)) {
            String x = String.valueOf(a);
            String y = String.valueOf(b);
            out.add(at + ": inline " + x.substring(0, Math.min(120, x.length())) + " / converted " + y.substring(0, Math.min(120, y.length())));
        }
    }

    static String same(JsonNode view, boolean dropNulls) {
        return normal(view.deepCopy(), dropNulls).toString().replaceAll("Sutra ([\\w-]+) v\\d+", "Sutra $1 vN");
    }

    void proveSame() throws Exception {
        List<String[]> olds = olds();
        assertThat(olds).as("old Sutras of " + packs()).isNotEmpty();
        Map<String, JsonNode[]> after = new LinkedHashMap<>();
        List<String> missing = new ArrayList<>();
        for (String[] o : olds) {
            if (o[3].isEmpty() && UNDRAWN.containsKey(o[0] + "/" + o[1])) {
                System.out.println("H2 not drawn: " + o[0] + "/" + o[1] + ": " + UNDRAWN.get(o[0] + "/" + o[1]));
                continue;
            }
            if (o[3].isEmpty()) {
                missing.add(o[0] + "/" + o[1] + " (no committed sample of " + o[2] + ")");
                continue;
            }
            after.put(o[0] + "/" + o[1], new JsonNode[] {read(o[2], o[3], "full"), read(o[2], o[3], "masked")});
        }
        List<Path> copied = new ArrayList<>();
        List<String> fails = new ArrayList<>();
        List<String> nulls = new ArrayList<>();
        try {
            for (String[] o : olds) {
                if (after.containsKey(o[0] + "/" + o[1])) {
                    Path p = siteDir().resolve(o[0] + "-" + o[1]);
                    Files.copy(Path.of(o[4]), p);
                    copied.add(p);
                }
            }
            sutras.reload();
            for (String[] o : olds) {
                if (!after.containsKey(o[0] + "/" + o[1])) {
                    continue;
                }
                for (int i = 0; i < 2; i++) {
                    String role = i == 0 ? "full" : "masked";
                    JsonNode before = read(o[2], o[3], role);
                    JsonNode now = after.get(o[0] + "/" + o[1])[i];
                    assertThat(before.path("provenance").path("layout").asText()).as(o[1]).contains(" v99");
                    if (before.path("panels").size() < 1) {
                        fails.add(o[1] + " " + role + ": the old view has no panels");
                    }
                    if (!same(before, false).equals(same(now, false))) {
                        if (same(before, true).equals(same(now, true))) {
                            nulls.add(o[1] + " " + role);
                        } else {
                            Path out = siteDir().getParent();
                            Files.writeString(out.resolve(o[1] + "-" + role + "-before.json"), JSON.writerWithDefaultPrettyPrinter().writeValueAsString(normal(before.deepCopy(), true)));
                            Files.writeString(out.resolve(o[1] + "-" + role + "-after.json"), JSON.writerWithDefaultPrettyPrinter().writeValueAsString(normal(now.deepCopy(), true)));
                            List<String> where = new ArrayList<>();
                            paths("", normal(before.deepCopy(), true), normal(now.deepCopy(), true), where);
                            fails.add(o[1] + " " + role + " differs (" + out + ") at " + where.subList(0, Math.min(8, where.size())));
                        }
                    }
                }
            }
        } finally {
            for (Path p : copied) {
                Files.deleteIfExists(p);
            }
            sutras.reload();
        }
        System.out.println("H2 compared " + after.size() + " screens; null-only differences: " + nulls + "; no sample: " + missing);
        assertThat(fails).as("screens that differ").isEmpty();
        assertThat(missing).as("old Sutras with no sample to draw").isEmpty();
    }
}
