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
package com.ash.drishtiplatform.framework.server.facts;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/** The facts of a day run at the same time: each one's fetch waits until all of them have started, which only happens when none waits for another. */
@Tag("kernel")
class FactServiceParallelTest {

    private static final String FILE = """
            facts: 2
            items:
              - { id: a, domain: D, title: A, steps: [ { as: x, var: /a } ], text: "A {x.n}", open: "X A", what: w, knowledge: k.md }
              - { id: b, domain: D, title: B, steps: [ { as: x, var: /b } ], text: "B {x.n}", open: "X B", what: w, knowledge: k.md }
              - { id: c, domain: D, title: C, steps: [ { as: x, var: /c } ], text: "C {x.n}", open: "X C", what: w, knowledge: k.md }
              - { id: d, domain: D, title: D, steps: [ { as: x, var: /d } ], text: "D {x.n}", open: "X D", what: w, knowledge: k.md }
            """;

    @Test
    void theFactsOfADayRunTogether() {
        FactService svc = new FactService(Set.of("var")::contains);
        CountDownLatch started = new CountDownLatch(4);
        FactFetcher fetcher = (kind, target, params) -> {
            started.countDown();
            assertThat(started.await(20, TimeUnit.SECONDS)).as("all four facts are fetching at once").isTrue();
            return Map.of("n", 1);
        };
        List<Map<String, Object>> found = svc.today(List.of(new FactService.PackFacts("p", "1", new Yaml().load(FILE))), fetcher, LocalDate.of(2026, 11, 6));
        assertThat(found).extracting(f -> f.get("id")).containsExactlyInAnyOrder("a", "b", "c", "d");
    }

    @Test
    void oneFactFailingNeverHidesTheOthers() {
        FactService svc = new FactService(Set.of("var")::contains);
        FactFetcher fetcher = (kind, target, params) -> {
            if (target.equals("/b")) {
                throw new IllegalStateException("refused");
            }
            return Map.of("n", 1);
        };
        List<Map<String, Object>> found = svc.today(List.of(new FactService.PackFacts("p", "1", new Yaml().load(FILE))), fetcher, LocalDate.of(2026, 11, 6));
        assertThat(found).extracting(f -> f.get("id")).containsExactlyInAnyOrder("a", "c", "d");
    }
}
