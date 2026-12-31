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
package com.ash.drishtiplatform.framework.server.genui;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import com.ash.drishtiplatform.framework.server.api.access.KernelContracts;
import com.ash.drishtiplatform.lake.tck.TestRoots;
import com.ash.drishtiplatform.rachana.app.ActionContracts;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * The repository's own example application, {@code examples/apps/access-review}, passes {@code checkApp} with the kernel's published action
 * contracts, as the host makes them ({@link GenUiServiceActions#rachanaContract}); so does {@code yardstick/}, the hand-written pages of the
 * same application. Page by page the two bind the same tables and actions, and the pages written through the build loop name nothing that
 * {@code plan.yaml} does not.
 */
@Tag("kernel")
class GenUiAccessReviewExampleTest {

    private static final Path APP = Path.of(TestRoots.repo(), "examples", "apps", "access-review");
    private static final Path YARDSTICK = APP.resolve("yardstick");
    private static final List<String> PAGES = List.of("access-review-people", "access-review-person", "access-review-requests");

    @Test
    void theExampleAndItsYardstickPassCheckAppWithTheKernelContracts() throws IOException {
        List<ActionContracts.Contract> contracts = new KernelContracts().actions().stream()
                .map(a -> GenUiServiceActions.rachanaContract(a, a.approval())).filter(Objects::nonNull).toList();
        GenUiAppCompiler compiler = new GenUiAppCompiler(() -> DrishtiRachana.current().grammar(), DrishtiRachana::compiler, null,
                () -> ActionContracts.of(contracts));
        for (Path folder : List.of(APP, YARDSTICK)) {
            assertThat(compiler.check(new Principal("ana", List.of("author")), files(folder))).as("checkApp of " + folder).isEmpty();
        }
    }

    @Test
    void thePagesBindWhatTheYardstickBinds() throws IOException {
        for (String page : PAGES) {
            Map<String, Set<String>> made = names(APP, page);
            Map<String, Set<String>> hand = names(YARDSTICK, page);
            for (String what : List.of("table", "host")) {
                assertThat(made.getOrDefault(what, Set.of())).as(page + ": " + what).isEqualTo(hand.getOrDefault(what, Set.of()));
            }
        }
    }

    @Test
    void thePagesNameNothingOutsideThePlan() throws IOException {
        Map<?, ?> plan = map(new Yaml().load(Files.readString(APP.resolve("plan.yaml"), StandardCharsets.UTF_8)));
        Map<String, String> planned = Map.of("table", "reads", "host", "actions", "go", "goes", "fire", "fires", "open", "overlays");
        for (String page : PAGES) {
            Map<?, ?> one = map(map(plan.get("pages")).get(page.substring("access-review-".length())));
            Map<String, Set<String>> made = names(APP, page);
            planned.forEach((what, key) -> {
                Object allowed = one.get(key);
                assertThat(made.getOrDefault(what, Set.of())).as(page + ": " + what + " within the plan's " + key)
                        .allMatch(n -> allowed instanceof List<?> l && l.contains(n));
            });
        }
    }

    /** What a page names, by the key that names it: tables, host actions, pages it goes or links to, events it fires, overlays it opens. */
    private static Map<String, Set<String>> names(Path folder, String page) throws IOException {
        Map<String, Set<String>> out = new TreeMap<>();
        walk(new Yaml().load(Files.readString(folder.resolve("pages").resolve(page + ".v1.sutra.yaml"), StandardCharsets.UTF_8)), out);
        return out;
    }

    private static void walk(Object o, Map<String, Set<String>> out) {
        if (o instanceof List<?> l) {
            l.forEach(x -> walk(x, out));
        } else if (o instanceof Map<?, ?> m) {
            m.forEach((k, v) -> {
                String key = String.valueOf(k);
                if (v instanceof String s && List.of("table", "host", "go", "fire", "open").contains(key)) {
                    out.computeIfAbsent(key, x -> new TreeSet<>()).add(s);
                } else if (key.equals("link") && v instanceof Map<?, ?> link && link.get("page") instanceof String s) {
                    out.computeIfAbsent("go", x -> new TreeSet<>()).add(s);
                }
                walk(v, out);
            });
        }
    }

    private static Map<?, ?> map(Object o) {
        return o instanceof Map<?, ?> m ? m : Map.of();
    }

    /** The folder as the server takes it: the application document and the pages under the folder's names. */
    private static Map<String, String> files(Path folder) throws IOException {
        Map<String, String> files = new TreeMap<>();
        files.put("access-review.app.yaml", Files.readString(folder.resolve("access-review.app.yaml"), StandardCharsets.UTF_8));
        try (Stream<Path> pages = Files.list(folder.resolve("pages"))) {
            for (Path page : pages.toList()) {
                files.put("pages/" + page.getFileName().toString().replaceFirst("\\.v[0-9]+\\.sutra\\.yaml$", ".sutra.yaml"),
                        Files.readString(page, StandardCharsets.UTF_8));
            }
        }
        return files;
    }
}
