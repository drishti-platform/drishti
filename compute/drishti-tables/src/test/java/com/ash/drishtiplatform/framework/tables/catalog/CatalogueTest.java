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

import com.ash.drishtiplatform.framework.tables.Problem;
import com.ash.drishtiplatform.framework.tables.TableCodes;
import com.ash.drishtiplatform.framework.tables.def.TableName;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The catalogue: files by domain folder, stored items (Q16), an old name refused naming the current one, models checked against their tables, cycles, lineage. */
@Tag("kernel")
class CatalogueTest {

    @TempDir Path root;

    static final String TRADES = """
            rachana: 3
            table: trading.trades
            from: { kind: trade }
            keys: [TRADE_ID]
            columns:
              TRADE_ID: { path: $.TRADE_ID, type: string }
              DESK:     { path: $.DESK, type: string }
              STATUS:   { path: $.TRADE_STATUS, type: string }
              MTM:      { path: $.MTM, type: decimal }
              DESK_NAME: { expr: "related(core.desks.NAME, on = $.DESK)", type: string }
            """;
    static final String DESKS = """
            rachana: 3
            table: core.desks
            from: { kind: desk }
            columns:
              NAME:   { path: $.NAME, type: string }
              REGION: { path: $.REGION, type: string }
            """;
    static final String OPEN = """
            rachana: 3
            table: trading.open_trades
            from: { table: trading.trades }
            filter: "$.STATUS != 'MATURED' && $.STATUS != null"
            columns:
              MTM_M: { expr: "$.MTM / 1000000", type: decimal }
            """;
    static final String MODEL = """
            rachana: 3
            model: trading-risk
            version: 1.0.0
            tables:
              trades: { table: trading.trades@^1, role: fact }
              open:   { table: trading.open_trades, role: fact }
              desks:  { table: core.desks, role: dimension }
            relationships:
              - { from: trades.DESK, to: desks.id }
              - { from: open.DESK, to: desks.id }
            measures:
              MTM:      { expr: "sum(trades.MTM)", format: signed0 }
              Open MTM: { expr: "sum(open.MTM)" }
              Open M:   { expr: "sum(open.MTM_M)" }
              Share:    { expr: "share_of(measure('MTM'), over = ALL)" }
              Trades:   { expr: "count(trades)" }
            hierarchies:
              Desk: [desks.REGION, desks.NAME]
            security:
              rows:
                desks:
                  - { role: desk-head, where: "desks.NAME in user.desks" }
            """;

    void write(String rel, String text) throws Exception {
        Path f = root.resolve(rel);
        Files.createDirectories(f.getParent());
        Files.writeString(f, text);
    }

    Catalogue sample() throws Exception {
        write("trading/trades.table.yaml", TRADES);
        write("core/desks.table.yaml", DESKS);
        write("trading/open_trades.table.yaml", OPEN);
        write("trading/trading-risk.model.yaml", MODEL);
        return Catalogue.load(root, ItemStore.NONE);
    }

    static List<String> errors(List<Problem> ps) {
        return ps.stream().filter(Problem::isError).map(Problem::line).toList();
    }

    @Test
    void readsFilesByDomainAndChecksEverything() throws Exception {
        Catalogue c = sample();
        assertThat(c.tables()).extracting(t -> t.name()).containsExactly("core.desks", "trading.open_trades", "trading.trades");
        assertThat(c.models()).extracting(m -> m.name()).containsExactly("trading-risk");
        assertThat(errors(c.check())).isEmpty();
    }

    @Test
    void aModulesTablesNeedNoDomainFolderButASitesFileInTheWrongOneIsStillSaid() throws Exception {
        write("aml/trades.table.yaml", TRADES);                                          // a module's: tables/<module>/, named trading.trades
        write("banking/desks.table.yaml", DESKS);                                        // a site's, filed under the wrong domain
        java.util.Map<String, Path> files = java.util.Map.of("aml/trades.table.yaml", root.resolve("aml/trades.table.yaml"),
                "banking/desks.table.yaml", root.resolve("banking/desks.table.yaml"));

        Catalogue c = Catalogue.load(files, ItemStore.NONE, d -> true, java.util.Set.of("aml/trades.table.yaml"));

        assertThat(errors(c.check())).singleElement().asString().contains("DRS-9601", "folder 'banking'", "domain 'core'");
    }

    @Test
    void anOldNameIsRefusedNamingTheCurrentOne() throws Exception {
        write("banking/trading_risk_trades.table.yaml", TRADES.replace("trading.trades", "banking.trading_risk_trades"));
        Catalogue c = Catalogue.load(root, ItemStore.NONE);
        assertThat(c.table("trading-risk-trades")).as("an old name is never resolved").isEmpty();
        assertThat(c.retiredTo("trading-risk-trades")).isEqualTo("banking.trading_risk_trades");
        assertThat(c.retiredTo("banking.trading_risk_trades")).isNull();
        assertThat(c.retiredNote("trading-risk-trades")).contains("'trading-risk-trades' is retired: use 'banking.trading_risk_trades'");
        assertThat(c.table(TableName.Ref.parse("trading.trades@^2"))).isEmpty();
    }

    @Test
    void aTableOverATableHasItsBasesColumnsAndRules() throws Exception {
        Catalogue c = sample();
        assertThat(c.effective(TableName.Ref.parse("trading.open_trades")).orElseThrow().columns().keySet())
                .containsExactly("TRADE_ID", "DESK", "STATUS", "MTM", "DESK_NAME", "MTM_M");
    }

    @Test
    void aModelOrTableNamedTwiceAcrossDomainFoldersIsRefusedNeverOneOfThem() throws Exception {
        sample();
        write("banking/trading-risk.model.yaml", MODEL.replace("security:\n  rows:\n    desks:\n      - { role: desk-head, where: \"desks.NAME in user.desks\" }\n", ""));
        write("other/desks.table.yaml", DESKS);
        write("third/desks.table.yaml", DESKS);
        Catalogue c = Catalogue.load(root, ItemStore.NONE);
        assertThat(c.model(TableName.Ref.parse("trading-risk"))).isEmpty();             // not the first, not the last: neither
        assertThat(c.table("core.desks")).isEmpty();
        assertThat(c.models()).noneMatch(m -> m.name().equals("trading-risk"));
        List<Problem> ps = c.check();
        assertThat(ps).anyMatch(p -> p.isError() && p.code().equals(TableCodes.DUPLICATE) && p.message().contains("banking/trading-risk.model.yaml")
                && p.message().contains("trading/trading-risk.model.yaml") && p.message().contains("neither is read"));
        assertThat(ps).anyMatch(p -> p.isError() && p.code().equals(TableCodes.DUPLICATE) && p.message().contains("core/desks.table.yaml")
                && p.message().contains("other/desks.table.yaml") && p.message().contains("third/desks.table.yaml"));
        assertThat(c.table("trading.trades")).isPresent();                              // a name held once still reads
    }

    @Test
    void findsDuplicatesWrongReferencesAndCycles() throws Exception {
        sample();
        write("trading/again.table.yaml", TRADES.replace("was: trading-risk-trades\n", ""));
        write("trading/a.table.yaml", "rachana: 3\ntable: trading.a\nfrom: { table: trading.b }\ncolumns: { X: $.X }\n");
        write("trading/b.table.yaml", "rachana: 3\ntable: trading.b\nfrom: { table: trading.a }\ncolumns: { X: $.X }\n");
        write("trading/bad.model.yaml", MODEL.replace("model: trading-risk", "model: bad").replace("sum(open.MTM_M)", "sum(open.NOPE)")
                .replace("trades.DESK, to: desks.id", "trades.DESK, to: desks.NOPE").replace("sum(trades.MTM)", "sum($.LEGS[*].MTM)"));
        write("trading/lookup.table.yaml", "rachana: 3\ntable: trading.lookup\nfrom: { kind: k }\ncolumns:\n  N: { expr: \"related(core.nope.NAME, on = $.K)\" }\n");
        write("misplaced.table.yaml", DESKS.replace("core.desks", "core.other"));
        Catalogue c = Catalogue.load(root, ItemStore.NONE);
        List<Problem> ps = c.check();
        assertThat(ps).anyMatch(p -> p.code().equals(TableCodes.DUPLICATE) && p.message().contains("trading.trades"));
        assertThat(ps).anyMatch(p -> p.code().equals(TableCodes.CYCLE));
        assertThat(ps).anyMatch(p -> p.code().equals(TableCodes.UNKNOWN_NAME) && p.message().contains("open.NOPE"));
        assertThat(ps).anyMatch(p -> p.code().equals(TableCodes.RELATIONSHIP) && p.message().contains("desks.NOPE"));
        assertThat(ps).anyMatch(p -> p.code().equals(TableCodes.SCOPE) && p.message().contains("of the source"));
        assertThat(ps).anyMatch(p -> p.code().equals(TableCodes.REFERENCE) && p.message().contains("core.nope"));
        assertThat(ps).anyMatch(p -> p.code().equals(TableCodes.NAME) && "misplaced.table.yaml".equals(p.source()));
    }

    @Test
    void storedItemsJoinTheFiles() throws Exception {
        sample();
        ItemStore store = () -> List.of(new ItemStore.StoredItem("t-9", ItemStore.StoredItem.TABLE, "risk", 3,
                "rachana: 3\ntable: risk.limits\nfrom: { kind: limit }\ncolumns: { LIMIT: { path: $.LIMIT, type: decimal } }\n"));
        Catalogue c = Catalogue.load(root, store);
        assertThat(c.table("risk.limits")).isPresent();
        assertThat(errors(c.check())).isEmpty();
    }

    @Test
    void lineageSaysWhoUsesATable() throws Exception {
        Catalogue c = sample();
        Lineage l = new Lineage(c);
        l.register(name -> name.equals("trading-risk") ? List.of(new Lineage.Use("report", "desk-wall", "asks MTM by desk")) : List.of());
        assertThat(l.of("trading.trades")).extracting(Lineage.Use::kind, Lineage.Use::name)
                .contains(org.assertj.core.groups.Tuple.tuple("model", "trading-risk"), org.assertj.core.groups.Tuple.tuple("table", "trading.open_trades"));
        assertThat(l.of("core.desks")).anyMatch(u -> u.how().contains("looks up NAME"));
        assertThat(l.of("trading-risk")).extracting(Lineage.Use::kind).containsExactly("report");
        assertThat(c.reads(c.models().get(0))).containsEntry("trades", "trading.trades").containsEntry("desks", "core.desks");
    }
}
