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
package com.ash.drishtiplatform.framework.rachana;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.rachana.api.Node;
import com.ash.drishtiplatform.rachana.el.EvalContext;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The functions of a Home fact (F-T3): {@code pairs}, {@code common} and {@code overlap}, and the cases of the console's
 * {@code test_home_facts.py} as the one expression language reads them (the console's own language is gone): a filter and
 * {@code first} for {@code find}, {@code flatten} and {@code map} for {@code flat} and {@code pluck}, {@code ??} for the forgiving {@code or},
 * a missing key and a division by zero give nothing, and a condition on nothing does not hold.
 */
@Tag("kernel")
class ElFactFunctionsTest {

    @AfterEach
    void clean() {
        DrishtiRachana.reset();
    }

    private static Object eval(String expr, Map<String, Object> names) {
        Node root = JavaNodes.of(names);
        return JavaNodes.toJava(DrishtiRachana.compiler().compile(expr).eval(EvalContext.of(root, null).withRow(root, 0)));
    }

    private static final Map<String, Object> TREE = Map.of("tree", Map.of("nodes", List.of(Map.of("id", "A", "limitUse", 0.5),
            Map.of("id", "B", "parent", "A", "limitUse", 2.23))));

    @Test
    void theLanguageReadsDataTheWayTheConsolesDid() {
        assertThat(eval("map(tree.nodes[?limitUse > 1 && first($.tree.nodes[?id == $.tree.nodes[1].parent]).limitUse <= 1], lambda n: n.id)", TREE))
                .isEqualTo(List.of("B"));
        assertThat(eval("missing.deeper.still + 1", TREE)).isNull();                         // nothing is forgiving
        assertThat(eval("missing > 1", TREE)).isEqualTo(false);
        assertThat(eval("1 / 0", TREE)).isNull();
        assertThat(eval("flatten(map(g, lambda x: x.children))", Map.of("g", List.of(Map.of("children", List.of(1, 2)), Map.of("children", List.of(3))))))
                .isEqualTo(List.of(1L, 2L, 3L));
        assertThat(eval("first(tree.nodes[?id == 'Z']).limitUse", TREE)).isNull();           // find: none
        assertThat(eval("first(tree.nodes[?id == null])", TREE)).isNull();                    // find never matches a nothing
        assertThat(eval("missing ?? tree.nodes[0].id", TREE)).isEqualTo("A");
    }

    @Test
    void pairsAreEveryUnorderedPair() {
        assertThat(eval("pairs(xs)", Map.of("xs", List.of("a", "b", "c")))).isEqualTo(List.of(List.of("a", "b"), List.of("a", "c"), List.of("b", "c")));
        assertThat(eval("pairs(xs)", Map.of("xs", List.of("a")))).isEqualTo(List.of());
        assertThat(eval("pairs(nothing)", Map.of("xs", 1))).isEqualTo(List.of());
        assertThat(eval("size(pairs(xs))", Map.of("xs", java.util.stream.IntStream.range(0, 200).boxed().toList()))).isEqualTo(5000L);   // capped
    }

    @Test
    void commonCountsTheSharedKeys() {
        Map<String, Object> env = Map.of("a", List.of(Map.of("K", "x"), Map.of("K", "y"), Map.of("K", "x"), Map.of("K", "")),
                "b", List.of(Map.of("K", "x"), Map.of("K", "z"), Map.of("K", "")));
        assertThat(eval("common(a, b, 'K')", env)).isEqualTo(1L);
        assertThat(eval("common(a, [], 'K')", env)).isEqualTo(0L);
    }

    @Test
    void overlapIsTheSmallerWeightOfEachSharedKeyAddedUp() {
        Map<String, Object> env = Map.of("a", List.of(Map.of("K", "x", "W", 3), Map.of("K", "y", "W", 2), Map.of("K", "x", "W", 1)),
                "b", List.of(Map.of("K", "x", "W", 2), Map.of("K", "z", "W", 9)));
        assertThat(eval("overlap(a, b, 'K', 'W')", env)).isEqualTo(2L);                      // x: min(3 + 1, 2)
        assertThat(eval("overlap(a, [], 'K', 'W')", env)).isNull();                          // nothing to weigh
        assertThat(eval("overlap(a, nothing, 'K', 'W')", env)).isNull();
        assertThat(eval("overlap(a, b, 'K', 'NOPE')", env)).isNull();
    }

    @Test
    void sumOfAListIgnoresWhatIsNotANumberAndAnEmptyListIsZero() {
        Map<String, Object> env = Map.of("f", Map.of("BY_ASSET", java.util.Arrays.asList(Map.of("PCT", 60.5), Map.of("PCT", 70.25), Map.of())));
        assertThat(eval("sum(map(f.BY_ASSET, lambda r: r.PCT))", env)).isEqualTo(130.75);
        assertThat(((Number) eval("sum(map(f.NONE, lambda r: r.PCT)) + 1", env)).doubleValue()).isEqualTo(1.0);
    }
}
