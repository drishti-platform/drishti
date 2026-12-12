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
package com.ash.drishtiplatform.framework.tables.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.data.TableScope;
import com.ash.drishtiplatform.framework.tables.Problem;
import com.ash.drishtiplatform.framework.tables.TableCodes;
import com.ash.drishtiplatform.framework.tables.def.ModelDef;
import com.ash.drishtiplatform.framework.tables.def.TableDef;
import com.ash.drishtiplatform.framework.tables.yaml.ModelYaml;
import com.ash.drishtiplatform.framework.tables.yaml.TableYaml;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Personal and shared tables in the catalogue (TableScope): {@code personal:} is reserved in the shared catalogue, a shared definition never reads a
 * personal table, and a viewer's catalogue holds the shared tables and their own personal ones only.
 */
@Tag("kernel")
class CatalogueScopeTest {

    @TempDir Path root;

    static TableDef table(String yaml) {
        TableYaml.Result r = TableYaml.read(yaml);
        assertThat(r.table()).as(r.problems().toString()).isNotNull();
        return r.table();
    }

    static final TableDef TRADES = table("""
            rachana: 3
            table: trading.trades
            from: { kind: trade }
            columns:
              DESK: { path: $.DESK, type: string }
              MTM:  { path: $.MTM, type: decimal }
            """);

    static TableDef mine(String name, String column) {
        return table("""
                rachana: 3
                table: %s
                from: { table: trading.trades }
                columns:
                  %s: { expr: "$.MTM * 2", type: decimal }
                """.formatted(name, column));
    }

    @Test
    void aSharedFileNeverTakesAPersonalId() throws Exception {
        Files.createDirectories(root.resolve("trading"));
        Files.writeString(root.resolve("trading/sneaky.table.yaml"), """
                rachana: 3
                table: personal:sales
                from: { kind: trade }
                columns:
                  DESK: { path: $.DESK, type: string }
                """);
        Catalogue c = Catalogue.load(root, ItemStore.NONE);
        assertThat(c.table("personal:sales")).isEmpty();
        assertThat(c.check()).anyMatch(p -> p.isError() && p.code().equals(TableCodes.NAME) && p.message().contains("reserved scheme personal:"));
    }

    @Test
    void aStoredItemNeverTakesAPersonalIdEither() throws Exception {
        ItemStore store = () -> List.of(new ItemStore.StoredItem("x1", "table", "ws", 1, """
                rachana: 3
                table: personal:sales
                from: { kind: trade }
                columns:
                  DESK: { path: $.DESK, type: string }
                """));
        Catalogue c = Catalogue.load(root, store);
        assertThat(c.table("personal:sales")).isEmpty();
        assertThat(c.free("personal:sales", List.of())).isFalse();
    }

    @Test
    void aSharedDefinitionThatReadsAPersonalTableIsRefused() {
        TableDef over = table("""
                rachana: 3
                table: trading.over_mine
                from: { table: personal:sales }
                columns:
                  X: { expr: "1", type: integer }
                """);
        TableDef lookup = table("""
                rachana: 3
                table: trading.looks_up
                from: { kind: trade }
                columns:
                  N: { expr: "related(personal:sales.NAME, on = $.DESK)", type: string }
                """);
        TableDef inLake = table("""
                rachana: 3
                table: trading.in_lake
                from: { lake: personal, table: sales }
                columns:
                  N: { path: $.N, type: string }
                """);
        ModelDef model = ModelYaml.read("""
                rachana: 3
                model: trading-mine
                version: 1.0.0
                tables:
                  t: { table: personal:sales, role: fact }
                measures:
                  N: { expr: "count(t)" }
                """).model();
        Catalogue c = Catalogue.of(List.of(TRADES, over, lookup, inLake), List.of(model));
        assertThat(c.table("trading.over_mine")).isEmpty();
        assertThat(c.table("trading.in_lake")).isEmpty();
        assertThat(c.model(com.ash.drishtiplatform.framework.tables.def.TableName.Ref.parse("trading-mine"))).isEmpty();
        assertThat(c.table("trading.trades")).isPresent();
        List<Problem> ps = c.check();
        assertThat(ps).filteredOn(p -> p.code().equals(TableCodes.REFERENCE) && p.message().contains("reads a personal table")).hasSizeGreaterThanOrEqualTo(3);
    }

    @Test
    void eachViewerSeesTheirOwnPersonalTablesOnly() {
        Catalogue shared = Catalogue.of(List.of(TRADES), List.of());
        Catalogue alice = shared.forViewer(TableScope.personal("alice"), List.of(mine("personal:sales", "ALICE_ONLY")));
        Catalogue bob = shared.forViewer(TableScope.personal("bob"), List.of(mine("personal:sales", "BOB_ONLY")));
        Catalogue carol = shared.forViewer(TableScope.personal("carol"), List.of());

        assertThat(shared.table("personal:sales")).isEmpty();
        assertThat(alice.table("personal:sales")).get().satisfies(t -> assertThat(t.columns()).containsKey("ALICE_ONLY").doesNotContainKey("BOB_ONLY"));
        assertThat(bob.table("personal:sales")).get().satisfies(t -> assertThat(t.columns()).containsKey("BOB_ONLY").doesNotContainKey("ALICE_ONLY"));
        assertThat(carol.table("personal:sales")).isEmpty();
        assertThat(carol.tables()).extracting(TableDef::name).containsExactly("trading.trades");
        // the shared catalogue is unchanged by any viewer's
        assertThat(shared.tables()).extracting(TableDef::name).containsExactly("trading.trades");
        // a personal table over a shared one has its base's columns
        assertThat(alice.effective(com.ash.drishtiplatform.framework.tables.def.TableName.Ref.parse("personal:sales"))).get()
                .satisfies(t -> assertThat(t.columns()).containsKeys("DESK", "MTM", "ALICE_ONLY"));
    }

    @Test
    void theScopeOfAReadIsTheViewersForAPersonalTable() {
        Catalogue shared = Catalogue.of(List.of(TRADES), List.of());
        Catalogue alice = shared.forViewer(TableScope.personal("alice"), List.of(mine("personal:sales", "X")));
        assertThat(shared.scope()).isEqualTo(TableScope.SHARED);
        assertThat(alice.scope()).isEqualTo(TableScope.personal("alice"));
        assertThat(alice.scopeOf("personal:sales")).isEqualTo(TableScope.personal("alice"));
        assertThat(alice.scopeOf("trading.trades")).isEqualTo(TableScope.SHARED);
        assertThat(shared.scopeOf("personal:sales")).isEqualTo(TableScope.SHARED);
        assertThat(alice.personal("personal:sales")).isTrue();
        assertThat(alice.personal("trading.trades")).isFalse();
        assertThat(alice.check()).filteredOn(Problem::isError).isEmpty();
    }

    @Test
    void aPersonalDefinitionMustUseThePersonalIdAndBeDeclaredOnce() {
        Catalogue shared = Catalogue.of(List.of(TRADES), List.of());
        Catalogue alice = shared.forViewer(TableScope.personal("alice"),
                List.of(mine("trading.not_mine", "X"), mine("personal:twice", "A"), mine("personal:twice", "B")));
        assertThat(alice.table("trading.not_mine")).isEmpty();
        assertThat(alice.table("personal:twice")).isEmpty();
        assertThat(alice.check()).anyMatch(p -> p.code().equals(TableCodes.NAME)).anyMatch(p -> p.code().equals(TableCodes.DUPLICATE));
    }
}
