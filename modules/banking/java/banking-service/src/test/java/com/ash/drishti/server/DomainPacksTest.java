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

import com.ash.drishti.engine.ViewPipeline;
import com.ash.rachana.view.PanelData;
import com.ash.rachana.view.ViewModel;
import com.ash.drishti.api.EntityRef;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * The shipped packs (the default drishti.packs.enabled) load together, and every example command they advertise opens a view built
 * by the pack's Sutra with every panel filled and no missing link. news-and-markets is the exception: its pages read two on-demand
 * internet connectors that are off as shipped, so its examples only have to open by their Sutra.
 */
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.packs.enabled=default"})   // PackPaths.defaultEnabled
class DomainPacksTest {

    @Autowired ViewPipeline pipeline;
    @Autowired org.springframework.core.env.Environment environment;
    @Autowired com.ash.drishti.engine.command.CommandParser commands;

    /** Panels the exposure engine fills from the lake's paths (2.9.0): empty in the demo, which has no lake; ExposureApiTest covers them. */
    private static final java.util.Set<String> ENGINE_PANELS = java.util.Set.of("netting-set/exposure",
            // CORR's correlations (2.9.2): the reactive correlation-engine answers after the view is drawn (the panels fill in place)
            "correlation-matrix/average", "correlation-matrix/pairs", "correlation-matrix/factors", "correlation-matrix/stamp", "equity/beta",
            // a legal entity's books' VaR (2.9.2): the VaR engine's (VAR_ENGINE.BOOKS), none on the demo source
            "legal-entity/riskReturn",
            // the netting set's live-status trades past their maturity date (2.9.7): a data-quality list, empty when there are none
            "netting-set/pastMaturity");

    @Test
    void everyAdvertisedExampleOpensAFullView() throws Exception {
        int opened = 0;
        for (String pack : com.ash.drishti.packs.PackPaths.enabled(environment).split(",")) {
            JsonNode manifest = new ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory()).readTree(
                    Files.readString(com.ash.drishti.api.resolution.ConfigResolution.repository(Path.of(TestRoots.repo(), "config", "packs").toAbsolutePath().normalize().getParent().getParent()).packDir(pack).resolve("pack.yaml")));
            for (JsonNode ex : manifest.path("console").path("examples")) {
                String typed = ex.get(0).asText();
                if (typed.startsWith("VAR ") || typed.startsWith("EXP ")) {
                    continue;                                      // a word, not an entity: the console opens the engine's page (test_var_lens_browser.py, ExposureApiTest)
                }
                EntityRef ref = commands.require(typed);
                if (ref.kind().equals("news") || ref.kind().equals("quote")) {
                    continue;                                      // served only by the internet connectors, off as shipped
                }
                if (!demoServes(pack, ref.kind())) {
                    continue;                                      // lake only (the VaR kinds): test_var_explorer_browser.py opens them, demo off
                }
                if (lakeKinds().contains(ref.kind()) && !demoHolds(pack, ref.kind(), ref.id())) {
                    continue;                                      // a public-data entity of the lake snapshot, not in the samples: proved over the lake (H2LakePanelEquivalenceTest, UsEquitiesPackTest)
                }
                ViewModel v = pipeline.view(ref);
                // a derived page (the counterparty's netting sets computed from the trade valuations, 2.9.7) is built behind the reader
                // and rebuilt after another test's data-load purge: under a full suite's load it may come a little after the first view
                for (int tries = 0; tries < 40 && v.panels().stream().anyMatch(p -> p.empty() && !ENGINE_PANELS.contains(ref.kind() + "/" + p.id()))
                        && !pack.equals("news-and-markets"); tries++) {
                    Thread.sleep(250);
                    v = pipeline.view(ref);
                }
                opened++;
                assertThat(v.provenance().layout()).as(ref.toString()).startsWith("Sutra ");
                if (pack.equals("news-and-markets")) {
                    continue;                                      // live headlines and quotes: off as shipped
                }
                assertThat(v.panels()).as(ref.toString())
                        .filteredOn(p -> !ENGINE_PANELS.contains(ref.kind() + "/" + p.id()))
                        .allSatisfy(p -> assertThat(p.empty()).as(ref + "/" + p.id()).isFalse());
                assertThat(links(v)).as(ref + " links").filteredOn(l -> l.link() == null || !lakeKinds().contains(l.link().kind()))
                        .allSatisfy(l -> assertThat(l.status()).as(ref + " -> " + l.text()).isNotEqualTo("missing"));
            }
        }
        assertThat(opened).as("examples opened").isGreaterThan(20);
    }

    /** A core counterparty links across packs: its country of risk to the world-economy pack's economy, its agreement to counterparty-risk. */
    @Test
    void aCounterpartyLinksToItsEconomyAndItsAgreementInOtherPacks() {
        ViewModel v = pipeline.view(commands.require("CPTY CP-NORTHBRIDGE"));
        // the economy is public data served from its lake (data/testdata, demo off: its pages are proved over the lake in drishti-modules-it);
        // here the demo's samples keep a few reference rows, so the link must be offered, and its target is not read
        assertThat(links(v)).filteredOn(l -> l.link() != null && "economy".equals(l.link().kind())).isNotEmpty();
    }

    /** The kinds whose data is a public-data snapshot in data/testdata (served from their lake, not from the pack's samples): read from the manifest, not listed. */
    private static java.util.Set<String> lakeKinds() {
        try {
            java.util.Set<String> kinds = new java.util.HashSet<>();
            JsonNode datasets = new com.fasterxml.jackson.databind.ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory())
                    .readTree(Path.of(TestRoots.repo(), "data", "testdata", "testdata.yaml").toFile()).path("datasets");
            datasets.forEach(d -> {
                if (d.has("snapshot")) {
                    kinds.add(d.path("kind").asText());
                }
            });
            return kinds;
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** The pack's samples catalogue lists this entity. */
    private static boolean demoHolds(String pack, String kind, String id) throws java.io.IOException {
        for (JsonNode e : com.ash.drishti.common.PackSamples.catalogEntries(com.ash.drishti.api.resolution.ConfigResolution.repository(Path.of(TestRoots.repo(), "config", "packs").toAbsolutePath().normalize().getParent().getParent()).packDir(pack).resolve("samples"))) {
            if (kind.equals(e.path("kind").asText()) && id.equals(e.path("id").asText())) {
                return true;
            }
        }
        return false;
    }

    /** The pack's samples catalogue lists the kind, so this test's demo connector serves it (the VaR kinds keep reference samples only). */
    private static boolean demoServes(String pack, String kind) throws java.io.IOException {
        for (JsonNode e : com.ash.drishti.common.PackSamples.catalogEntries(com.ash.drishti.api.resolution.ConfigResolution.repository(Path.of(TestRoots.repo(), "config", "packs").toAbsolutePath().normalize().getParent().getParent()).packDir(pack).resolve("samples"))) {   // catalog.jsonl
            if (kind.equals(e.path("kind").asText())) {
                return true;
            }
        }
        return false;
    }

    private static java.util.List<PanelData.LinkItem> links(ViewModel v) {
        return v.panels().stream().filter(p -> p.data() instanceof PanelData.Links).flatMap(p -> ((PanelData.Links) p.data()).links().stream()).toList();
    }
}
