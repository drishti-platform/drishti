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
package com.ash.drishti.server.facts;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishti.rachana.DrishtiRachana;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.yaml.snakeyaml.Yaml;

/**
 * F-T2: the seven shipped facts on the one expression language reproduce, exactly, what the console's own language answered
 * ({@code facts/recorded/*.json}, recorded once from the console over fixed engine answers: the answer key): the same figures, the same
 * words, the same picture. Plus the rules of the file and of a fact that the console's {@code test_home_facts.py} held.
 */
@Tag("kernel")
class FactServiceTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static final Set<String> ENGINES = Set.of("var", "exposure");
    static final String DAY = "2026-09-30";

    @AfterEach
    void clean() {
        DrishtiRachana.reset();
    }

    /** The recorded answers of one fact, keyed as the steps ask. */
    static FactFetcher recorded(JsonNode answers, List<String> asked) {
        return (kind, target, params) -> {
            String key = kind + " " + target + " " + new TreeMap<>(params);
            asked.add(key);
            for (JsonNode a : answers) {
                Map<String, String> p = new TreeMap<>();
                a.get("params").fields().forEachRemaining(e -> p.put(e.getKey(), e.getValue().asText()));
                if (a.get("kind").asText().equals(kind) && a.get("target").asText().equals(target) && p.equals(new TreeMap<>(params))) {
                    return JSON.convertValue(a.get("answer"), Object.class);
                }
            }
            throw new IllegalStateException("not answered: " + key);
        };
    }

    static Path resources() {
        return Path.of(System.getProperty("lake.module.root")).resolve("src/test/resources/facts");
    }

    /** A shipped pack's facts file: where the pack carries it. */
    static Path shippedFile(String pack) {
        String module = pack.equals("funds") ? "external-data" : "banking";
        return Path.of(System.getProperty("lake.repo.root")).resolve("modules").resolve(module).resolve("packs").resolve(pack).resolve("config/facts.yaml");
    }

    static List<Fact> shipped() throws Exception {
        List<Fact> all = new ArrayList<>();
        for (String pack : List.of("market-risk", "counterparty-risk", "funds")) {
            try (InputStream in = Files.newInputStream(shippedFile(pack))) {
                FactFile.Parsed r = FactFile.parse(new Yaml().load(in), pack, ENGINES::contains);
                assertThat(r.problems()).as(pack).isEmpty();
                all.addAll(r.facts());
            }
        }
        return all;
    }

    static Stream<Path> recordedFiles() throws Exception {
        try (Stream<Path> s = Files.list(resources().resolve("recorded"))) {
            return s.sorted().toList().stream();
        }
    }

    @Test
    void theSevenShippedFactsAreAllRecorded() throws Exception {
        assertThat(shipped()).hasSize(7);
        assertThat(recordedFiles().count()).isEqualTo(7);
        assertThat(shipped()).allSatisfy(f -> assertThat(f.what()).isNotBlank().satisfies(w -> assertThat(f.knowledge()).isNotBlank()));
        assertThat(shipped()).allSatisfy(f -> assertThat(f.picture()).isNotNull());
    }

    @ParameterizedTest
    @MethodSource("recordedFiles")
    void aFactIsAnsweredWordForWordAsTheConsoleAnsweredIt(Path file) throws Exception {
        JsonNode rec = JSON.readTree(file.toFile());
        Fact fact = shipped().stream().filter(f -> f.id().equals(rec.get("id").asText())).findFirst().orElseThrow();
        List<String> asked = new ArrayList<>();
        Map<String, Object> got = FactRunner.compute(fact, recorded(rec.get("answers"), asked), rec.get("asOf").asText()).orElseThrow();
        same(rec.get("expected"), JSON.valueToTree(got), fact.id());
    }

    /** Equal as the console's answer: the same keys, words and numbers (an integer and its decimal are one number). */
    static void same(JsonNode want, JsonNode got, String at) {
        if (want.isNumber() && got.isNumber()) {
            assertThat(got.doubleValue()).as(at).isEqualTo(want.doubleValue());
        } else if (want.isObject()) {
            assertThat(got.isObject()).as(at).isTrue();
            assertThat(got.fieldNames()).toIterable().as(at + " keys").containsExactlyInAnyOrderElementsOf(() -> want.fieldNames());
            want.fields().forEachRemaining(e -> same(e.getValue(), got.get(e.getKey()), at + "." + e.getKey()));
        } else if (want.isArray()) {
            assertThat(got.size()).as(at + " size").isEqualTo(want.size());
            for (int i = 0; i < want.size(); i++) {
                same(want.get(i), got.get(i), at + "[" + i + "]");
            }
        } else {
            assertThat(got).as(at).isEqualTo(want);
        }
    }

    // ---------------------------------------------------------------------------------------------------------------- the file

    private static FactFile.Parsed parse(Map<String, Object> item) {
        Map<String, Object> good = Map.of("id", "ok", "domain", "d", "text", "fine", "open", "X 1", "steps", List.of(Map.of("as", "a", "let", "1")));
        return FactFile.parse(Map.of("facts", 2, "items", List.of(item, good)), "demo", ENGINES::contains);
    }

    private static Map<String, Object> bad(String key, Object value) {
        Map<String, Object> m = new java.util.LinkedHashMap<>(Map.of("id", "x", "domain", "d", "text", "t", "open", "o",
                "steps", List.of(Map.of("as", "a", "let", "1"))));
        m.put(key, value);
        return m;
    }

    @Test
    void aBadFactIsLeftOutWithItsReasonAndTheOthersStand() {
        Map<String, String> cases = new java.util.LinkedHashMap<>();
        cases.put("colour", "unknown key");
        for (Map.Entry<Map<String, Object>, String> c : Map.of(
                bad("colour", "red"), "unknown key",
                bad("steps", List.of(Map.of("as", "a", "let", "1 +"))), "cannot read",
                bad("text", "{a|nope}"), "unknown format",
                bad("steps", List.of(Map.of("as", "a", "var", "tree"))), "API path",
                bad("steps", List.of(Map.of("as", "a", "let", "1", "var", "/tree"))), "one of",
                bad("picture", Map.of("type", "pie")), "picture.type",
                bad("steps", List.of(Map.of("as", "a", "let", "1", "each", "[1]"))), "each goes with a fetch").entrySet()) {
            FactFile.Parsed r = parse(c.getKey());
            assertThat(r.facts()).extracting(Fact::id).as(c.getValue()).containsExactly("ok");
            assertThat(r.problems()).as(c.getValue()).hasSize(1).first().asString().contains(c.getValue());
        }
        Map<String, Object> noOpen = bad("colour", null);
        noOpen.remove("colour");
        noOpen.remove("open");
        assertThat(parse(noOpen).problems()).first().asString().contains("'open' is needed");
    }

    @Test
    void aFileWithoutTheVersionIsRefused() {
        assertThat(FactFile.parse(Map.of("items", List.of()), "demo", ENGINES::contains).problems())
                .containsExactly("demo/config/facts.yaml: needs 'facts: 2' and a list under 'items'");
        assertThat(FactFile.parse(Map.of("facts", 1, "items", List.of()), "demo", ENGINES::contains).facts()).isEmpty();      // the console's old language
    }

    @Test
    void noNumberIsWrittenIntoAShippedSentence() throws Exception {
        for (String pack : List.of("market-risk", "counterparty-risk", "funds")) {
            Object doc = new Yaml().load(Files.readString(shippedFile(pack)));
            for (Object item : (List<?>) ((Map<?, ?>) doc).get("items")) {
                for (String key : List.of("text", "why")) {
                    Object s = ((Map<?, ?>) item).get(key);
                    if (s == null) {
                        continue;
                    }
                    String literal = String.valueOf(s).replaceAll("\\{[^{}]*\\}", "").replace("1 day 99%", "").replace("10-K", "").replace("100%", "");
                    assertThat(literal).as(((Map<?, ?>) item).get("id") + " " + key).doesNotContainPattern("\\d");
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------------------------------------- holding

    private static Fact fact(String id) throws Exception {
        return shipped().stream().filter(f -> f.id().equals(id)).findFirst().orElseThrow();
    }

    private static JsonNode recorded(String id) throws Exception {
        return JSON.readTree(resources().resolve("recorded/" + id + ".json").toFile());
    }

    @Test
    void aFactWhoseConditionDoesNotHoldIsNotShown() throws Exception {
        JsonNode rec = recorded("book-over-limit-desk-within");
        // every book inside a desk that is over its own limit too: no surprise
        @SuppressWarnings("unchecked")
        FactFetcher allBreach = (k, t, p) -> {
            Map<String, Object> tree = JSON.convertValue(rec.get("answers").get(0).get("answer"), Map.class);
            ((List<Map<String, Object>>) tree.get("nodes")).forEach(n -> {
                if (!"book".equals(n.get("level"))) {
                    n.put("limitStatus", "breach");
                }
            });
            return tree;
        };
        assertThat(FactRunner.compute(fact("book-over-limit-desk-within"), allBreach, DAY)).isEmpty();
    }

    @Test
    void aRefusedAnswerMeansTheFactDoesNotHold() throws Exception {
        FactFetcher refuses = (k, t, p) -> {
            throw new IllegalStateException("403");
        };
        for (Fact f : shipped()) {
            assertThat(FactRunner.compute(f, refuses, DAY)).as(f.id()).isEmpty();
        }
        FactFetcher nothing = (k, t, p) -> Map.of("nodes", List.of(), "rows", List.of());
        for (Fact f : shipped()) {
            assertThat(FactRunner.compute(f, nothing, DAY)).as(f.id()).isEmpty();
        }
    }

    @Test
    void aSentenceWithAHoleInItIsNeverShown() throws Exception {
        JsonNode rec = recorded("most-held-company");
        FactFetcher noName = (k, t, p) -> {
            @SuppressWarnings("unchecked")
            Map<String, Object> a = JSON.convertValue(rec.get("answers").get(0).get("answer"), Map.class);
            ((Map<String, Object>) ((Map<String, Object>) ((List<?>) a.get("rows")).get(0)).get("values")).remove("$.NAME");
            return a;
        };
        assertThat(FactRunner.compute(fact("most-held-company"), noName, DAY)).isEmpty();
    }

    @Test
    void theFormatsPutFiguresAsTheConsoleDid() {
        assertThat(FactFormats.format(2.23, "pct")).isEqualTo("223%");
        assertThat(FactFormats.format(19_520_460L, "money")).isEqualTo("19.5m");
        assertThat(FactFormats.format(4.52, "signpct")).isEqualTo("+452%");
        assertThat(FactFormats.format(21.187, "pctv2")).isEqualTo("21.19%");
        assertThat(FactFormats.format(13.58, "times")).isEqualTo("13.6×");
        assertThat(FactFormats.format(1_043_705_085_656L, "money")).isEqualTo("1,043.7bn");
        assertThat(FactFormats.format(-543_000_000L, "money")).isEqualTo("-543.0m");
        assertThat(FactFormats.format(0.5, "pct")).isEqualTo("50%");
        assertThat(FactFormats.format(2.5, "num1")).isEqualTo("2.5");
        assertThat(FactFormats.format(0.125, "pct1")).isEqualTo("12.5%");
        assertThat(FactFormats.format(1.5, "int")).isEqualTo("2");               // half to even, on the exact value
        assertThat(FactFormats.format(2.5, "int")).isEqualTo("2");
        assertThat(FactFormats.format(1234.5, "")).isEqualTo("1,234.50");
        assertThat(FactFormats.format(7L, "")).isEqualTo("7");
        assertThat(new FactText("{a|pct} of {b|money}, {c|signpct}, {d|pctv2}, {e|times} {{braces}}").render(scopeOf(Map.of("a", 2.23, "b", 19_520_460L,
                "c", 4.52, "d", 21.187, "e", 13.58)), Map.of())).isEqualTo("223% of 19.5m, +452%, 21.19%, 13.6× {braces}");
        assertThat(new FactText("{a|pct} of {b|money}").render(scopeOf(Map.of("a", 2.23)), Map.of())).isNull();
    }

    private static FactScope scopeOf(Map<String, Object> names) {
        FactScope s = new FactScope(DAY);
        names.forEach(s::bind);
        return s;
    }

    // ---------------------------------------------------------------------------------------------------------------- the service

    private static List<FactService.PackFacts> packs(String... names) throws Exception {
        List<FactService.PackFacts> out = new ArrayList<>();
        for (String n : names) {
            Path f = shippedFile(n);
            out.add(new FactService.PackFacts(n, String.valueOf(Files.getLastModifiedTime(f)), new Yaml().load(Files.readString(f))));
        }
        return out;
    }

    @Test
    void aFactWhosePackIsOffIsNotEligible() throws Exception {
        FactService svc = new FactService(ENGINES::contains);
        assertThat(svc.eligible(packs("counterparty-risk")).stream().map(Fact::id)).contains("collateral-raises-exposure").doesNotContain("var-versus-peak-pfe");
        assertThat(svc.eligible(packs("counterparty-risk", "market-risk")).stream().map(Fact::id)).contains("var-versus-peak-pfe");
        assertThat(svc.eligible(List.of())).isEmpty();
    }

    @Test
    void theDaysFactIsFirstAndEveryoneOnTheDateSeesTheSame() throws Exception {
        FactService svc = new FactService(ENGINES::contains);
        List<FactService.PackFacts> all = packs("market-risk", "counterparty-risk", "funds");
        List<Map<String, Object>> found = new ArrayList<>();
        for (Fact f : svc.eligible(all)) {
            JsonNode rec = recorded(f.id());
            FactRunner.compute(f, recorded(rec.get("answers"), new ArrayList<>()), DAY).ifPresent(found::add);
        }
        assertThat(found).hasSize(7);
        List<Map<String, Object>> rev = new ArrayList<>(found);
        java.util.Collections.reverse(rev);
        assertThat(FactService.rotate(found, LocalDate.of(2026, 10, 27))).isEqualTo(FactService.rotate(rev, LocalDate.of(2026, 10, 27)));
        Set<Object> firsts = new java.util.HashSet<>();
        for (int d = 0; d < 7; d++) {
            firsts.add(FactService.rotate(found, LocalDate.of(2026, 10, 27).plusDays(d)).get(0).get("id"));
        }
        assertThat(firsts).hasSize(7);                                         // seven days, seven first facts
        // the console's order for 2026-10-27 over these seven (date.toordinal() % 7 = 2): recorded from core/facts.py rotate
        assertThat(FactService.rotate(found, LocalDate.of(2026, 10, 27)).stream().map(x -> x.get("id")).toList()).first().isEqualTo("index-twins");
    }

    @Test
    void aFactFileOfTheOldLanguageIsLeftOutAndTheRowsCarryThePicture() throws Exception {
        FactService svc = new FactService(ENGINES::contains);
        JsonNode rec = recorded("book-over-limit-desk-within");
        List<Map<String, Object>> facts = svc.today(packs("market-risk"), recorded(rec.get("answers"), new ArrayList<>()), LocalDate.of(2026, 9, 30));
        assertThat(facts).extracting(x -> x.get("id")).containsExactly("book-over-limit-desk-within");
        List<Map<String, Object>> rows = FactService.rows(facts);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("PICTURE_KIND", "bars").containsEntry("OPEN", "VAR NODE MGMT~BOOK-COMM-1");
        assertThat((List<?>) rows.get(0).get("PICTURE")).hasSize(2);
    }
}
