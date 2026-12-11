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

import com.ash.drishtiplatform.lake.tck.TestRoots;
import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import com.ash.drishtiplatform.framework.engine.ViewPipeline;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import com.ash.drishtiplatform.framework.rachana.RachanaProperties;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Real feeds are imperfect. Every Sutra of every pack is applied to documents that lack what it asks for, have
 * the wrong types, or have their shapes flipped. The view must still build, serialise to valid JSON, and flag
 * the panels it could not fill as empty ("No data available") rather than fail.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.packs.enabled=finance"})
class ImperfectDataTest {

    @Autowired ViewPipeline pipeline;
    @Autowired ObjectMapper mapper;
    @Autowired JsonCodec codec;

    /** Every pack's Sutras in one registry, as the server reads them: a source system's deal screens use the blocks of the trading pack they extend. */
    static List<Sutra> allSutras() throws Exception {
        List<String> dirs;
        try (Stream<Path> packs = com.ash.drishtiplatform.framework.common.resolution.ConfigResolution.repository(Path.of(TestRoots.repo())).packDirs().stream()) {
            dirs = packs.filter(p -> Files.isDirectory(p.resolve("sutras"))).sorted().map(p -> p.resolve("sutras").toString()).toList();
        }
        // the packs' own format names (config/formats.yaml), as the server reads them: a Sutra at level 1.4 or later names only known formats
        com.ash.drishtiplatform.framework.rachana.DrishtiRachana.prepareFormats(com.ash.drishtiplatform.framework.common.resolution.ConfigResolution.repository(Path.of(TestRoots.repo())).packDirs().stream()
                .map(p -> p.resolve("config").resolve("formats.yaml")).filter(Files::isRegularFile).map(Path::toString).toList()).run();
        try (SutraRegistry r = new SutraRegistry(new RachanaProperties(dirs, false,
                null, null, null, null, null, null, null, null), com.ash.drishtiplatform.framework.rachana.LiveCompiler.current())) {
            return new ArrayList<>(r.all());
        }
    }

    /** Scalars become the string "x"; arrays become objects and objects arrays, one level down. */
    static Object mangle(Object v, int mode, Random rnd) {
        if (v instanceof Map<?, ?> m) {
            Map<String, Object> out = new LinkedHashMap<>();
            m.forEach((k, x) -> {
                if (mode == 3 && rnd.nextBoolean()) {
                    return;                                             // drop half the fields
                }
                out.put(String.valueOf(k), mode == 2 && x instanceof List ? Map.of("unexpected", true)
                        : mode == 2 && x instanceof Map ? List.of("unexpected") : mangle(x, mode, rnd));
            });
            return out;
        }
        if (v instanceof List<?> l) {
            return l.stream().map(x -> mangle(x, mode, rnd)).toList();
        }
        return mode == 1 && v != null ? "x" : v;
    }

    @Test
    void everySutraSurvivesImperfectDocuments() throws Exception {
        List<Sutra> sutras = allSutras();
        // a floor against an empty registry: 76 Sutras in the stock packs once the banking and trading packs (about 150 more) left the
        // framework with the banking module
        assertThat(sutras).hasSizeGreaterThan(60);
        Object sample = mapper.readValue(com.ash.drishtiplatform.framework.common.PackSamples.document(Path.of(TestRoots.repo(), "examples", "packs", "finance", "samples"), "trade", "IRS-48213")
                .orElseThrow(), Object.class);
        int empties = 0;
        for (Sutra s : sutras) {
            List<Object> docs = List.of(Map.of("id", "X-1"), mangle(sample, 1, new Random(1)), mangle(sample, 2, new Random(2)),
                    mangle(sample, 3, new Random(3)));
            for (Object d : docs) {
                DataNode node = codec.read(mapper.writeValueAsString(d));
                EntityDocument doc = new EntityDocument(EntityRef.of(s.match().kind(), "X-1"), node, new Provenance("test", 1, Instant.now(), false));
                ViewModel vm = pipeline.preview(Optional.of(s), doc);
                String json = mapper.writeValueAsString(vm);
                JsonNode back = mapper.readTree(json);                  // valid JSON: no NaN or Infinity tokens
                assertThat(back.path("panels").size()).as(s.id())                // a panel whose when: does not hold is left out
                        .isBetween((int) s.panels().stream().filter(x -> x.option(com.ash.drishtiplatform.rachana.model.Panel.WHEN).isEmpty()).count(), s.panels().size());
                assertThat(vm.title().id()).as(s.id()).isNotBlank();
                for (ViewModel.PanelView p : vm.panels()) {
                    if (p.data() == null) {
                        assertThat(p.empty()).as(s.id() + "/" + p.id()).isTrue();
                    }
                    empties += p.empty() ? 1 : 0;
                }
            }
        }
        assertThat(empties).isPositive();
    }

    /**
     * The deep-documents Sutra (BUILD_GUIDE.md section 6, Sutras over deep documents), over the stock economy {@code ECON-ABW} the guide
     * teaches on (a sample of the world-economy pack): every panel has data and the strip reads the nested paths.
     */
    @Test
    void theNestedDocumentsTutorialWorksOnARealEconomy() throws Exception {
        String guide = Files.readString(Path.of(TestRoots.repo(), "docs", "guides", "BUILD_GUIDE.md"));
        guide = guide.substring(guide.indexOf("## 6. Sutras over deep documents"));    // the deep-documents section (was NESTED_DOCUMENTS.md)
        var m = java.util.regex.Pattern.compile("(?ms)^```yaml\\s*$\\n((?:#[^\\n]*\\n|\\s*\\n)*rachana:.*?)^```\\s*$").matcher(guide);
        assertThat(m.find()).isTrue();
        Sutra s = com.ash.drishtiplatform.framework.rachana.DrishtiRachana.parser().parse(m.group(1), "BUILD_GUIDE.md", "docs");
        DataNode economy = codec.read(com.ash.drishtiplatform.framework.common.PackSamples.document(Path.of(TestRoots.repo(), "modules", "external_data", "packs", "world-economy", "samples"), "economy", "ECON-ABW").orElseThrow());
        ViewModel vm = pipeline.preview(Optional.of(s), new EntityDocument(EntityRef.of("economy", "ECON-ABW"), economy,
                new Provenance("test", 1, Instant.now(), false)));
        assertThat(vm.panels()).allSatisfy(p -> assertThat(p.empty()).as(p.id()).isFalse());
        assertThat(vm.strip()).extracting(ViewModel.Cell::label).contains("Latest growth", "First year");
        assertThat(vm.strip()).filteredOn(c -> c.label().equals("First year")).allSatisfy(c -> assertThat(c.text()).isEqualTo("2015"));
    }
}
