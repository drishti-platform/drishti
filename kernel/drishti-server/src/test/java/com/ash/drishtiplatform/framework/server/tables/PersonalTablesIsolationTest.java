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
package com.ash.drishtiplatform.framework.server.tables;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.analytics.preview.PivotProvider;
import com.ash.drishtiplatform.api.analytics.preview.Viewer;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.data.TableScope;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.engines.analytics.sql.TabularSource;
import com.ash.drishtiplatform.framework.engine.ViewerContext;
import com.ash.drishtiplatform.framework.server.genui.GenUiData;
import com.ash.drishtiplatform.framework.server.genui.GenUiTables;
import com.ash.drishtiplatform.framework.server.pivot.TableSources;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.tables.catalog.PersonalTables;
import com.ash.drishtiplatform.framework.tables.def.TableDef;
import com.ash.drishtiplatform.framework.tables.read.TableReads;
import com.ash.drishtiplatform.framework.tables.yaml.TableYaml;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Two-user guard of personal tables (TableScope; cross-user leaks are P1): alice's {@code personal:sales} is never visible to, read by, or kept for
 * bob or carol, through the catalogue, a read (query), the pivot's open and its caches, the editors' list, the GenUI Offer of tables and its
 * search; bob's own {@code personal:sales} is his, never alice's, though the id is the same. Run also from two threads at once. A shared table that
 * reads a personal one is refused at load, so no shared model or table query reaches anyone's personal table.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.rachana.hot-reload=false",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.security.roles.plain.kinds[0]=trade", "drishti.genui.enabled=true",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db"})
class PersonalTablesIsolationTest {

    static final Path ROOT;

    static {
        try {
            ROOT = Files.createTempDirectory("drishti-personal-tables-test");
            Files.createDirectories(ROOT.resolve("trading"));
            Files.writeString(ROOT.resolve("trading/trade_marks.table.yaml"), """
                    rachana: 3
                    table: trading.trade_marks
                    from: { kind: trade }
                    columns:
                      PRODUCT: { path: $.productType, type: string }
                      MTM:     { path: $.mtm, type: decimal }
                    """);
            Files.writeString(ROOT.resolve("trading/over_personal.table.yaml"), """
                    rachana: 3
                    table: trading.over_personal
                    from: { table: personal:sales }
                    columns:
                      X: { expr: "1", type: integer }
                    """);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @AfterAll
    static void clean() throws java.io.IOException {
        try (java.util.stream.Stream<Path> walk = Files.walk(ROOT)) {
            for (Path f : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(f);
            }
        }
    }

    @DynamicPropertySource
    static void tables(DynamicPropertyRegistry r) {
        r.add("drishti.tables.root", ROOT::toString);
    }

    static TableDef personal(String column) {
        return TableYaml.read("""
                rachana: 3
                table: personal:sales
                from: { table: trading.trade_marks }
                columns:
                  %s: { expr: "$.PRODUCT", type: string }
                """.formatted(column)).table();
    }

    /** Alice and bob each have a personal:sales of their own (different columns); carol has none. */
    @TestConfiguration
    static class Personal {
        @Bean
        @org.springframework.context.annotation.Primary          // the server's own DeclaredTables is a PersonalTables too: this test's fixed people win
        PersonalTables personalTables() {
            return owner -> switch (owner) {
                case "alice" -> List.of(personal("ALICE_ONLY"));
                case "bob" -> List.of(personal("BOB_ONLY"));
                default -> List.of();
            };
        }
    }

    @Autowired TablesService tables;
    @Autowired Entitlements entitlements;
    @Autowired TableSources pivotTables;
    @Autowired EditorService editors;
    @Autowired GenUiData genUiData;
    @Autowired GenUiTables genUiTables;

    static Principal person(String user, String... roles) {
        return new Principal(user, roles.length == 0 ? List.of("plain") : List.of(roles));
    }

    ViewerContext viewer(String user) {
        return entitlements.viewer(person(user));
    }

    @Test
    void theCatalogueIsPerViewer() {
        assertThat(tables.catalogue().table("personal:sales")).as("the shared catalogue holds no personal table").isEmpty();
        assertThat(tables.visible(viewer("alice"))).containsKey("personal:sales").containsKey("trading.trade_marks");
        assertThat(tables.visible(viewer("carol"))).doesNotContainKey("personal:sales").containsKey("trading.trade_marks");
        assertThat(columnsOf(tables.visibleTables(viewer("alice")))).contains("ALICE_ONLY").doesNotContain("BOB_ONLY");
        assertThat(columnsOf(tables.visibleTables(viewer("bob")))).contains("BOB_ONLY").doesNotContain("ALICE_ONLY");
        assertThat(tables.scope(viewer("alice"), "personal:sales")).isEqualTo(TableScope.personal("alice"));
        assertThat(tables.scope(viewer("alice"), "trading.trade_marks")).isEqualTo(TableScope.SHARED);
    }

    @Test
    void aSharedTableOverAPersonalOneIsRefusedAtLoad() {
        assertThat(tables.catalogue().table("trading.over_personal")).isEmpty();
        assertThat(tables.catalogue(viewer("alice")).table("trading.over_personal")).isEmpty();
        assertThat(tables.problems()).anyMatch(p -> p.isError() && p.message().contains("reads a personal table"));
    }

    @Test
    void aReadIsTheReadersOwnTableOrUnknown() {
        ViewerContext alice = viewer("alice");
        ViewerContext bob = viewer("bob");
        ViewerContext carol = viewer("carol");
        assertThat(tables.read(tables.reads(alice), alice, "personal:sales", null, null, null).columns()).contains("ALICE_ONLY").doesNotContain("BOB_ONLY");
        assertThat(tables.read(tables.reads(bob), bob, "personal:sales", null, null, null).columns()).contains("BOB_ONLY").doesNotContain("ALICE_ONLY");
        assertThatThrownBy(() -> tables.read(tables.reads(carol), carol, "personal:sales", null, null, null))
                .isInstanceOfSatisfying(DrishtiException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.TABLE_NOT_FOUND));
        // reads made for alice never serve bob, even if a caller mixes them up
        TableReads alicesReads = tables.reads(alice);
        assertThatThrownBy(() -> tables.read(alicesReads, bob, "trading.trade_marks", null, null, null)).isInstanceOf(DrishtiException.class);
    }

    @Test
    void thePivotOpensAndKeepsEachPersonsOwnTable() {
        Viewer alice = new Viewer("alice", person("alice"));
        Viewer bob = new Viewer("bob", person("bob"));
        Viewer carol = new Viewer("carol", person("carol"));
        assertThat(pivotTables.sources(alice)).containsKey("table:personal:sales");
        assertThat(pivotTables.sources(carol)).doesNotContainKey("table:personal:sales");
        TabularSource a = pivotTables.open(alice, "table:personal:sales", null);
        TabularSource b = pivotTables.open(bob, "table:personal:sales", null);
        TabularSource a2 = pivotTables.open(alice, "table:personal:sales", null);          // a second open may come from the per-view cache
        assertThat(fields(a)).contains("ALICE_ONLY").doesNotContain("BOB_ONLY");
        assertThat(fields(a2)).contains("ALICE_ONLY").doesNotContain("BOB_ONLY");
        assertThat(fields(b)).contains("BOB_ONLY").doesNotContain("ALICE_ONLY");
        // the version keys the staged rows, the opened cache and the engine's partial states: each person's own
        assertThat(a.version()).startsWith(TableScope.personal("alice").key());
        assertThat(b.version()).startsWith(TableScope.personal("bob").key());
        assertThat(a.version()).isNotEqualTo(b.version());
        assertThatThrownBy(() -> pivotTables.open(carol, "table:personal:sales", null)).isInstanceOf(DrishtiException.class);
        // the shared table's version names its scope too
        assertThat(pivotTables.open(carol, "table:trading.trade_marks", null).version()).startsWith("shared|");
    }

    @Test
    void theEditorsListThePersonsOwnTablesOnlyEvenForAnAdministrator() {
        List<String> alices = names(editors.objects(person("alice", "*")));
        List<String> carols = names(editors.objects(person("carol", "*")));
        assertThat(alices).contains("personal:sales", "trading.trade_marks");
        assertThat(carols).doesNotContain("personal:sales").contains("trading.trade_marks");
    }

    @Test
    void theGenUiOfferAndItsSearchHoldThePersonsOwnTablesOnly() {
        assertThat(genUiData.tables(person("alice"))).extracting(GenUiData.Table::name).contains("personal:sales");
        assertThat(genUiData.tables(person("carol"))).extracting(GenUiData.Table::name).doesNotContain("personal:sales");
        assertThat(genUiData.tables(person("bob"))).filteredOn(t -> t.name().equals("personal:sales")).singleElement()
                .satisfies(t -> assertThat(t.columns()).extracting(c -> c.name()).contains("BOB_ONLY").doesNotContain("ALICE_ONLY"));
        assertThat(tableNames(genUiTables.list(person("carol"), "sales", null, null))).doesNotContain("personal:sales");
        assertThat(tableNames(genUiTables.list(person("alice"), "sales", null, null))).contains("personal:sales");
        assertThat(genUiTables.one(person("carol"), "personal:sales")).isEmpty();
    }

    @Test
    void twoPeopleAtOnceEachGetTheirOwn() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<Boolean>> runs = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                String user = i % 2 == 0 ? "alice" : "bob";
                String mine = user.equals("alice") ? "ALICE_ONLY" : "BOB_ONLY";
                String theirs = user.equals("alice") ? "BOB_ONLY" : "ALICE_ONLY";
                runs.add(pool.submit(() -> {
                    ViewerContext who = viewer(user);
                    List<String> read = tables.read(tables.reads(who), who, "personal:sales", null, null, null).columns();
                    List<String> opened = fields(pivotTables.open(new Viewer(user, person(user)), "table:personal:sales", null));
                    List<String> offered = columnsOf(tables.visibleTables(who));
                    return read.contains(mine) && !read.contains(theirs) && opened.contains(mine) && !opened.contains(theirs)
                            && offered.contains(mine) && !offered.contains(theirs);
                }));
            }
            for (Future<Boolean> f : runs) {
                assertThat(f.get()).isTrue();
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private static List<String> columnsOf(List<TablesService.Visible> visible) {
        return visible.stream().filter(v -> v.def().name().equals("personal:sales")).flatMap(v -> v.def().columns().keySet().stream()).toList();
    }

    private static List<String> fields(TabularSource s) {
        return s.fields().stream().map(PivotProvider.Field::name).toList();
    }

    @SuppressWarnings("unchecked")
    private static List<String> names(Map<String, Object> objects) {
        return ((List<Map<String, Object>>) objects.get("tables")).stream().map(o -> String.valueOf(o.get("name"))).toList();
    }

    @SuppressWarnings("unchecked")
    private static List<String> tableNames(Map<String, Object> list) {
        return ((List<Map<String, Object>>) list.get("tables")).stream().map(o -> String.valueOf(o.get("name"))).toList();
    }
}
