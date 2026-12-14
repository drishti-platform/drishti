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

import com.ash.drishtiplatform.lake.tck.TestRoots;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The kernel and the framework hold no BI-product code (i10 W6; the mothership rule: the framework never depends on a module). The BI product is the {@code rupaka}
 * module (repository drishti-rupaka): reports, boards, statements, the designer, BI governance, BI AI, report themes and Python visuals. A source scanner, like
 * {@code CapabilityDependencyGuardTest}: it needs no build output. Four rules, the last a ratchet that only goes down:
 * <ol>
 *   <li>no source, resource or pom of the framework names the module's package or its repository;</li>
 *   <li>the product's packages are gone from the server ({@code bi.report, board, gov, ai, theme, python});</li>
 *   <li>none of the product's classes is a file of the framework, by name;</li>
 *   <li>the BI item store that stays (workspaces, versions, approvals, the shipped-items folder: models and tables are items too) is a named list, {@link #ITEM_STORE_CEILING}
 *       big at most. A class of the {@code bi} package that is not on it fails the build; the list shrinks when the item store is split out of the BI package (i11), never grows.</li>
 * </ol>
 */
@Tag("kernel")
class NoBiProductInKernelGuardTest {

    private static final String MODULE_PACKAGE = "com.ash.drishtiplatform.rupaka";
    private static final List<String> SOURCE_ROOTS = List.of("kernel", "capabilities", "compute", "net", "plugins", "lake", "examples", "testing", "engines");

    /** The product's packages under {@code …server.bi}. */
    private static final Set<String> PRODUCT_PACKAGES = Set.of("report", "board", "gov", "ai", "theme", "python");

    /** The product's classes: a file with one of these names in the framework is the product's code come back. */
    private static final Set<String> PRODUCT_CLASSES = Set.of("BiReportService", "BiReportController", "ReportParser", "BiBoardService", "BoardParser", "BoardConverter", "ReportBoards",
            "BiGovernance", "BiGovController", "BiApprovals", "BiBundles", "BiRenames", "BiController", "ExpectedValueRunner", "LayerDatasetTests", "ImpactAnalyzer",
            "BiAiService", "BiAiCopilot", "BiAiController", "ThemeService", "PythonRuns", "PythonItems", "PythonFrames", "PythonController", "PackBi", "ImportLog",
            "StatementService", "StatementController", "StatementLayout", "BiExporter", "AiNarrator", "BoardAlertSource", "PythonAlertReader", "ReportModelsImpl", "ReportEnvelopes");

    /** The item store's wiring that stays in {@code …server.analytics.items} (ratchet: only ever shorter). */
    private static final Set<String> ITEM_STORE_CEILING = Set.of("BiConfiguration", "BiQueryConfiguration", "BiMetrics", "BiMetricsConfiguration", "DatasetController", "ProductPorts",
            "ProductItemKinds", "ItemServiceAsModelItems", "ItemServiceAsAnalyticsAccess");

    /** The item store itself, in its own capability {@code drishti-cap-items} (package {@code …server.items}; A1 S7): a named list, ratchet: only ever shorter. */
    private static final Set<String> CAP_ITEMS_CEILING = Set.of("ItemService", "ItemAccess", "ItemFolder", "ItemTitles", "ItemProperties", "ItemGovProperties", "ItemReaderView", "ItemHooks",
            "ItemKinds", "ItemRules", "ItemNotifier", "ItemPowers", "YamlErrors");

    private static Path repo() {
        return Path.of(TestRoots.repo());
    }

    private static List<Path> files(String suffix) throws IOException {
        List<Path> out = new ArrayList<>();
        for (String r : SOURCE_ROOTS) {
            Path root = repo().resolve(r);
            if (!Files.isDirectory(root)) {
                continue;
            }
            try (Stream<Path> s = Files.walk(root)) {
                s.filter(p -> p.toString().endsWith(suffix) && !p.toString().contains("/target/") && !p.toString().contains("/node_modules/")).forEach(out::add);
            }
        }
        return out;
    }

    @Test
    void noFileOfTheFrameworkNamesTheModuleOrItsRepository() throws IOException {
        List<String> problems = new ArrayList<>();
        List<Path> all = new ArrayList<>(files(".java"));
        all.addAll(files("pom.xml"));
        all.addAll(files(".yaml"));
        // two named exceptions, both test machinery that names the module by string, never by import: the recorder's I10Adapter loads the module's BI foundation bridge by
        // reflection (the BI foundation cases are report visuals and live with the module), and ArchitectureRulesTest excludes the module's report package from one rule
        Set<String> named = Set.of("I10Adapter.java", "ArchitectureRulesTest.java");
        for (Path f : all) {
            if (f.getFileName().toString().equals("NoBiProductInKernelGuardTest.java") || named.contains(f.getFileName().toString())) {
                continue;
            }
            String text = Files.readString(f, StandardCharsets.UTF_8);
            if (text.contains(MODULE_PACKAGE) || (f.toString().endsWith("pom.xml") && text.contains("drishti-rupaka"))) {
                problems.add(repo().relativize(f).toString());
            }
        }
        assertThat(all).as("the scan sees the framework").hasSizeGreaterThan(500);
        assertThat(problems).as("the framework names the rupaka module: cut it through a port (ProductPorts)").isEmpty();
    }

    @Test
    void theProductsPackagesAreGoneFromTheServer() {
        List<String> found = new ArrayList<>();
        for (String kind : List.of("main", "test")) {
            for (String p : PRODUCT_PACKAGES) {
                for (String home : List.of("kernel/drishti-server/src", "capabilities/drishti-cap-analytics-items/src", "capabilities/drishti-cap-items/src")) {
                    for (String pkg : List.of("items", "analytics/items")) {
                        Path d = repo().resolve(home).resolve(kind).resolve("java/com/ash/drishtiplatform/framework/server").resolve(pkg).resolve(p);
                        if (Files.exists(d)) {
                            found.add(repo().relativize(d).toString());
                        }
                    }
                }
            }
        }
        assertThat(found).as("BI-product packages left in drishti-server").isEmpty();
    }

    @Test
    void noClassOfTheProductIsAFileOfTheFramework() throws IOException {
        List<String> found = new ArrayList<>();
        for (Path f : files(".java")) {
            String n = f.getFileName().toString();
            if (PRODUCT_CLASSES.contains(n.substring(0, n.length() - ".java".length()))) {
                found.add(repo().relativize(f).toString());
            }
        }
        assertThat(found).as("classes of the BI product in the framework").isEmpty();
    }

    @Test
    void theBiPackagesHoldOnlyTheItemStoreOnTheCeilingList() throws IOException {
        String base = "capabilities/drishti-cap-analytics-items/src/main/java/com/ash/drishtiplatform/framework/server/";
        String itemsBase = "capabilities/drishti-cap-items/src/main/java/com/ash/drishtiplatform/framework/server/items";
        List<String> extra = new ArrayList<>();
        for (String dir : List.of(base + "items", base + "analytics/items", itemsBase)) {
            Path bi = repo().resolve(dir);
            if (!Files.isDirectory(bi)) {
                continue;
            }
            try (Stream<Path> s = Files.list(bi)) {
                for (Path f : s.filter(p -> p.toString().endsWith(".java")).toList()) {
                    String n = f.getFileName().toString();
                    Set<String> ceiling = dir.equals(itemsBase) ? CAP_ITEMS_CEILING : ITEM_STORE_CEILING;
                    if (!ceiling.contains(n.substring(0, n.length() - ".java".length()))) {
                        extra.add(n);
                    }
                }
            }
        }
        assertThat(extra).as("a class in the BI packages that is not the item store (the list only shrinks)").isEmpty();
        assertThat(ITEM_STORE_CEILING.size()).as("ratchet: the item store wiring ceiling").isLessThanOrEqualTo(14);
        assertThat(CAP_ITEMS_CEILING.size()).as("ratchet: the item store capability ceiling").isLessThanOrEqualTo(14);
    }
}
