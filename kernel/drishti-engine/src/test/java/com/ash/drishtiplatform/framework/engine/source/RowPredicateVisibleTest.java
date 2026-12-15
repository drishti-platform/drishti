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
package com.ash.drishtiplatform.framework.engine.source;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.DataNode;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The columnar pass of a row rule ({@link RowPredicate#visible}) is the rule: for seeded rules (equal, not equal, less, in, is null, and, or, not, a
 * person's attribute of none, one or many values, a dotted path, a field no column holds, a text compared with a number) over seeded rows (nulls, NaN,
 * blanks, text in a number field), the rows it passes are exactly the rows the rule's own {@code test} passes over the row maps, with the memo of the
 * verdicts on and off. A rule that cannot be worked out on a row hides it, in both. A rule with a call is not remembered.
 */
@Tag("kernel")
class RowPredicateVisibleTest {

    static final String[] DESKS = {"FX", "RATES", "CREDIT", "EQ", "COMMOD", "MM", "", "fx"};
    static final String[] REGIONS = {"AMER", "EMEA", "APAC"};

    /** Rows: DESK, REGION text; QTY number (NaN = null); MIX numbers and text; BOOK a text (a rule on {@code BOOK.X} reads a path into it); ids. */
    static ColumnSet rows(int n, long seed, int distinctDesks) {
        Random rnd = new Random(seed);
        String[] ids = new String[n];
        String[] desk = new String[n];
        String[] region = new String[n];
        String[] bookX = new String[n];
        double[] qty = new double[n];
        Object[] mix = new Object[n];
        for (int i = 0; i < n; i++) {
            ids[i] = "id" + i;
            desk[i] = rnd.nextInt(10) == 0 ? null : distinctDesks > 0 ? "D" + rnd.nextInt(distinctDesks) : DESKS[rnd.nextInt(DESKS.length)];
            region[i] = rnd.nextInt(12) == 0 ? null : REGIONS[rnd.nextInt(REGIONS.length)];
            bookX[i] = rnd.nextInt(8) == 0 ? null : "B" + rnd.nextInt(5);
            qty[i] = rnd.nextInt(15) == 0 ? Double.NaN : rnd.nextInt(2000) - 500;
            int k = rnd.nextInt(5);
            mix[i] = k == 0 ? null : k == 1 ? "n/a" : k == 2 ? (Object) (long) rnd.nextInt(100) : k == 3 ? (Object) (rnd.nextInt(100) / 4.0) : "";
        }
        return new ColumnSet(ids, Map.of("QTY", qty), Map.of("DESK", desk, "REGION", region, "BOOK", bookX), null, null, Map.of("MIX", mix));
    }

    /** The rows as the rule's own test reads them: one map each, the columns as they are named. */
    static List<Map<String, Object>> maps(ColumnSet cs) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < cs.size(); i++) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("DESK", cs.value("DESK", i));
            m.put("REGION", cs.value("REGION", i));
            m.put("QTY", cs.value("QTY", i));
            m.put("MIX", cs.value("MIX", i));
            m.put("BOOK", cs.value("BOOK", i));
            out.add(m);
        }
        return out;
    }

    static String atom(Random r) {
        String[] text = {"DESK", "REGION", "BOOK", "BOOK.X", "MISSING"};
        String f = text[r.nextInt(text.length)];
        String v = switch (f) {
            case "DESK" -> DESKS[r.nextInt(DESKS.length)];
            case "REGION" -> REGIONS[r.nextInt(REGIONS.length)];
            case "BOOK", "BOOK.X" -> "B" + r.nextInt(5);
            default -> "X";
        };
        return switch (r.nextInt(14)) {
            case 0 -> f + " = '" + v + "'";
            case 1 -> f + " <> '" + v + "'";
            case 2 -> f + " in ('" + v + "', '" + DESKS[r.nextInt(DESKS.length)] + "')";
            case 3 -> f + " not in ('" + v + "')";
            case 4 -> f + " is null";
            case 5 -> f + " is not null";
            case 6 -> "QTY < " + (r.nextInt(2000) - 500);
            case 7 -> "QTY >= " + (r.nextInt(2000) - 500);
            case 8 -> "QTY = " + (r.nextInt(30) - 10);
            case 9 -> "MIX > " + r.nextInt(100);
            case 10 -> "MIX = 'n/a'";
            case 11 -> "QTY < 'abc'";                            // a number against text: cannot be worked out, or false
            case 12 -> "DESK in $user.desks";
            default -> "REGION = $user.region";
        };
    }

    static String rule(Random r, int depth) {
        if (depth == 0 || r.nextInt(3) == 0) {
            return atom(r);
        }
        return switch (r.nextInt(4)) {
            case 0 -> "(" + rule(r, depth - 1) + " and " + rule(r, depth - 1) + ")";
            case 1 -> "(" + rule(r, depth - 1) + " or " + rule(r, depth - 1) + ")";
            case 2 -> "not (" + rule(r, depth - 1) + ")";
            default -> rule(r, depth - 1) + " and " + atom(r);
        };
    }

    static Map<String, List<Object>> user(Random r) {
        List<Object> desks = switch (r.nextInt(3)) {
            case 0 -> List.of();
            case 1 -> List.of("FX");
            default -> List.of("FX", "RATES", "EQ");
        };
        List<Object> region = r.nextBoolean() ? List.of("EMEA") : List.of();
        return Map.of("desks", desks, "region", region);
    }

    @Test
    void theColumnarPassIsTheRulesOwnTestOnEveryRowWithTheMemoOnAndOff() {
        ColumnSet cs = rows(2_000, 20261215L, 0);
        List<Map<String, Object>> maps = maps(cs);
        Random r = new Random(7_001L);
        int mixedVerdicts = 0;
        for (int k = 0; k < 300; k++) {
            String text = rule(r, 3);
            RowPredicate p = RowPredicate.parse(text, user(r));
            BitSet columnar = p.visible(cs);
            BitSet direct = p.visible(cs, false);
            BitSet perRow = new BitSet();
            for (int i = 0; i < maps.size(); i++) {
                if (p.test(DataNode.of(maps.get(i)))) {
                    perRow.set(i);
                }
            }
            assertThat(direct).as("rule %d without the memo: %s", k, p.el()).isEqualTo(perRow);
            assertThat(columnar).as("rule %d with the memo: %s", k, p.el()).isEqualTo(perRow);
            mixedVerdicts += perRow.cardinality() > 0 && perRow.cardinality() < maps.size() ? 1 : 0;
        }
        assertThat(mixedVerdicts).as("the rules cut some rows and keep some, mostly").isGreaterThan(150);
    }

    @Test
    void aRuleOverMoreDistinctValuesThanTheMemoHoldsIsTheSameAsEvaluatingEveryRow() {
        ColumnSet cs = rows(12_000, 99L, 9_000);
        RowPredicate p = RowPredicate.parse("DESK <> 'D5' and QTY > 100 or REGION = 'APAC'");
        assertThat(p.visible(cs, true)).isEqualTo(p.visible(cs, false));
        RowPredicate one = RowPredicate.parse("DESK in ('D1', 'D2', 'D3') or DESK is null");
        BitSet v = one.visible(cs);
        assertThat(v).isEqualTo(one.visible(cs, false));
        assertThat(v.cardinality()).isGreaterThan(0);
    }

    @Test
    void theEveryRowRuleAndTheRowsOfAnEmptyAndASingleRowSet() {
        ColumnSet cs = rows(5, 1L, 0);
        assertThat(RowPredicate.ALL.visible(cs).cardinality()).isEqualTo(5);
        assertThat(RowPredicate.parse("DESK = 'FX'").visible(rows(0, 1L, 0)).cardinality()).isZero();
    }

    @Test
    void aVerdictIsRememberedOnlyForARuleThatReadsNothingButFields() {
        assertThat(RowPredicate.parse("DESK = 'FX' and QTY > 3 or REGION in ('EMEA', 'APAC')").memoable()).isTrue();
        assertThat(RowPredicate.parse("DESK is not null and not (QTY < 10)").memoable()).isTrue();
        assertThat(RowPredicate.parse("lower(DESK) = 'fx'").memoable()).as("a call is evaluated, never remembered").isFalse();
        ColumnSet cs = rows(2_000, 5L, 0);
        RowPredicate call = RowPredicate.parse("lower(DESK) = 'fx'");
        List<Map<String, Object>> maps = maps(cs);
        BitSet perRow = new BitSet();
        for (int i = 0; i < maps.size(); i++) {
            if (call.test(DataNode.of(maps.get(i)))) {
                perRow.set(i);
            }
        }
        assertThat(call.visible(cs)).isEqualTo(perRow);
        assertThat(perRow.cardinality()).isGreaterThan(0);
    }
}
