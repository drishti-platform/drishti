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
import com.ash.drishtiplatform.lake.tck.TestRoots;
import com.ash.drishtiplatform.rachana.app.ActionContracts;
import com.ash.drishtiplatform.rachana.model.ElementsManifest;
import com.ash.drishtiplatform.rachana.model.Form;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.Sutra;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * Every golden application of a module passes {@code checkApp} with the module's real action contracts, as the host makes them from its
 * write forms ({@link GenUiActions#rachanaContract}: the record key {@code id} and {@code reason} added in one place), never hand-patched.
 * The modules are other repositories: {@code DRISHTI_BANKING_MODULE} (modules/banking) and {@code DRISHTI_LARGE_EXPOSURES_MODULE}
 * (modules/large_exposures_py) name their folders, else the clones beside this repository ({@code ../drishti-banking},
 * {@code ../drishti-modules}) are used. Both or neither (one module never left out in silence); with neither, the test
 * is skipped on a desk and FAILS under the gate and the drill ({@code DRISHTI_GOLDEN_REQUIRED=1}, which tools/drill.sh sets). The {@code el.*} panels of
 * some applications need Drishti Elements' kind manifest: {@code DRISHTI_ELEMENTS_KINDS} names it (or its folder), else the vendored one.
 */
@Tag("kernel")
class GenUiGoldenAppTest {

    static final List<String> MODULES = List.of("DRISHTI_BANKING_MODULE", "DRISHTI_LARGE_EXPOSURES_MODULE");
    /** The folders beside this repository each variable falls back to, in the order of {@link #MODULES}. */
    static final List<String> BESIDE = List.of("drishti-banking/modules/banking", "drishti-modules/modules/large_exposures_py");

    @Test
    void everyGoldenAppPassesCheckAppWithItsModulesRealContracts() throws IOException {
        List<Path> modules = modules();
        List<Path> blocks = new ArrayList<>(List.of(Path.of(TestRoots.repo(), "config", "ui-kit", "fragments")));
        assertThat(DrishtiRachana.loadBlocks(this, blocks)).as("the UI kit's blocks").isEmpty();
        Map<String, List<GenUiAppFolder.Problem>> refused = new TreeMap<>();
        for (Path module : modules) {
            List<ActionContracts.Contract> contracts = contracts(module);
            GenUiAppCompiler compiler = new GenUiAppCompiler(() -> DrishtiRachana.current().grammar(), DrishtiRachana::compiler, kinds(),
                    () -> ActionContracts.of(contracts));
            List<Path> apps = apps(module);
            assertThat(apps).as("golden applications of " + module).isNotEmpty();
            for (Path app : apps) {
                List<GenUiAppFolder.Problem> problems = compiler.check(new Principal("ana", List.of("author")), files(app));
                if (!problems.isEmpty()) {
                    refused.put(app.getFileName().toString(), problems);
                }
            }
        }
        assertThat(refused).as("checkApp with the modules' own contracts, nothing hand-patched").isEmpty();
    }

    /**
     * An example only an administrator can open teaches nothing: some shipped role that is not an administrator (the platform's, or one a pack
     * of the module adds) holds everything the application and its pages ask for in {@code requires}, and opens record kinds.
     */
    @Test
    void everyGoldenAppOpensForAShippedRoleThatIsNotAnAdministrator() throws IOException {
        List<Path> modules = modules();
        Map<?, ?> server = new Yaml().loadAll(Files.readString(Path.of(TestRoots.repo(), "kernel", "drishti-server", "src", "main", "resources",
                "application.yaml"), StandardCharsets.UTF_8)).iterator().next() instanceof Map<?, ?> m ? m : Map.of();
        Map<Object, Object> roles = new java.util.LinkedHashMap<>(map(map(map(server.get("drishti")).get("security")).get("roles")));
        assertThat(roles).containsKeys("viewer", "admin");
        for (Path module : modules) {
            try (Stream<Path> packs = Files.list(module.resolve("packs"))) {
                for (Path pack : packs.filter(d -> Files.isRegularFile(d.resolve("pack.yaml"))).toList()) {
                    Map<?, ?> doc = new Yaml().load(Files.readString(pack.resolve("pack.yaml"), StandardCharsets.UTF_8));
                    roles.putAll(map(doc.get("roles")));
                }
            }
        }
        List<String> closed = new ArrayList<>();
        for (Path module : modules) {
            for (Path app : apps(module)) {
                Map<?, ?> doc = new Yaml().load(files(app).get(app.getFileName() + ".app.yaml"));
                List<Object> needs = new ArrayList<>(list(doc.get("requires")));
                map(doc.get("pages")).values().forEach(p -> {
                    if (map(p).get("requires") != null) {
                        needs.add(map(p).get("requires"));
                    }
                });
                boolean opens = roles.values().stream().map(GenUiGoldenAppTest::map).anyMatch(r -> !Boolean.TRUE.equals(r.get("admin"))
                        && !list(r.get("kinds")).isEmpty() && list(r.get("permissions")).containsAll(needs));
                if (!opens) {
                    closed.add(app.getFileName() + " asks for " + needs);
                }
            }
        }
        assertThat(closed).as("applications only an administrator can open").isEmpty();
    }

    private static Map<?, ?> map(Object o) {
        return o instanceof Map<?, ?> m ? m : Map.of();
    }

    private static List<?> list(Object o) {
        return o instanceof List<?> l ? l : List.of();
    }

    private static List<Path> modules() {
        return modules(System::getenv, Path.of(TestRoots.repo()).toAbsolutePath().getParent());
    }

    /** The module folders: each variable, else its folder beside the repository; both or neither (see the class text). */
    static List<Path> modules(java.util.function.Function<String, String> env, Path beside) {
        List<Path> found = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (int i = 0; i < MODULES.size(); i++) {
            String named = env.apply(MODULES.get(i));
            Path p = named != null && !named.isBlank() ? Path.of(named) : beside == null ? null : beside.resolve(BESIDE.get(i));
            if (p != null && Files.isDirectory(p.resolve("examples/apps"))) {
                found.add(p);
            } else {
                missing.add(MODULES.get(i) + (named != null && !named.isBlank() ? " (" + named + " has no examples/apps)" : " (unset, nothing at ../" + BESIDE.get(i) + ")"));
            }
        }
        boolean required = "1".equals(env.apply("DRISHTI_GOLDEN_REQUIRED")) || "true".equalsIgnoreCase(env.apply("DRISHTI_GOLDEN_REQUIRED"));
        if (!found.isEmpty() || required) {
            assertThat(missing).as("every golden module is checked: the modules not found").isEmpty();
        }
        Assumptions.assumeTrue(!found.isEmpty(), "no golden module folder: " + missing);
        return found;
    }

    private static List<Path> apps(Path module) throws IOException {
        try (Stream<Path> all = Files.list(module.resolve("examples/apps"))) {
            return all.filter(Files::isDirectory).sorted().toList();
        }
    }

    private static ElementsManifest kinds() {
        String named = System.getenv("DRISHTI_ELEMENTS_KINDS");
        return GenUiElementsSource.read(named != null ? named : vendoredKinds().toString(), List.of()).manifest();
    }

    /** The vendored Elements' kind folder: {@code vendor/drishti-elements/<the pinned version>/elements} (the one version folder there). */
    private static Path vendoredKinds() {
        Path home = Path.of(TestRoots.repo(), "vendor", "drishti-elements");
        try (Stream<Path> all = Files.list(home)) {
            List<Path> versions = all.filter(Files::isDirectory).toList();
            assertThat(versions).as("one pinned Elements version under " + home).hasSize(1);
            return versions.get(0).resolve("elements");
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static List<ActionContracts.Contract> contracts(Path module) throws IOException {
        Map<?, ?> manifest = new Yaml().load(Files.readString(module.resolve("module.yaml"), StandardCharsets.UTF_8));
        List<ActionContracts.Contract> contracts = new ArrayList<>();
        if (manifest.get("actions") == null) {
            return contracts;
        }
        for (ActionContract a : ActionContract.listOf(manifest.get("actions"), module + " module.yaml")) {
            Sutra form = sutra(module, a.sutra()).orElseThrow(() -> new AssertionError("no Sutra " + a.sutra() + " in the module"));
            Panel p = form.panels().stream().filter(x -> x.id().equals(a.panel())).findFirst().orElseThrow(() -> new AssertionError("no panel " + a.form()));
            Form f = p.form().orElseThrow(() -> new AssertionError(a.form() + " is not a form"));
            List<Form.Field> fields = new ArrayList<>();
            for (String id : a.input()) {
                fields.add(f.field(id).orElseThrow(() -> new AssertionError(a.form() + " has no field " + id)));
            }
            contracts.add(GenUiActions.rachanaContract(a, fields, f.save()));
        }
        assertThat(contracts).allSatisfy(c -> assertThat(c.input()).containsKeys(GenUiActions.RECORD_KEY, GenUiActions.REASON_INPUT));
        return contracts;
    }

    private static Map<String, String> files(Path app) throws IOException {
        String name = app.getFileName() + ".app.yaml";
        Map<String, String> files = new TreeMap<>();
        files.put(name, Files.readString(app.resolve(name), StandardCharsets.UTF_8));
        if (Files.isDirectory(app.resolve("pages"))) {
            try (Stream<Path> pages = Files.list(app.resolve("pages"))) {
                for (Path page : pages.toList()) {
                    files.put("pages/" + page.getFileName(), Files.readString(page, StandardCharsets.UTF_8));
                }
            }
        }
        return read(files);
    }

    /** The folder as the server reads it. */
    private static Map<String, String> read(Map<String, String> files) {
        List<GenUiAppFolder.Problem> problems = new java.util.ArrayList<>();
        GenUiAppFolder.Folder folder = GenUiAppFolder.read(files, GenUiAppFolder.Limits.defaults(), java.util.Set.of(), problems);
        assertThat(problems).as("the folder").isEmpty();
        return folder.files();
    }

    /** The module's Sutra of that name (its highest version), parsed by the host. */
    static Optional<Sutra> sutra(Path module, String name) throws IOException {
        try (Stream<Path> all = Files.walk(module)) {
            Optional<Path> file = all.filter(f -> f.getFileName().toString().matches(java.util.regex.Pattern.quote(name) + "\\.v[0-9]+\\.sutra\\.yaml"))
                    .filter(f -> !f.toString().contains("/examples/")).sorted(java.util.Comparator.reverseOrder()).findFirst();
            if (file.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(DrishtiRachana.parser().parse(Files.readString(file.get(), StandardCharsets.UTF_8), file.get().getFileName().toString(), module.getFileName().toString()));
        }
    }

    @Test
    void theModulesAreBothOrNeitherAndNeverSkippedUnderTheGate(@org.junit.jupiter.api.io.TempDir Path dir) throws IOException {
        Files.createDirectories(dir.resolve(BESIDE.get(0)).resolve("examples/apps"));
        Map<String, String> env = new java.util.HashMap<>();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> modules(env::get, dir)).as("one module found, the other not: a failure, never a silent half")
                .isInstanceOf(AssertionError.class).hasMessageContaining("DRISHTI_LARGE_EXPOSURES_MODULE");
        Files.createDirectories(dir.resolve(BESIDE.get(1)).resolve("examples/apps"));
        assertThat(modules(env::get, dir)).hasSize(2);
        Path empty = dir.resolve("none");
        Files.createDirectories(empty);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> modules(env::get, empty)).as("neither on a desk: skipped")
                .isInstanceOf(org.opentest4j.TestAbortedException.class);
        env.put("DRISHTI_GOLDEN_REQUIRED", "1");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> modules(env::get, empty)).as("neither under the gate: a failure")
                .isInstanceOf(AssertionError.class);
    }
}
