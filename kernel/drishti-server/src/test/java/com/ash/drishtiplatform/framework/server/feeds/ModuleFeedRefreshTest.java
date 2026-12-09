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
package com.ash.drishtiplatform.framework.server.feeds;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A module's scheduled refresh (feeds.refresh): the next fire, one ledger row per run, the owner of the feed runs it, an off module refuses. */
@Tag("kernel")
class ModuleFeedRefreshTest {

    @TempDir
    Path tmp;

    private final List<String> recomputed = new ArrayList<>();
    private final AtomicBoolean owns = new AtomicBoolean(true);
    private final AtomicBoolean on = new AtomicBoolean(true);
    private boolean fail;

    private ModuleFeedRefresh refresh() {
        return new ModuleFeedRefresh(tmp.resolve("datafeeds/ledger.jsonl"), null, Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneOffset.UTC),
                () -> ZoneId.of("America/New_York"), () -> LocalDate.of(2026, 12, 7), m -> owns.get(), m -> on.get(), (sp, date, trigger) -> {
                    if (fail) {
                        throw new IllegalStateException("engine pool is down");
                    }
                    recomputed.add(sp.module() + ":" + sp.kinds() + ":" + date + ":" + trigger);
                    return "recomputed";
                });
    }

    private static ModuleFeedRefresh.Spec spec() {
        return new ModuleFeedRefresh.Spec("energy_analytics_py", "Energy analytics", "06:30", "weekdays", List.of("price-profile", "mix-share"), true);
    }

    private List<String> ledger() throws Exception {
        Path p = tmp.resolve("datafeeds/ledger.jsonl");
        return Files.exists(p) ? Files.readAllLines(p) : List.of();
    }

    @Test
    void theNextFireIsInTheSitesZoneAndSkipsTheWeekendOnWeekdays() {
        ZoneId ny = ZoneId.of("America/New_York");
        assertThat(ModuleFeedRefresh.next("06:30", "daily", ny, Instant.parse("2026-12-07T12:00:00Z"))).isEqualTo(Instant.parse("2026-12-08T11:30:00Z"));
        assertThat(ModuleFeedRefresh.next("06:30", "daily", ny, Instant.parse("2026-12-07T09:00:00Z"))).isEqualTo(Instant.parse("2026-12-07T11:30:00Z"));
        assertThat(ModuleFeedRefresh.next("06:30", "weekdays", ny, Instant.parse("2026-12-11T12:00:00Z"))).as("Friday after the time: Monday")
                .isEqualTo(Instant.parse("2026-12-14T11:30:00Z"));
        assertThat(ModuleFeedRefresh.next("06:30", "daily", ny, Instant.parse("2026-12-11T12:00:00Z"))).isEqualTo(Instant.parse("2026-12-12T11:30:00Z"));
    }

    @Test
    void aRunRecomputesTheKindsAndWritesOneLedgerRow() throws Exception {
        ModuleFeedRefresh r = refresh();
        assertThat(r.fire(spec(), "schedule")).isEqualTo("ok");
        assertThat(recomputed).containsExactly("energy_analytics_py:[price-profile, mix-share]:2026-12-07:schedule");
        assertThat(ledger()).singleElement().asString().contains("\"feed\":\"energy_analytics_py\"", "\"trigger\":\"schedule\"", "\"status\":\"ok\"", "\"exit\":0");
    }

    @Test
    void onlyTheOwnerOfTheFeedRunsAScheduledFireButRunNowRunsHere() throws Exception {
        ModuleFeedRefresh r = refresh();
        owns.set(false);
        assertThat(r.fire(spec(), "schedule")).isNull();
        assertThat(recomputed).isEmpty();
        assertThat(ledger()).isEmpty();
        r.arm(spec());
        Map<String, Object> out = r.runNow("energy_analytics_py", "ann");
        assertThat(out).containsEntry("started", true).containsEntry("by", "ann");
        assertThat(ledger()).singleElement().asString().contains("\"trigger\":\"admin\"");
    }

    @Test
    void aSwitchedOffModuleRefusesInWordsAndAFailureIsLedgered() throws Exception {
        ModuleFeedRefresh r = refresh();
        r.arm(spec());
        on.set(false);
        assertThat(r.runNow("energy_analytics_py", "ann")).containsEntry("started", false)
                .containsEntry("skipped", "Energy analytics is switched off: its refresh did not run.");
        assertThat(recomputed).isEmpty();
        on.set(true);
        fail = true;
        assertThat(r.fire(spec(), "schedule")).isEqualTo("failed");
        assertThat(ledger()).hasSize(2);
        assertThat(ledger().get(0)).contains("\"status\":\"refused\"");
        assertThat(ledger().get(1)).contains("\"status\":\"failed\"", "engine pool is down");
    }

    @Test
    void armedRefreshesAreListedAndCancelledWithTheModule() {
        ModuleFeedRefresh r = refresh();
        r.arm(spec());
        assertThat(r.specs()).singleElement().extracting(ModuleFeedRefresh.Spec::words).isEqualTo("weekdays 06:30 · runs in the server");
        r.cancel("energy_analytics_py");
        assertThat(r.specs()).isEmpty();
        assertThat(r.has("energy_analytics_py")).isFalse();
    }
}
