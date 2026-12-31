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
package com.ash.drishtiplatform.framework.server.analytics.host.query;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.analytics.ModelQuery;
import com.ash.drishtiplatform.framework.server.analytics.items.Tables;
import com.ash.drishtiplatform.framework.server.model.dataset.Masks;
import com.ash.drishtiplatform.framework.server.model.mq.LoadedDataset;
import com.ash.drishtiplatform.framework.server.model.mq.QueryCaller;
import com.ash.drishtiplatform.framework.server.model.mq.QueryResult;

import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.engine.time.BusinessDateProperties;
import com.ash.drishtiplatform.framework.engine.time.BusinessDates;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.model.dataset.DatasetParser;
import com.ash.drishtiplatform.tools.concurrent.RetryPolicy;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The scheduler that rebuilds datasets on their {@code refresh:}: a clock schedule with the pack's business-day calendar, a failure retried by the shared
 * policy until the attempts are used, and {@code after-load}. The clock is ours, so a day passes in a line.
 */
@Tag("kernel")
class DatasetRefresherTest {

    static final ZoneId NY = ZoneId.of("America/New_York");

    /** A clock the test moves. */
    static final class TestClock extends Clock {
        volatile Instant now;

        TestClock(Instant now) {
            this.now = now;
        }

        @Override
        public ZoneId getZone() {
            return NY;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    /** The lake, failing its first {@code failures} requests for a connector. */
    static final class Flaky implements SourceGateway {
        final TestLake lake;
        final AtomicInteger failures = new AtomicInteger();

        Flaky(TestLake lake) {
            this.lake = lake;
        }

        @Override
        public Optional<SourcePlugin> plugin(String connector, String kind) {
            if (failures.getAndDecrement() > 0) {
                throw new DrishtiException(ErrorCode.QUERY_SOURCE, "connector '" + connector + "' is not running (connection refused)");
            }
            return lake.plugin(connector, kind);
        }

        /** Whether the lake's data versions are given (off: the failures count reads only). */
        volatile boolean versions;

        @Override
        public String dataVersion(String connector, String kind, LocalDate date) {
            return versions ? lake.dataVersion(connector, kind, date) : null;
        }

        @Override
        public List<EntityRef> ids(String kind, LocalDate date, int limit) {
            return lake.ids(kind, date, limit);
        }

        @Override
        public Map<EntityRef, EntityDocument> read(Collection<EntityRef> refs, LocalDate date) {
            return lake.read(refs, date);
        }

        @Override
        public LocalDate currentDate() {
            return lake.currentDate();
        }
    }

    @TempDir Path store;
    TestLake lake;
    Flaky gateway;
    QueryService service;
    TestClock clock;
    DatasetRefresher refresher;
    LoadedDataset ds;
    Path stateFile;

    @BeforeEach
    void setUp() {
        lake = new TestLake(true);
        gateway = new Flaky(lake);
        QueryProperties props = QueryProperties.defaults(store.toString());
        service = new QueryService(props, new DuckDbEngine(props), gateway, Clock.systemUTC());
        clock = new TestClock(java.time.ZonedDateTime.of(2026, 10, 9, 5, 0, 0, 0, NY).toInstant());      // Friday 9 October 2026, 05:00 in New York
    }

    com.ash.drishtiplatform.framework.jobs.JobService jobs;
    com.ash.drishtiplatform.framework.jobs.run.RunExecutor executor;

    /** The node's scheduler on the real clock, made once a test. */
    com.ash.drishtiplatform.framework.jobs.JobService jobs() {
        if (jobs == null) {
            executor = new com.ash.drishtiplatform.framework.jobs.run.RunExecutor(new com.ash.drishtiplatform.framework.jobs.run.RunJournal(store.resolve("jobs"),
                    "n1", Clock.systemUTC(), Duration.ofDays(7)), com.ash.drishtiplatform.framework.jobs.run.JobSettings.DEFAULTS, Clock.systemUTC()).recover();
            jobs = new com.ash.drishtiplatform.framework.jobs.JobService(new com.ash.drishtiplatform.framework.jobs.JobService.Ports(() -> "n1", job -> true,
                    com.ash.drishtiplatform.framework.jobs.JobService.PauseLedger.inMemory(Clock.systemUTC()), (a, j, b, n, r) -> { }, null,
                    d -> java.util.Optional.empty()), executor, null, Clock.systemUTC()).start();
        }
        return jobs;
    }

    @AfterEach
    void tearDown() {
        if (refresher != null) {
            refresher.close();
        }
        if (jobs != null) {
            assertThat(jobs.list()).as("the look goes with the refresher").isEmpty();
            jobs.close();
            executor.close();
        }
        service.close();
    }

    /** The trades of the test lake as one table of the layer, refreshed on {@code schedule}: its own refresh is the dataset's. */
    static String table(String schedule) {
        String s = schedule.startsWith("\"") ? schedule.substring(1, schedule.length() - 1) : schedule;
        return """
                rachana: 3
                table: bi.trades
                version: 1.0.0
                from: { kind: trade, connector: trading-lake }
                columns:
                  desk:      { path: "$.desk", type: string }
                  currency:  { path: "$.ccy", type: string }
                  notional:  { path: "$.notional", type: decimal }
                  mtm:       { path: "$.mtm", type: decimal }
                  tradeDate: { path: "$.tradeDate", type: date }
                materialize: on-load
                refresh: { schedule: "%s" }
                """.formatted(s);
    }

    void start(String refresh, BiRefreshProperties props) {
        DatasetParser.Result r = Tables.dataset(table(refresh));
        assertThat(r.problems().stream().filter(DatasetParser.Problem::error).toList()).isEmpty();
        ds = new LoadedDataset("file:dataset:lake-test", Layers.key("file:dataset:lake-test"), r.dataset(), "h1");
        BusinessDates dates = new BusinessDates(new BusinessDateProperties("USNY", "America/New_York", null, null), clock);
        RetryPolicy retry = new RetryPolicy(true, Duration.ofMillis(50), 2.0, Duration.ofMillis(400), 0.0, 3);
        AuditLog audit = new AuditLog() {
            @Override
            public void recordAllOrThrow(java.util.List<com.ash.drishtiplatform.framework.identity.AuditLog.Event> events) {
                recordAll(events);
            }

            @Override
            public void record(String actor, String action, String subject, String detail) {}

            @Override
            public List<Event> recent(int limit, String subject) {
                return List.of();
            }
        };
        refresher = new DatasetRefresher(service, () -> List.of(ds), props, retry, dates, clock, audit, stateFile);
        refresher.scheduleOn(jobs());       // the after-load wait runs on the scheduler's timer (real time); the tests drive the look by hand
    }

    @SuppressWarnings("unchecked")
    Map<String, Object> dataset() {
        // a table of the layer is refreshed on its own schedule (its job); a refresh asked by a person is the dataset's own state
        Map<String, Object> s = refresher.status(ds);
        if (s.get("dataset") != null) {
            return (Map<String, Object>) s.get("dataset");
        }
        List<Map<String, Object>> tables = (List<Map<String, Object>>) s.get("tables");
        return tables == null || tables.isEmpty() ? null : tables.get(0);
    }

    void awaitStatus(String status) throws InterruptedException {
        for (int i = 0; i < 200 && !status.equals(dataset().get("status")); i++) {
            Thread.sleep(25);
        }
        assertThat(dataset().get("status")).isEqualTo(status);
    }

    @Test
    void aDailyScheduleWaitsForItsTimeThenRebuildsTheLayersAndPlansTheNextRun() throws Exception {
        start("\"daily at 06:00\"", BiRefreshProperties.defaults());
        refresher.tick();
        assertThat(dataset().get("nextRun")).isEqualTo(java.time.ZonedDateTime.of(2026, 10, 9, 6, 0, 0, 0, NY).toInstant().toString());
        assertThat(lake.scans.get()).isZero();
        clock.now = java.time.ZonedDateTime.of(2026, 10, 9, 6, 1, 0, 0, NY).toInstant();
        refresher.tick();
        awaitStatus("ok");
        assertThat(lake.scans.get()).isPositive();
        assertThat(dataset().get("lastRows")).isEqualTo(40L);
        assertThat(dataset().get("lastDate")).isEqualTo("2026-10-09");
        assertThat(dataset().get("trigger")).isEqualTo("schedule");
        assertThat(dataset().get("nextRun")).isEqualTo(java.time.ZonedDateTime.of(2026, 10, 10, 6, 0, 0, 0, NY).toInstant().toString());
        int scans = lake.scans.get();
        refresher.tick();
        assertThat(lake.scans.get()).as("not due again before its next time").isEqualTo(scans);
    }

    @Test
    void theStateAndTheHistoryOfARunSurviveARestart() throws Exception {
        stateFile = store.resolve("refresh").resolve("state.json");
        start("daily 06:00", BiRefreshProperties.defaults());
        refresher.tick();
        clock.now = java.time.ZonedDateTime.of(2026, 10, 9, 6, 1, 0, 0, NY).toInstant();
        refresher.tick();
        awaitStatus("ok");
        Map<String, Object> before = dataset();
        refresher.close();
        assertThat(java.nio.file.Files.isRegularFile(stateFile)).isTrue();
        start("daily 06:00", BiRefreshProperties.defaults());                       // a new process reads the file
        Map<String, Object> after = dataset();
        assertThat(after.get("status")).isEqualTo("ok");
        assertThat(after.get("lastRun")).isEqualTo(before.get("lastRun"));
        assertThat(after.get("nextRun")).isEqualTo(before.get("nextRun")).isEqualTo(java.time.ZonedDateTime.of(2026, 10, 10, 6, 0, 0, 0, NY).toInstant().toString());
        assertThat(after.get("lastRows")).isEqualTo(40L);
        assertThat(after.get("runs")).isEqualTo(1L);
        @SuppressWarnings("unchecked") List<Map<String, Object>> history = (List<Map<String, Object>>) after.get("history");
        assertThat(history).hasSize(1);
        assertThat(history.get(0)).containsEntry("trigger", "schedule").containsEntry("status", "ok").containsEntry("rows", 40L);
        refresher.runNow(ds, "wes");                                                // the next run adds to the history, newest first
        awaitStatus("ok");
        for (int i = 0; i < 100 && ((List<?>) dataset().get("history")).size() < 2; i++) {
            Thread.sleep(25);
        }
        @SuppressWarnings("unchecked") List<Map<String, Object>> two = (List<Map<String, Object>>) dataset().get("history");
        assertThat(two).hasSize(2);
        assertThat(String.valueOf(two.get(0).get("trigger"))).startsWith("manual (wes)");
    }

    @Test
    void aRunInProgressWhenTheServerStoppedIsShownInterruptedAndAnUnreadableFileIsIgnored() throws Exception {
        stateFile = store.resolve("refresh").resolve("state.json");
        java.nio.file.Files.createDirectories(stateFile.getParent());
        java.nio.file.Files.writeString(stateFile, "{\"jobs\":{\"file:dataset:lake-test\":{\"schedule\":\"daily 06:00\",\"status\":\"running\",\"runs\":3,\"history\":[]}}}");
        start("daily 06:00", BiRefreshProperties.defaults());
        assertThat(dataset().get("status")).isEqualTo("interrupted");
        assertThat(dataset().get("runs")).isEqualTo(3L);
        refresher.close();
        java.nio.file.Files.writeString(stateFile, "not json at all");
        start("daily 06:00", BiRefreshProperties.defaults());
        assertThat(dataset().get("status")).isNotEqualTo("interrupted");
    }

    @Test
    void businessDaysUseThePackCalendarAndSkipTheWeekendAndTheHoliday() throws Exception {
        start("business-days 06:00", BiRefreshProperties.defaults());
        refresher.tick();
        clock.now = java.time.ZonedDateTime.of(2026, 10, 9, 6, 1, 0, 0, NY).toInstant();
        refresher.tick();
        awaitStatus("ok");
        // Saturday and Sunday are skipped, and so is Columbus Day (Monday 12 October) in USNY: the next run is Tuesday the 13th
        assertThat(dataset().get("nextRun")).isEqualTo(java.time.ZonedDateTime.of(2026, 10, 13, 6, 0, 0, 0, NY).toInstant().toString());
    }

    @Test
    void aFailureIsRetriedWithTheSharedPolicyAndThenSucceeds() throws Exception {
        start("daily 06:00", BiRefreshProperties.defaults());
        refresher.tick();
        gateway.failures.set(1);
        clock.now = java.time.ZonedDateTime.of(2026, 10, 9, 6, 1, 0, 0, NY).toInstant();
        refresher.tick();
        awaitStatus("retrying");
        assertThat(dataset().get("failures")).isEqualTo(1);
        assertThat(String.valueOf(dataset().get("error"))).contains("connection refused");
        Instant retryAt = Instant.parse(String.valueOf(dataset().get("retryAt")));
        assertThat(Duration.between(clock.now, retryAt)).isEqualTo(Duration.ofMillis(50));       // the first wait of the policy, no jitter
        refresher.tick();
        assertThat(dataset().get("status")).as("the wait is not over").isEqualTo("retrying");
        clock.now = retryAt.plusMillis(1);
        refresher.tick();
        awaitStatus("ok");
        assertThat(dataset().get("failures")).isEqualTo(0);
        assertThat(dataset().get("error")).isNull();
        assertThat(dataset().get("trigger")).isEqualTo("retry");
    }

    @Test
    void whenTheAttemptsAreUsedTheRefreshIsLeftFailedUntilItsNextTime() throws Exception {
        start("daily 06:00", new BiRefreshProperties(null, null, 2, null, null));
        refresher.tick();
        gateway.failures.set(100);
        clock.now = java.time.ZonedDateTime.of(2026, 10, 9, 6, 1, 0, 0, NY).toInstant();
        refresher.tick();
        awaitStatus("retrying");
        clock.now = Instant.parse(String.valueOf(dataset().get("retryAt"))).plusMillis(1);
        refresher.tick();
        awaitStatus("failed");
        assertThat(dataset().get("retryAt")).isNull();
        assertThat(dataset().get("failures")).isEqualTo(2);
    }

    @Test
    void aBurstOfAfterLoadSignalsRefreshesEachDateOnceAndUnchangedDataNotAgain() throws Exception {
        // QA3B-07: every signal arriving while no refresh ran started one more full refresh; one runs and one waits now, each date once
        lake.versions.put(TestLake.DAY1, "files-1");
        lake.versions.put(TestLake.DAY2, "files-1");
        gateway.versions = true;
        start("after-load", new BiRefreshProperties(null, null, null, Duration.ofMillis(20), null));
        lake.scanDelayMillis = 10;
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor();
        java.util.List<java.util.concurrent.Future<?>> sent = new java.util.ArrayList<>();
        for (int c = 0; c < 4; c++) {
            sent.add(pool.submit(() -> {
                for (int i = 0; i < 250; i++) {
                    refresher.onLoad("trade", i % 2 == 0 ? TestLake.DAY1 : TestLake.DAY2);
                }
            }));
        }
        for (var f : sent) {
            f.get();
        }
        pool.shutdown();
        awaitStatus("ok");
        for (int stable = 0, last = -1; stable < 8; ) {                     // until the refreshes are over: no read for 400 ms
            Thread.sleep(50);
            int now = lake.scans.get();
            stable = now == last ? stable + 1 : 0;
            last = now;
        }
        long runs = ((Number) dataset().get("runs")).longValue();
        assertThat(runs).as("refreshes for 1,000 signals over two dates").isBetween(1L, 4L);
        int scans = lake.scans.get();
        for (int i = 0; i < 200; i++) {
            refresher.onLoad("trade", TestLake.DAY1);                    // the same data again
        }
        Thread.sleep(400);
        assertThat(lake.scans.get()).as("the same data is not read again").isEqualTo(scans);
        assertThat(dataset().get("status")).isEqualTo("ok");
    }

    /** The BI store's retention is a job of the node's scheduler on each node, a second after the start; it goes with the query service. */
    @Test
    void theStoreRetentionIsAJobOfTheNodesScheduler() throws Exception {
        java.time.Instant before = java.time.Instant.now();
        service.scheduleTrim(jobs());
        assertThat(jobs.next(QueryService.TRIM_JOB)).hasValueSatisfying(n -> assertThat(n).isBetween(before, before.plusSeconds(5)));
        for (int i = 0; i < 100 && !"done".equals(jobs.show(QueryService.TRIM_JOB).lastState()); i++) {
            Thread.sleep(50);
        }
        assertThat(jobs.show(QueryService.TRIM_JOB).lastState()).as("it ran a second after the start").isEqualTo("done");
        service.close();
        assertThat(jobs.list()).isEmpty();
    }

    @Test
    void theLookIsAJobOfTheNodesSchedulerOnEachNodeEveryTick() {
        start("daily 06:00", new BiRefreshProperties(null, null, null, null, null));
        assertThat(jobs.list()).extracting(com.ash.drishtiplatform.api.kernel.preview.JobView::id).containsExactly(DatasetRefresher.JOB);
        var d = DatasetRefresher.definition(new BiRefreshProperties(null, null, null, null, null));
        assertThat(d.where()).isEqualTo(com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Where.EVERY_NODE);
        assertThat(d.when().every()).isEqualTo(new BiRefreshProperties(null, null, null, null, null).tick());
    }

    @Test
    void afterLoadRunsWhenTheLoadOfAKindTheDatasetReadsArrivesAndNotForOthers() throws Exception {
        start("after-load", new BiRefreshProperties(null, null, null, Duration.ofMillis(10), null));
        refresher.tick();
        clock.now = clock.now.plusSeconds(86_400);
        refresher.tick();
        assertThat(lake.scans.get()).as("a clock does nothing for after-load").isZero();
        refresher.onLoad("cashflow", TestLake.DAY2);
        Thread.sleep(150);
        assertThat(lake.scans.get()).isZero();
        refresher.onLoad("trade", TestLake.DAY1);
        awaitStatus("ok");
        assertThat(dataset().get("lastDate")).isEqualTo("2026-10-08");
        assertThat(dataset().get("lastRows")).isEqualTo(40L);
        assertThat(String.valueOf(dataset().get("trigger"))).startsWith("after-load");
        assertThat(DatasetRefresher.afterLoad(ds.dataset())).isTrue();
    }

    @Test
    void theScheduleVocabularyIsTheSubscriptionsAndABadOneIsAProblemAtValidation() {
        assertThat(com.ash.drishtiplatform.framework.jobs.schedule.Schedules.normaliseRefresh("0 */15 * * *")).isEqualTo("cron 0 0 */15 * * *");
        assertThat(com.ash.drishtiplatform.framework.jobs.schedule.Schedules.normaliseRefresh("daily at 06:00")).isEqualTo("daily 06:00");
        assertThat(com.ash.drishtiplatform.framework.jobs.schedule.Schedules.normaliseRefresh("business days at 07:30")).isEqualTo("business-days 07:30");
        for (String ok : List.of("hourly", "weekly mon 07:00", "monthly last 18:00 business", "after-load trade", "weekdays 18:30")) {
            assertThat(Tables.dataset(table(ok)).problems()).as(ok).noneMatch(DatasetParser.Problem::error);
        }
        DatasetParser.Result bad = Tables.dataset(table("whenever"));
        assertThat(bad.problems()).anyMatch(p -> p.error() && p.path().equals("refresh") && p.message().contains("not a schedule"));
        DatasetParser.Result table = Tables.dataset(table("daily 06:00"));
        assertThat(table.problems().stream().filter(DatasetParser.Problem::error).toList()).isEmpty();
        assertThat(table.dataset().tables().get("trades").schedule()).isEqualTo("daily 06:00");
        assertThat(Dataset.Refresh.NONE.scheduled()).isFalse();
    }

    @Test
    void aRefreshForADateTheSourceHasNoDataForFallsBackToTheLatestAndSaysSo() throws Exception {
        clock.now = java.time.ZonedDateTime.of(2026, 10, 14, 6, 0, 0, 0, NY).toInstant();   // two business days past the last data (9 October)
        start("daily 06:00", BiRefreshProperties.defaults());
        refresher.runNow(ds, "wes");
        awaitStatus("warning");
        assertThat(String.valueOf(dataset().get("error"))).startsWith("warning: 0 rows for 2026-10-1").contains("latest data 2026-10-09");
        assertThat(dataset().get("lastDate")).isEqualTo("2026-10-09");
        assertThat((Long) dataset().get("lastRows")).isPositive();
        QueryCaller risk = new QueryCaller("rita", java.util.Set.of("risk"), true,
                com.ash.drishtiplatform.framework.server.security.UserAttributes.of("rita", List.of("risk"), "", null), Masks.NONE);
        QueryResult r = service.query(ds, new ModelQuery(List.of(), List.of("Count of trades"), List.of(), null, null, List.of(), 100, "auto"), risk, false);
        assertThat(((Number) r.columns().get(0).values()[0]).doubleValue()).as("the dataset answers from the latest date, not from an empty layer").isEqualTo(40.0);
        refresher.runNow(ds, "wes");                                                         // a second refresh keeps it so
        for (int i = 0; i < 200 && "running".equals(dataset().get("status")); i++) {
            Thread.sleep(25);
        }
        QueryResult again = service.query(ds, new ModelQuery(List.of(), List.of("Count of trades"), List.of(), null, null, List.of(), 100, "auto"), risk, false);
        assertThat(((Number) again.columns().get(0).values()[0]).doubleValue()).isEqualTo(40.0);
    }
}
