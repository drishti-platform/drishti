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

import com.ash.drishtiplatform.api.kernel.preview.JobView;
import com.ash.drishtiplatform.framework.jobs.JobService;
import com.ash.drishtiplatform.framework.jobs.run.JobSettings;
import com.ash.drishtiplatform.framework.jobs.run.RunExecutor;
import com.ash.drishtiplatform.framework.jobs.run.RunJournal;
import com.ash.drishtiplatform.framework.jobs.schedule.Schedule;
import com.ash.drishtiplatform.framework.jobs.schedule.Schedules;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A module's scheduled refresh (feeds.refresh): a Drishti Jobs job that fires when the module's own timer fired before (the fire instants of
 * the timer it replaced are kept below as written down from it, over two weeks with a clock change each), one ledger row per run, the owner
 * of the feed runs it, an off module refuses.
 */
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

    /**
     * The fire instants of the module's own timer before Jobs (its {@code next(at, days, zone, after)}, chained from each fire), New York,
     * over 2027-03-08..22 and 2027-11-01..15: on the day clocks go forward a time in the gap fired once, shifted by the gap; on the day they go
     * back a time in the repeated hour fired once, at its first occurrence. Jobs must give the same list.
     */
    static final Map<String, String> OLD_TIMER = Map.of(
            "weekdays 06:30 2027-03-08T00:00:00Z", "2027-03-08T11:30:00Z 2027-03-09T11:30:00Z 2027-03-10T11:30:00Z 2027-03-11T11:30:00Z 2027-03-12T11:30:00Z 2027-03-15T10:30:00Z 2027-03-16T10:30:00Z 2027-03-17T10:30:00Z 2027-03-18T10:30:00Z 2027-03-19T10:30:00Z",
            "weekdays 06:30 2027-11-01T00:00:00Z", "2027-11-01T10:30:00Z 2027-11-02T10:30:00Z 2027-11-03T10:30:00Z 2027-11-04T10:30:00Z 2027-11-05T10:30:00Z 2027-11-08T11:30:00Z 2027-11-09T11:30:00Z 2027-11-10T11:30:00Z 2027-11-11T11:30:00Z 2027-11-12T11:30:00Z",
            "daily 02:30 2027-03-08T00:00:00Z", "2027-03-08T07:30:00Z 2027-03-09T07:30:00Z 2027-03-10T07:30:00Z 2027-03-11T07:30:00Z 2027-03-12T07:30:00Z 2027-03-13T07:30:00Z 2027-03-14T07:30:00Z 2027-03-15T06:30:00Z 2027-03-16T06:30:00Z 2027-03-17T06:30:00Z 2027-03-18T06:30:00Z 2027-03-19T06:30:00Z 2027-03-20T06:30:00Z 2027-03-21T06:30:00Z",
            "daily 02:30 2027-11-01T00:00:00Z", "2027-11-01T06:30:00Z 2027-11-02T06:30:00Z 2027-11-03T06:30:00Z 2027-11-04T06:30:00Z 2027-11-05T06:30:00Z 2027-11-06T06:30:00Z 2027-11-07T07:30:00Z 2027-11-08T07:30:00Z 2027-11-09T07:30:00Z 2027-11-10T07:30:00Z 2027-11-11T07:30:00Z 2027-11-12T07:30:00Z 2027-11-13T07:30:00Z 2027-11-14T07:30:00Z",
            "daily 01:30 2027-03-08T00:00:00Z", "2027-03-08T06:30:00Z 2027-03-09T06:30:00Z 2027-03-10T06:30:00Z 2027-03-11T06:30:00Z 2027-03-12T06:30:00Z 2027-03-13T06:30:00Z 2027-03-14T06:30:00Z 2027-03-15T05:30:00Z 2027-03-16T05:30:00Z 2027-03-17T05:30:00Z 2027-03-18T05:30:00Z 2027-03-19T05:30:00Z 2027-03-20T05:30:00Z 2027-03-21T05:30:00Z",
            "daily 01:30 2027-11-01T00:00:00Z", "2027-11-01T05:30:00Z 2027-11-02T05:30:00Z 2027-11-03T05:30:00Z 2027-11-04T05:30:00Z 2027-11-05T05:30:00Z 2027-11-06T05:30:00Z 2027-11-07T05:30:00Z 2027-11-08T06:30:00Z 2027-11-09T06:30:00Z 2027-11-10T06:30:00Z 2027-11-11T06:30:00Z 2027-11-12T06:30:00Z 2027-11-13T06:30:00Z 2027-11-14T06:30:00Z",
            "weekdays 00:00 2027-03-08T00:00:00Z", "2027-03-08T05:00:00Z 2027-03-09T05:00:00Z 2027-03-10T05:00:00Z 2027-03-11T05:00:00Z 2027-03-12T05:00:00Z 2027-03-15T04:00:00Z 2027-03-16T04:00:00Z 2027-03-17T04:00:00Z 2027-03-18T04:00:00Z 2027-03-19T04:00:00Z",
            "weekdays 00:00 2027-11-01T00:00:00Z", "2027-11-01T04:00:00Z 2027-11-02T04:00:00Z 2027-11-03T04:00:00Z 2027-11-04T04:00:00Z 2027-11-05T04:00:00Z 2027-11-08T05:00:00Z 2027-11-09T05:00:00Z 2027-11-10T05:00:00Z 2027-11-11T05:00:00Z 2027-11-12T05:00:00Z");

    @Test
    void theJobFiresWhereTheModulesOwnTimerFiredAcrossBothClockChanges() {
        ZoneId ny = ZoneId.of("America/New_York");
        OLD_TIMER.forEach((key, expected) -> {
            String[] k = key.split(" ");
            ModuleFeedRefresh.Spec sp = new ModuleFeedRefresh.Spec("energy_analytics_py", "Energy analytics", k[1], k[0], List.of("price-profile"), true);
            com.ash.drishtiplatform.api.kernel.preview.JobDefinition def = ModuleFeedRefresh.definition(sp, ny);
            assertThat(def.id()).isEqualTo("energy_analytics_py/feed-refresh");
            assertThat(def.when().zone()).as("the zone is given, never the JVM's").isEqualTo(ny);
            Schedule sch = Schedules.of(def.when());
            Instant t = Instant.parse(k[2]);
            Instant end = t.plus(Duration.ofDays(14));
            List<String> fires = new ArrayList<>();
            while (true) {
                t = sch.next(t, ny, null).orElseThrow();
                if (!t.isBefore(end)) {
                    break;
                }
                fires.add(t.toString());
            }
            assertThat(String.join(" ", fires)).as(key).isEqualTo(expected);
        });
    }

    /** A clock the test moves by hand. */
    static final class HandClock extends Clock {
        final AtomicReference<Instant> now;

        HandClock(Instant start) {
            now = new AtomicReference<>(start);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    }

    @Test
    void theRefreshIsAJobOfTheNodesSchedulerOnTheOwnerOnlyAndGoesWithTheModule() throws Exception {
        HandClock clock = new HandClock(Instant.parse("2026-12-07T10:00:00Z"));            // Monday 05:00 New York
        RunExecutor executor = new RunExecutor(new RunJournal(tmp.resolve("jobs/journal"), "n1", clock, Duration.ofDays(7)), JobSettings.DEFAULTS, clock).recover();
        JobService jobs = new JobService(new JobService.Ports(() -> "n1", job -> owns.get(), JobService.PauseLedger.inMemory(clock), (a, j, b, n, r) -> { }, null), executor, JobService.Budgets.DEFAULTS, clock).startWithoutThread();
        try {
            ModuleFeedRefresh r = new ModuleFeedRefresh(tmp.resolve("datafeeds/ledger.jsonl"), jobs, clock, () -> ZoneId.of("America/New_York"),
                    () -> LocalDate.of(2026, 12, 7), m -> owns.get(), m -> on.get(), (sp, date, trigger) -> {
                        recomputed.add(sp.module() + ":" + date + ":" + trigger);
                        return "recomputed";
                    });
            r.arm(spec());
            JobView v = jobs.show("energy_analytics_py/feed-refresh");
            assertThat(v.next()).isEqualTo(Instant.parse("2026-12-07T11:30:00Z"));
            assertThat(v.module()).isEqualTo("energy_analytics_py");

            clock.now.set(Instant.parse("2026-12-07T11:30:00Z"));
            jobs.tick();
            assertThat(jobs.awaitIdle(null, Duration.ofSeconds(10))).isTrue();
            assertThat(recomputed).containsExactly("energy_analytics_py:2026-12-07:schedule");
            assertThat(ledger()).singleElement().asString().contains("\"trigger\":\"schedule\"", "\"status\":\"ok\"");

            owns.set(false);                                                                // another node owns the feed now
            clock.now.set(Instant.parse("2026-12-08T11:30:00Z"));
            jobs.tick();
            assertThat(jobs.awaitIdle(null, Duration.ofSeconds(10))).isTrue();
            assertThat(recomputed).as("not the owner: no run, no row").hasSize(1);
            assertThat(ledger()).hasSize(1);

            r.cancel("energy_analytics_py");
            assertThat(jobs.list()).isEmpty();
            r.arm(new ModuleFeedRefresh.Spec("energy_analytics_py", "Energy analytics", "06:30", "weekdays", List.of("price-profile"), false));
            assertThat(jobs.show("energy_analytics_py/feed-refresh").state()).as("a disabled refresh is listed, never fired").isNotEqualTo("active");
            assertThat(jobs.next("energy_analytics_py/feed-refresh")).as("no fire, so no refused row a day").isEmpty();
            assertThat(r.specs()).hasSize(1);
            r.close();
            assertThat(jobs.list()).isEmpty();
        } finally {
            jobs.close();
            executor.close();
        }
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
