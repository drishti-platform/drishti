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
package com.ash.drishtiplatform.framework.server.home;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.hot.HotScope;
import com.ash.drishtiplatform.api.kernel.home.HomeData;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.engine.time.BusinessDateProperties;
import com.ash.drishtiplatform.framework.engine.time.BusinessDates;
import com.ash.drishtiplatform.api.extension.Extensions;
import com.ash.drishtiplatform.api.kernel.home.FactSource;
import com.ash.drishtiplatform.api.kernel.home.HomeTable;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.api.RecordReads;
import com.ash.drishtiplatform.framework.server.api.Searches;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CopyOnWriteArrayList;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * i12 H8-4: the home snapshot runs on a timer thread, with no request: it is its own unit of work, so the hot books its engines read are held
 * by a reader scope of its own (a read with no scope is refused when {@code drishti.hot.strict-scopes} is on and counted otherwise). The
 * scope's name carries the day, never a person.
 */
@Tag("kernel")
class HomeUnitsOfWorkScopeTest {

    @TempDir
    Path data;

    @Test
    void theSnapshotReadsEveryFollowedMeasureInsideAScopeOfItsOwn() {
        List<String> seen = new ArrayList<>();
        RoleHomesTest.FakeVar var = new RoleHomesTest.FakeVar() {
            @Override
            public List<HomeData.MeasureValue> values(Principal p, String m, String kind, LocalDate d) {
                seen.add(HotScope.active() ? HotScope.currentName() : "NO SCOPE");
                return super.values(p, m, kind, d);
            }
        };
        Clock fixed = Clock.fixed(Instant.parse("2026-11-20T18:00:00Z"), ZoneOffset.UTC);
        HomeClock clock = new HomeClock(new BusinessDates(new BusinessDateProperties(null, "UTC", null, "2026-11-20"), fixed), fixed);
        assertFalse(HotScope.active(), "the test thread has no scope");
        new MeasureSnapshotJob(RoleHomesTest.fixtureCatalogue(data), new HomeStore(data, 30), clock, List.of(var))
                .run(LocalDate.parse("2026-11-19"), LocalTime.parse("17:00"));
        assertFalse(seen.isEmpty(), "the followed measures were asked");
        assertTrue(seen.stream().allMatch("home-snapshot 2026-11-19"::equals), "every ask inside the snapshot's scope: " + seen);
        assertFalse(HotScope.active(), "the scope ended with the snapshot");
    }

    /** The look for the cut-off is a job of the node's scheduler: every minute on each node, the first 30 s after the start; a look takes the snapshot. */
    @Test
    void theSnapshotLookIsAJobOfTheNodesSchedulerAndItsRunTakesTheSnapshot() throws Exception {
        Clock fixed = Clock.fixed(Instant.parse("2026-11-20T18:00:00Z"), ZoneOffset.UTC);
        HomeClock clock = new HomeClock(new BusinessDates(new BusinessDateProperties(null, "UTC", null, "2026-11-20"), fixed), fixed);
        var executor = new com.ash.drishtiplatform.framework.jobs.run.RunExecutor(new com.ash.drishtiplatform.framework.jobs.run.RunJournal(data.resolve("jobs"),
                "n1", fixed, java.time.Duration.ofDays(7)), com.ash.drishtiplatform.framework.jobs.run.JobSettings.DEFAULTS, fixed).recover();
        var jobs = new com.ash.drishtiplatform.framework.jobs.JobService(new com.ash.drishtiplatform.framework.jobs.JobService.Ports(() -> "n1", job -> false,
                com.ash.drishtiplatform.framework.jobs.JobService.PauseLedger.inMemory(fixed), (a, j, b, n, r) -> { }, null, d -> java.util.Optional.empty()),
                executor, null, fixed).startWithoutThread();
        HomeStore store = new HomeStore(data, 30);
        MeasureSnapshotJob snapshots = new MeasureSnapshotJob(RoleHomesTest.fixtureCatalogue(data), store, clock, List.of(new RoleHomesTest.FakeVar()));
        try {
            snapshots.start(jobs);
            assertTrue(jobs.next(MeasureSnapshotJob.JOB).orElseThrow().equals(Instant.parse("2026-11-20T18:00:30Z")), "the first look 30 s after the start");
            assertTrue(MeasureSnapshotJob.definition().where() == com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Where.EVERY_NODE);
            assertFalse(store.hasSnapshot(LocalDate.parse("2026-11-20")));
            jobs.runNow(MeasureSnapshotJob.JOB, "admin", null);
            assertTrue(jobs.awaitIdle(null, java.time.Duration.ofSeconds(10)));
            assertTrue(store.hasSnapshot(LocalDate.parse("2026-11-20")), "18:00 is past the 17:00 cut-off: the look took today's snapshot");
        } finally {
            snapshots.close();
            assertTrue(jobs.list().isEmpty(), "the job goes with the service");
            jobs.close();
            executor.close();
        }
    }

    /**
     * The Home facts are computed on a virtual thread of their own whose future outlives the request: the engine's {@code FactSource} reads
     * inside a scope named by the day, never a person (the name is shown in the hot memory's status).
     */
    @Test
    void theFactsComputationReadsInsideAScopeOfItsOwnNamedByTheDay() throws Exception {
        LocalDate day = LocalDate.of(2026, 9, 30);
        Path pack = Files.createDirectories(data.resolve("fixture-pack/config")).getParent();
        Files.writeString(pack.resolve("config/facts.yaml"), """
                facts: 2
                items:
                  - id: node-over-limit
                    domain: Fixture
                    title: A node over its limit
                    steps:
                      - { as: base, fixture: /tree }
                      - { as: top, let: "first(base.nodes)" }
                      - { as: other, let: "base.nodes[1]" }
                    when: "top.load > 1"
                    text: "{top.name} is at **{top.load|pct}** of its limit."
                    why: "Its neighbour {other.name} is at {other.load|pct}."
                    picture:
                      type: bars
                      caption: "Share of the limit used, {asOf}"
                      bars:
                        - { label: "{top.name}", value: top.load, format: pct, tone: alert }
                        - { label: "{other.name}", value: other.load, format: pct }
                    open: "NODE {top.id}"
                    what: Limit
                  - id: never-answered
                    domain: Fixture
                    steps:
                      - { as: x, fixture: /unanswered }
                    text: "{x.name}"
                    open: "NODE X"
                """);
        PackRegistry registry = PackRegistry.of(List.of(new Pack("fixture-pack", "1", "Fixture pack", "", pack, Map.of())));
        PackAccess access = mock(PackAccess.class);
        when(access.active(any())).thenReturn(List.of("fixture-pack"));
        when(access.isEnabled(any())).thenReturn(true);
        when(access.hidden(any())).thenReturn(false);
        List<String> scopes = new CopyOnWriteArrayList<>();
        Runnable withdraw = Extensions.add(FactSource.class, "scope-test", new FactSource() {
            @Override
            public String engine() {
                return "fixture";
            }

            @Override
            public Object get(Principal p, LocalDate d, String path, Map<String, String> params) {
                scopes.add(HotScope.active() ? HotScope.currentName() : "NO SCOPE");
                return Map.of("nodes", List.of(Map.of("id", "N-1", "name", "Alpha", "load", 2.5), Map.of("id", "N-2", "name", "Beta", "load", 0.5)));
            }
        });
        try {
            new HomeFacts(registry, access, mock(Searches.class), mock(RecordReads.class), new ObjectMapper())
                    .rows(new HomeTable.Context(new Principal("rita", List.of("risk")), null, day, day.minusDays(1)));
        } finally {
            withdraw.run();
        }
        assertFalse(scopes.isEmpty(), "the engine was asked");
        assertTrue(scopes.stream().allMatch("home-facts 2026-09-30"::equals), "every ask inside the facts' own scope: " + scopes);
    }
}
