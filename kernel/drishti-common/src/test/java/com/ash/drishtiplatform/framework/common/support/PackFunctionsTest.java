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
package com.ash.drishtiplatform.framework.common.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Python functions of a pack's {@code python:} key (i11 M7): the demo block, each invalid form with its words, the snippet-only pack. */
@Tag("kernel")
class PackFunctionsTest {

    private static Object[] pack(Path dir, Map<String, Object> python) throws Exception {
        Files.createDirectories(dir.resolve("python/fnpkg"));
        Files.writeString(dir.resolve("python/fnpkg/__init__.py"), "");
        Files.writeString(dir.resolve("python/fnpkg/paths.py"), "");
        Files.writeString(dir.resolve("python/top.py"), "");
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("python", python);
        return new Object[] {dir, manifest};
    }

    @SuppressWarnings("unchecked")
    private static PackFunctions load(Object[] pack) {
        return PackFunctions.of("demo", (Path) pack[0], (Map<String, Object>) pack[1]);
    }

    private static Map<String, Object> good() {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("name", "path-sum");
        f.put("version", 1);
        f.put("entry", "fnpkg.paths:path_sum");
        f.put("title", "Book path sum");
        f.put("inputs", Map.of("values", Map.of("columns", Map.of("PNL", "float64"), "rows", 50000)));
        f.put("output", Map.of("columns", new LinkedHashMap<>(Map.of("SUM", "float64"))));
        f.put("kind", "table");
        f.put("pure", true);
        f.put("pool", "functions");
        f.put("timeout", "30s");
        f.put("memory", "1GB");
        f.put("people", true);
        return f;
    }

    private static Map<String, Object> python(Map<String, Object>... fns) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("version-range", ">=3.10");
        p.put("requires", List.of(Map.of("name", "pyarrow", "range", ">=15"), Map.of("name", "numpy", "range", ">=1.26", "optional", true)));
        p.put("functions", new ArrayList<>(List.of(fns)));
        return p;
    }

    private static PackFunctions of(Path dir, Map<String, Object> f) throws Exception {
        @SuppressWarnings("unchecked")
        Map<String, Object> p = python(f);
        return load(pack(dir, p));
    }

    private static Map<String, Object> with(String key, Object value) {
        Map<String, Object> f = good();
        f.put(key, value);
        return f;
    }

    @Test
    void theDemoBlockParses(@TempDir Path dir) throws Exception {
        PackFunctions pf = of(dir, good());
        assertThat(pf.problems()).isEmpty();
        assertThat(pf.versionRange()).isEqualTo(">=3.10");
        assertThat(pf.requires()).extracting(PackFunctions.Requirement::name).containsExactly("pyarrow", "numpy");
        assertThat(pf.requires().get(1).optional()).isTrue();
        PackFunctions.Function f = pf.functions().get(0);
        assertThat(f.ref("demo")).isEqualTo("demo/path-sum@1");
        assertThat(f.inputs().get("values").maxRows()).isEqualTo(50000);
        assertThat(f.output()).containsEntry("SUM", "float64");
        assertThat(f.timeout().toSeconds()).isEqualTo(30);
        assertThat(f.memoryBytes()).isEqualTo(1L << 30);
        assertThat(f.people()).isTrue();
        assertThat(f.pure()).isTrue();
        assertThat(f.problem()).isNull();
    }

    @Test
    void eachInvalidFormFailsWithItsWords(@TempDir Path dir) throws Exception {
        Map<String, String> words = new LinkedHashMap<>();
        words.put("entry|top:path_sum", "package.module:callable, with at least one dot");
        words.put("entry|fnpkg.nothing:f", "names module fnpkg.nothing, which is not under python/");
        words.put("kind|batches", "kind batches is not offered by this server");
        words.put("permission|x", "use people: true; the permission is functions:demo");
        words.put("typo|x", "is not a key of a function");
        words.put("timeout|soon", "is a duration such as 250ms");
        words.put("memory|lots", "is a size such as 512MB");
        words.put("needs|[scipy]", "names 'scipy', which python.requires does not list");
        words.put("pool|Bad Pool", "is 'Bad Pool': a pool name");
        words.put("inputs|{values: {columns: {PNL: decimal}}}", "is type 'decimal'");
        words.put("output|{columns: {SUM: complex}}", "is type 'complex'");
        words.put("version|0", "is a whole number from 1");
        int n = 0;
        for (Map.Entry<String, String> e : words.entrySet()) {
            String[] kv = e.getKey().split("\\|", 2);
            Object value = kv[1];
            if (kv[0].equals("inputs")) {
                value = Map.of("values", Map.of("columns", Map.of("PNL", "decimal")));
            } else if (kv[0].equals("output")) {
                value = Map.of("columns", Map.of("SUM", "complex"));
            } else if (kv[0].equals("needs")) {
                value = List.of("scipy");
            } else if (kv[0].equals("version")) {
                value = 0;
            }
            PackFunctions pf = of(Files.createDirectories(dir.resolve("p" + n++)), with(kv[0], value));
            assertThat(pf.problems()).as(e.getKey()).anyMatch(p -> p.contains(e.getValue()));
            assertThat(String.join("\n", pf.problems())).as(e.getKey()).contains("pack demo");
        }
    }

    @Test
    void everyTypeWordIsAcceptedInInputsAndOutputAndRefusedWhenItIsNotOne(@TempDir Path dir) throws Exception {
        Map<String, String> cols = new LinkedHashMap<>();
        for (String w : new String[] {"float64", "int64", "bool", "utf8", "date32", "timestamp_us_utc", "dict_utf8", "decimal128(18,4)", "decimal128( 38 , 0 )",
                "list_float64[509]", "list_float64[100000]", "list_float64[1]"}) {
            cols.put("C" + cols.size(), w);
        }
        Map<String, Object> f = good();
        f.put("inputs", Map.of("values", Map.of("columns", cols, "rows", 10)));
        f.put("output", Map.of("columns", cols));
        PackFunctions pf = of(dir, f);
        assertThat(pf.problems()).isEmpty();
        assertThat(pf.functions().get(0).inputs().get("values").columns()).containsValues("decimal128(18,4)", "list_float64[509]", "dict_utf8");
        int n = 0;
        for (String bad : new String[] {"decimal128(39,2)", "decimal128(5,6)", "decimal128(0,0)", "list_float64[0]", "list_float64[100001]", "float32", "decimal"}) {
            PackFunctions q = of(Files.createDirectories(dir.resolve("b" + n++)), with("output", Map.of("columns", Map.of("C", bad))));
            assertThat(q.problems()).as(bad).anyMatch(p -> p.contains("is type '" + bad + "'"));
        }
    }

    @Test
    void aListOrDictionaryParameterIsRefusedBecauseAParameterIsAScalar(@TempDir Path dir) throws Exception {
        for (String word : new String[] {"list_float64[3]", "dict_utf8", "date32", "decimal128(10,2)"}) {
            PackFunctions pf = of(Files.createDirectories(dir.resolve(word.replaceAll("\\W", "_"))), with("params", Map.of("x", Map.of("type", word))));
            assertThat(pf.problems()).as(word).anyMatch(p -> p.contains("params.x.type is '" + word + "'") && p.contains("a parameter is a scalar"));
        }
    }

    @Test
    void unboundedRowsNeedMappedTrueAndAMappedInputIsFlagged(@TempDir Path dir) throws Exception {
        Map<String, Object> unbounded = new LinkedHashMap<>(Map.of("columns", Map.of("PNL", "float64"), "rows", "unbounded"));
        PackFunctions bad = of(Files.createDirectories(dir.resolve("a")), with("inputs", Map.of("values", unbounded)));
        assertThat(bad.problems()).anyMatch(p -> p.contains("rows: unbounded needs mapped: true"));
        unbounded.put("mapped", true);
        PackFunctions ok = of(Files.createDirectories(dir.resolve("b")), with("inputs", Map.of("values", unbounded)));
        assertThat(ok.problems()).isEmpty();
        PackFunctions.Input in = ok.functions().get(0).inputs().get("values");
        assertThat(in.mapped()).isTrue();
        assertThat(in.maxRows()).isEqualTo(Long.MAX_VALUE);
        assertThat(of(Files.createDirectories(dir.resolve("c")), good()).functions().get(0).inputs().get("values").mapped()).isFalse();
    }

    @Test
    void aDuplicateNameAndVersionIsRefusedAndTheOtherFunctionStaysOn(@TempDir Path dir) throws Exception {
        @SuppressWarnings("unchecked")
        PackFunctions pf = load(pack(dir, python(good(), good(), with("version", 2))));
        assertThat(pf.problems()).anyMatch(p -> p.contains("repeats path-sum@1 in this pack"));
        assertThat(pf.functions()).hasSize(3);
        assertThat(pf.functions().get(0).problem()).isNull();
        assertThat(pf.functions().get(1).problem()).contains("repeats");
        assertThat(pf.usable()).extracting(PackFunctions.Function::version).containsExactly(1, 2);
    }

    @Test
    void aBadVersionRangeIsAProblemOfThePack(@TempDir Path dir) throws Exception {
        Map<String, Object> p = python(good());
        p.put("version-range", "3.10");
        assertThat(load(pack(dir, p)).problems()).anyMatch(s -> s.contains("python.version-range") && s.contains("'3.10'"));
    }

    @Test
    void aPackWithSnippetsOnlyGivesNone(@TempDir Path dir) throws Exception {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("enabled", true);
        p.put("snippets", List.of(Map.of("title", "T", "code", "1")));
        PackFunctions pf = load(pack(dir, p));
        assertThat(pf).isSameAs(PackFunctions.NONE);
        assertThat(pf.problems()).isEmpty();
    }

    @Test
    void theJsonIsByteStableAndSorted(@TempDir Path dir) throws Exception {
        PackFunctions pf = of(dir, good());
        String a = pf.toJson("demo", dir.resolve("python"));
        assertThat(pf.toJson("demo", dir.resolve("python"))).isEqualTo(a);
        Map<?, ?> m = new ObjectMapper().readValue(a, Map.class);
        assertThat(m.keySet().stream().map(String::valueOf).toList()).containsExactly("dir", "functions", "pack", "requires", "versionRange");
        Map<?, ?> f = (Map<?, ?>) ((List<?>) m.get("functions")).get(0);
        assertThat(f.get("ref")).isEqualTo("demo/path-sum@1");
        assertThat(f.keySet().stream().map(String::valueOf).toList()).isSorted();
        assertThat(((Map<?, ?>) f.get("output")).get("SUM")).isEqualTo("float64");
    }

    @Test
    void aModulesPackMayNameItsModulesPythonFolderButNothingElseOutside(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) throws Exception {
        java.nio.file.Path module = tmp.resolve("modules/news_and_events");
        java.nio.file.Path pack = java.nio.file.Files.createDirectories(module.resolve("packs/news-and-markets"));
        java.nio.file.Files.writeString(module.resolve("module.yaml"), "id: news_and_events\n");
        assertThat(PackFunctions.moduleDir(pack)).isEqualTo(module.resolve("python"));
        java.nio.file.Path site = java.nio.file.Files.createDirectories(tmp.resolve("site/packs/mine"));   // a site's packs folder: no module.yaml beside it
        assertThat(PackFunctions.moduleDir(site)).isEqualTo(site);
        java.nio.file.Path loose = tmp.resolve("site/packs-extra/mine");
        assertThat(PackFunctions.moduleDir(loose)).isEqualTo(loose);              // not in a module: only its own folder
    }

    @Test
    void theShippedNewsPackDeclaresItsLookupFunctionInTheModulesPythonFolder() throws Exception {
        java.nio.file.Path repo = java.nio.file.Path.of("").toAbsolutePath();
        while (repo != null && !java.nio.file.Files.isDirectory(repo.resolve("modules/news_and_events"))) {
            repo = repo.getParent();
        }
        org.junit.jupiter.api.Assumptions.assumeTrue(repo != null, "the repository's modules folder");
        java.nio.file.Path pack = repo.resolve("modules/news_and_events/packs/news-and-markets");
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> manifest = new com.fasterxml.jackson.databind.ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory())
                .readValue(pack.resolve("pack.yaml").toFile(), java.util.Map.class);
        PackFunctions f = PackFunctions.of("news-and-markets", pack, manifest);
        assertThat(f.problems()).isEmpty();
        assertThat(f.usable()).extracting(PackFunctions.Function::name).containsExactly("lookup");
    }
}
