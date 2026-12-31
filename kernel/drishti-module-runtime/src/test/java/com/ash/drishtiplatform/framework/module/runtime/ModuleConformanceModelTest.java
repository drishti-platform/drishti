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
package com.ash.drishtiplatform.framework.module.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.module.conformance.ModuleConformance;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** MM02: the conformance checks of the module model: --modules-path, a missing required module, C9 with host libraries, C11 worked lines, C16, C17. */
@Tag("kernel")
class ModuleConformanceModelTest {

    @TempDir
    Path tmp;

    private int n;

    private Path build(TestModule m) {
        Path work = tmp.resolve("work" + n++);
        m.install(work, work.resolve("modules"));
        return work.resolve(Dmod.fileName(m.id, m.version));
    }

    private Map<String, ModuleConformance.Check> run(Path dmod, List<Path> with, List<Path> modulesPath) {
        Map<String, ModuleConformance.Check> byId = new LinkedHashMap<>();
        ModuleConformance.run(dmod, null, tmp.resolve("check" + n++), KernelFacts.ofKernel(), with, modulesPath).forEach(c -> byId.put(c.id(), c));
        return byId;
    }

    private Map<String, ModuleConformance.Check> run(TestModule m) {
        return run(build(m), List.of(), List.of());
    }

    private static void passes(ModuleConformance.Check c) {
        assertThat(c.status()).as(c.line()).isEqualTo(ModuleConformance.Status.PASS);
    }

    @Test
    void thereAreNineteenChecksInOrder() {
        assertThat(run(new TestModule("seven")).keySet()).containsExactly("C1", "C2", "C3", "C4", "C5", "C6", "C7", "C8", "C9", "C10", "C11", "C12",
                "C13", "C14", "C15", "C16", "C17", "C18", "C19");
    }

    // ---- C19

    private static TestModule withMenu(String id, String entry) {
        TestModule t = new TestModule(id);
        t.extraFiles.put("console/plugin.yaml", "format: 2\nroutes:\n  - {id: rec, path: \"/rec/{id}\", sutra: testing/greeting, function: HELLO}\nmenus:\n  - " + entry + "\n");
        return t;
    }

    @Test
    void doorsOpenWhenEveryDoorHasAnAddressAndRecordsArePickedByTheServer() {
        passes(run(new TestModule("c19_plain")).get("C19"));
        passes(run(withMenu("c19_first", "{menu: m, label: L, route: rec, open: latest}")).get("C19"));
        TestModule sample = withMenu("c19_sample", "{menu: m, label: L, route: rec, params: {id: G-77}, sample: true}");
        sample.extraFiles.put("data/testdata/greeting.jsonl", "{\"id\": \"G-77\"}\n");
        passes(run(sample).get("C19"));
    }

    @Test
    void aMissingDoorOrALiteralRecordFailsDoorsOpen() {
        assertThat(run(withMenu("c19_lit", "{menu: m, label: L, route: rec, params: {id: G-1}}")).get("C19").problems()).singleElement().asString()
                .contains("literal id", "open: first");
        assertThat(run(withMenu("c19_nosample", "{menu: m, label: L, route: rec, params: {id: G-1}, sample: true}")).get("C19").problems()).singleElement()
                .asString().contains("holds no record G-1");
        assertThat(run(withMenu("c19_gone", "{menu: m, label: L, route: absent}")).get("C19").problems()).singleElement().asString()
                .contains("menu L", "names the route absent");
    }

    @Test
    void twoMenuEntriesWithOneLabelFailDoorsOpen() {
        assertThat(run(withMenu("c19_dup", "{menu: m, label: L, route: rec, open: latest}\n  - {menu: m, label: L, cmd: HELLO}")).get("C19").problems())
                .hasSize(2).allSatisfy(p -> assertThat(p).contains("menu L", "2 menu entries are labelled 'L'"));
    }

    // ---- C18

    private static final String ENGINES = "format: 1\nengines:\n  - {name: Greet, entry: \"g.engines:Greet\", kind: greeting-%s, word: HELLO, reads: [], worked: \"Greet() = 1\", about: \"x\"}\n";

    @Test
    void aFeedRefreshMustNameKindsAnEngineOfThePackageProduces() {
        TestModule ok = new TestModule("fr_ok");
        ok.extraManifest = "feeds:\n  refresh:\n    schedule: {at: \"06:30\", days: weekdays}\n    kinds: [greeting-fr_ok]\n";
        ok.extraFiles.put("functions.yaml", ENGINES.formatted("fr_ok"));
        passes(run(ok).get("C18"));

        TestModule all = new TestModule("fr_all");
        all.extraManifest = "feeds:\n  refresh:\n    schedule: {at: \"06:30\"}\n";
        all.extraFiles.put("functions.yaml", ENGINES.formatted("fr_all"));
        passes(run(all).get("C18"));

        passes(run(new TestModule("fr_none")).get("C18"));                         // no refresh: nothing to resolve
    }

    @Test
    void aFeedRefreshThatCannotResolveFails() {
        TestModule unknown = new TestModule("fr_unknown");
        unknown.extraManifest = "feeds:\n  refresh:\n    schedule: {at: \"06:30\"}\n    kinds: [nothing]\n";
        unknown.extraFiles.put("functions.yaml", ENGINES.formatted("fr_unknown"));
        assertThat(run(unknown).get("C18").problems()).singleElement().asString().contains("names nothing", "does not provide");

        TestModule other = new TestModule("fr_other");
        other.extraManifest = "feeds:\n  refresh:\n    schedule: {at: \"06:30\"}\n    kinds: [price-profile]\n";
        other.extraFiles.put("functions.yaml", ENGINES.formatted("fr_other"));
        assertThat(run(other).get("C18").problems()).singleElement().asString().contains("price-profile");

        TestModule noEngine = new TestModule("fr_noengine");
        noEngine.extraManifest = "feeds:\n  refresh:\n    schedule: {at: \"06:30\"}\n";
        assertThat(run(noEngine).get("C18").problems()).singleElement().asString().contains("no engine");
    }

    @Test
    void aBadFeedsKeyIsRefusedAtTheRead() {
        for (String bad : List.of("feeds:\n  refresh:\n    schedule: {at: \"6:30\"}\n", "feeds:\n  refresh:\n    schedule: {at: \"06:30\", days: monthly}\n",
                "feeds:\n  pull: {}\n", "feeds:\n  refresh:\n    schedule: {at: \"06:30\"}\n    kinds: []\n",
                "feeds:\n  refresh:\n    schedule: {at: \"06:30\"}\n    cron: x\n", "required: true\n")) {
            TestModule m = new TestModule("fr_bad");
            m.extraManifest = bad;
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> run(m)).hasMessageContaining(bad.startsWith("required") ? "set by the application" : "feeds");
        }
    }

    // ---- C17

    @Test
    void aLandingMustResolveInsideThePackage() {
        TestModule ok = new TestModule("land_home");
        ok.extraManifest = "landing: \"home:land_home\"\nhome: {home: land_home, file: homes/land_home.home.yaml}\n";
        ok.extraFiles.put("homes/land_home.home.yaml", "format: 1\n");
        passes(run(ok).get("C17"));

        TestModule byFile = new TestModule("land_file");
        byFile.extraManifest = "landing: \"home:land_file\"\n";
        byFile.extraFiles.put("homes/land_file.home.yaml", "format: 1\n");
        passes(run(byFile).get("C17"));

        TestModule route = new TestModule("land_route");
        route.extraManifest = "landing: \"route:greet\"\n";                      // TestModule's plugin has the route greet
        passes(run(route).get("C17"));

        TestModule sutra = new TestModule("land_sutra");
        sutra.extraManifest = "landing: \"sutra:greeting-land_sutra\"\n";
        passes(run(sutra).get("C17"));

        TestModule none = new TestModule("land_none");
        assertThat(run(none).get("C17").status()).isNotEqualTo(ModuleConformance.Status.PASS);      // compulsory from the kernel API 1.0
        assertThat(run(none).get("C17").problems()).singleElement().asString().contains("has no `landing:`");
    }

    @Test
    void aLandingThatPointsElsewhereFails() {
        TestModule other = new TestModule("land_other");
        other.extraManifest = "landing: \"home:geography\"\n";
        assertThat(run(other).get("C17").problems()).singleElement().asString().contains("no Home geography", "never into another module or the kernel");

        TestModule route = new TestModule("land_noroute");
        route.extraManifest = "landing: \"route:nowhere\"\n";
        assertThat(run(route).get("C17").problems()).singleElement().asString().contains("has no route nowhere");

        TestModule sutra = new TestModule("land_nosutra");
        sutra.extraManifest = "landing: \"sutra:country\"\n";
        assertThat(run(sutra).get("C17").problems()).singleElement().asString().contains("provides no kind country");
    }

    // ---- C16

    @Test
    void aClassThatLeavesSomethingInTheJvmFails() {
        TestModule m = new TestModule("leaks");
        m.extraJarClasses.put("test/leaks/Leaker.java", """
                package test.leaks;
                public class Leaker {
                    private static final ThreadLocal<String> TL = new ThreadLocal<>();
                    public void go() {
                        Runtime.getRuntime().addShutdownHook(new Thread(() -> { }));
                        System.setProperty("a", "b");
                        TL.set("x");
                        java.util.logging.Logger.getLogger("x").setLevel(java.util.logging.Level.ALL);
                    }
                }
                """);
        List<String> problems = run(m).get("C16").problems();
        assertThat(problems).anyMatch(p -> p.contains("test.leaks.Leaker refers to Runtime.addShutdownHook"))
                .anyMatch(p -> p.contains("refers to System.setProperty"))
                .anyMatch(p -> p.contains("sets a ThreadLocal and never removes it"))
                .anyMatch(p -> p.contains("uses java.util.logging"));
    }

    @Test
    void aThreadLocalThatIsRemovedPasses() {
        TestModule m = new TestModule("tidy");
        m.extraJarClasses.put("test/tidy/Tidy.java", """
                package test.tidy;
                public class Tidy {
                    private static final ThreadLocal<String> TL = new ThreadLocal<>();
                    public void go() { try { TL.set("x"); } finally { TL.remove(); } }
                }
                """);
        passes(run(m).get("C16"));
    }

    // ---- required modules and --modules-path

    @Test
    void aRequiredModuleNobodyOffersIsAFailureThatNamesIt() {
        TestModule base = new TestModule("base_mod");
        base.functions = "[]";
        TestModule top = new TestModule("top_mod");
        top.requires = "base_mod: \">=1.0\"";
        Path baseDmod = build(base);
        Path topDmod = build(top);
        Map<String, ModuleConformance.Check> without = run(topDmod, List.of(), List.of());
        for (String id : List.of("C11", "C13", "C14")) {
            assertThat(without.get(id).status()).isEqualTo(ModuleConformance.Status.FAIL);
        }
        assertThat(without.get("C11").problems()).singleElement().asString().contains("required module base_mod >=1.0 is not available", "no package of it was found",
                "--with", "--modules-path");
        assertThat(without.get("C13").problems()).singleElement().asString().startsWith("not run: required module base_mod");

        // the folder holding the package is on --modules-path: the same check passes
        Path folder = Files.exists(baseDmod) ? baseDmod.getParent() : tmp;
        Path offered = tmp.resolve("offered");
        Dmod.write(offered.resolve("base_mod/readme.txt"), "x");
        copy(baseDmod, offered.resolve("base_mod").resolve(baseDmod.getFileName()));
        Map<String, ModuleConformance.Check> with = run(topDmod, List.of(), List.of(offered));
        passes(with.get("C11"));
        passes(with.get("C13"));
        passes(with.get("C14"));
        assertThat(folder).isNotNull();
    }

    @Test
    void aModulesPathFolderIsReadOneLevelDownAndInTargetDmod() {
        TestModule base = new TestModule("deep_base");
        base.functions = "[]";
        TestModule top = new TestModule("deep_top");
        top.requires = "deep_base: \">=1.0\"";
        Path baseDmod = build(base);
        Path topDmod = build(top);
        Path repo = tmp.resolve("repo/modules");
        copy(baseDmod, repo.resolve("deep_base/target/dmod").resolve(baseDmod.getFileName()));
        passes(run(topDmod, List.of(), List.of(repo)).get("C11"));
        assertThat(run(topDmod, List.of(), List.of(tmp.resolve("no-such-folder"))).get("C11").status()).isEqualTo(ModuleConformance.Status.FAIL);
    }

    @Test
    void aRequiredModuleOfAnotherVersionIsNamedWithItsVersion() {
        TestModule base = new TestModule("ver_base");
        base.version = "1.0.0";
        TestModule top = new TestModule("ver_top");
        top.requires = "ver_base: \">=2.0\"";
        Path baseDmod = build(base);
        Path offered = tmp.resolve("offered2");
        copy(baseDmod, offered.resolve(baseDmod.getFileName()));
        assertThat(run(build(top), List.of(), List.of(offered)).get("C11").problems()).singleElement().asString()
                .contains("ver_base >=2.0", "found only version 1.0.0");
    }

    private static void copy(Path from, Path to) {
        try {
            Files.createDirectories(to.getParent());
            Files.copy(from, to);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    // ---- C9 with host libraries

    private TestModule python(String extraPython) {
        TestModule m = new TestModule("pyhost_py");
        m.java = false;
        m.extraManifest = "python:\n  version: \"3.11\"\n  engines: [calc.engine:Square]\n  host-requires: {numpy: \">=2.0\"}\n" + extraPython;
        m.extraFiles.put("python/calc/__init__.py", "");
        m.extraFiles.put("python/calc/engine.py", "class Square(Engine):\n    pass\n");
        return m;
    }

    @Test
    void aPythonSectionWithoutEnginesIsAModuleOfTheNewWayAndPassesC9() {
        TestModule m = new TestModule("pynew_py");
        m.java = false;
        m.extraManifest = "python:\n  version: \"3.11\"\n  host-requires: {numpy: \">=2.0\"}\n";
        m.extraFiles.put("python/calc/__init__.py", "");
        passes(run(m).get("C9"));
        TestModule nativeFile = new TestModule("pynew2_py");
        nativeFile.java = false;
        nativeFile.extraManifest = m.extraManifest;
        nativeFile.extraFiles.put("python/calc/fast.so", "x");
        assertThat(run(nativeFile).get("C9").problems()).anyMatch(p -> p.contains("fast.so is compiled or executable code"));
        TestModule pool = new TestModule("pynew3_py");
        pool.java = false;
        pool.extraManifest = "python:\n  version: \"3.11\"\n  pool: {threads: 2}\n";
        assertThat(run(pool).get("C9").problems()).anyMatch(p -> p.contains("python.pool") && p.contains("engines/<id>.yaml"));
    }

    @Test
    void hostLibrariesPassC9ButNativeFilesStillFail() {
        passes(run(python("")).get("C9"));
        TestModule nativeFile = python("");
        nativeFile.extraFiles.put("python/calc/fast.so", "x");
        assertThat(run(nativeFile).get("C9").problems()).anyMatch(p -> p.contains("fast.so is compiled or executable code"));
    }

    /** A worked example that is a pack (examples/<name>/pack.yaml) keeps its connector templates as a pack under packs/ does; a real host there still fails. */
    @Test
    void anExampleOfAPackKeepsItsConnectorTemplatesButNotASiteHost() {
        TestModule ok = new TestModule("example_mod");
        ok.extraFiles.put("examples/fixture/pack.yaml", "name: fixture\nconnectors:\n  store:\n    plugin: delta\n    kinds: [gene]\n    settings:\n      lake: demo\n");
        passes(run(ok).get("C9"));
        TestModule host = new TestModule("example_host");
        host.extraFiles.put("examples/fixture/pack.yaml", "name: fixture\nconnectors:\n  store:\n    plugin: kafka\n    settings:\n      bootstrap-servers: broker1:9092\n");
        assertThat(run(host).get("C9").problems()).anyMatch(p -> p.contains("examples/fixture/pack.yaml"));
        TestModule stray = new TestModule("example_stray");
        stray.extraFiles.put("examples/fixture/other.yaml", "connectors:\n  store:\n    plugin: delta\n");
        assertThat(run(stray).get("C9").problems()).anyMatch(p -> p.contains("examples/fixture/other.yaml"));
    }

    @Test
    void aHostLibraryAlsoVendoredIsAC9Finding() {
        TestModule m = python("  requires: [numpy==2.0.0]\n");
        assertThat(run(m).get("C9").problems()).anyMatch(p -> p.contains("numpy is in both"));
    }

    // ---- C11: functions.yaml and worked lines

    private TestModule withCatalogue(String yaml) {
        TestModule m = new TestModule("cat_mod");
        m.functions = "functions.yaml";
        m.extraFiles.put("functions.yaml", yaml);
        m.spring = "test.cat_mod.FnConfig";
        m.extraJarClasses.put("test/cat_mod/FnConfig.java", """
                package test.cat_mod;
                import com.ash.drishtiplatform.api.kernel.function.FunctionProvider;
                import java.util.List;
                import org.springframework.context.annotation.Bean;
                import org.springframework.context.annotation.Configuration;
                import org.springframework.context.annotation.Import;
                @Configuration
                @Import(HelloConfig.class)
                public class FnConfig {
                    @Bean public FunctionProvider fns() {
                        return new FunctionProvider() {
                            public String source() { return "the cat_mod module"; }
                            public List<Provided> functions() {
                                return List.of(new Provided("cm_share", 2, 2, "value, total", "a share", a -> {
                                    Object v = a.get(0);
                                    Object t = a.get(1);
                                    return v == null || t == null ? null : ((Number) v).doubleValue() / ((Number) t).doubleValue() * 100.0;
                                }));
                            }
                        };
                    }
                }
                """);
        return m;
    }

    private static final String WORDS = "functions:\n  - {word: HELLO, about: Hello}\n";

    @Test
    void wordsComeFromFunctionsYamlAndWorkedLinesRun() {
        Map<String, ModuleConformance.Check> r = run(withCatalogue(WORDS + """
                calc:
                  - {name: cm_share, worked: "cm_share(25, 200) = 12.5", implemented-by: "java:test.cat_mod.FnConfig"}
                  - {name: cm_none, worked: "cm_share(null, 200) = null"}
                engines:
                  - {name: E, entry: "a.b:E", kind: k, worked: "e(1) = 1"}
                """));
        passes(r.get("C11"));
    }

    @Test
    void aWrongOrMissingWorkedLineFailsC11() {
        List<String> problems = run(withCatalogue(WORDS + """
                calc:
                  - {name: cm_share, worked: "cm_share(25, 200) = 99"}
                  - {name: cm_missing}
                  - {name: cm_unknown, worked: "cm_ghost(1) = 1"}
                  - {name: cm_form, worked: "just words"}
                engines:
                  - {name: E, entry: "a.b:E"}
                """)).get("C11").problems();
        assertThat(problems).anyMatch(p -> p.contains("cm_share") && p.contains("gives 12.5"))
                .anyMatch(p -> p.contains("calc cm_missing has no `worked` line"))
                .anyMatch(p -> p.contains("cm_ghost, which no FunctionProvider"))
                .anyMatch(p -> p.contains("cm_form") && p.contains("is not name(arguments) = result"))
                .anyMatch(p -> p.contains("engines E has no `worked` line"));
    }

    @Test
    void aCatalogueWithAnUnknownSectionFailsC11() {
        assertThat(run(withCatalogue(WORDS + "commands: []\n")).get("C11").problems()).anyMatch(p -> p.contains("unknown section `commands`"));
    }

    @Test
    void aWordWithoutARouteStillFailsC11() {
        assertThat(run(withCatalogue("functions:\n  - {word: ABSENT}\n")).get("C11").problems()).anyMatch(p -> p.contains("function ABSENT has no route"));
    }

    /**
     * The modules repository's modules that require geography: each fails alone, naming it, and passes with geography on --modules-path.
     * (a module with a Java part is checked only when its jar is built; climate_and_emissions names lenses/climate.yaml, which the repository calls lenses/climate_and_emissions.yaml: its own defect, so
     * only the required-module words are asserted for it.)
     */
    @Test
    void modulesThatRequireGeographyPassWithItBeside() throws Exception {
        String modulesRepo = System.getenv("DRISHTI_MODULES_REPO");
        org.junit.jupiter.api.Assumptions.assumeTrue(modulesRepo != null && Files.isDirectory(Path.of(modulesRepo, "modules", "geography")), "DRISHTI_MODULES_REPO is not set");
        Path out = tmp.resolve("real-dmod");
        Path geography = ModulePack.pack(Path.of(modulesRepo, "modules", "geography"), List.of(), out.resolve("geography"), null).dmod();
        for (String id : List.of("public_health", "supply_chain", "retail_sales", "climate_and_emissions")) {
            Path dmod;
            try {
                dmod = ModulePack.pack(Path.of(modulesRepo, "modules", id), List.of(), out.resolve(id), null).dmod();
            } catch (ModulePack.PackException e) {
                continue;                                         // a module with a Java part needs its jar built first (mvn package in the repository)
            }
            assertThat(run(dmod, List.of(), List.of()).get("C11").problems()).as(id).anyMatch(p -> p.contains("required module geography"));
            Map<String, ModuleConformance.Check> beside = run(dmod, List.of(), List.of(geography.getParent()));
            assertThat(beside.get("C11").problems()).as(id).noneMatch(p -> p.contains("required module"));
            if (!id.startsWith("climate")) {
                for (String c : List.of("C11", "C13", "C14", "C16", "C17")) {
                    assertThat(beside.get(c).status()).as(id + " " + beside.get(c).line()).isEqualTo(ModuleConformance.Status.PASS);
                }
            }
        }
    }
}
