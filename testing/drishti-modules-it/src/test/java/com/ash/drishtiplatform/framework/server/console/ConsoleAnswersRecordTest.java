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
package com.ash.drishtiplatform.framework.server.console;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.packs.distribution.Distribution;
import com.ash.drishtiplatform.framework.packs.distribution.Distributions;
import com.ash.drishtiplatform.framework.packs.distribution.ModuleManifests;
import com.ash.drishtiplatform.framework.packs.edition.EditionEnvironmentPostProcessor;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ash.drishtiplatform.framework.testroots.RecordedAnswers;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The recorded installation answers the console's unit tests read (docs/architecture/THIN_CONSOLE_DESIGN.md 5.2, "Recorded answers"):
 * {@code drishti-console/tests/answers/bootstrap-<distribution>.json}, one per distribution of the product, made here by the server's own
 * code from the repository's files (the distribution's own lenses offered, every lens's arrangement kept, every module loaded). Kept by
 * {@link RecordedAnswers}, as the modules' landing recordings are: one direction only (the server makes them, the console reads them);
 * {@code -Ddrishti.record=true} writes them again, otherwise a file that differs from what the server makes fails here.
 */
@Tag("kernel")
class ConsoleAnswersRecordTest {

    static final Path REPO = Path.of(com.ash.drishtiplatform.lake.tck.TestRoots.repo());

    @Test
    void theRecordedBootstrapsAreTheServersAnswers() throws Exception {
        Path dir = REPO.resolve("config/distributions");
        Map<String, ModuleManifests.Entry> known = ModuleManifests.read(com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.source(REPO));
        var resources = com.ash.drishtiplatform.framework.common.resolution.ConfigResolution.repository(REPO).resources();   // the lens files: the site's and every module's
        List<String> lenses = lensNames(resources);
        Map<String, List<String>> mapping = EditionEnvironmentPostProcessor.featureMapping(dir, "console");
        ObjectMapper json = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT).enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
        RecordedAnswers rec = RecordedAnswers.under(REPO, "");
        try (Stream<Path> s = Files.list(dir)) {
            for (Path f : s.filter(p -> p.getFileName().toString().matches("drishti\\.[a-z0-9-]+\\.yaml")).sorted().toList()) {
                Distribution d = Distributions.read(f, dir.resolve(Distributions.KERNEL), com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.source(REPO), REPO.resolve("config/packs"));
                Map<String, Object> doc = new LinkedHashMap<>();
                doc.put("schema", ConsoleAnswers.SCHEMA);
                Map<String, Object> dist = ConsoleDistribution.of(d, name -> resources.find("lenses", name + ".yaml") == null ? null : ConsoleDistribution.read(resources.find("lenses", name + ".yaml").orElseThrow().path()), lenses, mapping);
                @SuppressWarnings("unchecked")
                Map<String, Object> l = (Map<String, Object>) dist.get("lenses");
                l.put("offered", d.lenses());                    // the file's own; every lens's arrangement is kept for tests that offer others
                l.put("default", d.lenses().contains(String.valueOf(l.get("default"))) ? l.get("default") : "");
                doc.put("distribution", dist);
                // a distribution that names no module (drishti.kernel: the kernel alone) is answered by a server with no module: none listed,
                // none of their engines, no pack command
                boolean kernelOnly = !d.all() && d.modules().isEmpty();
                List<Map<String, Object>> modules = new ArrayList<>();
                if (!kernelOnly) {
                    known.forEach((id, k) -> modules.add(ConsoleAnswers.moduleRow(id, k, null, null, null, true)));
                }
                doc.put("modules", modules);
                doc.put("engines", engines(kernelOnly));
                doc.put("under-construction", underConstruction());
                doc.put("limits", ConsoleAnswers.limits(com.ash.drishtiplatform.framework.engine.shape.BuilderProperties.defaults()));
                doc.put("commands", commands(d.packs(), kernelOnly));
                rec.keep("bootstrap-" + d.shortName() + ".json", json.writeValueAsString(doc));
            }
        }
        rec.assertCurrent();
    }

    /**
     * A distribution's {@code brand.product_short} (the name the console's top bar shows beside the logo when the full name does not fit) reaches the
     * console: in the brand, and in the settings layer under the site's own, never pinned (so the command line, the environment and the site's file,
     * in that order, still win; the console half of the order is {@code test_product_short.py}).
     */
    @Test
    void aDistributionsShortNameReachesTheConsoleAndIsNotPinned() throws Exception {
        Path dir = REPO.resolve("config/distributions");
        Map<String, List<String>> mapping = EditionEnvironmentPostProcessor.featureMapping(dir, "console");
        Map<String, String> expected = Map.of("all", "Drishti", "kernel", "Drishti", "finance", "Finance", "public-sector", "Public sector", "kalpana-studio", "Kalpana");
        for (var e : expected.entrySet()) {
            Distribution d = Distributions.read(dir.resolve("drishti." + e.getKey() + ".yaml"), dir.resolve(Distributions.KERNEL),
                    com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.source(REPO), REPO.resolve("config/packs"));
            Map<String, Object> dist = ConsoleDistribution.of(d, name -> null, List.of(), mapping);
            @SuppressWarnings("unchecked")
            Map<String, Object> brand = (Map<String, Object>) dist.get("brand");
            @SuppressWarnings("unchecked")
            Map<String, Object> settings = (Map<String, Object>) dist.get("settings");
            @SuppressWarnings("unchecked")
            Map<String, Object> ui = (Map<String, Object>) ((Map<String, Object>) settings.get("layer")).get("ui");
            @SuppressWarnings("unchecked")
            Map<String, Object> pinned = (Map<String, Object>) ((Map<String, Object>) settings.get("pinned")).get("ui");
            assertThat(brand).as(e.getKey() + " brand").containsEntry("product_short", e.getValue());
            assertThat(ui).as(e.getKey() + " layer").containsEntry("product_short", e.getValue());
            assertThat(pinned).as(e.getKey() + " pinned").doesNotContainKey("product_short");
        }
    }

    /** The product's engine catalogue and each module's (a module jar part's resource), every engine running. */
    static List<Map<String, Object>> engines(boolean kernelOnly) throws Exception {
        List<Map<String, Object>> out = new ArrayList<>();
        Map<String, com.ash.drishtiplatform.framework.server.engines.EngineCatalogue.Entry> all = new LinkedHashMap<>();
        if (kernelOnly) {
            com.ash.drishtiplatform.framework.server.engines.EngineCatalogue.load().all().forEach(e -> all.putIfAbsent(e.id(), e));
            all.values().forEach(e -> out.add(com.ash.drishtiplatform.framework.server.engines.EngineCluster.consoleRow(e, true, true)));
            return out;
        }
        // a module's jar parts are modules/<module>/java/<part>/ (KERNEL_AND_MODULES.md): each part's engines.yaml, in a sorted order
        java.nio.file.PathMatcher jarPart = REPO.getFileSystem().getPathMatcher(
                "glob:modules/*/java/*/src/main/resources/" + com.ash.drishtiplatform.framework.server.engines.EngineCatalogue.MODULE_RESOURCE);
        try (Stream<Path> s = Files.walk(REPO.resolve("modules"))) {
            for (Path f : s.filter(p -> jarPart.matches(REPO.relativize(p))).sorted().toList()) {
                try (java.io.InputStream in = Files.newInputStream(f)) {
                    all.putAll(com.ash.drishtiplatform.framework.server.engines.EngineCatalogue.moduleEntries(in));
                }
            }
        }
        // no stock module ships an engines.yaml since the banking module left the framework (its engines were the only module engines), so
        // the modules may add none here; the kernel's catalogue below is never empty, and an engines.yaml a module ships later is read above
        com.ash.drishtiplatform.framework.server.engines.EngineCatalogue.load().all().forEach(e -> all.putIfAbsent(e.id(), e));
        assertThat(all).as("the engine catalogue (the kernel's, and the modules' engines.yaml)").isNotEmpty();
        all.values().forEach(e -> out.add(com.ash.drishtiplatform.framework.server.engines.EngineCluster.consoleRow(e, true, true)));
        return out;
    }

    /** The Admin pages an administrator's answer lists (GET /api/v1/me/console {@code admin-pages}), for the console's stand-in server. */
    @Test
    void theRecordedAdminPagesAreTheServers() throws Exception {
        ObjectMapper json = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
        RecordedAnswers rec = RecordedAnswers.under(REPO, "");
        rec.keep("admin-pages.json", json.writeValueAsString(Map.of("admin-pages", ConsoleController.ADMIN_PAGES)));
        rec.assertCurrent();
    }

    /**
     * Every command word of the repository's installation as a server running the distribution answers it: every module on, loaded the
     * packs the distribution names, else the default list (a kernel-only distribution: none) ({@link ConsoleAnswers#commands(com.ash.drishtiplatform.framework.common.resolution.ConfigResolution, Map)}).
     */
    static Map<String, Object> commands(List<String> named, boolean kernelOnly) {
        if (kernelOnly) {
            return ConsoleAnswers.commands(null, Map.of());       // no module, so no pack to list: the kernel's own words are not pack commands
        }
        com.ash.drishtiplatform.framework.common.resolution.ConfigResolution r = com.ash.drishtiplatform.framework.common.resolution.ConfigResolution.repository(REPO);
        Map<String, Map<String, Object>> loaded = new LinkedHashMap<>();
        for (String name : named.isEmpty() ? com.ash.drishtiplatform.framework.packs.distribution.Distributions.defaultPacks(java.nio.file.Path.of(com.ash.drishtiplatform.lake.tck.TestRoots.repo(), "config", "distributions", "kernel.yaml"), com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.source(java.nio.file.Path.of(com.ash.drishtiplatform.lake.tck.TestRoots.repo()))) : named) {
            com.ash.drishtiplatform.framework.common.resolution.PackResolver.Located at = r.packs().packs().get(name);
            if (at != null) {
                loaded.put(name, ConsoleAnswers.read(at.dir().resolve("pack.yaml")));
            }
        }
        return ConsoleAnswers.commands(r, loaded);
    }

    /** The shipped under-construction registry as the console draws it. */
    static List<Map<String, Object>> underConstruction() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (com.ash.drishtiplatform.framework.rachana.UnderConstruction.Item i : com.ash.drishtiplatform.framework.rachana.UnderConstruction.load(REPO.resolve("config/under-construction.yaml")).items()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", i.id());
            m.put("treatment", i.treatment());
            m.put("menus", i.menus() == null ? List.of() : i.menus());
            m.put("help", i.help() == null ? List.of() : i.help());
            out.add(m);
        }
        return out;
    }

    static List<String> lensNames(com.ash.drishtiplatform.framework.common.resolution.ModuleResources.Result resources) {
        TreeSet<String> out = new TreeSet<>();
        resources.all("lenses").forEach(l -> out.add(l.name().replace(".yaml", "")));
        return List.copyOf(out);
    }
}
