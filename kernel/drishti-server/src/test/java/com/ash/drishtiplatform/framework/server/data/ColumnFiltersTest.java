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
package com.ash.drishtiplatform.framework.server.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The sort model and the filter model as Elements' {@code drishti_filters.js} answers them, over the cases its own tests use. */
@Tag("kernel")
class ColumnFiltersTest {

    private static boolean pass(Object v, Map<String, Object> filter) {
        return ColumnFilters.of(Map.of("c", filter), null).test(List.of("c")).test(col -> v);
    }

    @Test
    void textFiltersFoldCase() {
        assertThat(pass("Rates Desk", Map.of("type", "text", "op", "contains", "value", "DESK"))).isTrue();
        assertThat(pass("Rates Desk", Map.of("type", "text", "op", "startsWith", "value", "rat"))).isTrue();
        assertThat(pass("Rates Desk", Map.of("type", "text", "op", "endsWith", "value", "rat"))).isFalse();
        assertThat(pass(null, Map.of("type", "text", "op", "notContains", "value", "x"))).isTrue();
        assertThat(pass("", Map.of("type", "blank"))).isTrue();
        assertThat(pass("a", Map.of("type", "blank", "op", "notBlank"))).isTrue();
    }

    @Test
    void numberAndDateFilters() {
        assertThat(pass(5, Map.of("type", "number", "op", "between", "value", 1, "valueTo", 5))).isTrue();
        assertThat(pass(5.0, Map.of("type", "number", "op", "gt", "value", "5"))).isFalse();
        assertThat(pass(null, Map.of("type", "number", "op", "notEquals", "value", 1))).isTrue();
        assertThat(pass(null, Map.of("type", "number", "op", "lt", "value", 1))).isFalse();
        assertThat(pass("2026-03-01T10:00:00Z", Map.of("type", "date", "op", "equals", "value", "2026-03-01"))).isTrue();
        assertThat(pass("2026-03-02", Map.of("type", "date", "op", "lte", "value", "2026-03-01"))).isFalse();
    }

    @Test
    void setFiltersKeepOrLeaveOutMembersAndBlankIsNull() {
        List<Object> some = new ArrayList<>(List.of("A", 7));
        some.add(null);
        assertThat(pass("A", Map.of("type", "set", "values", some))).isTrue();
        assertThat(pass(7L, Map.of("type", "set", "values", some))).isTrue();
        assertThat(pass(null, Map.of("type", "set", "values", some))).isTrue();
        assertThat(pass("B", Map.of("type", "set", "values", some))).isFalse();
        assertThat(pass("B", Map.of("type", "set", "excluded", List.of("B")))).isFalse();
        assertThat(pass("C", Map.of("type", "set", "excluded", List.of("B")))).isTrue();
    }

    @Test
    void listFiltersReadAListCellAsItsItems() {
        List<String> tags = List.of("fx", "swap");
        assertThat(pass(tags, Map.of("type", "list", "op", "has", "value", "fx"))).isTrue();
        assertThat(pass(tags, Map.of("type", "list", "op", "has", "value", "rates"))).isFalse();
        assertThat(pass(tags, Map.of("type", "list", "op", "anyOf", "values", List.of("rates", "swap")))).isTrue();
        assertThat(pass(tags, Map.of("type", "list", "op", "allOf", "values", List.of("fx", "swap")))).isTrue();
        assertThat(pass(tags, Map.of("type", "list", "op", "allOf", "values", List.of("fx", "rates")))).isFalse();
        assertThat(pass("[\"fx\", \"\", \"swap\"]", Map.of("type", "list", "op", "has", "value", "swap"))).isTrue();    // text holding a JSON array
        assertThat(pass("fx", Map.of("type", "list", "op", "has", "value", "fx"))).isTrue();                          // one value is a list of one
        assertThat(pass(null, Map.of("type", "list", "op", "has", "value", "fx"))).isFalse();
        assertThat(pass(tags, Map.of("type", "list", "op", "anyOf", "values", List.of()))).isTrue();                    // nothing chosen holds everything
    }

    @Test
    void quickFilterNeedsEveryWordAndKeepsQuotedPhrases() {
        assertThat(ColumnFilters.words("Desk \"new york\" fx")).containsExactly("desk", "new york", "fx");
        var t = ColumnFilters.of(null, "desk \"new york\"").test(List.of("a", "b"));
        Map<String, Object> row = new HashMap<>(Map.of("a", "Rates Desk", "b", "New York"));
        assertThat(t.test(row::get)).isTrue();
        row.put("b", "London");
        assertThat(t.test(row::get)).isFalse();
    }

    @Test
    void sortsBlanksLastNumbersAsNumbersAndTextNaturally() {
        List<Object> v = new ArrayList<>(List.of("T10", "t2", "T1"));
        v.add(null);
        v.sort(ColumnFilters.values(false));
        assertThat(v).containsExactly("T1", "t2", "T10", null);
        v.sort(ColumnFilters.values(true));
        assertThat(v).containsExactly("T10", "t2", "T1", null);
        List<Object> n = new ArrayList<>(List.of(10, 9.5, 100L));
        n.sort(ColumnFilters.values(false));
        assertThat(n).containsExactly(9.5, 10, 100L);
    }

    @Test
    void axisReadsNumbersAndIsoDates() {
        assertThat(ColumnFilters.axis("12.5")).isEqualTo(12.5);
        assertThat(ColumnFilters.axis("1970-01-02")).isEqualTo(86_400_000.0);
        assertThat(ColumnFilters.axis("1970-01-01T00:00:01Z")).isEqualTo(1000.0);
        assertThat(ColumnFilters.axis("abc")).isNaN();
        assertThat(ColumnFilters.isTime("2026-01-01")).isTrue();
        assertThat(ColumnFilters.isTime(5)).isFalse();
    }
}
