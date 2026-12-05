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
package com.ash.drishti.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Guard (R2 gate pre-read, item 4): the kernel names no engine. Nothing under {@code kernel/<module>/src/main} (source and resources) names an
 * engine's id, an engine's output, an engine kind or the engine product's package ({@code com.ash.risk}): a module brings its engines and the
 * kernel hosts any engine through the engine API alone. Examples in comments use neutral names ({@code alpha}).
 *
 * <p>{@link #KNOWN} lists the violations that stand today, each with its reason; the test fails on a new one and on a stale entry, so the list
 * only shrinks. Settings keys of the form {@code drishti.var.*} / {@code drishti.ccr.*} are a separate, larger class (the module-owned keys
 * move under {@code drishti.module.<id>.}) and are not scanned here.
 */
@Tag("module")
@Tag("module-banking")
class KernelNamesNoEngineTest {

    /** The engine ids, the engine product's package, engine kind names and the outputs the host asks of the engines. */
    static final Pattern ENGINE_NAMES = Pattern.compile(
            "com\\.ash\\.risk|(?<![A-Za-z0-9_-])(?:frtb-sa|simm|market-risk|ccr|mr-cube|market-risk-engine|engine:var|var-engine"
                    + "|scope-var|scope-scenarios|node-var(?:-horizon)?|node-pvar(?:-components)?|scope-contributions|scope-backtest|scope-path"
                    + "|scope-pmatrix|scope-pcomponents|scope-index|part-nodes|official-statistics|official-history|official-backtest"
                    + "|lens-es-confidence|lens-confidence|backtest-days|scope-words|scope-positions|scope-position-values|scope-nodes|scope-limits)"
                    + "(?![A-Za-z0-9_-])");

    /** File (below the repository root) to the reason it still names an engine. */
    static final java.util.Map<String, String> KNOWN = java.util.Map.of(
            "kernel/drishti-server/src/main/java/com/ash/drishti/server/cli/CliLauncher.java",
            "the command line's offline defaults name the exposure engine's settings and its data/ccr/hot folder; the module should bring its CLI defaults (i9)",
            "kernel/drishti-server/src/main/java/com/ash/drishti/server/genui/GenUiConfiguration.java",
            "the GenUI default for drishti.genui.risk-packs names the banking module's packs (market-risk, counterparty-risk); the module should declare which packs carry risk figures (i9)",
            "kernel/drishti-server/src/main/resources/application.yaml",
            "the same default of drishti.genui.risk-packs (market-risk, counterparty-risk); moves with it to the module (i9)",
            "kernel/drishti-server/src/main/java/com/ash/drishti/server/profile/DemoAccounts.java",
            "the demo risk account is granted the banking module's packs by name (market-risk, counterparty-risk); the module should declare its demo accounts (i9)",
            "kernel/drishti-server/src/main/resources/capacity/planner.yaml",
            "the sizing planner sizes the exposure engine's settings and its ccr/hot folder; the module should bring its sizing lines (i9)",
            "kernel/drishti-server/src/main/resources/capacity/template/xl/worksheets/sheet1.xml",
            "the sizing workbook generated from capacity/planner.yaml (same reason, i9)",
            "kernel/drishti-server/src/main/resources/capacity/template/xl/worksheets/sheet2.xml",
            "the sizing workbook generated from capacity/planner.yaml (same reason, i9)",
            "kernel/drishti-server/src/main/resources/capacity/template/xl/worksheets/sheet4.xml",
            "the sizing workbook generated from capacity/planner.yaml (same reason, i9)");

    private static final Set<String> TEXT = Set.of(".java", ".yaml", ".yml", ".json", ".properties", ".xml", ".md", ".txt", ".py", ".js", ".html");

    @Test
    void theKernelNamesNoEngine() throws IOException {
        List<String> found = new ArrayList<>();
        scan(RepositoryFiles.root(), found);
        List<String> unknown = new ArrayList<>(found);
        unknown.removeIf(f -> KNOWN.containsKey(f.substring(0, f.indexOf(" names "))));
        assertThat(unknown).as("kernel files naming an engine: use a neutral name, or move the code to the module").isEmpty();
        for (String known : KNOWN.keySet()) {
            assertThat(found).as("stale entry " + known + ": it no longer names an engine; delete it from KNOWN").anyMatch(f -> f.startsWith(known + " "));
        }
    }

    static void scan(Path root, List<String> out) throws IOException {
        for (Path p : RepositoryFiles.withSuffixes(TEXT)) {
            String rel = root.relativize(p).toString().replace('\\', '/');
            if (!rel.startsWith("kernel/") || !rel.contains("/src/main/")) {
                continue;
            }
            var m = ENGINE_NAMES.matcher(Files.readString(p));
            if (m.find()) {
                out.add(rel + " names " + m.group());
            }
        }
    }

    @Test
    void theNamesAreFoundWhereTheyAre() {
        assertThat(ENGINE_NAMES.matcher("import com.ash.risk.var.Book;").find()).isTrue();
        assertThat(ENGINE_NAMES.matcher("engines/frtb-sa.yaml").find()).isTrue();
        assertThat(ENGINE_NAMES.matcher("asks the output \"scope-path\"").find()).isTrue();
        assertThat(ENGINE_NAMES.matcher("{@code engine:alpha} and node-var-x").find()).isFalse();
        assertThat(ENGINE_NAMES.matcher("com.ash.drishti.risky").find()).isFalse();
    }
}
