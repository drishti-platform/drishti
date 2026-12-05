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
package com.ash.drishti.banking.var;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.lake.tck.TestRoots;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * i9a step 10 (docs/plans I9A_STEP10_MAP.md in the plans branch; I9A_ANALYSIS.md test T9's guard): a production class names the in-tree
 * book {@code VarBook} only when it is listed here, each with the reason it stays. The list only shrinks: a class not listed that names
 * it fails (a reader takes its figures from the market-risk engine, through {@link EngineVectors}, or from {@link VarPivotLens}), and a
 * listed class that no longer names it fails too, so the list is shortened in the same change. The routes that stay in-tree by owner
 * decision D6 ({@code /shards*}, {@code /partial(s)}, the playground workbooks, {@code /basket/sheet}) are named openly.
 */
@Tag("module")
@Tag("module-banking")
class NoVarBookOutsideEngineTest {

    private static final String BC = "modules/banking/java/banking-compute/src/main/java/com/ash/drishti/banking/compute/var/";
    private static final String BS = "modules/banking/java/banking-service/src/main/java/com/ash/drishti/banking/var/";

    /** The most classes the list may hold (i9a start: 39); lower it as classes leave, never raise it. */
    static final int CEILING = 39;

    /** Every production class allowed to name VarBook, and why it stays in i9a. */
    static final Map<String, String> ALLOWED = allowed();

    private static Map<String, String> allowed() {
        Map<String, String> m = new TreeMap<>();
        String engine = "the in-tree VaR engine itself: the shipped default and the rollback (goes when the in-tree engine is retired)";
        for (String c : List.of("VarBook", "Cells", "CurrencyBook", "CurrencyTotals", "VarHotFile", "VarIntraday", "ScopeResolver")) {
            m.put(BC + c + ".java", engine);
        }
        for (String c : List.of("VarService", "VarLoader", "VarIntake", "VarTier", "VarCurrencies", "VarDate", "VarPvStream", "VarViews",
                "VarSelection", "VarAccess", "VarAttributeGroups", "VarPositions", "VarPartTotals", "VarConfiguration")) {
            m.put(BS + c + ".java", engine);
        }
        String d6 = "D6: stays in-tree in i9a (cluster shards, /shards*, /partial(s))";
        m.put(BC + "ShardAssembly.java", d6);
        for (String c : List.of("VarShards", "VarShardBooks", "VarShardController", "VarShardRows")) {
            m.put(BS + c + ".java", d6);
        }
        m.put(BS + "VarPlayground.java", "D6: the playground workbooks stay in-tree in i9a");
        m.put(BS + "VarBasketCheck.java", "D6: /basket/sheet stays in-tree in i9a");
        String v5 = "V5: parts and dimension codes from the host book until the engine's scope-positions carries the attribute columns";
        for (String c : List.of("VarEngineHeadline", "VarEngineParts", "VarCaptures", "VarPivotCodes", "VarPivotProvider")) {
            m.put(BS + c + ".java", v5);
        }
        m.put(BS + "VarPivotLens.java", "the view's members, codes and node limits are the host book's; its vectors are the engine's on var.route=engine");
        m.put(BS + "VarExplain.java", "two dates' churn told apart by trade id on the host books; its vectors are the engine's on var.route=engine");
        m.put(BS + "VarOfficial.java", "the record's node walk and membership are the host book's; its figures are the engine's on var.route=engine");
        m.put(BS + "EngineVectors.java", "the bridge: the host book's trade ids mapped to the engine's rows (goes with the in-tree engine)");
        m.put(BS + "VarMatrix.java", "GET /matrix: recorded first, not wired in i9a (I9A_ANALYSIS.md section 1.2)");
        m.put(BS + "VarSystemBasketEdit.java", "an administrator's system-basket edit checks members on the date's book: words, no figure");
        return java.util.Collections.unmodifiableMap(m);
    }

    private static final Pattern NAMED = Pattern.compile("\\bVarBook\\b");
    private static final Set<String> SKIPPED = Set.of("target", "node_modules", ".git", "build", "dist");

    /** The checkout's root: the first folder above this module holding mvnw (a worktree inside another checkout reads its own). */
    static Path root() {
        Path p = Path.of(TestRoots.module()).toAbsolutePath();
        for (Path at = p; at != null; at = at.getParent()) {
            if (Files.exists(at.resolve("mvnw")) && Files.isDirectory(at.resolve("modules/banking"))) {
                return at;
            }
        }
        throw new IllegalStateException("no checkout root (mvnw and modules/banking) above " + p);
    }

    /** Every production Java file of the checkout that names VarBook, by its path from the root. */
    static List<String> naming(Path root) throws IOException {
        List<String> out = new ArrayList<>();
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                String n = dir.getFileName() == null ? "" : dir.getFileName().toString();
                return !dir.equals(root) && (SKIPPED.contains(n) || n.startsWith(".")) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path f, BasicFileAttributes attrs) throws IOException {
                String rel = root.relativize(f).toString().replace('\\', '/');
                if (rel.endsWith(".java") && rel.contains("/src/main/java/") && NAMED.matcher(Files.readString(f)).find()) {
                    out.add(rel);
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return out;
    }

    @Test
    void onlyTheListedClassesNameTheInTreeBook() throws IOException {
        Path root = root();
        List<String> named = naming(root);
        List<String> unlisted = named.stream().filter(f -> !ALLOWED.containsKey(f)).sorted().toList();
        List<String> stale = ALLOWED.keySet().stream().filter(f -> !named.contains(f)).sorted().toList();
        System.out.println("step 10: " + named.size() + " production classes name VarBook (" + ALLOWED.size() + " allowed, ceiling " + CEILING + ")");
        assertThat(unlisted).as("production classes naming VarBook that are not on the step-10 list: take the figures from the market-risk "
                + "engine (EngineVectors) or read through VarPivotLens; never add to the list").isEmpty();
        assertThat(stale).as("listed classes that no longer name VarBook: remove them from the list (it only shrinks)").isEmpty();
        assertThat(ALLOWED.size()).as("the step-10 list only shrinks").isLessThanOrEqualTo(CEILING);
    }

    @Test
    void theMrCubeExtrasAndTheReadersWithoutABookStayOff() throws IOException {
        // the readers moved in i9a (lane F): their figures are the engine's on var.route=engine and they never touch the book
        for (String c : List.of("MrCubeExtras", "VarFlightForm", "VarNumberExplainer", "VarWhyPanels", "VarSyntheticHistory")) {
            assertThat(ALLOWED).doesNotContainKey(BS + c + ".java");
            assertThat(NAMED.matcher(Files.readString(root().resolve(BS + c + ".java"))).find()).as(c + " names VarBook").isFalse();
        }
    }
}
