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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.lake.load.LakeRetention;
import com.ash.drishti.server.PinnedBusinessDate;
import com.ash.drishti.server.security.TokenVerifier;
import com.ash.lake.tck.TestRoots;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * A business date deleted from the lake ({@code lake delete}, VAR_GUIDE.md section 15.8): its data-load signal with status {@code deleted}
 * ({@link VarOfficial#onDeleted}) drops the date from the VaR engine at once: a request for it is answered by the newest date before it with the notice "scenario P&amp;L
 * for D not loaded — showing D-1" (never the deleted figures), the default date moves back to the newest remaining one, nothing is captured;
 * the date loaded again (and its ready signal) brings it back.
 */
@Tag("module")
@Tag("module-banking")
@SpringBootTest(properties = {"drishti.sources.connectors-dir=${drishti.test.dir}/connectors/var-deleted-date", "drishti.rachana.hot-reload=false", "drishti.packs.enabled=finance",
        "drishti.sources.plugins.demo.enabled=false", "drishti.sources.routes.pnl-vector=risk-lake", "drishti.sources.routes.position=var-positions",
        "drishti.sources.routes.scenario-set=risk-lake", "drishti.sources.routes.var-limit=risk-lake",
        "drishti.var.hierarchies.MGMT.title=Management", "drishti.var.hierarchies.MGMT.levels=DESK > TT_BOOK",
        "drishti.var.hierarchies.MGMT.level-names=desk > book", "drishti.var.hierarchies.MGMT.ids=leaf",
        "drishti.var.hierarchies.MGMT.limits=var-limit",
        "drishti.var.official.on-start=false", "drishti.var.official.publish=false",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.security.roles.risk.kinds[0]=*", "drishti.security.roles.risk.raw=true",
        "drishti.identity.database-url=jdbc:sqlite:target/identity-${random.uuid}/identity.db"})
@AutoConfigureMockMvc
@Import(PinnedBusinessDate.class)
class VarDeletedDateTest {

    static {
        com.ash.drishti.server.ConnectorFixtures.copy("var-deleted-date");
    }

    static final LocalDate D1 = VarLakeFixture.DAY;
    static final LocalDate D2 = D1.plusDays(1);
    static Path lake;

    @DynamicPropertySource
    static void lake(DynamicPropertyRegistry r) throws Exception {
        lake = Files.createDirectories(Path.of(TestRoots.module(), "target", "var-deleted-lake-" + System.nanoTime())).toAbsolutePath();
        VarLakeFixture.write(lake, D1, 1.0, false, false);
        VarLakeFixture.write(lake, D2, 2.0, false, false);
        r.add("test-connectors.risk-lake.root", lake::toString);
        r.add("drishti.var.official.root", lake::toString);
    }

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired VarOfficial official;
    @Autowired VarService svc;
    final ObjectMapper json = new ObjectMapper();

    private JsonNode bank(LocalDate asOf) throws Exception {
        return bank(asOf, 200);
    }

    private JsonNode bank(LocalDate asOf, int expect) throws Exception {
        var req = get("/api/v1/risk/var/scope").param("scope", "BANK").header("Authorization", "Bearer " + tokens.mint("rita", List.of("risk"), 300));
        if (asOf != null) {
            req = req.param("asOf", asOf.toString());
        }
        return json.readTree(mvc.perform(req).andExpect(status().is(expect)).andReturn().getResponse().getContentAsString());
    }

    /**
     * What the data-load signal does for the engine once the connector reads the lake as it is now (LoadService: the kind's caches dropped,
     * then the deleted or ready listeners; the signal's own steps are LoadServiceDeletedTest's): the VaR official's listener called.
     */
    private void signal(boolean deleted, String before) throws Exception {
        signal(deleted, before, "pnl-vector");
    }

    private void signal(boolean deleted, String before, String kind) throws Exception {
        long until = System.currentTimeMillis() + 20_000;
        while (svc.loader().version(D2).equals(before) && System.currentTimeMillis() < until) {
            Thread.sleep(50);
        }
        Thread.sleep(1500);                                              // the connector's refresh (1 s) has the new version
        if (deleted) {
            official.onDeleted(kind, D2);
        } else {
            official.onLoad(kind, D2);
        }
    }

    @Test
    void aDeletedDateIsDroppedAtOnceAndComesBackWhenLoadedAgain() throws Exception {
        JsonNode d2 = bank(D2);
        assertThat(d2.get("businessDate").asText()).isEqualTo(D2.toString());
        assertThat(bank(null).get("businessDate").asText()).as("the newest date is the default").isEqualTo(D2.toString());
        double d1Var = bank(D1).get("var").asDouble();
        assertThat(d2.get("var").asDouble()).as("D2's own figures (twice D1's)").isNotEqualTo(d1Var);

        String before = svc.loader().version(D2);
        var official0 = svc.official().index(D2, VarDate.USD);            // a capture the other test's load may have made: kept as history
        Map<String, Object> done = LakeRetention.dropDates(com.ash.drishti.lakehost.DrishtiLake.runtime(), lake.toString(), "delta", "risk/pnl-vector", LakeRetention.dates(D2.toString()), false);
        assertThat(done.get("dropped")).isNotEqualTo(0L);
        signal(true, before);

        JsonNode gone = bank(D2);
        assertThat(gone.get("businessDate").asText()).as("the deleted date is never answered from its old figures").isEqualTo(D1.toString());
        assertThat(gone.get("asOfNotice").asText()).isEqualTo("scenario P&L for " + D2 + " not loaded — showing " + D1);
        assertThat(gone.get("var").asDouble()).isEqualTo(d1Var);
        assertThat(bank(null).get("businessDate").asText()).as("the default date moves back").isEqualTo(D1.toString());
        Thread.sleep(500);                                               // a capture would run in the background
        assertThat(svc.official().index(D2, VarDate.USD)).as("a deleted date is never captured; its records stay").isEqualTo(official0);

        before = svc.loader().version(D2);
        VarLakeFixture.write(lake, D2, 2.0, false, false);                    // loaded again
        signal(false, before);
        JsonNode back = bank(D2);
        assertThat(back.get("businessDate").asText()).isEqualTo(D2.toString());
        assertThat(back.get("asOfNotice").isNull()).isTrue();
        assertThat(back.get("var").asDouble()).isEqualTo(d2.get("var").asDouble());
        assertThat(bank(null).get("businessDate").asText()).isEqualTo(D2.toString());
    }

    /**
     * The scenario set of the newest date deleted, its P&amp;L kept: the date is refused by its date (DRS-1001, never computed with the
     * day before's set, whose scenario days are a day off), the default date is the date before with the reason as a warning.
     */
    @Test
    void aDeletedScenarioSetRefusesItsDateAndTheDefaultIsTheDateBefore() throws Exception {
        assertThat(bank(D2).get("businessDate").asText()).isEqualTo(D2.toString());
        String before = svc.loader().version(D2);
        LakeRetention.dropDates(com.ash.drishti.lakehost.DrishtiLake.runtime(), lake.toString(), "delta", "risk/scenario-set", LakeRetention.dates(D2.toString()), false);
        Thread.sleep(1500);                                              // the connector's refresh (1 s): the set's table is read again
        official.onDeleted("scenario-set", D2);
        JsonNode refused = bank(D2, 404);
        assertThat(refused.get("detail").asText()).contains("no scenario set for " + D2);
        JsonNode dflt = bank(null);
        assertThat(dflt.get("businessDate").asText()).isEqualTo(D1.toString());
        assertThat(dflt.at("/provenance/warnings").toString()).contains("no scenario set for " + D2).contains("answered from " + D1);
        assertThat(svc.loader().version(D2)).isEqualTo(before);         // the P&L is untouched

        VarLakeFixture.write(lake, D2, 2.0, false, false);              // the date sent again, its set with it
        Thread.sleep(1500);
        official.onLoad("scenario-set", D2);
        assertThat(bank(D2).get("businessDate").asText()).isEqualTo(D2.toString());
        long until = System.currentTimeMillis() + 20_000;                 // the load's official capture, in the background: done before the
        while (svc.official().index(D2, VarDate.USD).isEmpty() && System.currentTimeMillis() < until) {   // next test counts the records
            Thread.sleep(100);
        }
        assertThat(svc.official().index(D2, VarDate.USD)).as("the date loaded again is captured").isPresent();
    }
}
