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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** MM01: the manifest keys of the module model (landing, family, standalone, language, data.sources), the functions.yaml file form, the host libraries of a module's Python. */
@Tag("kernel")
class ModuleCatalogueKeysTest {

    private static final String BASE = """
            format: 1
            id: %s
            version: 1.0.0
            title: T
            about: A
            domain: d
            publisher: {name: P, id: p}
            licence: {feature: f}
            kernel: ">=1.0 <2.0"
            rachana: ">=1.0"
            contracts: ">=1.0"
            plugin-api: ">=2.0"
            elements: ">=2.4 <4"
            """;

    @TempDir
    Path dir;

    private static DmodManifest read(String id, String extra) {
        return DmodManifest.read(new ByteArrayInputStream((BASE.formatted(id) + extra).getBytes(StandardCharsets.UTF_8)), "test");
    }

    private static DmodManifest read(String extra) {
        return read("sample", extra);
    }

    private static void refused(String id, String extra, String... words) {
        assertThatThrownBy(() -> read(id, extra)).isInstanceOf(ModuleRefusedException.class).hasMessageContainingAll(words);
    }

    @Test
    void theNewKeysAreKnownAndRead() {
        DmodManifest m = read("""
                landing: "home:sample"
                family: cross-domain
                standalone: false
                language: none
                data: {needs: data/needs.yaml, sources: [public, synthetic]}
                """);
        assertThat(m.landing()).isEqualTo("home:sample");
        assertThat(m.family()).isEqualTo("cross-domain");
        assertThat(m.standalone()).isFalse();
        assertThat(m.language()).isEqualTo("none");
        assertThat(m.dataSources()).containsExactly("public", "synthetic");
        assertThat(m.format()).isEqualTo(1);
    }

    @Test
    void aManifestWithoutThemStillReads() {
        DmodManifest m = read("");
        assertThat(m.landing()).isNull();
        assertThat(m.family()).isNull();
        assertThat(m.standalone()).isNull();
        assertThat(m.language()).isNull();
        assertThat(m.dataSources()).isEmpty();
    }

    @Test
    void landingFamilyStandaloneLanguageAndSourcesAreChecked() {
        for (String l : List.of("home:sample", "route:main", "sutra:country")) {
            assertThat(read("landing: \"" + l + "\"\n").landing()).isEqualTo(l);
        }
        refused("sample", "landing: sample\n", "`landing`", "home:<id>");
        refused("sample", "landing: \"page:sample\"\n", "`landing`");
        refused("sample", "family: Cross Domain\n", "`family`");
        refused("sample", "standalone: maybe\n", "`standalone`", "true or false");
        refused("sample", "language: cobol\n", "`language`", "java, python or none");
        refused("sample", "data: {sources: [secret]}\n", "`data.sources`", "secret");
        refused("sample", "data: {sources: public}\n", "`data.sources`");
    }

    @Test
    void thePySuffixAndLanguagePythonGoTogether() {
        assertThat(read("stats_py", "language: python\n").language()).isEqualTo("python");
        refused("stats_py", "language: java\n", "_py", "must be python");
        refused("stats", "language: python\n", "_py");
    }

    @Test
    void languageIsCheckedAgainstThePackage() throws IOException {
        DmodManifest none = read("language: none\n");
        Dmod.write(dir.resolve("module.yaml"), "x");
        ModuleVerifier.language(new ModuleCandidate(none, dir, null));
        DmodManifest java = read("language: java\n");
        assertThatThrownBy(() -> ModuleVerifier.language(new ModuleCandidate(java, dir, null))).isInstanceOf(ModuleRefusedException.class)
                .hasMessageContainingAll("language: java", "no code");
        DmodManifest py = read("stats_py", "language: python\npython: {version: \"3.11\", engines: [a.b:C]}\n");
        assertThat(py.languageOfPackage()).isEqualTo("python");
        ModuleVerifier.language(new ModuleCandidate(py, dir, null));
    }

    // ---- functions.yaml

    private ModuleCandidate candidate(String extra, String functionsYaml) {
        if (functionsYaml != null) {
            Dmod.write(dir.resolve("functions.yaml"), functionsYaml);
        }
        return new ModuleCandidate(read(extra), dir, null);
    }

    @Test
    void theFileFormIsReadForItsWordsAndSections() {
        ModuleCandidate c = candidate("functions: functions.yaml\n", """
                format: 1
                functions:
                  - {word: geoc, about: Country}
                  - {word: GEOA}
                pivot-words: [GEOPLACES]
                cli: {group: geography, file: cli/g.py, commands: [kinds]}
                api: ["GET /m/sample/api/x"]
                calc:
                  - {name: f1, worked: "f1(1) = 1"}
                engines:
                  - {name: E, entry: "a.b:E", kind: k}
                tools:
                  - {name: t1, about: x}
                """);
        assertThat(c.words()).containsExactly("GEOC", "GEOA");
        FunctionsFile f = c.functionsFile().orElseThrow();
        assertThat(f.words()).containsExactly("GEOC", "GEOA");
        assertThat(f.rows("cli")).singleElement().satisfies(r -> assertThat(r.get("group")).isEqualTo("geography"));
        assertThat(f.rows("calc")).hasSize(1);
        assertThat(f.rows("tools")).hasSize(1);
        assertThat(f.rows("engines")).hasSize(1);
    }

    @Test
    void aFileBesideAnInlineListIsStillChecked() {
        assertThat(candidate("functions: [{word: HELLO}]\n", "format: 1\nfunctions: [{word: HELLO}]\n").functionsFile()).isPresent();
        assertThat(new ModuleCandidate(read("functions: [{word: HELLO}]\n"), dir.resolve("none"), null).functionsFile()).isEmpty();
    }

    @Test
    void anUnknownSectionOrABadRowIsRefused() {
        assertThatThrownBy(() -> candidate("functions: functions.yaml\n", "format: 1\ncommands: []\n").functionsFile())
                .isInstanceOf(ModuleRefusedException.class).hasMessageContainingAll("functions.yaml", "unknown section `commands`");
        assertThatThrownBy(() -> candidate("functions: functions.yaml\n", "functions:\n  - {about: no word}\n").functionsFile())
                .hasMessageContaining("row 1 has no `word`");
        assertThatThrownBy(() -> candidate("functions: functions.yaml\n", "calc:\n  - {signature: x}\n").functionsFile())
                .hasMessageContaining("`calc` row 1 has no `name`");
        assertThatThrownBy(() -> candidate("functions: functions.yaml\n", "engines:\n  - {name: E}\n").functionsFile())
                .hasMessageContaining("no `entry`");
        assertThatThrownBy(() -> candidate("functions: functions.yaml\n", "cli: [x]\n").functionsFile()).hasMessageContaining("`cli`");
        assertThatThrownBy(() -> candidate("functions: functions.yaml\n", "format: 2\n").functionsFile()).hasMessageContaining("`format` must be 1");
        assertThatThrownBy(() -> new ModuleCandidate(read("functions: missing.yaml\n"), dir, null).functionsFile())
                .hasMessageContaining("missing.yaml is named by module.yaml but missing");
    }

    // ---- engines: {jars: [...]} (the engine JARs a module ships)

    @Test
    void theEngineJarsAreNamedByFileName() {
        assertThat(read("stats_py", "engines:\n  jars: [stats.jar, more.jar]\n").engineJars()).containsExactly("stats.jar", "more.jar");
        assertThat(read("").engineJars()).isEmpty();
        refused("sample", "engines: [a.jar]\n", "`engines`", "{jars:");
        refused("sample", "engines: {jars: [a.jar], pool: x}\n", "`engines`", "engines/<id>.yaml");
        refused("sample", "engines: {jars: []}\n", "`engines.jars`", "at least one");
        refused("sample", "engines: {jars: [lib/a.jar]}\n", "`engines.jars`", "lib/a.jar");
        refused("sample", "engines: {jars: [a.zip]}\n", "`engines.jars`", "a.zip");
    }

    // ---- engines: {python: [{id, entry}]} (a module's Python engines, no JAR)

    @Test
    void thePythonEnginesAreRowsOfIdAndEntry() {
        String py = "python: {version: \"3.10\"}\n";
        assertThat(read("stats_py", py + "engines:\n  python:\n  - {id: stats, entry: \"stats_py.engine:Stats\"}\n").pythonEngines())
                .containsExactly(new DmodManifest.PythonEngine("stats", "stats_py.engine:Stats"));
        DmodManifest both = read("stats_py", py + "engines:\n  jars: [a.jar]\n  python: [{id: stats, entry: \"s:S\"}]\n");
        assertThat(both.engineJars()).containsExactly("a.jar");
        assertThat(both.pythonEngines()).hasSize(1);
        assertThat(read("").pythonEngines()).isEmpty();
        refused("sample", py + "engines: {python: []}\n", "`engines.python`", "at least one row");
        refused("sample", py + "engines: {python: [stats]}\n", "`engines.python`", "found stats");
        refused("sample", py + "engines: {python: [{id: stats, entry: \"s:S\", pool: 2}]}\n", "`engines.python`", "pool");
        refused("sample", py + "engines: {python: [{id: ../x, entry: \"s:S\"}]}\n", "`engines.python`", "'../x'");
        refused("sample", py + "engines: {python: [{id: stats, entry: \"os/system\"}]}\n", "`engines.python`", "os/system");
        refused("sample", py + "engines: {python: [{id: stats, entry: \"s:S\"}, {id: stats, entry: \"s:T\"}]}\n", "stats twice");
        refused("sample", "engines: {python: [{id: stats, entry: \"s:S\"}]}\n", "`python:` section");
        refused("sample", "python: {version: \"3.10\", engines: [\"s:S\"]}\nengines: {python: [{id: stats, entry: \"s:S\"}]}\n", "`python.engines`", "old form");
    }

    // ---- python.host-requires and pool.threads

    @Test
    void aPythonSectionNeedsNoEnginesButAPoolNeedsThem() {
        assertThat(read("stats_py", "python:\n  version: \"3.11\"\n  host-requires: {numpy: \">=2.0\"}\n").python().orElseThrow().engines()).isEmpty();
        assertThatThrownBy(() -> read("stats_py", "python:\n  version: \"3.11\"\n  pool: {threads: 2}\n").python()).isInstanceOf(ModuleRefusedException.class)
                .hasMessageContainingAll("python.pool", "engines/<id>.yaml");
        DmodManifest both = read("stats_py", "language: python\npython: {version: \"3.11\"}\n");
        assertThat(both.languageOfPackage()).isEqualTo("python");
    }

    private static PythonPart py(String body) {
        return read("stats_py", "python:\n  version: \"3.11\"\n  engines: [a.b:C]\n" + body).python().orElseThrow();
    }

    @Test
    void hostLibrariesAndThreadsAreRead() {
        PythonPart p = py("""
                  host-requires:
                    numpy: ">=2.0"
                    pandas: ">= 2.2, <3"
                    polars: "==1.4.0"
                  pool: {workers: {min: 0, max: 1}, threads: 4, timeout: 600s}
                """);
        assertThat(p.hostRequires()).containsEntry("numpy", ">=2.0").containsEntry("pandas", ">=2.2,<3").containsEntry("polars", "==1.4.0");
        assertThat(p.threads()).isEqualTo(4);
        assertThat(py("").hostRequires()).isEmpty();
        assertThat(py("").threads()).isEqualTo(1);
    }

    @Test
    void aBadHostConditionThreadCountOrOverlapIsRefused() {
        assertThatThrownBy(() -> py("  host-requires: [numpy]\n")).hasMessageContaining("`python.host-requires` is a map");
        assertThatThrownBy(() -> py("  host-requires: {numpy: latest}\n")).hasMessageContainingAll("numpy", "condition");
        assertThatThrownBy(() -> py("  host-requires: {numpy: \">=2.0 <3\"}\n")).hasMessageContaining("numpy");
        assertThatThrownBy(() -> py("  host-requires: {\"n p\": \">=1\"}\n")).hasMessageContaining("not a library name");
        assertThatThrownBy(() -> py("  requires: [Tiny_Lib==1.0]\n  host-requires: {tiny-lib: \">=1\"}\n")).hasMessageContainingAll("tiny-lib", "both");
        assertThatThrownBy(() -> py("  pool: {threads: 0}\n")).hasMessageContaining("`python.pool.threads`");
        assertThatThrownBy(() -> py("  pool: {threads: many}\n")).hasMessageContaining("`python.pool.threads`");
    }

    // ---- real modules

    @Test
    void realModulesOfTheModulesRepositoryParse() throws IOException {
        for (String id : List.of("geography", "energy_markets", "energy_analytics_py")) {
            Path folder = Path.of(System.getProperty("lake.module.root")).resolve("src/test/resources/modules").resolve(id);
            DmodManifest m;
            try (InputStream in = Files.newInputStream(folder.resolve("module.yaml"))) {
                m = DmodManifest.read(in, id);
            }
            assertThat(m.id()).isEqualTo(id);
            assertThat(m.landing()).isEqualTo("home:" + id);
            ModuleCandidate c = new ModuleCandidate(m, folder.toAbsolutePath(), null);
            assertThat(c.functionsFile()).isPresent();
            assertThat(c.words()).isNotEmpty();
        }
    }

    @Test
    void everyModuleOfTheModulesRepositoryParses() throws IOException {
        String modulesRepo = System.getenv("DRISHTI_MODULES_REPO");
        assumeTrue(modulesRepo != null && Files.isDirectory(Path.of(modulesRepo, "modules")), "DRISHTI_MODULES_REPO is not set");
        try (Stream<Path> s = Files.list(Path.of(modulesRepo, "modules"))) {
            List<Path> folders = s.filter(p -> Files.isRegularFile(p.resolve("module.yaml"))).toList();
            assertThat(folders.size()).isGreaterThanOrEqualTo(26);
            for (Path f : folders) {
                try (InputStream in = Files.newInputStream(f.resolve("module.yaml"))) {
                    DmodManifest m = DmodManifest.read(in, f.toString());
                    assertThat(m.landing()).as(m.id()).startsWith("home:");
                    new ModuleCandidate(m, f.toAbsolutePath(), null).functionsFile();
                    m.python();
                }
            }
        }
    }
}
