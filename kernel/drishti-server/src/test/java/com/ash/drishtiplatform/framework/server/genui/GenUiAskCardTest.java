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
package com.ash.drishtiplatform.framework.server.genui;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.ash.drishtiplatform.framework.rachana.LibraryProperties;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The prompt card of Ask (design D16, lane GK): every snippet of the card compiles clean at level 1.4 through the server's own check, the examples obey the card,
 * example D is honest about non-additive figures, every code the server can say has a row in the fix guide, the size cap holds and a site's own card is held to the same.
 */
@Tag("kernel")
class GenUiAskCardTest {

    private static Runnable libraries;

    @org.junit.jupiter.api.BeforeAll
    static void offerTheLibrariesUsed() {
        libraries = GenUiTestLibraries.openDefaults();   // the card's examples use only what the framework offers by default: core, ai, ops
    }

    @org.junit.jupiter.api.AfterAll
    static void restoreTheLibraries() {
        libraries.run();
    }

    private static final Principal WHO = new Principal("ask-card", List.of());
    private static final GenUiCatalogue CATALOGUE = new GenUiCatalogue(GenUiSource.live(p -> null));

    private static GenUiCheck checker(List<GenUiData.Table> tables) {
        return GenUiAskCard.checker(tables, CATALOGUE, com.ash.drishtiplatform.framework.rachana.LiveCompiler.of(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.compiler()));
    }

    private static String card() {
        return GenUiAskCard.between(GenUiAskCard.builtIn());
    }

    @Test
    void everySnippetOfTheCardChecksCleanWithNoWarning() {
        List<String> blocks = GenUiAskCard.sutras(card());
        assertThat(blocks).as("the card's four examples").hasSize(4);
        GenUiCheck check = checker(GenUiAskCard.tables());
        for (int i = 0; i < blocks.size(); i++) {
            Map<String, Object> r = check.verify(WHO, blocks.get(i));
            assertThat(r.get("problems")).as("example " + (char) ('A' + i) + ": " + r.get("summary")).isEqualTo(List.of());
            assertThat(r.get("ok")).isEqualTo(true);
        }
    }

    @Test
    void everyBuiltInExampleNamesOnlyTheDefaultBundledLibraries() {
        assertThat(LibraryProperties.FRAMEWORK_LIBRARIES).containsExactly("core", "ai", "ops");
        for (String b : GenUiAskCard.sutras(card())) {
            Matcher m = Pattern.compile("(?m)^libraries:\\s*\\[(.*)]").matcher(b);
            assertThat(m.find()).isTrue();
            for (String lib : m.group(1).split(",")) {
                assertThat(LibraryProperties.FRAMEWORK_LIBRARIES).contains(lib.trim().split("@")[0]);
            }
            assertThat(b).doesNotContain("finance");
        }
    }

    @Test
    void aCardWithNoBlockFails() {
        assertThat(GenUiAskCard.validate("Just words, no example.", checker(GenUiAskCard.tables()))).anyMatch(w -> w.contains("no yaml sutra block"));
    }

    @Test
    void theExamplesObeyTheCard() {
        assertThat(GenUiAskCard.validate(card(), checker(GenUiAskCard.tables()))).isEmpty();
        String rows = card().replaceFirst("limit_use: \\{ table: limit_use \\}", "limit_use: { rows: [] }");
        assertThat(GenUiAskCard.validate(rows, checker(GenUiAskCard.tables()))).anyMatch(w -> w.contains("a data entry other than"));
        String noQuestion = card().replace("Answers the question: show me the limits.", "Show me the limits.");
        assertThat(GenUiAskCard.validate(noQuestion, checker(GenUiAskCard.tables()))).anyMatch(w -> w.contains("Answers the question"));
        String hand = card().replace("  - use: core/data-table@1\n    with:\n      title: Limit use", "  - kind: table\n    title: Limit use");
        assertThat(GenUiAskCard.validate(hand, checker(GenUiAskCard.tables()))).isNotEmpty();
    }

    @Test
    void exampleDIsHonestAboutNonAdditiveFigures() {
        String d = GenUiAskCard.sutras(card()).get(3);
        List<GenUiData.Table> risky = new ArrayList<>();
        for (GenUiData.Table t : GenUiAskCard.tables()) {
            risky.add(t.name().equals("exposure_by_cpty") ? new GenUiData.Table(t.name(), t.title(), "", null, false, true, "risk", true,
                    t.columns().stream().map(c -> c.name().equals("EXPOSURE_USD") ? new GenUiData.Col(c.name(), c.type(), null, null, false, false) : c).toList()) : t);
        }
        Map<String, Object> bad = checker(risky).verify(WHO, d);
        assertThat(bad.get("ok")).isEqualTo(false);
        assertThat(codes(bad)).contains("RGK-114");
        List<GenUiData.Table> additive = new ArrayList<>(risky);
        additive.replaceAll(t -> t.name().equals("exposure_by_cpty") ? new GenUiData.Table(t.name(), t.title(), "", null, false, true, "risk", true,
                t.columns().stream().map(c -> c.name().equals("EXPOSURE_USD") ? new GenUiData.Col(c.name(), c.type(), null, null, false, true) : c).toList()) : t);
        assertThat(checker(additive).verify(WHO, d).get("ok")).isEqualTo(true);
    }

    @Test
    void everyServerCodeHasAFixRowAndEveryRowCodeIsReal() throws Exception {
        Set<String> server = new TreeSet<>();
        Path dir = Path.of(System.getProperty("lake.module.root")).resolve("src/main/java/com/ash/drishtiplatform/framework/server/genui");
        for (String f : List.of("GenUiRules.java", "GenUiCheck.java", "GenUiBoardController.java", "GenUiAsk.java", "GenUiHostRules.java", "GenUiLinkRules.java")) {
            Matcher m = Pattern.compile("RGK-\\d{3}").matcher(Files.readString(dir.resolve(f)).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", ""));
            while (m.find()) {
                server.add(m.group());
            }
        }
        assertThat(server).contains("RGK-110", "RGK-114", "RGK-135", "RGK-140", "RGK-171");
        String guide = card().substring(card().indexOf("## 3. Fix guide"), card().indexOf("## 4. Tool protocol"));
        Set<String> rows = new TreeSet<>();
        for (String line : guide.split("\\R")) {
            if (line.startsWith("| `")) {
                Matcher m = Pattern.compile("RGK-\\d{3}").matcher(line.substring(0, line.indexOf('|', 2)));
                while (m.find()) {
                    rows.add(m.group());
                }
            }
        }
        assertThat(rows).as("a server code without a fix row").containsAll(server);
        assertThat(server).as("a fix row for a code the server never says").containsAll(rows);
    }

    @Test
    void theSizeCapHolds() {
        assertThat(card().length()).isLessThanOrEqualTo(GenUiAskCard.MAX_CHARS);
        assertThat(GenUiAskCard.validate(card() + "x".repeat(GenUiAskCard.MAX_CHARS), checker(GenUiAskCard.tables()))).anyMatch(w -> w.contains("at most"));
    }

    @Test
    void anOverrideCardIsHeldToTheSameChecksAndAFailingOneSwitchesAskOff(@TempDir Path dir) throws Exception {
        GenUiCheck check = checker(GenUiAskCard.tables());
        assertThat(GenUiAskCard.load("", check).usable()).isTrue();
        Path good = dir.resolve("good.md");
        Files.writeString(good, GenUiAskCard.BEGIN + "\n" + card().replace("Rules, in order of weight:", "Our rules, in order of weight:") + "\n" + GenUiAskCard.END + "\n");
        GenUiAskCard site = GenUiAskCard.load(good.toString(), check);
        assertThat(site.usable()).as(String.valueOf(site.problem())).isTrue();
        assertThat(site.hash()).isNotEqualTo(GenUiAskCard.load("", check).hash());
        Path bad = dir.resolve("bad.md");
        Files.writeString(bad, card().replace("libraries: [core@1]\ndata:\n  limit_use", "libraries: [core@1]\ndata:\n  no_such: { table: no_such_table }\n  limit_use"));
        GenUiAskCard refused = GenUiAskCard.load(bad.toString(), check);
        assertThat(refused.usable()).isFalse();
        assertThat(refused.problem()).contains("example 1");
        assertThat(refused.text()).isEmpty();
        assertThat(GenUiAskCard.load(dir.resolve("missing.md").toString(), check).problem()).contains("could not be read");
    }

    private static List<String> codes(Map<String, Object> r) {
        List<String> out = new ArrayList<>();
        for (Object p : (List<?>) r.get("problems")) {
            out.add(String.valueOf(((Map<?, ?>) p).get("code")));
        }
        return out;
    }
}
