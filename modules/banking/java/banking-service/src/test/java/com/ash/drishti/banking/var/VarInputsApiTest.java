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

import com.ash.lake.tck.TestRoots;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishti.banking.compute.var.VarBook;
import com.ash.drishti.server.PinnedBusinessDate;
import com.ash.drishti.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Inputs in any form and any grain (VAR_GUIDE.md section 15.13). Every PV record says what it is ({@code VALUE_TYPE}, {@code GRAIN}, its
 * id, {@code CURRENCY}, {@code SOURCE_SYSTEM}). The same trades sent per trade on one date and as their positions on another give the
 * same node VaR and ES (P&amp;L vectors and scenario PVs, all four form and grain combinations across the two dates, a system switching
 * grain between them); a supplied position answers for itself, a trade of it degrades with words; a system sending two grains on one date,
 * or a supplied position covering a trade also sent on its own, refuses the date ({@code DRS-5210}); a record without its fields or
 * contradicting itself ({@code DRS-5208}) or its system's pin ({@code DRS-5209}) is refused and listed while the rest loads; an
 * intraday update in another form or grain than the system's morning run is refused and listed.
 */
@Tag("module")
@Tag("module-banking")
@SpringBootTest(properties = {"drishti.sources.connectors-dir=${drishti.test.dir}/connectors/var-inputs-api", "drishti.rachana.hot-reload=false", "drishti.packs.enabled=finance",
        "drishti.sources.plugins.demo.enabled=false", "drishti.sources.routes.pnl-vector=risk-lake", "drishti.sources.routes.position=var-positions",
        "drishti.sources.routes.scenario-set=risk-lake", "drishti.sources.routes.var-limit=risk-lake",
        "drishti.var.hierarchies.MGMT.title=Management", "drishti.var.hierarchies.MGMT.levels=DESK > TT_BOOK",
        "drishti.var.hierarchies.MGMT.level-names=desk > book", "drishti.var.hierarchies.MGMT.ids=leaf",
        "drishti.var.hierarchies.MGMT.limits=var-limit", "drishti.var.hierarchies.LEGAL.title=Legal entity",
        "drishti.var.hierarchies.LEGAL.levels=LEGAL_ENTITY", "drishti.var.hierarchies.LEGAL.ids=leaf",
        "drishti.var.hierarchies.LEGAL.limits=var-limit",
        "drishti.sources.routes.scenario-pv=risk-lake",
        "drishti.sources.routes.fx-scenario=risk-lake", "drishti.sources.routes.fx-spot=risk-lake",
        "drishti.var.positions.rules[0].name=securities", "drishti.var.positions.rules[0].groups[0]=Fixed income",
        "drishti.var.positions.rules[0].key[0]=SECURITY_ID",
        "drishti.var.inputs.PINNED.form=pv", "drishti.var.inputs.PINNED.grain=trade",
        "drishti.var.official.on-start=false", "drishti.var.official.publish=false", "drishti.var.currencies=EUR",
        "drishti.module.banking.var.hot-dates=6",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.security.roles.risk.kinds[0]=*", "drishti.security.roles.risk.raw=true",
        "drishti.module.banking.var.threads=2", "drishti.var.tier.close-grace-seconds=0",
        "drishti.identity.database-url=jdbc:sqlite:target/identity-${random.uuid}/identity.db"})
@AutoConfigureMockMvc
@Import(PinnedBusinessDate.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class VarInputsApiTest {

    static {
        com.ash.drishti.server.ConnectorFixtures.copy("var-inputs-api");
    }

    /** Per trade: MUREX's P&amp;L vectors and ENDUR's scenario PVs, as the fixture's morning run. */
    static final LocalDate TRADES = VarLakeFixture.DAY;
    /** The same trades as their positions (both systems at position grain). */
    static final LocalDate POSITIONS = TRADES.plusDays(1);
    /** MUREX at position grain, ENDUR per trade: the other two combinations on one date. */
    static final LocalDate MIXED_SYSTEMS = TRADES.plusDays(2);
    /** MUREX sends trades and a position on one date: refused. */
    static final LocalDate TWO_GRAINS = TRADES.minusDays(1);
    /** Records that do not say what they are, or contradict themselves or the pin. */
    static final LocalDate BAD_RECORDS = TRADES.minusDays(2);
    /** A P&L vector in CAD (its CURRENCY), converted to USD with each scenario's FX. */
    static final LocalDate CAD_PNL = BAD_RECORDS;                   // written again after the bad records
    static Path lake;

    @DynamicPropertySource
    static void lake(DynamicPropertyRegistry r) throws Exception {
        lake = Files.createDirectories(Path.of(TestRoots.module(), "target", "var-inputs-lake-"+ System.nanoTime())).toAbsolutePath();
        VarIntradayLake.morning(lake, TRADES, POSITIONS, MIXED_SYSTEMS, TWO_GRAINS, BAD_RECORDS);
        r.add("test-connectors.risk-lake.root", lake::toString);
        r.add("drishti.var.official.root", lake::toString);
        r.add("drishti.var.tier.dir", () -> lake.resolve("hot").toString());
    }

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired VarService svc;
    @Autowired VarOfficial official;
    final ObjectMapper json = new ObjectMapper();

    private JsonNode ask(String url, String scope, LocalDate day, int expect) throws Exception {
        var req = get(url).param("scope", scope).param("asOf", day.toString()).header("Authorization", "Bearer " + tokens.mint("rita",
                List.of("risk"), 300));
        return json.readTree(mvc.perform(req).andExpect(status().is(expect)).andReturn().getResponse().getContentAsString());
    }

    private JsonNode ask(String url, String scope, LocalDate day) throws Exception {
        return ask(url, scope, day, 200);
    }

    /** Writes a date's two tables again (a date's whole run), waits until the lake shows it, and drops the date if it was loaded. */
    private void rewrite(LocalDate day, List<Map<String, Object>> vectors, List<Map<String, Object>> pvs) throws Exception {
        String before = svc.loader().version(day);
        VarIntradayLake.writeVectors(lake, vectors, "overwrite-dates");
        VarIntradayLake.writePvs(lake, pvs, "overwrite-dates");
        long until = System.currentTimeMillis() + 20_000;
        while (!bothTablesChanged(before, svc.loader().version(day)) && System.currentTimeMillis() < until) {
            Thread.sleep(50);                                            // the connector's refresh (1 s) has not shown both tables' new versions
        }
        assertThat(bothTablesChanged(before, svc.loader().version(day))).as("the lake shows both tables' new versions of " + day).isTrue();
        svc.reload(day);
    }

    /** A date's version is the vector table's, then "|kind:" and the scenario-PV table's: true when each part is new (the PV part present). */
    private static boolean bothTablesChanged(String before, String now) {
        String[] b = before.split("\\|", 2);
        String[] n = now.split("\\|", 2);
        return !n[0].equals(b[0]) && n.length == 2 && (b.length < 2 || !n[1].equals(b[1]));
    }

    /** One position's record from its trades' records of the same form: the vectors (or the PVs and base PVs) summed. */
    private static Map<String, Object> position(String id, List<Map<String, Object>> members, String vector) {
        Map<String, Object> first = members.get(0);
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("VALUE_TYPE", first.get("VALUE_TYPE"));
        p.put("GRAIN", "POSITION");
        p.put("POSITION_ID", id);
        first.forEach((k, v) -> {
            if (!k.equals("TRADE_ID") && !k.equals("GRAIN")) {
                p.putIfAbsent(k, v);
            }
        });
        double[] sum = new double[VarLakeFixture.N];
        double qty = 0;
        double base = 0;
        List<String> ids = new ArrayList<>();
        for (Map<String, Object> m : members) {
            double[] v = (double[]) m.get(vector);
            for (int j = 0; j < sum.length; j++) {
                sum[j] += v[j];
            }
            qty += ((Number) m.get("QUANTITY")).doubleValue();
            base += m.get("BASE_PV") instanceof Number n ? n.doubleValue() : 0;
            ids.add((String) m.get("TRADE_ID"));
        }
        p.put(vector, sum);
        p.put("QUANTITY", qty);
        if (p.containsKey("BASE_PV")) {
            p.put("BASE_PV", base);
        }
        p.put(vector.equals("PNL") ? "VECTOR_ID" : "SCENARIO_PV_ID", (vector.equals("PNL") ? "PV-" : "SPV-") + id);
        p.put("TRADE_IDS", ids);
        return p;
    }

    /** The trades' records of a date grouped as the engine derived their positions on {@link #TRADES}: one record a position. */
    private List<Map<String, Object>> asPositions(List<Map<String, Object>> rows, String vector, LocalDate day) {
        VarBook b = svc.date(TRADES).book();
        Map<String, Map<String, Object>> byTrade = new HashMap<>();
        rows.forEach(r -> byTrade.put((String) r.get("TRADE_ID"), r));
        List<Map<String, Object>> out = new ArrayList<>();
        java.util.Set<String> placed = new java.util.HashSet<>();
        for (int p = 0; p < b.positionCount(); p++) {
            List<Map<String, Object>> members = new ArrayList<>();
            b.positionMembers(p).forEach(o -> {
                Map<String, Object> m = byTrade.get(b.tradeId(o));
                if (m != null) {
                    members.add(m);
                }
            });
            if (!members.isEmpty()) {
                out.add(position("POS-" + b.positionId(p), members, vector));
                members.forEach(m -> placed.add((String) m.get("TRADE_ID")));
            }
        }
        // the records the morning run left out (not live, rejected) are not sent: a system sends one grain on one date
        out.forEach(r -> r.put("BUSINESS_DATE", day.toString()));
        return out;
    }

    private void sameNodes(LocalDate a, LocalDate e) throws Exception {
        for (String node : svc.date(e).book().nodes().keySet()) {
            JsonNode x = ask("/api/v1/risk/var/scope/path?size=1", "NODE:" + node, a);
            JsonNode y = ask("/api/v1/risk/var/scope/path?size=1", "NODE:" + node, e);
            assertThat(x.get("var").asDouble()).as(node + " " + a).isCloseTo(y.get("var").asDouble(), within(0.01));
            assertThat(x.get("es").asDouble()).as(node + " " + a).isCloseTo(y.get("es").asDouble(), within(0.01));
            for (int j = 0; j < x.get("series").size(); j++) {
                assertThat(x.get("series").get(j).asDouble()).as(node + " " + j).isCloseTo(y.get("series").get(j).asDouble(), within(0.01));
            }
        }
    }

    @Test
    @Order(1)
    void theSameTradesAsTheirPositionsGiveTheSameNodesInAllFourCombinations() throws Exception {
        JsonNode trades = ask("/api/v1/risk/var/scope", "BANK", TRADES);
        assertThat(trades.at("/provenance/inputsBySystem/MUREX/form").asText()).isEqualTo("pnl");
        assertThat(trades.at("/provenance/inputsBySystem/MUREX/grain").asText()).isEqualTo("trade");
        assertThat(trades.at("/provenance/inputsBySystem/ENDUR/form").asText()).isEqualTo("pv");
        // POSITIONS: both systems at position grain (PNL/POSITION, PV/POSITION); MIXED_SYSTEMS: MUREX by position, ENDUR by trade
        List<Map<String, Object>> v = VarIntradayLake.morningVectors(POSITIONS);
        List<Map<String, Object>> p = VarIntradayLake.morningPvs(POSITIONS);
        rewrite(POSITIONS, asPositions(v, "PNL", POSITIONS), asPositions(p, "SCENARIO_PV", POSITIONS));
        rewrite(MIXED_SYSTEMS, asPositions(VarIntradayLake.morningVectors(MIXED_SYSTEMS), "PNL", MIXED_SYSTEMS),
                VarIntradayLake.morningPvs(MIXED_SYSTEMS));
        JsonNode pos = ask("/api/v1/risk/var/scope", "BANK", POSITIONS);
        assertThat(pos.at("/provenance/inputsBySystem/MUREX/grain").asText()).isEqualTo("position");   // MUREX switched grain between dates
        assertThat(pos.at("/provenance/inputsBySystem/ENDUR/grain").asText()).isEqualTo("position");
        assertThat(pos.at("/provenance/inputsBySystem/MUREX/tradesWithoutPv").asInt()).isPositive();
        sameNodes(POSITIONS, TRADES);
        sameNodes(MIXED_SYSTEMS, TRADES);
        // a supplied position answers for itself; a trade of it, by its id, degrades with words; the position page names its trades
        VarBook b = svc.date(POSITIONS).book();
        String some = null;
        for (int i = 0; i < b.positionCount() && some == null; i++) {
            if (VarBook.SUPPLIED.equals(b.positions().text("POSITION_RULE", i))) {
                some = b.positionId(i);
            }
        }
        assertThat(some).startsWith("POS-");
        assertThat(ask("/api/v1/risk/var/scope", "POS:" + some, POSITIONS).get("var").asDouble()).isNotNegative();
        JsonNode trd = ask("/api/v1/risk/var/scope", "TRD:" + some, POSITIONS);
        assertThat(trd.at("/provenance/resolved").toString() + trd.at("/provenance/notices").toString()).contains("position grain");
        assertThat(svc.date(POSITIONS).intake().tradesOf(some)).isNotEmpty();
    }

    @Test
    @Order(2)
    void aSystemSendingTwoGrainsOnOneDateIsRefused() throws Exception {
        List<Map<String, Object>> v = VarIntradayLake.morningVectors(TWO_GRAINS);
        Map<String, Object> t1 = v.stream().filter(r -> r.get("TRADE_ID").equals("T1")).findFirst().orElseThrow();
        v.removeIf(r -> r.get("TRADE_ID").equals("T1"));
        v.add(position("POS-T1", List.of(t1), "PNL"));                     // MUREX: trades, and one position
        rewrite(TWO_GRAINS, v, VarIntradayLake.morningPvs(TWO_GRAINS));
        JsonNode r = ask("/api/v1/risk/var/scope", "BANK", TWO_GRAINS, 422);
        assertThat(r.get("code").asText()).isEqualTo("DRS-5210");
        assertThat(r.get("detail").asText()).contains("MUREX").contains("PNL/POSITION").contains("PNL/TRADE");
    }

    @Test
    @Order(3)
    void recordsThatDoNotSayWhatTheyAreAreRefusedAndListedTheRestLoads() throws Exception {
        List<Map<String, Object>> v = VarIntradayLake.morningVectors(BAD_RECORDS);
        for (Map<String, Object> r : v) {
            switch ((String) r.get("TRADE_ID")) {
                case "T4" -> r.put("GRAIN", null);                         // no GRAIN
                case "T5" -> r.put("POSITION_ID", "POS-X");                // GRAIN TRADE with a POSITION_ID
                case "T9" -> r.put("VALUE_TYPE", "PV");                    // says PV, carries a P&L vector
                case "T3" -> r.put("SOURCE_SYSTEM", "PINNED");             // PINNED is pinned to pv: a P&L vector disagrees
                default -> { }
            }
        }
        rewrite(BAD_RECORDS, v, VarIntradayLake.morningPvs(BAD_RECORDS));
        JsonNode bank = ask("/api/v1/risk/var/scope", "BANK", BAD_RECORDS);
        String why = bank.at("/provenance/rejections").toString();
        assertThat(why).contains("DRS-5208 T4: no GRAIN").contains("DRS-5208 T5: GRAIN TRADE with a POSITION_ID")
                .contains("DRS-5208 T9: VALUE_TYPE PV but the record is a P&L vector").contains("DRS-5209 T3: PINNED is pinned to pv, trade");
        assertThat(bank.get("var").asDouble()).isPositive();                // the rest loads
    }

    @Test
    @Order(4)
    void anIntradayUpdateInAnotherFormOrGrainIsRefusedAndListed() throws Exception {
        ask("/api/v1/risk/var/scope", "BANK", TRADES);
        String before = svc.loader().version(TRADES);
        Map<String, Object> t1 = VarIntradayLake.vector(TRADES, "T1", "BOOK-1", "DESK-X", "LE-A", "USD", 150, VarLakeFixture.scale(VarLakeFixture.U, 150),
                "AMENDED", "INTRADAY", "I-1", TRADES + "T10:00:00Z");
        Map<String, Object> asPosition = position("POS-T5", List.of(VarIntradayLake.vector(TRADES, "T5", "BOOK-3", "DESK-Y", "LE-B", "USD", 60,
                VarLakeFixture.scale(VarLakeFixture.V, 60), "AMENDED", "INTRADAY", "I-1", TRADES + "T10:00:00Z")), "PNL");
        VarIntradayLake.writeVectors(lake, List.of(t1, asPosition), "append");
        long until = System.currentTimeMillis() + 20_000;
        while (svc.loader().version(TRADES).equals(before) && System.currentTimeMillis() < until) {
            Thread.sleep(50);
        }
        official.onLoad("pnl-vector", TRADES);
        JsonNode bank = ask("/api/v1/risk/var/scope", "BANK", TRADES);
        assertThat(bank.at("/intraday/trades").asInt()).isEqualTo(1);                       // T1 applied
        assertThat(bank.at("/intraday/rejections").toString()).contains("DRS-5210").contains("MUREX's morning run sent PNL/TRADE")
                .contains("PNL/POSITION");
        assertThat(ask("/api/v1/risk/var/scope", "TRD:T1", TRADES).get("var").asDouble()).isEqualTo(1500);
    }

    @Test
    @Order(5)
    void aPnlVectorInCadIsConvertedWithEachScenariosFx() throws Exception {
        List<Map<String, Object>> v = VarIntradayLake.morningVectors(CAD_PNL);
        for (Map<String, Object> r : v) {
            if (r.get("TRADE_ID").equals("T1")) {
                r.put("CURRENCY", "CAD");                                      // the values are in CAD
                r.put("TRADE_CURRENCY", "USD");                                // the trade's own
                r.remove("REPORTING_CCY");
            }
        }
        rewrite(CAD_PNL, v, VarIntradayLake.morningPvs(CAD_PNL));
        double[] got = svc.scoped(null, "TRD:T1", CAD_PNL, null).vector();
        VarDate d = svc.date(CAD_PNL);
        com.ash.drishti.banking.compute.var.ScenarioFx.Rates cad = svc.loader().fx(CAD_PNL, d.book().scenarioDates()).rates("CAD").orElseThrow();
        double[] cadPnl = VarLakeFixture.scale(VarLakeFixture.U, 100);                     // T1's vector as the fixture writes it
        for (int j = 0; j < got.length; j++) {
            assertThat(got[j]).as("scenario " + j).isCloseTo(cadPnl[j] * cad.scenarios()[j], within(0.01));
        }
        assertThat(ask("/api/v1/risk/var/scope", "BANK", CAD_PNL).at("/provenance/inputsBySystem/MUREX/tradesWithoutPv").asInt()).isPositive();
    }

    /** A date as a test wants it: the same book with another record of its matured items, for one reader's view. */
    private VarService.Scoped withMatured(VarService.Scoped s, VarMatured m, VarAccess.View view) {
        VarDate d = s.date();
        VarDate copy = new VarDate(d.date(), d.book(), d.portfolioLimits(), d.version(), d.loadedAt(), d.loadMs(), d.vectorMs(),
                d.intake().withMatured(m), d.versions(), d.warnings(), d.currency(), d.fx(), null);
        return new VarService.Scoped(copy, view, s.res(), s.set(), s.hidden(), s.vector(), s.measures(), s.kind(), s.label(), s.computeMs(), s.cached(),
                null);
    }

    @Test
    @Order(90)
    void maturedTradesInsidePositionsAreFlaggedAndNamedOnlyToWhoMaySeeThem() {
        VarService.Scoped s = svc.scoped(null, "BANK", POSITIONS, VarDate.USD, null);
        VarBook b = s.date().book();
        String seen = b.tradeId(0);
        String other = b.tradeId(1);
        Map<String, Map<String, String>> listed = new java.util.TreeMap<>(Map.of(seen, Map.of("T1", "2026-01-15"), other, Map.of("T2", "2026-02-15", "T3", "2026-03-15")));
        VarMatured m = new VarMatured(Map.of("ENDUR", Map.of("TRADE", 2)), VarMatured.CHECKED, null, 2, 3, 0, 0, listed, false);
        Map<String, Object> all = VarMaturedView.of(withMatured(s, m, s.view()), false);
        assertThat(all.get("date")).isEqualTo(POSITIONS.toString());
        assertThat(((Map<?, ?>) all.get("records")).get("sentence")).isEqualTo("2 records were excluded because they had matured by " + POSITIONS + ".");
        Map<?, ?> in = (Map<?, ?>) all.get("inside");
        assertThat(in.get("positions")).isEqualTo(2);
        assertThat(in.get("trades")).isEqualTo(3);
        assertThat((List<?>) in.get("rows")).hasSize(2);
        assertThat(in.get("sentences").toString()).contains("2 positions contain 3 trades past their maturity; their PVs are included, because the source sends each position whole.");
        // a reader who sees only the first position one by one: both counted, the other not named
        var first = com.ash.drishti.compute.vector.OrdinalSet.of(0);
        Map<?, ?> partial = (Map<?, ?>) VarMaturedView.of(withMatured(s, m, new VarAccess.View(s.view().visible(), first, false, "t")), false).get("inside");
        assertThat(partial.get("positions")).isEqualTo(2);
        assertThat(partial.get("notNamed")).isEqualTo(1);
        assertThat((List<?>) partial.get("rows")).hasSize(1);
        assertThat(partial.toString()).contains(seen).doesNotContain(other).doesNotContain("T2");
        // masked trade ids: nothing named
        assertThat((List<?>) ((Map<?, ?>) VarMaturedView.of(withMatured(s, m, s.view()), true).get("inside")).get("rows")).isEmpty();
        // the list comes page by page
        Map<String, Object> page = VarMaturedView.page(withMatured(s, m, s.view()), false, 1, 1);
        assertThat(page.get("total")).isEqualTo(2);
        assertThat((List<?>) page.get("rows")).hasSize(1);
        assertThat(page.get("more")).isEqualTo(false);
    }

    @Test
    @Order(91)
    void theCommentaryIsOmittedWhenThereIsNothingToSay() throws Exception {
        JsonNode trades = ask("/api/v1/risk/var/scope", "BANK", TRADES);
        assertThat(trades.at("/provenance").has("matured")).isFalse();
    }

    @Test
    @Order(92)
    void maturedRecordsAreCountedByGrainAndTradesInPositionsCouldNotBeCheckedWithoutAFeed() throws Exception {
        double before = ask("/api/v1/risk/var/scope", "BANK", MIXED_SYSTEMS).get("var").asDouble();
        List<Map<String, Object>> positions = asPositions(VarIntradayLake.morningVectors(MIXED_SYSTEMS), "PNL", MIXED_SYSTEMS);
        List<Map<String, Object>> trades = VarIntradayLake.morningPvs(MIXED_SYSTEMS);
        Map<String, Object> newPosition = new java.util.LinkedHashMap<>(positions.get(0));
        newPosition.put("VECTOR_ID", "PV-POS-MATURED");                     // a record of its own: one id is one record (the newest copy wins)
        newPosition.put("POSITION_ID", "POS-MATURED");
        newPosition.put("MATURITY_DATE", "2026-01-15");
        positions.add(newPosition);
        Map<String, Object> newTrade = new java.util.LinkedHashMap<>(trades.get(0));
        newTrade.put("SCENARIO_PV_ID", "SPV-T-MATURED");
        newTrade.put("TRADE_ID", "T-MATURED");
        newTrade.put("MATURITY_DATE", "2026-01-15");
        trades.add(newTrade);
        rewrite(MIXED_SYSTEMS, positions, trades);
        JsonNode h = ask("/api/v1/risk/var/scope", "BANK", MIXED_SYSTEMS);
        assertThat(h.get("var").asDouble()).isCloseTo(before, within(0.01));   // matured records never enter the figure
        JsonNode m = h.at("/provenance/matured");
        assertThat(m.at("/records/count").asInt()).isEqualTo(2);
        assertThat(m.at("/records/bySystem").toString()).contains("POSITION").contains("TRADE");
        assertThat(m.at("/records/sentence").asText()).isEqualTo("2 records were excluded because they had matured by " + MIXED_SYSTEMS + ".");
        // the positions name their trades and this server has no trade feed: never a zero
        assertThat(m.at("/inside/status").asText()).isEqualTo("could not be checked");
        assertThat(m.at("/inside/positions").isNull()).isTrue();
    }

    private JsonNode askAs(String user, String url, LocalDate day) throws Exception {
        var req = get(url).param("asOf", day.toString()).header("Authorization", "Bearer " + tokens.mint(user, List.of("risk"), 300));
        return json.readTree(mvc.perform(req).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private static void sameSeries(JsonNode on, JsonNode off, JsonNode... added) {
        for (int j = 0; j < off.size(); j++) {
            double want = off.get(j).asDouble();
            for (JsonNode a : added) {
                want += a.get(j).asDouble();
            }
            assertThat(on.get(j).asDouble()).as("scenario " + j).isCloseTo(want, within(3 + 1e-5 * Math.abs(want)));   // float32 kept, rounded
        }
    }

    @Test
    @Order(93)
    void theMaturedSwitchAddsTheMaturedItemsAtTheirGrainOnlyWhenAskedAndOffIsTheOfficialFigure() throws Exception {
        // the date of the test before: MUREX at position grain with POS-MATURED, ENDUR per trade with T-MATURED, each a copy of a live one
        String pos = (String) asPositions(VarIntradayLake.morningVectors(MIXED_SYSTEMS), "PNL", MIXED_SYSTEMS).get(0).get("POSITION_ID");
        String trade = (String) VarIntradayLake.morningPvs(MIXED_SYSTEMS).get(0).get("TRADE_ID");
        JsonNode off = ask("/api/v1/risk/var/scope", "BANK", MIXED_SYSTEMS);
        assertThat(off.has("matured")).isFalse();
        JsonNode on = ask("/api/v1/risk/var/scope?matured=true", "BANK", MIXED_SYSTEMS);
        assertThat(on.get("var").asDouble()).isEqualTo(off.get("var").asDouble());        // the official fields stay official
        assertThat(on.get("limitUse")).isEqualTo(off.get("limitUse"));
        JsonNode m = on.get("matured");
        assertThat(m.get("positions").asInt()).isEqualTo(1);
        assertThat(m.get("trades").asInt()).isEqualTo(1);
        assertThat(m.get("label").asText()).isEqualTo("includes 1 matured position and 1 matured trade");
        assertThat(m.get("grain").asText()).isEqualTo("items");
        assertThat(m.get("officialVar").asDouble()).isEqualTo(off.get("var").asDouble());
        assertThat(m.get("note").asText()).contains("Not the official figure");
        // the path with them: the official path plus the matured position's and trade's own P&L, scenario by scenario, labelled
        JsonNode pathOff = ask("/api/v1/risk/var/scope/path?size=1", "BANK", MIXED_SYSTEMS);
        JsonNode pathOn = ask("/api/v1/risk/var/scope/path?size=1&matured=true", "BANK", MIXED_SYSTEMS);
        assertThat(pathOff.has("matured")).isFalse();
        assertThat(pathOn.at("/matured/label").asText()).isEqualTo("includes 1 matured position and 1 matured trade");
        sameSeries(pathOn.get("series"), pathOff.get("series"), ask("/api/v1/risk/var/scope/path?size=1", "POS:" + pos, MIXED_SYSTEMS).get("series"),
                ask("/api/v1/risk/var/scope/path?size=1", "TRD:" + trade, MIXED_SYSTEMS).get("series"));
        assertThat(pathOn.get("var").asDouble()).isEqualTo(m.get("var").asDouble());
        // a scope that holds no matured item: the official figure, said as none
        JsonNode lone = ask("/api/v1/risk/var/scope?matured=true", "TRD:" + trade, MIXED_SYSTEMS).get("matured");
        assertThat(lone.get("items").asInt()).isZero();
        assertThat(lone.get("var").asDouble()).isEqualTo(lone.get("officialVar").asDouble());
        // the tree: each node's figure with its matured items beside, limit use on the official figure
        JsonNode treeOff = askAs("rita", "/api/v1/risk/var/tree", MIXED_SYSTEMS);
        JsonNode treeOn = askAs("rita", "/api/v1/risk/var/tree?matured=true", MIXED_SYSTEMS);
        JsonNode rootOff = treeOff.get("nodes").get(0);
        JsonNode rootOn = treeOn.get("nodes").get(0);
        assertThat(rootOff.has("matured")).isFalse();
        assertThat(rootOn.get("var")).isEqualTo(rootOff.get("var"));
        assertThat(rootOn.get("limitUse")).isEqualTo(rootOff.get("limitUse"));
        assertThat(rootOn.at("/matured/label").asText()).isEqualTo("includes 1 matured position and 1 matured trade");
        assertThat(treeOn.at("/maturedSwitch/on").asBoolean()).isTrue();
        assertThat(treeOff.at("/maturedSwitch/kept").asInt()).isEqualTo(2);
        // the switch names the input's grain: positions on a position-grain date, trades on a trade-grain one
        assertThat(askAs("rita", "/api/v1/risk/var/tree", POSITIONS).at("/maturedSwitch/grain").asText()).isEqualTo("positions");
        assertThat(askAs("rita", "/api/v1/risk/var/tree", TRADES).at("/maturedSwitch/grain").asText()).isEqualTo("trades");
        // off again is the official answer: nothing kept from the request before
        assertThat(ask("/api/v1/risk/var/scope", "BANK", MIXED_SYSTEMS).get("var")).isEqualTo(off.get("var"));
        // a capture never includes them, whatever the request says
        var cap = post("/api/v1/risk/var/captures").param("asOf", MIXED_SYSTEMS.toString()).param("matured", "true")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("{\"scope\": \"BANK\"}")
                .header("Authorization", "Bearer " + tokens.mint("rita", List.of("risk"), 300));
        JsonNode c = json.readTree(mvc.perform(cap).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(c.get("var").asDouble()).isCloseTo(off.get("var").asDouble(), within(0.5));
        // the engine's official figure of the scope: never with them
        assertThat(svc.scoped(null, "BANK", MIXED_SYSTEMS, VarDate.USD, null).measures().var()).isCloseTo(off.get("var").asDouble(), within(0.5));
    }

    @Test
    @Order(94)
    void theSwitchIsPerRequestTwoPeopleAskingAtOnceEachGetTheirOwn() throws Exception {
        double official = ask("/api/v1/risk/var/scope", "BANK", MIXED_SYSTEMS).get("var").asDouble();
        double with = ask("/api/v1/risk/var/scope?matured=true", "BANK", MIXED_SYSTEMS).at("/matured/var").asDouble();
        assertThat(with).isNotEqualTo(official);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(8);
        try {
            List<java.util.concurrent.Future<String>> answers = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                boolean on = i % 2 == 0;
                String user = on ? "rita" : "omar";
                answers.add(pool.submit(() -> {
                    JsonNode h = askAs(user, "/api/v1/risk/var/scope?scope=BANK" + (on ? "&matured=true" : ""), MIXED_SYSTEMS);
                    if (on != h.has("matured") || h.get("var").asDouble() != official || on && h.at("/matured/var").asDouble() != with) {
                        return user + " got " + h.get("var") + " " + h.get("matured");
                    }
                    return null;
                }));
            }
            for (var f : answers) {
                assertThat(f.get()).isNull();
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
