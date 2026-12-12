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
package com.ash.drishtiplatform.framework.server;


import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.common.JsonCodec;
import com.ash.drishtiplatform.framework.engine.ViewPipeline;
import com.ash.drishtiplatform.framework.engine.design.AutoDesigner;
import com.ash.drishtiplatform.framework.engine.shape.ShapeService;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import com.ash.drishtiplatform.framework.server.cli.CliLauncher;
import com.ash.drishtiplatform.framework.server.cli.SutraCli;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * The headless {@code sutra} command: exit codes, JUnit XML, HTML snapshots, the {@code packs/<p>/tests/<sutra>/} convention,
 * and `sutra test` over every shipped pack's tests and the documented examples (so a pack's tests run in the build).
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.packs.enabled=workplan",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/sutra-cli-${random.uuid}/identity.db",
        "drishti.builder.designs.dir=${drishti.test.dir}/sutra-cli-files-${random.uuid}"})
@org.junit.jupiter.api.TestMethodOrder(org.junit.jupiter.api.MethodOrderer.OrderAnnotation.class)
class SutraCliTest {

    private static final Path ROOT = Path.of(com.ash.drishtiplatform.lake.tck.TestRoots.repo());
    /** The neutral test pack's folder (its parent is a folder of packs). */
    private static final Path WORKPLAN = ROOT.resolve("kernel/drishti-server/src/test/resources/workplan/packs/workplan");
    private static final String SUTRA = """
            rachana: 1.2
            sutra: widget
            version: 1
            match: { kind: widget }
            title: { pill: Widget, id: $.id }
            panels:
              - id: facts
                kind: kv
                title: Facts
                columns:
                  - { label: Size, bind: $.size }
            """;

    @Autowired SutraRegistry sutras;
    @Autowired ViewPipeline pipeline;
    @Autowired ShapeService shapes;
    @Autowired AutoDesigner designer;
    @Autowired JsonCodec codec;
    @TempDir Path tmp;

    private record Run(int code, String out, String err) {}

    private Run run(String... args) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ByteArrayOutputStream e = new ByteArrayOutputStream();
        int code = new SutraCli(new SutraCli.Services(sutras, pipeline, shapes, designer, codec),
                new PrintStream(o, true, StandardCharsets.UTF_8), new PrintStream(e, true, StandardCharsets.UTF_8)).run(List.of(args));
        return new Run(code, o.toString(StandardCharsets.UTF_8), e.toString(StandardCharsets.UTF_8));
    }

    private Path pack(String sutra, String expect, String... samples) throws IOException {
        Path dir = Files.createDirectories(tmp.resolve("pack-" + System.nanoTime()));
        Files.createDirectories(dir.resolve("sutras"));
        Files.writeString(dir.resolve("sutras/widget.v1.sutra.yaml"), sutra);
        Path tests = Files.createDirectories(dir.resolve("tests/widget"));
        for (int i = 0; i < samples.length; i += 2) {
            Files.writeString(tests.resolve(samples[i]), samples[i + 1]);
        }
        if (expect != null) {
            Files.writeString(tests.resolve("expect.yaml"), expect);
        }
        return dir;
    }

    @Test
    void usageErrorsExitTwoAndSayHow() {
        assertThat(run().code()).isEqualTo(2);
        assertThat(run("frobnicate", "x").code()).isEqualTo(2);
        assertThat(run("lint").code()).isEqualTo(2);
        Run r = run("lint", "x", "--bogus");
        assertThat(r.code()).isEqualTo(2);
        assertThat(r.err()).contains("unknown option").contains("exit codes");
        assertThat(run("lint", tmp.resolve("missing").toString()).code()).isEqualTo(2);
    }

    @Test
    void lintExitsZeroForAGoodSutraAndOneWithLocatedProblemsForABadOne() throws IOException {
        Path good = pack(SUTRA, null);
        assertThat(run("lint", good.toString()).code()).isZero();
        Path bad = pack(SUTRA.replace("$.size", "$.size +"), null);
        Run r = run("lint", bad.toString());
        assertThat(r.code()).isEqualTo(1);
        assertThat(r.err()).contains("DRS-2101").contains("widget.v1.sutra.yaml:");
    }

    @Test
    void lintReadsTheFormatNamesOfThePackItLints() throws IOException {
        String named = SUTRA.replace("rachana: 1.2", "rachana: 1.4").replace("{ label: Size, bind: $.size }", "{ label: Size, bind: $.size, fmt: rate9 }");
        assertThat(named).contains("fmt: rate9");
        Path pack = pack(named, null);
        Run before = run("lint", pack.toString());                          // no pack.yaml: no pack formats file, the name is unknown
        assertThat(before.code()).isEqualTo(1);
        assertThat(before.err()).contains("RCH-2020").contains("rate9");
        Files.writeString(pack.resolve("pack.yaml"), "name: widgets\nextends: []\n");
        Files.createDirectories(pack.resolve("config"));
        Files.writeString(pack.resolve("config/formats.yaml"), "formats:\n  rate9:\n    type: number\n    decimals: 9\n");
        assertThat(run("lint", pack.toString()).code()).as("the pack's own config/formats.yaml names rate9").isZero();
        assertThat(run("lint", pack.resolve("sutras/widget.v1.sutra.yaml").toString()).code()).as("a Sutra file inside the pack too").isZero();
        Files.delete(pack.resolve("config/formats.yaml"));
        assertThat(run("lint", pack.toString()).code()).as("the names are not kept between runs").isEqualTo(1);
    }

    @Test
    void testRunsTheTestsFolderAndWritesJUnitXml() throws IOException {
        Path ok = pack(SUTRA, "noErrors: true\nnonEmpty: [facts]\n", "a.json", "{\"id\":\"A\",\"size\":3}", "b.json", "{\"id\":\"B\",\"size\":4}");
        Path xml = tmp.resolve("out/junit.xml");
        assertThat(run("test", ok.toString(), "--junit", xml.toString()).code()).isZero();
        String x = Files.readString(xml);
        assertThat(x).contains("<testsuite name=\"widget\" tests=\"2\" failures=\"0\"").contains("name=\"a.json\"").contains("name=\"b.json\"");

        Path empty = pack(SUTRA, "nonEmpty: [facts]\nsamples:\n  b.json: { nonEmpty: [nothing] }\n", "a.json", "{\"id\":\"A\",\"size\":3}", "b.json", "{\"id\":\"B\"}");
        Path xml2 = tmp.resolve("junit2.xml");
        Run r = run("test", empty.toString(), "--junit", xml2.toString());
        assertThat(r.code()).isEqualTo(1);
        assertThat(r.err()).contains("b.json").contains("panel nothing is not in the Sutra");
        assertThat(Files.readString(xml2)).contains("failures=\"1\"").contains("<failure message=");
    }

    @Test
    void casesJsonlIsOneCaseALineAndTheOlderFilesAreStillReadWithAWarning() throws IOException {
        // 2.9.4 (docs/guides/DATA_GUIDE.md): tests/<sutra>/cases.jsonl, one {case, document} a line; expect.yaml names a case by its name
        Path p = pack(SUTRA, "nonEmpty: [facts]\nsamples:\n  B: { nonEmpty: [facts] }\n", "cases.jsonl",
                "{\"case\":\"A\",\"document\":{\"id\":\"A\",\"size\":3}}\n{\"case\":\"B\",\"document\":{\"id\":\"B\",\"size\":4}}\n");
        Path xml = tmp.resolve("cases/junit.xml");
        Run r = run("test", p.toString(), "--junit", xml.toString());
        assertThat(r.code()).as(r.err()).isZero();
        assertThat(Files.readString(xml)).contains("tests=\"2\" failures=\"0\"").contains("name=\"A\"").contains("name=\"B\"");
        assertThat(r.err()).doesNotContain("deprecated");
        Path bad = pack(SUTRA, null, "cases.jsonl", "{\"id\":\"A\",\"size\":3}\n");          // a document, not a case
        Run b = run("test", bad.toString());
        assertThat(b.code()).isEqualTo(1);
        assertThat(b.err()).contains("a case is one line {\"case\"");
        Path old = pack(SUTRA, null, "a.json", "{\"id\":\"A\",\"size\":3}");
        Run o = run("test", old.toString());
        assertThat(o.code()).isZero();
        assertThat(o.err()).contains("one .json file per case is deprecated").contains("cases.jsonl");
    }

    @Test
    void anUnreadableSampleStillWritesTheJUnitFileAndFailsAsATestCase() throws IOException {
        Path p = pack(SUTRA, null, "a.json", "{\"id\":\"A\",\"size\":3}", "bad.json", "{not json", "bom.json", "\uFEFF{\"id\":\"B\",\"size\":4}",
                "empty.json", "");
        Path xml = tmp.resolve("junit-bad.xml");
        Run r = run("test", p.toString(), "--junit", xml.toString());
        assertThat(r.code()).isEqualTo(1);
        String x = Files.readString(xml);
        assertThat(x).contains("name=\"bad.json\"").contains("not valid JSON").contains("name=\"empty.json\"").contains("is empty");
        assertThat(x).contains("failures=\"2\"").contains("name=\"bom.json\"").contains("name=\"a.json\"");
        Path xml2 = tmp.resolve("junit-usage.xml");
        assertThat(run("test", "--junit", xml2.toString()).code()).isEqualTo(2);
        assertThat(Files.readString(xml2)).contains("<failure");
        Path xml3 = tmp.resolve("junit-missing.xml");
        assertThat(run("test", tmp.resolve("nope").toString(), "--junit", xml3.toString()).code()).isEqualTo(2);
        assertThat(xml3).exists();
    }

    @Test
    void expectYamlNamingAMissingFileFailsAndJsonlSamplesAreRead() throws IOException {
        Path p = pack(SUTRA, "samples:\n  typo.json: { nonEmpty: [facts] }\n", "a.json", "{\"id\":\"A\",\"size\":3}",
                "many.jsonl", "{\"id\":\"B\",\"size\":1}\n\n{\"id\":\"C\",\"size\":2}\n");
        Path xml = tmp.resolve("junit-expect.xml");
        Run r = run("test", p.toString(), "--junit", xml.toString());
        assertThat(r.code()).isEqualTo(1);
        assertThat(r.err()).contains("typo.json");
        assertThat(Files.readString(xml)).contains("tests=\"4\"").contains("name=\"many.jsonl:2\"");
    }

    @Test
    void testWithNoSamplesIsSkippedNotFailed() throws IOException {
        Path none = pack(SUTRA, null);
        Files.delete(none.resolve("tests/widget"));
        Files.delete(none.resolve("tests"));
        Run r = run("test", none.toString());
        assertThat(r.code()).isZero();
        assertThat(r.out()).contains("no samples");
    }

    @Test
    void anUnknownKeyInExpectYamlIsAUsageError() throws IOException {
        Path p = pack(SUTRA, "nonEmpy: [facts]\n", "a.json", "{\"id\":\"A\"}");
        Run r = run("test", p.toString());
        assertThat(r.code()).isEqualTo(2);
        assertThat(r.err()).contains("unknown key 'nonEmpy'");
    }

    @Test
    void previewWritesAnHtmlSnapshotPerSample() throws IOException {
        Path p = pack(SUTRA, null, "a.json", "{\"id\":\"A\",\"size\":3}");
        Path out = tmp.resolve("snaps");
        assertThat(run("preview", p.toString(), "--out", out.toString()).code()).isZero();
        String html = Files.readString(out.resolve("widget--a.html"));
        assertThat(html).contains("<!doctype html>").contains("data-panel=\"facts\"").contains("data-state=\"ok\"");
    }

    @Test
    void shapeAndDesignWorkOnPlainJsonFiles() throws IOException {
        Path dir = Files.createDirectories(tmp.resolve("samples"));
        Files.writeString(dir.resolve("1.json"), "{\"id\":\"T1\",\"estimate\":100,\"desk\":\"FI\"}");
        Files.writeString(dir.resolve("2.json"), "{\"id\":\"T2\",\"estimate\":250,\"desk\":\"FX\"}");
        Run shape = run("shape", dir.toString());
        assertThat(shape.code()).isZero();
        assertThat(shape.out()).contains("estimate");
        Path out = tmp.resolve("drafts");
        assertThat(run("design", dir.toString(), "--kind", "deal", "--out", out.toString()).code()).isZero();
        String yaml = Files.readString(out.resolve("deal.sutra.yaml"));
        assertThat(yaml).contains("sutra:").contains("panels:");
        assertThat(run("lint", out.toString()).code()).isZero();            // a drafted Sutra passes the linter
        assertThat(run("shape", tmp.resolve("empty-none").toString()).code()).isEqualTo(2);
        // a kind is a name, never a path: nothing is written outside --out
        for (String bad : new String[] {"../../evil", "bad kind!", "a/b", "x, priority: 9999 }\nzzz: { a"}) {
            Run r = run("design", dir.toString(), "--kind", bad, "--out", out.toString());
            assertThat(r.code()).as(bad).isNotZero();
            assertThat(r.err()).contains("'kind' is letters, digits");
        }
        assertThat(Files.exists(tmp.resolve("evil.sutra.yaml"))).isFalse();
        assertThat(Files.exists(out.resolve("../../evil.sutra.yaml"))).isFalse();
        // a pack's samples/<kind>.jsonl: every line is a sample, not only the first
        Path jsonl = tmp.resolve("task.jsonl");
        Files.writeString(jsonl, "{\"TASK_ID\":\"T1\",\"ESTIMATE\":100}\n{\"TASK_ID\":\"T2\",\"ESTIMATE\":250,\"DESK\":\"FX\"}\n{\"TASK_ID\":\"T3\",\"ESTIMATE\":75}\n");
        Run lines = run("shape", jsonl.toString());
        assertThat(lines.code()).isZero();
        assertThat(lines.out()).contains("DESK").contains("3");
    }

    @Test
    void designEachDraftsOneSutraPerSubfolder() throws IOException {
        Path root = Files.createDirectories(tmp.resolve("groups"));
        Files.writeString(Files.createDirectories(root.resolve("fx-a")).resolve("1.json"), "{\"id\":\"T1\",\"estimate\":100}");
        Files.writeString(Files.createDirectories(root.resolve("fx-b")).resolve("1.json"), "{\"id\":\"T2\",\"estimate\":5}");
        Files.writeString(root.resolve("fx-b").resolve("kind"), "swap\n");
        Files.createDirectories(root.resolve("empty"));
        Path out = tmp.resolve("each-out");
        Run r = run("design", "--each", root.toString(), "--out", out.toString());
        assertThat(r.code()).as(r.err()).isZero();
        assertThat(Files.readString(out.resolve("fx-a.sutra.yaml"))).contains("kind: fx-a");
        assertThat(Files.readString(out.resolve("fx-b.sutra.yaml"))).contains("kind: swap");
        assertThat(Files.exists(out.resolve("empty.sutra.yaml"))).isFalse();
        assertThat(run("design", "--each", root.toString(), "--kind", "deal", "--out", out.toString()).code()).isZero();
        assertThat(Files.readString(out.resolve("fx-a.sutra.yaml"))).contains("kind: deal");
        assertThat(run("design", "--each", tmp.resolve("empty-none").toString()).code()).isEqualTo(2);
    }

    /** S2-12: the CLI keeps the server's input limit, says what failed in one line, and looks for samples only inside what it was given. */
    @Test
    void theCliRefusesOversizeInputInOneLineAndStaysInsideItsInput() throws IOException {
        Path dir = Files.createDirectories(tmp.resolve("big"));
        Files.writeString(dir.resolve("1.json"), "{\"blob\":\"" + "x".repeat(6 * 1024 * 1024) + "\"}");
        Run big = run("shape", dir.toString());
        assertThat(big.code()).isEqualTo(1);
        assertThat(big.err()).contains("max-file-mb").doesNotContain("\tat ").doesNotContain("Exception");
        Path bad = Files.createDirectories(tmp.resolve("bytes"));
        Files.write(bad.resolve("1.json"), new byte[] {(byte) 0xff, (byte) 0xfe, (byte) 0xfd, '{', '}'});
        Run utf = run("shape", bad.toString());
        assertThat(utf.code()).isEqualTo(1);
        assertThat(utf.err()).contains("not valid UTF-8").doesNotContain("Input length");
        Run gone = run("lint", tmp.resolve("nothing-here.sutra.yaml").toString());
        assertThat(gone.err().lines().filter(l -> l.startsWith("sutra:")).findFirst().orElse("")).isNotBlank();
        // a tests folder above the input is not read: only folders inside the paths named on the command line count
        Path outer = Files.createDirectories(tmp.resolve("outer"));
        Files.createDirectories(outer.resolve("tests/widget"));
        Files.writeString(outer.resolve("tests/widget/leak.json"), "{\"id\":\"LEAK\",\"size\":1}");
        Path inner = Files.createDirectories(outer.resolve("pack/sutras/d"));
        Files.writeString(inner.resolve("widget.v1.sutra.yaml"), SUTRA);
        Run r = run("test", inner.toString());
        assertThat(r.out() + r.err()).doesNotContain("leak.json");
    }

    // the launcher tests boot a second server context in this JVM, which replaces the process's module snapshot under this class's own context (its packs are then
    // unloaded and its reloads rebuild the one block library without them): they run last, after every test that reads packs' fragments through the CLI
    @Test
    @org.junit.jupiter.api.Order(Integer.MAX_VALUE)
    void launcherRunsWithoutAWebServerAndExitsWithTheCode() throws IOException {
        Path good = pack(SUTRA, null);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int code = CliLauncher.launch(com.ash.drishtiplatform.framework.server.SutraCliApplication.class, new String[] {"sutra", "lint", good.toString()}, new PrintStream(o, true), new PrintStream(o, true));
        assertThat(code).isZero();
        assertThat(CliLauncher.isCli(new String[] {"sutra", "lint"})).isTrue();
        assertThat(CliLauncher.isCli(new String[] {"--server.port=1"})).isFalse();
        assertThat(CliLauncher.launch(com.ash.drishtiplatform.framework.server.SutraCliApplication.class, new String[] {"sutra", "bogus"}, new PrintStream(o, true), new PrintStream(o, true))).isEqualTo(2);
    }

    /** The CLI reads the packs' connector templates in memory: the site's connector folder gets no file from a pack (workplan has connector templates). */
    @Test
    @org.junit.jupiter.api.Order(Integer.MAX_VALUE)
    void launcherWritesNoConnectorFile() throws IOException {
        Path good = pack(SUTRA, null);
        Path site = tmp.resolve("site-connectors");
        String dirWas = System.getProperty("drishti.sources.connectors-dir");
        String packsWas = System.getProperty("drishti.packs.enabled");
        System.setProperty("drishti.sources.connectors-dir", site.toString());
        System.setProperty("drishti.packs.enabled", "workplan");
        try {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            assertThat(CliLauncher.launch(com.ash.drishtiplatform.framework.server.SutraCliApplication.class, new String[] {"sutra", "lint", good.toString()}, new PrintStream(o, true), new PrintStream(o, true)))
                    .as(o.toString()).isZero();
        } finally {
            restore("drishti.sources.connectors-dir", dirWas);
            restore("drishti.packs.enabled", packsWas);
        }
        assertThat(site).doesNotExist();
        assertThat(System.getProperty("drishti.sources.connectors-generate")).isNull();     // the launcher's own setting does not outlive it
    }

    private static void restore(String key, String value) {
        if (value == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, value);
        }
    }

    /**
     * Sutra Next phase 1: `sutra lint --docs` on a pack finds the Drishti UI kit, counts the Sutras without a doc: as one warning
     * (DRS-2055), and still passes (a pack whose Sutras all carry one, workplan,
     * gets no such warning); without --docs nothing about docstrings is printed.
     */
    @Test
    void lintWithDocsWarnsAboutSutrasWithoutADocstringAndStillPasses() throws IOException {
        Path undocumented = pack(SUTRA, null);
        Run r = run("lint", undocumented.toString(), "--docs");
        assertThat(r.code()).as(r.err()).isZero();
        assertThat(r.err()).contains("warning DRS-2055 1 of 1 Sutras have no doc: block");
        for (Path documented : List.of(WORKPLAN)) {     // every pack Sutra carries one now
            Run d = run("lint", documented.toString(), "--docs");
            assertThat(d.code()).as(d.err()).isZero();
            assertThat(d.err()).as(documented.toString()).doesNotContain("have no doc: block");
        }
        Run quiet = run("lint", undocumented.toString());
        assertThat(quiet.code()).isZero();
        assertThat(quiet.err()).doesNotContain("DRS-2055");
    }

    /** {@code sutra lint <packs root>}: a folder of packs (the workplan test pack's folder), each pack's fragments under its own namespace (alpha/facts@1). */
    @Test
    void lintOverThePacksRootResolvesPackQualifiedFragments() throws IOException {
        Run all = run("lint", WORKPLAN.getParent().toString());
        assertThat(all.code()).as(all.err()).isZero();
        assertThat(all.out()).contains("workplan/sutras/project-desk.v1.sutra.yaml").doesNotContain("PROBLEM ");
        assertThat(all.out()).doesNotContain("/tests/");

        Path root = Files.createDirectories(tmp.resolve("packs-" + System.nanoTime()));
        for (String name : List.of("alpha", "beta")) {
            Files.createDirectories(root.resolve(name).resolve("sutras"));
            Files.writeString(root.resolve(name).resolve("pack.yaml"), "pack: " + name + "\nversion: 1.0.0\n");
        }
        Files.writeString(root.resolve("alpha/sutras/facts.v1.fragment.yaml"), """
                rachana: 1.2
                fragment: facts
                version: 1
                description: "A widget's size"
                doc:
                  summary: "A widget's size"
                  description: The size of a widget, as a list of facts.
                  params: {}
                  emits: []
                  expects: []
                  examples:
                    - { use: facts@1 }
                  since: "2.7.0"
                panels:
                  - id: facts
                    kind: kv
                    title: Facts
                    columns:
                      - { label: Size, bind: $.size }
                """);
        Files.writeString(root.resolve("beta/sutras/widget.v1.sutra.yaml"), SUTRA.replace("""
                  - id: facts
                    kind: kv
                    title: Facts
                    columns:
                      - { label: Size, bind: $.size }
                """, "  - { use: alpha/facts@1 }\n"));
        Run qualified = run("lint", root.toString());
        assertThat(qualified.code()).as(qualified.out() + qualified.err()).isZero();
        Run alone = run("lint", root.resolve("beta").toString());                 // beta alone does not have alpha's fragment
        assertThat(alone.code()).as(alone.out()).isNotZero();
    }

    /** Every shipped pack that has a tests/ folder, and the examples: `sutra test` is green. */
    @Test
    void sutraTestPassesOverEveryShippedPacksTestsAndTheExamples() throws IOException {
        List<String> targets = new ArrayList<>();
        try (Stream<Path> packs = Stream.of(WORKPLAN)) {          // the framework's own pack with a tests/ folder (the domain modules run theirs in their repositories)
            packs.filter(p -> Files.isDirectory(p.resolve("tests"))).sorted().forEach(p -> targets.add(p.toString()));
        }
        assertThat(targets).as("packs with a tests/ folder").hasSizeGreaterThanOrEqualTo(1);
        targets.add(ROOT.resolve("docs/guides/examples").toString());
        List<String> args = new ArrayList<>(List.of("test"));
        args.addAll(targets);
        Path xml = tmp.resolve("shipped.xml");
        args.addAll(List.of("--junit", xml.toString()));
        Run r = run(args.toArray(String[]::new));
        assertThat(r.err()).isEmpty();
        assertThat(r.code()).isZero();
        assertThat(Files.readString(xml)).doesNotContain("<failure");
        assertThat(r.out()).contains("all-panels-showcase");
    }

    /**
     * The shipped External Data module's packs lint clean, through one launch (the command line names the packs, so the launcher loads it with its
     * own formats and fragments: the test's context holds only the workplan pack). Last, like the other launcher tests.
     */
    @Test
    @org.junit.jupiter.api.Order(Integer.MAX_VALUE)
    void launcherLintsEveryExternalDataPack() throws IOException {
        List<Path> packs;
        try (Stream<Path> s = Files.list(ROOT.resolve("modules/external_data/packs"))) {
            packs = s.filter(p -> Files.isRegularFile(p.resolve("pack.yaml"))).sorted().toList();
        }
        assertThat(packs).as("External Data packs").hasSizeGreaterThanOrEqualTo(5);
        List<String> args = new ArrayList<>(List.of("sutra", "lint"));       // one launch for all: the launcher loads every pack the command line names
        packs.forEach(p -> args.add(p.toString()));
        // the build's test JVM enables the finance pack (surefire: drishti.packs.enabled=finance) and the launcher adds the packs of the command line to the enabled
        // ones; finance and us-equities both define the IDX mnemonic, so us-equities (and its formats margin1, growth1) did not load. The real command line has
        // no finance pack on: the launch here starts from none too.
        String packsWas = System.getProperty("drishti.packs.enabled");
        System.setProperty("drishti.packs.enabled", "");
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try {
            assertThat(CliLauncher.launch(com.ash.drishtiplatform.framework.server.SutraCliApplication.class, args.toArray(String[]::new), new PrintStream(o, true), new PrintStream(o, true)))
                    .as(o.toString()).isZero();
        } finally {
            restore("drishti.packs.enabled", packsWas);
        }
    }
}
