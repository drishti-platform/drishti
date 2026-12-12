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
package com.ash.drishtiplatform.framework.server.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.server.SutraCliApplication;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;

/**
 * The {@code sutra} command line's application stays lean: its allow-list of configurations (the {@code @Import} of {@link SutraCliApplication}, and
 * whatever those import in turn) may not hold the web, security, engine-host, Flight or identity configuration, and the class itself scans nothing and
 * is no stereotype (so the server's component scan never picks it up either). A command that needs a bean of one of those is a design question, not an
 * entry in the list.
 */
@Tag("kernel")
class SutraCliApplicationGuardTest {

    /** Packages (and class names) the command line never starts: the web layer, security, the engine host, Arrow Flight, the identity store and its seeding. */
    private static final List<String> FORBIDDEN = List.of(".server.security", ".server.http", ".server.api", ".server.web", ".server.enginehost",
            ".server.flight", ".identity.", "org.springframework.web", "org.springframework.boot.autoconfigure.web", "org.springframework.security");

    private static void collect(Class<?> c, Set<Class<?>> seen) {
        Deque<Class<?>> todo = new ArrayDeque<>(List.of(c));
        while (!todo.isEmpty()) {
            Class<?> next = todo.pop();
            if (seen.add(next)) {
                Import imp = next.getAnnotation(Import.class);
                if (imp != null) {
                    todo.addAll(List.of(imp.value()));
                }
            }
        }
    }

    @Test
    void theAllowListHoldsNoWebEngineHostFlightOrIdentityConfiguration() {
        Set<Class<?>> all = new LinkedHashSet<>();
        collect(SutraCliApplication.class, all);
        assertThat(all).as("the allow-list is read (the application and what it imports)").hasSizeGreaterThan(2);
        for (Class<?> c : all) {
            for (String bad : FORBIDDEN) {
                assertThat(c.getName() + ".").as(c.getName() + " is on the sutra command line's allow-list but starts " + bad).doesNotContain(bad);
            }
        }
    }

    @Test
    void theApplicationScansNothingAndIsNoStereotype() {
        for (var a : SutraCliApplication.class.getAnnotations()) {
            String n = a.annotationType().getName();
            assertThat(n).as("annotation " + n).doesNotContain("SpringBootApplication").doesNotContain("EnableAutoConfiguration")
                    .doesNotContain("ComponentScan").doesNotContain("Configuration").doesNotContain("Component");
        }
    }
}
