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

import com.ash.drishti.server.PinnedBusinessDate;
import com.ash.lake.tck.TestRoots;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * i9a heap A2: on {@code var.route} engine (the shipped default) the server opens no in-tree date that nobody reads: the date before the
 * newest is not opened at start, and an in-tree date opened by an ask ({@code path=in-tree}) builds no listed currency ahead. The same
 * fixture as {@link VarCurrencyAheadTest}, which proves the in-tree route still builds them.
 */
@Tag("module")
@Tag("module-banking")
@SpringBootTest(properties = {"drishti.sources.connectors-dir=${drishti.test.dir}/connectors/var-currency-ahead", "drishti.rachana.hot-reload=false", "drishti.packs.enabled=finance",
        "drishti.sources.plugins.demo.enabled=false", "drishti.sources.routes.pnl-vector=risk-lake", "drishti.sources.routes.position=var-positions",
        "drishti.sources.routes.scenario-set=risk-lake", "drishti.sources.routes.var-limit=risk-lake",
        "drishti.var.hierarchies.MGMT.title=Management", "drishti.var.hierarchies.MGMT.levels=DESK > TT_BOOK",
        "drishti.var.hierarchies.MGMT.level-names=desk > book", "drishti.var.hierarchies.MGMT.ids=leaf",
        "drishti.var.hierarchies.MGMT.limits=var-limit", "drishti.var.hierarchies.LEGAL.title=Legal entity",
        "drishti.var.hierarchies.LEGAL.levels=LEGAL_ENTITY", "drishti.var.hierarchies.LEGAL.ids=leaf",
        "drishti.var.hierarchies.LEGAL.limits=var-limit",
        "drishti.sources.routes.scenario-pv=risk-lake",
        "drishti.sources.routes.fx-scenario=risk-lake", "drishti.sources.routes.fx-spot=risk-lake",
        "drishti.var.official.enabled=false", "drishti.var.official.on-start=false", "drishti.module.banking.var.route=engine", "drishti.module.banking.exposure.route=engine",
        "drishti.var.currencies=EUR,CAD,JPY", "drishti.var.currency-retention-dates=2",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.security.roles.risk.kinds[0]=*", "drishti.security.roles.risk.raw=true",
        "drishti.module.banking.var.threads=2", "drishti.var.tier.close-grace-seconds=0",
        "drishti.identity.database-url=jdbc:sqlite:target/identity-route-${random.uuid}/identity.db"})
@Import(PinnedBusinessDate.class)
class VarEngineRouteStartTest {

    static {
        com.ash.drishti.server.ConnectorFixtures.copy("var-currency-ahead");
    }

    @DynamicPropertySource
    static void lake(DynamicPropertyRegistry r) throws Exception {
        Path lake = Files.createDirectories(Path.of(TestRoots.module(), "target", "var-route-lake-" + System.nanoTime())).toAbsolutePath();
        VarLakeFixture.write(lake, VarLakeFixture.DAY.minusDays(1), 1.0, false, false);
        VarPvFixture.write(lake, VarLakeFixture.DAY.minusDays(1));
        VarLakeFixture.write(lake);
        VarPvFixture.write(lake, VarLakeFixture.DAY);
        r.add("test-connectors.risk-lake.root", lake::toString);
        r.add("drishti.var.tier.dir", () -> lake.resolve("hot").toString());
    }

    @Autowired VarService svc;
    @Autowired com.ash.drishti.server.caches.MemoryBudget budget;

    /**
     * i9a heap A5 and i9b M1: on the engine routes exposure's trade paths join no pool; the in-tree VaR answers DO (the side-by-side walk
     * fills them, and the pool lends the part of a member that holds nothing); the engine path's names and references are pool members.
     */
    @Test
    void onTheEngineRouteTheInTreeVarAnswersAreCountedAndExposurePathsJoinNoPool() {
        java.util.Set<String> members = budget.memberNames();
        assertThat(members).as(members.toString()).contains("var.answers", "var.names", "var.views");
        if (members.contains("exposure.views")) {                       // the exposure engine's caches joined in this context
            assertThat(members).doesNotContain("exposure.answers", "exposure.trade-paths").contains("exposure.reference");
        }
    }

    @Test
    void onTheEngineRouteNoInTreeDateOpensAtStartAndNoCurrencyIsBuiltAhead() throws Exception {
        assertThat(VarService.engineRoute(new org.springframework.mock.env.MockEnvironment()
                .withProperty(VarEnginePath.SETTING, "engine"))).isTrue();
        assertThat(VarService.engineRoute(new org.springframework.mock.env.MockEnvironment())).as("unset: in-tree").isFalse();
        Thread.sleep(3_000);                                            // the start's background work (in-tree: the date before opens here)
        assertThat(svc.open(VarLakeFixture.DAY.minusDays(1))).as("the date before, not opened at start").isFalse();
        assertThat(svc.open(VarLakeFixture.DAY)).as("the newest, not opened at start").isFalse();
        svc.date(VarLakeFixture.DAY);                                   // an in-tree ask (path=in-tree) opens it, cold
        assertThat(svc.open(VarLakeFixture.DAY)).isTrue();
        Thread.sleep(2_000);
        assertThat(svc.builtAhead()).as("no listed currency built ahead on the engine route").isEmpty();
    }
}
