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
package com.ash.drishti.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DynamicTest;

/**
 * The shape recorder and the shape check of i9a lane T (docs/plans/I9A_ANALYSIS.md, section 6, T0).
 *
 * <p><b>Recorded.</b> For a request of the table, the answer of the packaged server on {@code path=in-tree} (the i7n behaviour as i8 ships it)
 * is written once to {@code src/test/resources/shapes/i7n/<family>/<case>.json}: its status, the tree of its keys (names, the types each
 * key holds, whether it was null; an array by the merge of its elements) and its headline figures. The files are written only when
 * {@code -Dshapes.record=true} and the file is absent; a recorded file is never overwritten by a run ({@code -Dshapes.rerecord=true}
 * is the one deliberate exception, for the design gate); a code lane never edits one.
 *
 * <p><b>Checked.</b> On {@code path=engine} the answer must have the recorded status, every recorded key (additions are allowed and listed)
 * with a compatible type, and the recorded figures. A case a lane still has to close carries a cause ({@code red}, "V1", "X5"...): while its
 * answer is short it is reported as <b>EXPECTED-RED</b> (a skipped test that names the cause and the first differences, and a line in
 * {@code target/i9a-expected-red.txt}); the day it passes it is reported as <b>NOW GREEN</b> (a line in {@code target/i9a-now-green.txt}:
 * the lane removes the cause from the table). A case with no cause must be green.
 */
final class RouteShapes {

    static final boolean RECORD = Boolean.getBoolean("shapes.record") || Boolean.getBoolean("shapes.rerecord");
    static final boolean RERECORD = Boolean.getBoolean("shapes.rerecord");
    static final Path DIR = PackagedServer.REPO.resolve("testing/drishti-modules-it/src/test/resources/shapes/i7n");
    static final Path REPORTS = PackagedServer.REPO.resolve("testing/drishti-modules-it/target");
    /** Top-level figures compared by value (everything else is shape only: ids, times, durations and notes are not figures). */
    static final Set<String> FIGURES = Set.of("var", "es", "k", "esCount", "scenarios", "trades", "limit", "businessDate", "currency", "confidence",
            "esConfidence", "peakPfe", "epe", "eepe", "ce", "peakEe", "total", "before", "after", "change", "canonical", "kind", "size", "count");

    private RouteShapes() {}

    /** One request of a family and, until the lane that closes it lands, the cause the engine is expected short for. */
    record Case(String family, String id, String method, String url, String body, int status, String red) {
        static Case get(String family, String id, String url, String red) {
            return new Case(family, id, "GET", url, null, 200, red);
        }

        static Case post(String family, String id, String url, String body, String red) {
            return new Case(family, id, "POST", url, body, 200, red);
        }

        Case created() {
            return new Case(family, id, method, url, body, 201, red);
        }

        Case plain() {
            return new Case(family, id, method, url, body, status, null);
        }

        String file() {
            return family + "/" + id.replaceAll("[^A-Za-z0-9._=~-]+", "_") + ".json";
        }

        String withPath(String path) {
            return url + (url.contains("?") ? "&" : "?") + "path=" + path;
        }
    }

    /** The key tree of an answer: an object by its keys, an array by the merge of its elements ({@code "[]"}), a scalar by its type. */
    static JsonNode shape(JsonNode n) {
        if (n.isObject()) {
            ObjectNode o = PackagedServer.JSON.createObjectNode();
            n.fields().forEachRemaining(e -> o.set(e.getKey(), shape(e.getValue())));
            return o;
        }
        if (n.isArray()) {
            ObjectNode o = PackagedServer.JSON.createObjectNode();
            JsonNode merged = null;
            for (JsonNode e : n) {
                merged = merged == null ? shape(e) : merge(merged, shape(e));
            }
            o.set("[]", merged == null ? PackagedServer.JSON.getNodeFactory().textNode("empty") : merged);
            return o;
        }
        return PackagedServer.JSON.getNodeFactory().textNode(n.isNull() ? "null" : n.isNumber() ? "number" : n.isBoolean() ? "boolean" : "string");
    }

    private static JsonNode merge(JsonNode a, JsonNode b) {
        if (a.isObject() && b.isObject()) {
            ObjectNode o = ((ObjectNode) a).deepCopy();
            b.fields().forEachRemaining(e -> o.set(e.getKey(), o.has(e.getKey()) ? merge(o.get(e.getKey()), e.getValue()) : e.getValue()));
            return o;
        }
        if (a.isTextual() && b.isTextual()) {
            Set<String> t = new TreeSet<>(List.of(a.asText().split("\\|")));
            t.addAll(List.of(b.asText().split("\\|")));
            t.remove("empty");
            return PackagedServer.JSON.getNodeFactory().textNode(t.isEmpty() ? "empty" : String.join("|", t));
        }
        return a.isObject() ? a : b;                              // an object where the other is a scalar (a key null in some rows): the object's keys are the contract
    }

    private static ObjectNode figures(JsonNode answer) {
        ObjectNode f = PackagedServer.JSON.createObjectNode();
        for (String k : FIGURES) {
            JsonNode v = answer.get(k);
            if (v != null && v.isValueNode() && !v.isNull()) {
                f.set(k, v);
            }
        }
        return f;
    }

    /** The recorded file of a case: written from {@code inTree} when recording and absent, else read; a failure when there is none. */
    static JsonNode recorded(Case c, PackagedServer.Answer inTree) throws IOException {
        Path f = DIR.resolve(c.file());
        if (RECORD && (RERECORD || !Files.exists(f))) {
            ObjectNode o = PackagedServer.JSON.createObjectNode();
            o.put("family", c.family()).put("case", c.id()).put("request", c.method() + " " + c.url()).put("status", inTree.status());
            if (inTree.status() == 200 || inTree.status() == 201) {
                o.set("figures", figures(inTree.json()));
                o.set("shape", shape(inTree.json()));
            } else {
                o.put("refusal", inTree.text().substring(0, Math.min(300, inTree.text().length())));
            }
            Files.createDirectories(f.getParent());
            Path tmp = Files.createTempFile(f.getParent(), "rec", ".tmp");
            Files.writeString(tmp, PackagedServer.JSON.writerWithDefaultPrettyPrinter().writeValueAsString(o) + "\n");
            Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
        }
        assertThat(f).as("the recorded in-tree answer of " + c.file() + " (the recorder: -Dshapes.record=true on the i8 packaged server)").exists();
        return PackagedServer.JSON.readTree(Files.readString(f));
    }

    /** The recording an answer would make, in memory (a test that compares the two paths of one server, without a file). */
    static JsonNode snapshot(PackagedServer.Answer a) {
        ObjectNode o = PackagedServer.JSON.createObjectNode();
        o.put("status", a.status());
        if (a.status() == 200 || a.status() == 201) {
            o.set("figures", figures(a.json()));
            o.set("shape", shape(a.json()));
        }
        return o;
    }

    /** What the answer {@code got} lacks of the recorded one (keys, types, figures, status); {@code added} collects the keys it has more. */
    static List<String> differences(JsonNode rec, PackagedServer.Answer got, List<String> added) {
        List<String> d = new ArrayList<>();
        if (rec.path("status").asInt() != got.status()) {
            d.add("status " + got.status() + " (recorded " + rec.path("status").asInt() + "): " + got.text().substring(0, Math.min(200, got.text().length())));
            return d;
        }
        if (!rec.has("shape")) {
            return d;
        }
        walk("", rec.get("shape"), shape(got.json()), d, added);
        rec.path("figures").fields().forEachRemaining(e -> {
            JsonNode v = got.json().get(e.getKey());
            if (v != null && !same(e.getValue(), v)) {
                d.add("figure " + e.getKey() + ": " + v + " (recorded " + e.getValue() + ")");
            }
        });
        return d;
    }

    private static boolean same(JsonNode a, JsonNode b) {
        return a.isNumber() && b.isNumber() ? a.decimalValue().compareTo(b.decimalValue()) == 0 : a.equals(b);
    }

    private static void walk(String at, JsonNode want, JsonNode got, List<String> d, List<String> added) {
        if (want.isObject()) {
            if (!got.isObject()) {
                d.add(at + ": an object expected, " + got);
                return;
            }
            Iterator<Map.Entry<String, JsonNode>> it = want.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> e = it.next();
                String p = at.isEmpty() ? e.getKey() : at + "." + e.getKey();
                if (!got.has(e.getKey())) {
                    d.add("missing key " + p);
                } else if (!e.getKey().equals("[]") || !e.getValue().isTextual() || !e.getValue().asText().equals("empty")) {
                    walk(p, e.getValue(), got.get(e.getKey()), d, added);
                }
            }
            got.fieldNames().forEachRemaining(k -> {
                if (!want.has(k)) {
                    added.add(at.isEmpty() ? k : at + "." + k);
                }
            });
        } else if (got.isTextual()) {
            Set<String> w = new LinkedHashSet<>(List.of(want.asText().split("\\|")));
            Set<String> g = new LinkedHashSet<>(List.of(got.asText().split("\\|")));
            g.remove("empty");
            if (!g.isEmpty() && !w.contains("null") && !w.contains("empty") && !g.equals(Set.of("null")) && java.util.Collections.disjoint(w, g)) {
                d.add("type of " + at + ": " + got.asText() + " (recorded " + want.asText() + ")");
            }
        } else if (got.isObject() && want.isTextual() && !want.asText().equals("null") && !want.asText().equals("empty")) {
            d.add("type of " + at + ": an object or array (recorded " + want.asText() + ")");
        }
    }

    /** The one check of a case: recorded in-tree, asked on the engine; expected-red when the case carries a cause. */
    static void check(PackagedServer server, Case c) throws Exception {
        PackagedServer.Answer in = server.exchange(c.method(), c.withPath("in-tree"), c.body());
        if (RECORD) {
            assertThat(in.status()).as("BAD CASE (the in-tree answer to record must be " + c.status() + "): " + c.family() + "/" + c.id() + " " + c.url() + " -> "
                    + in.text().substring(0, Math.min(200, in.text().length()))).isEqualTo(c.status());
        }
        JsonNode rec = recorded(c, in);
        PackagedServer.Answer en = server.exchange(c.method(), c.withPath("engine"), c.body());
        List<String> added = new ArrayList<>();
        List<String> diff = differences(rec, en, added);
        if (c.red() == null) {
            assertThat(diff).as(c.family() + "/" + c.id() + " on path=engine (" + c.url() + ")").isEmpty();
            return;
        }
        if (diff.isEmpty()) {
            report("i9a-now-green.txt", c.family() + "/" + c.id() + " [" + c.red() + "] passes: the lane removes the cause from the table");
            return;
        }
        report("i9a-expected-red.txt", c.family() + "/" + c.id() + " [" + c.red() + "] " + diff.stream().limit(6).toList());
        Assumptions.abort("EXPECTED-RED [" + c.red() + "] " + c.family() + "/" + c.id() + ": " + diff.stream().limit(4).toList());
    }

    /** The case of {@code cases} as dynamic tests, each by its family and name. */
    static List<DynamicTest> tests(PackagedServer server, List<Case> cases) {
        List<DynamicTest> out = new ArrayList<>();
        for (Case c : cases) {
            out.add(DynamicTest.dynamicTest(c.family() + "/" + c.id() + (c.red() == null ? "" : " [expected-red " + c.red() + "]"), () -> check(server, c)));
        }
        return out;
    }

    static synchronized void report(String file, String line) {
        try {
            Files.createDirectories(REPORTS);
            Files.writeString(REPORTS.resolve(file), line + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static String enc(String s) {
        return java.net.URLEncoder.encode(s, java.nio.charset.StandardCharsets.UTF_8);
    }

    /** The text of the keys of an array of objects at {@code field} (ids a family discovers from the in-tree answers). */
    static List<String> column(JsonNode rows, String field, int limit) {
        List<String> out = new ArrayList<>();
        if (rows instanceof ArrayNode) {
            for (JsonNode r : rows) {
                if (out.size() < limit && !r.path(field).asText("").isEmpty()) {
                    out.add(r.path(field).asText());
                }
            }
        }
        return out;
    }
}
