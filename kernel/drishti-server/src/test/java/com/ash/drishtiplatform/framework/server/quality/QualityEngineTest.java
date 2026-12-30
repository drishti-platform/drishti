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
package com.ash.drishtiplatform.framework.server.quality;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The quality engine over an in-memory reader: each rule word passes, warns, holds and is not-run in words; one pass reads every row rule. */
@Tag("kernel")
class QualityEngineTest {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
    private static final LocalDate D = LocalDate.of(2026, 12, 24);

    /** Rows per kind and date; counts the passes. */
    static final class Rows implements RowReader {
        final Map<String, List<Map<String, Object>>> byKind = new HashMap<>();
        final Map<String, Set<String>> columns = new HashMap<>();
        final Map<String, Integer> passes = new HashMap<>();
        final List<List<String>> asked = new ArrayList<>();

        Rows add(String kind, Map<String, Object> row) {
            byKind.computeIfAbsent(kind, k -> new ArrayList<>()).add(row);
            return this;
        }

        @Override
        public Read read(String kind, LocalDate date, List<String> cols, long deadline, Sink sink) {
            passes.merge(kind, 1, Integer::sum);
            asked.add(cols);
            List<Map<String, Object>> rows = byKind.getOrDefault(kind, List.of());
            for (Map<String, Object> r : rows) {
                Map<String, Object> projected = new LinkedHashMap<>();
                cols.forEach(c -> projected.put(c, r.get(c)));
                sink.row(projected);
            }
            return new Read(rows.size(), false, !rows.isEmpty());
        }

        @Override
        public Set<String> columns(String kind) {
            return columns.get(kind);
        }

        @Override
        public String key(String kind) {
            return switch (kind) {
                case "trade" -> "TRADE_ID";
                case "counterparty" -> "CPTY_ID";
                default -> null;
            };
        }
    }

    private static Map<String, Object> trade(String id, String ccy, Object notional, String cpty) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("TRADE_ID", id);
        m.put("CCY", ccy);
        m.put("NOTIONAL", notional);
        m.put("CPTY", cpty);
        return m;
    }

    private static List<Rule> rules(String yaml) throws Exception {
        JsonNode c = YAML.readTree(yaml);
        RuleCompiler.Compiled compiled = RuleCompiler.compile(c, Map.of(), null, 200);
        assertThat(compiled.problems()).isEmpty();
        return compiled.rules();
    }

    private static QualityEngine.Context ctx(Long announced) {
        return new QualityEngine.Context(announced, 0, 1_000_000, 1_000_000, (rule, n) -> List.of());
    }

    private static RuleResult named(List<RuleResult> rs, String name) {
        return rs.stream().filter(r -> r.rule().equals(name)).findFirst().orElseThrow(() -> new AssertionError("no result " + name + " in " + rs));
    }

    private static Rows sample() {
        return new Rows().add("trade", trade("T1", "USD", 100.0, "C1")).add("trade", trade("T2", "usd", 50.0, "C1"))
                .add("trade", trade("T2", "EUR", null, "C9")).add("trade", trade("T4", "GBP", -5.0, null));
    }

    @Test
    void everyRowRuleIsCountedInOnePassWithSampleKeys() throws Exception {
        Rows rows = sample();
        List<Rule> rs = rules("""
                validation:
                  - { rule: required, fields: [NOTIONAL, CPTY] }
                  - { rule: enum, field: CCY, values: [USD, EUR, GBP] }
                  - { rule: pattern, field: TRADE_ID, pattern: "T[0-9]+" }
                  - { rule: range, field: NOTIONAL, min: 0 }
                  - { rule: unique, key: [TRADE_ID], on-fail: hold }
                """);
        List<RuleResult> out = new QualityEngine(rows).run("trade", D, rs, ctx(null));
        assertThat(rows.passes).containsEntry("trade", 1);
        assertThat(rows.asked.get(0)).containsExactlyInAnyOrder("NOTIONAL", "CPTY", "CCY", "TRADE_ID");
        assertThat(named(out, "required:NOTIONAL").failing()).isEqualTo(1);
        assertThat(named(out, "required:NOTIONAL").sampleKeys()).containsExactly("T2");
        assertThat(named(out, "required:CPTY").sampleKeys()).containsExactly("T4");
        assertThat(named(out, "enum:CCY").failing()).isEqualTo(1);
        assertThat(named(out, "enum:CCY").state()).isEqualTo(RuleResult.WARN);
        assertThat(named(out, "pattern:TRADE_ID").state()).isEqualTo(RuleResult.PASS);
        assertThat(named(out, "range:NOTIONAL").failing()).isEqualTo(1);
        RuleResult unique = named(out, "unique:TRADE_ID");
        assertThat(unique.state()).isEqualTo(RuleResult.FAIL);
        assertThat(unique.sampleKeys()).contains("T2");
        out.forEach(r -> assertThat(r.words()).doesNotContain("100.0").doesNotContain("C9"));
    }

    /** A pattern is searched in the value: its own anchors decide whether it covers a prefix, any part or the whole value. */
    @Test
    void aPatternIsSearchedAndItsAnchorsDecide() throws Exception {
        Rows rows = new Rows().add("counterparty", Map.of("CPTY_ID", "CP-0001")).add("counterparty", Map.of("CPTY_ID", "CP-0002"))
                .add("counterparty", Map.of("CPTY_ID", "XCP-0003")).add("counterparty", Map.of("CPTY_ID", "CP-12AB"));
        List<RuleResult> out = new QualityEngine(rows).run("counterparty", D, rules("""
                validation:
                  - { rule: pattern, name: prefix, field: CPTY_ID, pattern: "^CP-" }
                  - { rule: pattern, name: anywhere, field: CPTY_ID, pattern: "CP-" }
                  - { rule: pattern, name: whole, field: CPTY_ID, pattern: "^CP-[0-9]{4}$" }
                """), ctx(null));
        assertThat(named(out, "prefix").failing()).as("^CP- fails only the value that does not start with CP-").isEqualTo(1);
        assertThat(named(out, "prefix").sampleKeys()).containsExactly("XCP-0003");
        assertThat(named(out, "anywhere").failing()).as("an unanchored pattern passes a value that holds it anywhere").isZero();
        assertThat(named(out, "anywhere").state()).isEqualTo(RuleResult.PASS);
        assertThat(named(out, "whole").failing()).as("^...$ covers the whole value").isEqualTo(2);
        assertThat(named(out, "whole").sampleKeys()).containsExactlyInAnyOrder("XCP-0003", "CP-12AB");
    }

    @Test
    void aToleranceTurnsAFewFailuresIntoAPass() throws Exception {
        List<RuleResult> out = new QualityEngine(sample()).run("trade", D, rules("""
                validation:
                  - { rule: required, fields: [CPTY], tolerance: 0.3 }
                """), ctx(null));
        assertThat(named(out, "required:CPTY").state()).isEqualTo(RuleResult.PASS);
        assertThat(named(out, "required:CPTY").failing()).isEqualTo(1);
    }

    @Test
    void rowCountAgainstTheAnnouncedRows() throws Exception {
        List<Rule> rs = rules("""
                validation:
                  - { rule: row-count, against: announced, on-fail: hold }
                """);
        assertThat(named(new QualityEngine(sample()).run("trade", D, rs, ctx(4L)), "row-count:announced").state()).isEqualTo(RuleResult.PASS);
        RuleResult off = named(new QualityEngine(sample()).run("trade", D, rs, ctx(10L)), "row-count:announced");
        assertThat(off.state()).isEqualTo(RuleResult.FAIL);
        assertThat(off.failing()).isEqualTo(6);
        assertThat(named(new QualityEngine(sample()).run("trade", D, rs, ctx(null)), "row-count:announced").state()).isEqualTo(RuleResult.NOT_RUN);
    }

    @Test
    void rowCountAgainstEarlierDates() throws Exception {
        List<Rule> rs = rules("""
                validation:
                  - { rule: row-count, against: previous, dates: 3, band: 10% }
                """);
        QualityEngine.Context none = ctx(null);
        assertThat(named(new QualityEngine(sample()).run("trade", D, rs, none), "row-count:previous").state()).isEqualTo(RuleResult.NOT_RUN);
        QualityEngine.Context hist = new QualityEngine.Context(null, 0, 1_000_000, 1_000_000, (rule, n) -> List.of(40.0, 40.0, 40.0));
        RuleResult r = named(new QualityEngine(sample()).run("trade", D, rs, hist), "row-count:previous");
        assertThat(r.state()).isEqualTo(RuleResult.WARN);
        assertThat(r.limit()).contains("36 to 44");
    }

    @Test
    void linkFindsKeysTheOtherKindLacks() throws Exception {
        Rows rows = sample().add("counterparty", Map.of("CPTY_ID", "C1"));
        List<RuleResult> out = new QualityEngine(rows).run("trade", D, rules("""
                validation:
                  - { rule: link, field: CPTY, kind: counterparty, key: CPTY_ID }
                """), ctx(null));
        RuleResult link = named(out, "link:CPTY");
        assertThat(link.failing()).isEqualTo(1);
        assertThat(link.sampleKeys()).containsExactly("T2");
    }

    @Test
    void totalAgainstAnotherKindByGroup() throws Exception {
        Rows rows = sample().add("position", Map.of("CCY", "USD", "AMOUNT", 100.0)).add("position", Map.of("CCY", "EUR", "AMOUNT", 0.0));
        List<RuleResult> out = new QualityEngine(rows).run("trade", D, rules("""
                validation:
                  - { rule: total, field: NOTIONAL, by: CCY, kind: position, other-field: AMOUNT }
                """), ctx(null));
        RuleResult total = named(out, "total:NOTIONAL");
        assertThat(total.state()).isEqualTo(RuleResult.WARN);
        assertThat(total.failing()).isEqualTo(2);
        assertThat(total.sampleKeys()).containsExactlyInAnyOrder("usd", "GBP");
        assertThat(total.words()).contains("2 of 4 groups by CCY");
    }

    @Test
    void aRuleThatCannotRunSaysWhyAndNeverPasses() throws Exception {
        Rows rows = sample();
        rows.columns.put("trade", Set.of("TRADE_ID", "CCY", "NOTIONAL"));
        List<RuleResult> out = new QualityEngine(rows).run("trade", D, rules("""
                validation:
                  - { rule: required, fields: [CPTY] }
                  - { rule: required, fields: ["LEGS[].NOTIONAL"] }
                  - { rule: vector-length, field: PNL }
                  - { rule: range, field: NOTIONAL }
                """), ctx(null));
        assertThat(out).allSatisfy(r -> assertThat(r.state()).isEqualTo(RuleResult.NOT_RUN));
        assertThat(named(out, "required:CPTY").words()).contains("CPTY").contains("not in the source");
        assertThat(named(out, "required:LEGS[].NOTIONAL").words()).contains("inside a record");
        assertThat(named(out, "range:NOTIONAL").words()).contains("neither min nor max");
        assertThat(out).noneMatch(RuleResult::failed);
    }

    @Test
    void aDayWithNoRowsIsNotRun() throws Exception {
        List<RuleResult> out = new QualityEngine(new Rows()).run("trade", D, rules("""
                validation:
                  - { rule: required, fields: [CPTY] }
                """), ctx(null));
        assertThat(out.get(0).state()).isEqualTo(RuleResult.NOT_RUN);
    }

    @Test
    void impliedRulesComeFromFieldsAndTheSchemaChecksColumns() throws Exception {
        Rows rows = sample();
        rows.columns.put("trade", Set.of("TRADE_ID", "CCY", "NOTIONAL", "CPTY", "SURPRISE"));
        List<Rule> rs = rules("""
                fields:
                  - { name: TRADE_ID, presence: required, pattern: "T[0-9]+" }
                  - { name: CCY, enum: [USD, EUR, GBP] }
                  - { name: NOTIONAL }
                  - { name: CPTY }
                  - { name: BOOK, presence: required }
                """);
        assertThat(rs).extracting(Rule::name).contains("required:TRADE_ID", "pattern:TRADE_ID", "enum:CCY", "schema:required", "schema:extra");
        List<RuleResult> out = new QualityEngine(rows).run("trade", D, rs, ctx(null));
        assertThat(named(out, "schema:required").state()).isEqualTo(RuleResult.WARN);
        assertThat(named(out, "schema:required").words()).contains("BOOK");
        assertThat(named(out, "schema:extra").words()).contains("SURPRISE");
        assertThat(named(out, "required:BOOK").state()).isEqualTo(RuleResult.NOT_RUN);
    }

    @Test
    void theSitesChangesAndProblemsInWords() throws Exception {
        JsonNode c = YAML.readTree("""
                validation:
                  - { rule: required, fields: [CPTY] }
                  - { rule: unique, key: [TRADE_ID] }
                  - { rule: frobnicate, field: X }
                  - { rule: enum, field: CCY, values: [USD], on-fail: stop }
                """);
        RuleCompiler.Compiled k = RuleCompiler.compile(c, Map.of("unique:TRADE_ID", new RuleCompiler.Change("hold", null, false),
                "required:CPTY", new RuleCompiler.Change(null, null, true), "nope", new RuleCompiler.Change("hold", null, false)), "raj", 200);
        assertThat(k.rules()).extracting(Rule::name).containsExactly("unique:TRADE_ID", "enum:CCY");
        assertThat(k.rules().get(0).onFail()).isEqualTo(Rule.HOLD);
        assertThat(k.rules().get(1).onFail()).isEqualTo(Rule.WARN);
        assertThat(k.problems()).anyMatch(p -> p.contains("frobnicate")).anyMatch(p -> p.contains("'stop'")).anyMatch(p -> p.contains("'nope'"));
        assertThat(k.owner()).isEqualTo("raj");
    }
}
