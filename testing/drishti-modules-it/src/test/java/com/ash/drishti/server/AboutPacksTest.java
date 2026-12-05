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
package com.ash.drishti.server;

import com.ash.lake.tck.TestRoots;
import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishti.api.DataNode;
import com.ash.drishti.rachana.about.AboutCatalog;
import com.ash.drishti.rachana.about.AboutText;
import com.ash.drishti.rachana.about.GlossaryEntry;
import com.ash.drishti.rachana.about.GlossaryResolver;
import com.ash.rachana.el.EvalContext;
import com.ash.rachana.format.Formats;
import com.ash.drishti.common.JsonCodec;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * The about text of the shipped packs (docs/guides/RACHANA_REFERENCE.md › About this page: the design of context help, step 5): every file loads with no problem, every
 * kind of the QUICKSTART packs (and the trading kinds) has a sentence and a glossary, every sentence renders over every shipped
 * sample with no failed expression, and every guide it points to exists.
 */
@Tag("module")
@Tag("module-banking")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.packs.enabled=market-risk,counterparty-risk,world-economy",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/aboutpacks-${random.uuid}/identity.db",
        "drishti.builder.designs.dir=${drishti.test.dir}/aboutpacks-files-${random.uuid}"})
class AboutPacksTest {

    /** The packs whose kinds all need text: the shipped risk and world-economy packs, and the trading pack their trades come from. */
    private static final List<String> PACKS = List.of("market-risk", "counterparty-risk", "world-economy", "trading");

    private static final Path PACKS_DIR = Path.of(TestRoots.repo(), "config", "packs");
    private final ObjectMapper yaml = new ObjectMapper(new YAMLFactory());

    @Autowired AboutCatalog catalog;
    @Autowired Formats formats;
    @Autowired JsonCodec codec;

    private List<String> kindsOf(String pack) throws IOException {
        List<String> out = new ArrayList<>();
        yaml.readTree(Files.readString(com.ash.drishti.api.resolution.ConfigResolution.repository(PACKS_DIR.toAbsolutePath().normalize().getParent().getParent()).packDir(pack).resolve("pack.yaml"))).path("kinds").forEach(k -> out.add(k.asText()));
        return out;
    }

    @Test
    void everyShippedAboutFileLoadsWithNoProblem() {
        assertThat(catalog.problems()).isEmpty();
    }

    @Test
    void everyKindOfEveryQuickstartPackHasATitleASentenceAndAGlossary() throws IOException {
        List<String> missing = new ArrayList<>();
        for (String pack : PACKS) {
            for (String kind : kindsOf(pack)) {
                AboutText t = catalog.forKind(kind).orElse(null);
                if (t == null || t.title() == null || t.about() == null || t.glossary().isEmpty() || t.guide() == null) {
                    missing.add(pack + "/" + kind);
                }
            }
        }
        // desk-pnl is a derived kind: its fields also get their formula from the definition, but the text is still the pack's
        assertThat(missing).as("kinds without a title, sentence, guide or glossary").isEmpty();
    }

    @Test
    void everySentenceAndPanelNoteRendersOverEverySampleWithNoFailedExpression() throws IOException {
        List<String> failures = new ArrayList<>();
        int rendered = 0;
        for (String pack : PACKS) {
            Path samples = com.ash.drishti.api.resolution.ConfigResolution.repository(PACKS_DIR.toAbsolutePath().normalize().getParent().getParent()).packDir(pack).resolve("samples");
            for (String kind : kindsOf(pack)) {
                AboutText t = catalog.forKind(kind).orElseThrow();
                {
                    for (java.util.Map.Entry<String, String> f : com.ash.drishti.common.PackSamples.documents(samples, kind, java.util.Set.of(), 0).entrySet()) {
                        DataNode doc = codec.read(f.getValue());
                        AboutText.Rendered r = t.render(EvalContext.of(doc, formats), t.panels().keySet(), catalog.maxRendered());
                        rendered++;
                        if (r.errors() > 0 || r.text() == null || r.text().isBlank() || r.text().contains(AboutText.FAILED)
                                || r.panels().values().stream().anyMatch(p -> p.contains(AboutText.FAILED))) {
                            failures.add(pack + "/" + kind + "/" + f.getKey() + ": " + r.text());
                        }
                    }
                }
            }
        }
        assertThat(rendered).as("documents rendered").isGreaterThan(300);
        assertThat(failures).as("sentences with a failed expression").isEmpty();
    }

    @Test
    void everyGlossaryEntryHasATermAndAMeaningAndResolvesThroughTheResolver() throws IOException {
        for (String pack : PACKS) {
            for (String kind : kindsOf(pack)) {
                AboutText t = catalog.forKind(kind).orElseThrow();
                t.glossary().forEach((key, e) -> assertThat(e.term() != null && e.means() != null).as(pack + "/" + kind + "." + key).isTrue());
            }
        }
        GlossaryResolver resolver = new GlossaryResolver(catalog);
        GlossaryEntry pnl = resolver.resolve("stress-result", "PNL", null).orElseThrow();
        assertThat(pnl.term()).isEqualTo("Profit and loss");
        assertThat(resolver.resolve("trade", "TRADE_STATUS", null).orElseThrow().term()).isEqualTo("Trade status");
    }

    @Test
    void everyGuideTheTextPointsToExistsInTheHelpCentre() throws IOException {
        Set<String> slugs = new HashSet<>();
        List<Path> helpFiles = new ArrayList<>(List.of(Path.of(TestRoots.repo(), "drishti-console", "config", "help.yaml")));
        try (Stream<Path> packs = com.ash.drishti.api.resolution.ConfigResolution.repository(PACKS_DIR.toAbsolutePath().normalize().getParent().getParent()).packDirs().stream()) {
            packs.map(p -> p.resolve("config").resolve("help.yaml")).filter(Files::isRegularFile).forEach(helpFiles::add);
        }
        for (Path f : helpFiles) {
            slugsIn(yaml.readTree(Files.readString(f)), slugs);
        }
        // the Help centre also serves every document under docs/ at its automatic address: docs-<path with / and _ as ->, lower case
        Path docs = Path.of(TestRoots.repo(), "docs");
        try (Stream<Path> md = Files.walk(docs)) {
            md.filter(p -> p.toString().endsWith(".md")).forEach(p -> {
                String rel = docs.relativize(p).toString().replace('\\', '/');
                slugs.add(("docs/" + rel.substring(0, rel.length() - 3)).replace('/', '-').replace('_', '-').toLowerCase(java.util.Locale.ROOT));
            });
        }
        List<String> broken = new ArrayList<>();
        for (String pack : PACKS) {
            for (String kind : kindsOf(pack)) {
                String guide = catalog.forKind(kind).orElseThrow().guide();
                String slug = guide.indexOf('#') < 0 ? guide : guide.substring(0, guide.indexOf('#'));
                if (!slugs.contains(slug)) {
                    broken.add(pack + "/" + kind + " -> " + guide);
                }
            }
        }
        assertThat(broken).as("guides that do not exist").isEmpty();
    }

    /** Every {@code slug} the Help centre declares (guides, sections and their nested pages). */
    private static void slugsIn(JsonNode node, Set<String> slugs) {
        if (node.isObject() && node.hasNonNull("slug")) {
            slugs.add(node.path("slug").asText());
        }
        node.forEach(child -> slugsIn(child, slugs));
    }
}
