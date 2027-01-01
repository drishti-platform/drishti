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

import com.ash.drishtiplatform.api.kernel.preview.ActionContract;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import com.ash.drishtiplatform.framework.server.api.access.KernelContracts;
import com.ash.drishtiplatform.lake.tck.TestRoots;
import com.ash.drishtiplatform.rachana.app.ActionContracts;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
 * The applications this repository holds pass {@code checkApp} with the kernel's published action contracts (the user contracts and the
 * administration contracts, as the host makes them, {@link GenUiServiceActions#rachanaContract}), and the pages written through the build
 * loop name nothing their frozen plan does not: the example {@code examples/apps/access-review} (with {@code yardstick/}, its hand-written
 * pages, which bind the same tables and actions page by page) and the core's own applications under {@code kernel/apps} (each sub-folder
 * one application under the names the server reads, its brief and plan beside it as {@code <name>.brief.yaml} and {@code <name>.plan.yaml}).
 */
@Tag("kernel")
class GenUiRepositoryAppsTest {

    /** One application folder of the repository and its frozen plan. */
    record Folder(String app, Path dir, Path plan) {
    }

    private static final Path EXAMPLE = Path.of(TestRoots.repo(), "examples", "apps", "access-review");
    private static final Path YARDSTICK = EXAMPLE.resolve("yardstick");
    private static final Path KERNEL_APPS = Path.of(TestRoots.repo(), "kernel", "apps");
    private static final List<String> EXAMPLE_PAGES = List.of("access-review-people", "access-review-person", "access-review-requests");

    /** The folders: the example, then every application of {@code kernel/apps} (a new one is held to the same checks without a change here). */
    static List<Folder> folders() {
        List<Folder> out = new ArrayList<>(List.of(new Folder("access-review", EXAMPLE, EXAMPLE.resolve("plan.yaml"))));
        for (String name : GenUiConfiguration.kernelAppNames(KERNEL_APPS)) {
            out.add(new Folder(name, KERNEL_APPS.resolve(name), KERNEL_APPS.resolve(name + ".plan.yaml")));
        }
        return out;
    }

    @Test
    void theCoresApplicationsAreJobs() {
        assertThat(GenUiConfiguration.kernelAppNames(KERNEL_APPS)).containsExactly("jobs");
        assertThat(KERNEL_APPS.resolve("jobs.brief.yaml")).isRegularFile();
        assertThat(KERNEL_APPS.resolve("jobs").resolve("brief.yaml")).doesNotExist();   // the build documents sit beside the folder, never in it
    }

    @Test
    void everyApplicationPassesCheckAppWithTheKernelContracts() throws IOException {
        List<ActionContracts.Contract> contracts = kernelActions().stream()
                .map(a -> GenUiServiceActions.rachanaContract(a, a.approval())).filter(Objects::nonNull).toList();
        GenUiAppCompiler compiler = new GenUiAppCompiler(() -> DrishtiRachana.current().grammar(), DrishtiRachana::compiler, null,
                () -> ActionContracts.of(contracts));
        List<Folder> all = new ArrayList<>(folders());
        all.add(new Folder("access-review", YARDSTICK, null));
        for (Folder f : all) {
            assertThat(compiler.check(new Principal("ana", List.of("author")), files(f))).as("checkApp of " + f.dir()).isEmpty();
        }
    }

    @Test
    void theExamplesPagesBindWhatItsYardstickBinds() throws IOException {
        for (String page : EXAMPLE_PAGES) {
            Map<String, Set<String>> made = names(EXAMPLE.resolve("pages").resolve(page + ".v1.sutra.yaml"));
            Map<String, Set<String>> hand = names(YARDSTICK.resolve("pages").resolve(page + ".v1.sutra.yaml"));
            for (String what : List.of("table", "host")) {
                assertThat(made.getOrDefault(what, Set.of())).as(page + ": " + what).isEqualTo(hand.getOrDefault(what, Set.of()));
            }
        }
    }

    @Test
    void thePagesNameNothingOutsideThePlan() throws IOException {
        Map<String, String> planned = Map.of("table", "reads", "host", "actions", "go", "goes", "fire", "fires", "open", "overlays");
        for (Folder f : folders()) {
            Map<?, ?> plan = map(new Yaml().load(Files.readString(f.plan(), StandardCharsets.UTF_8)));
            Map<?, ?> doc = map(new Yaml().load(Files.readString(f.dir().resolve(f.app() + ".app.yaml"), StandardCharsets.UTF_8)));
            assertThat(map(doc.get("pages")).keySet()).as(f.app() + ": the document's pages are the plan's")
                    .isEqualTo(map(plan.get("pages")).keySet());
            for (Map.Entry<?, ?> e : map(doc.get("pages")).entrySet()) {
                String ref = String.valueOf(map(e.getValue()).get("sutra"));
                Path page = f.dir().resolve("pages").resolve(ref.replaceFirst("@[0-9]+$", "") + ".sutra.yaml");   // the server's name
                if (!Files.exists(page)) {
                    page = f.dir().resolve("pages").resolve(ref.replaceFirst("@([0-9]+)$", ".v$1") + ".sutra.yaml");   // the compiler's
                }
                Map<?, ?> one = map(map(plan.get("pages")).get(e.getKey()));
                Map<String, Set<String>> made = names(page);
                planned.forEach((what, key) -> {
                    Object allowed = one.get(key);
                    assertThat(made.getOrDefault(what, Set.of())).as(f.app() + "/" + e.getKey() + ": " + what + " within the plan's " + key)
                            .allMatch(n -> allowed instanceof List<?> l && l.contains(n));
                });
            }
        }
    }

    /** The kernel's published actions: the user contracts and the administration contracts (the jobs among them). */
    private static List<ActionContract> kernelActions() throws IOException {
        List<ActionContract> out = new ArrayList<>(new KernelContracts().actions());
        String admin = "/com/ash/drishtiplatform/framework/server/api/admin/admin-contracts.yaml";
        try (InputStream in = GenUiRepositoryAppsTest.class.getResourceAsStream(admin)) {
            assertThat(in).as(admin).isNotNull();
            out.addAll(ActionContract.listOf(map(new Yaml().load(in)).get("actions"), admin));
        }
        return out;
    }

    /** What a page names, by the key that names it: tables, host actions, pages it goes or links to, events it fires, overlays it opens. */
    private static Map<String, Set<String>> names(Path page) throws IOException {
        Map<String, Set<String>> out = new TreeMap<>();
        walk(new Yaml().load(Files.readString(page, StandardCharsets.UTF_8)), out);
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

    /** The folder as the server reads it: the application document and its pages. */
    private static Map<String, String> files(Folder f) throws IOException {
        Map<String, String> files = new TreeMap<>();
        files.put(f.app() + ".app.yaml", Files.readString(f.dir().resolve(f.app() + ".app.yaml"), StandardCharsets.UTF_8));
        try (Stream<Path> pages = Files.list(f.dir().resolve("pages"))) {
            for (Path page : pages.toList()) {
                files.put("pages/" + page.getFileName(), Files.readString(page, StandardCharsets.UTF_8));
            }
        }
        List<GenUiAppFolder.Problem> problems = new java.util.ArrayList<>();
        GenUiAppFolder.Folder folder = GenUiAppFolder.read(files, GenUiAppFolder.Limits.defaults(), Set.of(), problems);
        assertThat(problems).as("the folder %s", f.dir()).isEmpty();
        return folder.files();
    }
}
