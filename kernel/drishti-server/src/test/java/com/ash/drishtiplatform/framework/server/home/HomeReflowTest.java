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
package com.ash.drishtiplatform.framework.server.home;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A Home's layout picture without its emptied areas keeps every area a rectangle, so Rachana always reads it (no DRS-2059). */
@Tag("kernel")
class HomeReflowTest {

    private static final List<String> WALL = List.of("desks backtest attention", "desks runs changed", "days days rail");

    @Test
    void anEmptiedAreaGoesToTheNeighbourWhoseEdgeItMatches() {
        assertThat(HomeComposer.reflow(WALL, List.of("backtest"), List.of("desks", "attention", "runs", "changed", "days", "rail")))
                .containsExactly("desks attention attention", "desks runs changed", "days days rail");     // not desks: that would be an L
        assertThat(HomeComposer.reflow(WALL, List.of("rail"), List.of("desks", "backtest", "attention", "runs", "changed", "days")))
                .containsExactly("desks backtest attention", "desks runs changed", "days days days");
        assertThat(HomeComposer.reflow(WALL, List.of("desks"), List.of("backtest", "attention", "runs", "changed", "days", "rail")))
                .containsExactly("backtest backtest attention", "runs runs changed", "days days rail");             // row by row: still rectangles
    }

    @Test
    void anAreaWithNoMatchingNeighbourLeavesEmptyCellsAndAnEmptyRowGoes() {
        List<String> cross = List.of("a b c", "d e f", "g h i");
        assertThat(HomeComposer.reflow(List.of("a x", "y x"), List.of("x"), List.of("a", "y"))).containsExactly("a a", "y y");
        assertThat(HomeComposer.reflow(List.of("a x b", "c x e", "c d d"), List.of("x"), List.of("a", "b", "c", "d", "e")))
                .containsExactly("a . b", "c . e", "c d d");                                                     // no way that keeps rectangles: empty
        assertThat(HomeComposer.reflow(List.of("a b", "c c"), List.of("c"), List.of("a", "b"))).containsExactly("a b");
        assertThat(HomeComposer.reflow(List.of("a a b", "c d d"), List.of("b"), List.of("a", "c", "d")))
                .containsExactly("a a a", "c d d");
        assertThat(HomeComposer.reflow(cross, List.of(), List.of())).isEqualTo(cross);
    }

    @Test
    void anEmptiedAreaBesideAnotherIsTakenOnceThatOneIs() {
        assertThat(HomeComposer.reflow(List.of("calendar indicators attention", "days days health"), List.of("calendar", "indicators"),
                List.of("attention", "days", "health"))).containsExactly("attention attention attention", "days days health");
    }
}
