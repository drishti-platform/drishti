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
package com.ash.drishtiplatform.framework.packs;

import com.ash.drishtiplatform.lake.tck.TestRoots;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("kernel")
class PackLoaderTest {

    static final Path PACKS = Path.of(TestRoots.repo(), "config", "packs").toAbsolutePath().normalize();
    /** The retired example packs (finance, logistics…): not shipped, loadable through drishti.packs.extra-dirs. */
    static final Path EXAMPLES = Path.of(TestRoots.repo(), "examples", "packs").toAbsolutePath().normalize();

    @Test
    void theExamplePacksLoadAndContributeProperties() {
        PackLoader l = new PackLoader();
        List<Pack> packs = l.load(EXAMPLES, List.of("finance", "logistics"));
        assertThat(packs).extracting(Pack::name).containsExactly("finance", "logistics");
        Map<String, Object> p = l.properties(packs);
        assertThat(p).containsEntry("drishti.commands.mnemonics.TRD.kind", "trade")
                .containsEntry("drishti.commands.mnemonics.SHP.kind", "shipment")
                .containsEntry("drishti.graph.fields.nettingSet.kind", "netting-set")
                .containsEntry("drishti.security.roles.trader.kinds[0]", "trade")
                .containsEntry("drishti.packs.loaded", "finance,logistics");
        assertThat(p.get("drishti.rachana.pack-dirs[0]").toString()).endsWith("finance/sutras");
        assertThat(p.get("drishti.rachana.pack-dirs[1]").toString()).endsWith("logistics/sutras");
        assertThat(p.get("drishti.sources.plugins.demo.settings.dirs").toString()).contains("finance/samples").contains("logistics/samples");
        assertThat(p.keySet()).anyMatch(k -> k.startsWith("drishti.graph.id-patterns[") && k.endsWith("].kind"));
        // pivot: a kind's search results opt into a Pivot tab; kept as JSON for the search engine to read
        assertThat(p.get("drishti.search.pivot.trade").toString()).startsWith("{\"fields\":[\"book\",").contains("\"rows\":[\"book\"]")
                .contains("\"values\":[{\"field\":\"mtm\",\"agg\":\"sum\"}]");
    }

    @Test
    void theAboutCatalogueSeesEachPackMostSpecificFirstWithItsKindsLineageAndFile(@TempDir Path dir) throws Exception {
        Files.createDirectories(dir.resolve("base").resolve("config"));
        Files.createDirectories(dir.resolve("child"));
        Files.writeString(dir.resolve("base").resolve("pack.yaml"), "pack: base\ntitle: Base pack\nkinds: [thing]\n");
        Files.writeString(dir.resolve("base").resolve("config").resolve("about.yaml"), "about: 1\n");
        Files.writeString(dir.resolve("child").resolve("pack.yaml"), "pack: child\nextends: [base]\nkinds: [other]\n");
        PackLoader l = new PackLoader();
        Map<String, Object> p = l.properties(l.load(dir, List.of("child")));
        assertThat(p).containsEntry("drishti.about.packs[0].name", "child").containsEntry("drishti.about.packs[1].name", "base")
                .containsEntry("drishti.about.packs[1].title", "Base pack").containsEntry("drishti.about.packs[0].kinds[0]", "other")
                .containsEntry("drishti.about.packs[0].lineage[0]", "child").containsEntry("drishti.about.packs[0].lineage[1]", "base")
                .doesNotContainKey("drishti.about.packs[0].file");
        assertThat(p.get("drishti.about.packs[1].file").toString()).endsWith("base/config/about.yaml");
    }

    @Test
    void theOldBiKeyOfAPackManifestIsRefusedWithTheNewName(@TempDir Path dir) throws Exception {
        Files.createDirectories(dir.resolve("a"));
        Files.writeString(dir.resolve("a").resolve("pack.yaml"), "pack: a\nkinds: [thing]\nrupaka:\n  skip: [thing]\n");
        PackLoader l = new PackLoader();
        assertThat(l.load(dir, List.of("a"))).extracting(Pack::name).containsExactly("a");
        Files.writeString(dir.resolve("a").resolve("pack.yaml"), "pack: a\nkinds: [thing]\nbi:\n  skip: [thing]\n");
        assertThatThrownBy(() -> l.load(dir, List.of("a"))).hasMessageContainingAll("a/pack.yaml", "`bi:`", "retired", "`rupaka:`");
    }

    @Test
    void aPivotIsTrueFalseOrAMapping(@TempDir Path dir) throws Exception {
        Files.createDirectories(dir.resolve("a"));
        Files.writeString(dir.resolve("a").resolve("pack.yaml"), "pack: a\nkinds: [thing]\npivot:\n  thing: true\n");
        PackLoader l = new PackLoader();
        assertThat(l.properties(l.load(dir, List.of("a")))).containsEntry("drishti.search.pivot.thing", "true");
        Files.writeString(dir.resolve("a").resolve("pack.yaml"), "pack: a\nkinds: [thing]\npivot:\n  thing: [book]\n");
        assertThatThrownBy(() -> l.properties(l.load(dir, List.of("a")))).hasMessageContaining("pivot of thing is true, false or a mapping");
    }

    @Test
    void aSyntaxErrorInPackYamlSaysWhereAndIsNotRetried(@TempDir Path dir) throws Exception {
        Files.createDirectories(dir.resolve("a"));
        Files.writeString(dir.resolve("a").resolve("pack.yaml"), "pack: a\nkinds: [thing\nmnemonics:\n  TRD: { kind: thing }\n");
        PackLoader l = new PackLoader();
        assertThatThrownBy(() -> l.load(dir, List.of("a"))).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("a/pack.yaml has a syntax error at line ").hasMessageContaining("column ").hasMessageNotContaining(dir.toString())
                .satisfies(e -> assertThat(com.ash.drishtiplatform.tools.concurrent.RetryPolicy.looksPermanent(e.getMessage())).isTrue());   // waiting does not fix it: the file must change
    }

    @Test
    void conflictsAndMissingPacksAreErrors(@TempDir Path dir) throws Exception {
        for (String n : new String[] {"a", "b"}) {
            Files.createDirectories(dir.resolve(n));
            Files.writeString(dir.resolve(n).resolve("pack.yaml"), "pack: " + n + "\nmnemonics:\n  TRD: { kind: " + n + " }\n");
        }
        PackLoader l = new PackLoader();
        assertThatThrownBy(() -> l.properties(l.load(dir, List.of("a", "b")))).hasMessageContaining("both pack 'a' and pack 'b'");
        assertThatThrownBy(() -> l.load(dir, List.of("nope"))).hasMessageContaining("not found");
        assertThatThrownBy(() -> l.load(dir, List.of("../a"))).hasMessageContaining("not found");
    }

    @Test
    void aPackNameInTwoDomainFoldersIsRefusedNamingBothNeverOneOfThem(@TempDir Path dir, @TempDir Path installed) throws Exception {
        write(dir.resolve("sample"), "twin", "kinds: [a]\n");
        write(dir.resolve("economy"), "twin", "kinds: [b]\n");
        write(dir.resolve("sample"), "single", "kinds: [c]\n");
        PackLoader l = new PackLoader();
        assertThatThrownBy(() -> l.load(dir, List.of("twin"))).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("is in two folders").hasMessageContaining(dir.resolve("sample").resolve("twin").toString())
                .hasMessageContaining(dir.resolve("economy").resolve("twin").toString());
        assertThatThrownBy(() -> l.readOne(com.ash.drishtiplatform.framework.common.support.PackFolders.roots(dir), "twin")).hasMessageContaining("neither is read");
        assertThatThrownBy(() -> com.ash.drishtiplatform.framework.common.support.PackFolders.of(dir, "twin")).hasMessageContaining("is in two folders");
        assertThat(com.ash.drishtiplatform.framework.common.support.PackFolders.all(dir)).containsOnlyKeys("single");
        assertThat(com.ash.drishtiplatform.framework.common.support.PackFolders.duplicates(dir)).containsOnlyKeys("twin");
        assertThat(l.load(dir, List.of("single"))).extracting(Pack::name).containsExactly("single");
        // an installed pack before a shipped one of its name: two roots, fine
        write(installed, "single", "kinds: [c]\n");
        List<Path> dirs = new java.util.ArrayList<>(com.ash.drishtiplatform.framework.common.support.PackFolders.roots(installed));
        dirs.addAll(com.ash.drishtiplatform.framework.common.support.PackFolders.roots(dir));
        assertThat(l.readOne(dirs, "single").dir()).isEqualTo(installed.resolve("single").toAbsolutePath());
    }

    @Test
    void requiredPacksLoadFirstAndBringTheirConnectors(@TempDir Path dir) throws Exception {
        write(dir, "core", "kinds: [counterparty]\nconnectors:\n  core-lake:\n    plugin: delta\n    kinds: [counterparty]\n"
                + "    settings: { root: \"${DRISHTI_DELTA_ROOT:${drishti.data.dir}/delta}\", domain: core }\n");
        write(dir, "risk", "requires: [core]\nkinds: [var]\nconnectors:\n  risk-lake: { plugin: delta, settings: { domain: risk } }\n"
                + "  core-lake:\n    plugin: delta\n    kinds: [counterparty]\n"
                + "    settings: { root: \"${DRISHTI_DELTA_ROOT:${drishti.data.dir}/delta}\", domain: core }\nroutes: { var: risk-lake }\n");
        PackLoader l = new PackLoader();
        List<Pack> packs = l.load(dir, List.of("risk"));
        assertThat(packs).extracting(Pack::name).containsExactly("core", "risk");
        var props = l.properties(packs);
        assertThat(props).containsEntry("drishti.sources.connectors.core-lake.plugin", "delta")
                .containsEntry("drishti.sources.connectors.core-lake.kinds[0]", "counterparty")
                .containsEntry("drishti.sources.connectors.core-lake.settings.domain", "core")
                .containsEntry("drishti.sources.connectors.core-lake.settings.root", "${DRISHTI_DELTA_ROOT:${drishti.data.dir}/delta}")
                .containsEntry("drishti.sources.connectors.risk-lake.settings.domain", "risk")
                .containsEntry("drishti.sources.routes.var", "risk-lake")
                .containsEntry("drishti.packs.loaded", "core,risk");
        write(dir, "clash", "connectors:\n  core-lake: { plugin: delta, settings: { domain: other } }\n");
        assertThatThrownBy(() -> l.properties(l.load(dir, List.of("risk", "clash")))).hasMessageContaining("do not inherit from each other");
        write(dir, "a", "requires: [b]\n");
        write(dir, "b", "requires: [a]\n");
        assertThatThrownBy(() -> l.load(dir, List.of("a"))).hasMessageContaining("cycle: a -> b -> a");
        write(dir, "c", "requires: [ghost]\n");
        assertThatThrownBy(() -> l.load(dir, List.of("c"))).hasMessageContaining("required by 'c'");
    }

    private static void write(Path dir, String name, String body) throws Exception {
        java.nio.file.Files.createDirectories(dir.resolve(name));
        java.nio.file.Files.writeString(dir.resolve(name).resolve("pack.yaml"), "pack: " + name + "\nversion: 1.0.0\n" + body);
    }

    @Test
    void aChildInheritsItsParentsAndTheRightmostParentWins(@TempDir Path dir) throws Exception {
        write(dir, "base", "kinds: [curve]\nmnemonics: { CRV: { kind: curve, label: Curve } }\nroles: { viewer: { kinds: [curve] } }\n"
                + "graph: { badges: { curve: \"'base'\" } }\n");
        write(dir, "left", "extends: [base]\nkinds: [trade]\nmnemonics: { TRD: { kind: trade, label: Left trade } }\n"
                + "roles: { trader: { kinds: [trade] } }\ngraph: { badges: { curve: \"'left'\" } }\n");
        write(dir, "right", "extends: [base]\nkinds: [quote]\nmnemonics: { TRD: { kind: trade, label: Right trade } }\n"
                + "roles: { trader: { kinds: [trade, quote] } }\n");
        write(dir, "child", "extends: [left, right]\nkinds: [var]\nroles: { viewer: { kinds: [curve, trade, var] } }\n");
        PackLoader l = new PackLoader();
        List<Pack> packs = l.load(dir, List.of("child"));
        assertThat(packs).extracting(Pack::name).containsExactlyInAnyOrder("base", "left", "right", "child");
        assertThat(PackLoader.lineage(packs).linearisation("child")).containsExactly("child", "right", "left", "base");
        Map<String, Object> p = l.properties(packs);
        assertThat(p).containsEntry("drishti.commands.mnemonics.TRD.label", "Right trade")            // rightmost parent wins
                .containsEntry("drishti.security.roles.trader.kinds[1]", "quote")
                .containsEntry("drishti.security.roles.viewer.kinds[2]", "var")                        // the child wins over all
                .containsEntry("drishti.graph.badges.curve", "'left'")                                // only left redefines it: left over base
                .containsEntry("drishti.commands.mnemonics.CRV.kind", "curve");                        // inherited untouched
        assertThat(p.values()).anyMatch(v -> v.equals("mnemonic TRD: right overrides left"))
                .anyMatch(v -> v.equals("role viewer: child overrides base"));
    }

    /** A graph field with {@code scope: pack} links from the declaring pack's own kinds only (world-economy's JURISDICTION is no link in gleif). */
    @Test
    void aGraphFieldScopedToItsPackNamesThePacksKinds(@TempDir Path dir) throws Exception {
        write(dir, "world", "kinds: [jurisdiction, party]\ngraph: { fields: { JURISDICTION: { kind: jurisdiction, label: Country, scope: pack },"
                + " PARTY: { kind: party, scope: all } } }\n");
        PackLoader l = new PackLoader();
        Map<String, Object> p = l.properties(l.load(dir, List.of("world")));
        assertThat(p).containsEntry("drishti.graph.fields.JURISDICTION.scoped.world.kind", "jurisdiction")
                .containsEntry("drishti.graph.fields.JURISDICTION.scoped.world.label", "Country")
                .containsEntry("drishti.graph.fields.JURISDICTION.scoped.world.from[0]", "jurisdiction")
                .containsEntry("drishti.graph.fields.JURISDICTION.scoped.world.from[1]", "party");
        assertThat(p).doesNotContainKey("drishti.graph.fields.JURISDICTION.kind").containsEntry("drishti.graph.fields.PARTY.kind", "party");
        assertThat(p.keySet()).noneMatch(k -> k.startsWith("drishti.graph.fields.PARTY.from"));      // all: every kind, as before
        write(dir, "odd", "kinds: [x]\ngraph: { fields: { X: { kind: x, scope: elsewhere } } }\n");
        assertThatThrownBy(() -> l.properties(l.load(dir, List.of("odd")))).hasMessageContaining("scope is pack");
    }

    /** Two packs that do not extend each other use one field name for their own kinds: each keeps its link, beside a global one. */
    @Test
    void unrelatedPacksUseOneFieldNameWithScopePack(@TempDir Path dir) throws Exception {
        write(dir, "exposures", "kinds: [exposure]\ngraph: { fields: { COUNTERPARTY_ID: { kind: exposure, scope: pack } } }\n");
        write(dir, "lending", "kinds: [borrower]\ngraph: { fields: { COUNTERPARTY_ID: { kind: borrower, scope: pack } } }\n");
        write(dir, "climate", "kinds: [party]\ngraph: { fields: { COUNTERPARTY_ID: { kind: party } } }\n");
        PackLoader l = new PackLoader();
        Map<String, Object> p = l.properties(l.load(dir, List.of("exposures", "lending", "climate")));
        assertThat(p).containsEntry("drishti.graph.fields.COUNTERPARTY_ID.scoped.exposures.kind", "exposure")
                .containsEntry("drishti.graph.fields.COUNTERPARTY_ID.scoped.exposures.from[0]", "exposure")
                .containsEntry("drishti.graph.fields.COUNTERPARTY_ID.scoped.lending.kind", "borrower")
                .containsEntry("drishti.graph.fields.COUNTERPARTY_ID.scoped.lending.from[0]", "borrower")
                .containsEntry("drishti.graph.fields.COUNTERPARTY_ID.kind", "party");
    }

    @Test
    void twoGlobalFieldsOfDifferentKindsAreRefusedAndTheMessageNamesScopePack(@TempDir Path dir) throws Exception {
        write(dir, "a", "kinds: [x]\ngraph: { fields: { F: { kind: x } } }\n");
        write(dir, "b", "kinds: [y]\ngraph: { fields: { F: { kind: y, scope: all } } }\n");
        PackLoader l = new PackLoader();
        assertThatThrownBy(() -> l.properties(l.load(dir, List.of("a", "b")))).hasMessageContaining("field F is defined by both")
                .hasMessageContaining("or give the field `scope: pack`");
    }

    @Test
    void unrelatedPacksStillMayNotClashAndKindsAreNeverOverridden(@TempDir Path dir) throws Exception {
        write(dir, "a", "mnemonics: { TRD: { kind: trade } }\n");
        write(dir, "b", "mnemonics: { TRD: { kind: deal } }\n");
        PackLoader l = new PackLoader();
        assertThatThrownBy(() -> l.properties(l.load(dir, List.of("a", "b")))).hasMessageContaining("do not inherit from each other");
        write(dir, "owner", "kinds: [trade]\n");
        write(dir, "thief", "extends: [owner]\nkinds: [trade]\n");
        assertThatThrownBy(() -> l.properties(l.load(dir, List.of("thief")))).hasMessageContaining("kind trade");
    }

    @Test
    void inconsistentOrdersAndCyclesAreRefused(@TempDir Path dir) throws Exception {
        write(dir, "x", "kinds: [x]\n");
        write(dir, "y", "kinds: [y]\n");
        write(dir, "xy", "extends: [x, y]\n");
        write(dir, "yx", "extends: [y, x]\n");
        write(dir, "both", "extends: [xy, yx]\n");
        PackLoader l = new PackLoader();
        assertThatThrownBy(() -> l.properties(l.load(dir, List.of("both")))).hasMessageContaining("inconsistent");
        write(dir, "p", "extends: [q]\n");
        write(dir, "q", "extends: [p]\n");
        assertThatThrownBy(() -> l.load(dir, List.of("p"))).hasMessageContaining("cycle");
    }

    @Test
    void aPackBringsItsIncludedPacksAndANameWithADashIsOff(@TempDir Path dir) throws Exception {
        String[] sources = {"alpha", "beta", "gamma", "ici", "delta", "wss"};
        for (String n : sources) {
            Files.createDirectories(dir.resolve(n));
            Files.writeString(dir.resolve(n).resolve("pack.yaml"), "pack: " + n + "\nkinds: [" + n + "-trade]\n");
        }
        Files.createDirectories(dir.resolve("trading"));
        Files.writeString(dir.resolve("trading").resolve("pack.yaml"),
                "pack: trading\nincludes: [" + String.join(", ", sources) + "]\nkinds: [trade]\n");
        PackLoader l = new PackLoader();
        assertThat(l.load(dir, List.of("trading"))).extracting(Pack::name).hasSize(7).contains("trading", "alpha", "wss");
        assertThat(l.load(dir, List.of("trading", "-wss"))).extracting(Pack::name).hasSize(6).doesNotContain("wss");
        // an include nothing has: reported by name, the others (and the pack itself) still load
        Files.writeString(dir.resolve("trading").resolve("pack.yaml"), "pack: trading\nincludes: [alpha, zz-nowhere]\nkinds: [trade]\n");
        Map<String, String> failed = new java.util.LinkedHashMap<>();
        List<Pack> got = l.loadEach(PackLoader.byFolders(List.of(dir)), List.of("trading"), failed, null);
        assertThat(got).extracting(Pack::name).containsExactlyInAnyOrder("trading", "alpha");
        assertThat(failed).containsKey("zz-nowhere");
    }

    /**
     * The news-and-markets pack's read order of a quote and a headline list, which its connector templates' order sets: the feed's own
     * store, then the live lookup, then the committed snapshot. The feed's row beats the lookup's, and the lookup's beats the snapshot's
     * (docs/guides/WORLD_DATA_GUIDE.md, "Live lookup"; the router's first hit wins: SourceRouterTest).
     */
    @Test
    void theNewsPacksOrderIsTheFeedThenTheLookupThenTheSnapshot() {
        PackLoader l = new PackLoader();
        Path dir = Path.of(TestRoots.repo(), "modules", "news_and_events", "packs").toAbsolutePath().normalize();
        Map<String, Object> p = l.properties(l.load(dir, List.of("news-and-markets")));
        for (String kind : List.of("quote", "news")) {
            assertThat(p).as(kind).containsEntry(PackLoader.DEFAULTS + kind, "news-feed-store,news-lookup,news-store");
        }
        assertThat(p).as("the lookup's cache kinds are never in that chain").containsEntry(PackLoader.DEFAULTS + "lookup-quote", "news-lookup-cache");
    }
}
