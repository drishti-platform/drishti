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
package com.ash.drishtiplatform.framework.server.hot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

/** The node wiring (i12 H5): settings through the environment, the folder next to the data, a refused overlap, stop. */
@Tag("kernel")
class HotMemoryConfigurationTest {

    @TempDir
    Path tmp;

    private HotMemoryConfiguration.HotNode node(MockEnvironment env) throws Exception {
        var f = new StaticListableBeanFactory();
        return new HotMemoryConfiguration().hotNode(env, f.getBeanProvider(com.ash.drishtiplatform.framework.server.loads.LoadService.class),
                f.getBeanProvider(com.ash.drishtiplatform.framework.engine.time.BusinessDates.class),
                f.getBeanProvider(com.ash.drishtiplatform.framework.engine.source.SourceRegistry.class),
                f.getBeanProvider(com.ash.drishtiplatform.framework.jobs.JobService.class));
    }

    @Test
    void defaultsLiveUnderTheDataFolderAndEveryKeyIsReadFromTheEnvironment() throws Exception {
        MockEnvironment env = new MockEnvironment().withProperty("drishti.data.dir", tmp.toString()).withProperty("drishti.hot.resident-dates", "3")
                .withProperty("drishti.hot.window-dates", "7").withProperty("drishti.net.node-id", "Node A").withProperty("drishti.hot.resident.mode", "touch");
        var node = node(env);
        try {
            assertThat(node.service().config().dir()).isEqualTo(tmp.resolve("hot").resolve("node-a"));
            assertThat(node.service().config().residentDates()).isEqualTo(3);
            assertThat(node.service().config().windowDates()).isEqualTo(7);
            assertThat(node.service().residentMode()).isEqualTo("touch");
            assertThat(tmp.resolve("hot")).isDirectory();
            assertThat(new HotMemoryConfiguration().hotMemory(node)).isSameAs(node.service());
        } finally {
            node.stop();
        }
        assertThat(node.timers().isShutdown()).isTrue();
    }

    @Test
    void theTickTheKeeperAndTheWarmUpAreJobsOfTheNodesSchedulerOnEveryNode() throws Exception {
        java.time.Clock clock = java.time.Clock.fixed(java.time.Instant.parse("2027-02-01T12:00:00Z"), java.time.ZoneOffset.UTC);
        var executor = new com.ash.drishtiplatform.framework.jobs.run.RunExecutor(new com.ash.drishtiplatform.framework.jobs.run.RunJournal(tmp.resolve("jobs"), "n1",
                clock, java.time.Duration.ofDays(7)), com.ash.drishtiplatform.framework.jobs.run.JobSettings.DEFAULTS, clock).recover();
        var jobs = new com.ash.drishtiplatform.framework.jobs.JobService(new com.ash.drishtiplatform.framework.jobs.JobService.Ports(() -> "n1", job -> false,
                com.ash.drishtiplatform.framework.jobs.JobService.PauseLedger.inMemory(clock), (a, j, b, n, r) -> { }, null, d -> java.util.Optional.empty()),
                executor, com.ash.drishtiplatform.framework.jobs.JobService.Budgets.DEFAULTS, clock).startWithoutThread();
        MockEnvironment env = new MockEnvironment().withProperty("drishti.data.dir", tmp.toString()).withProperty("drishti.hot.resident.mode", "touch")
                .withProperty("drishti.hot.warmup.at", "06:00").withProperty("drishti.hot.warmup.zone", "America/New_York");
        var f = new StaticListableBeanFactory();
        f.addBean("jobs", jobs);
        var node = new HotMemoryConfiguration().hotNode(env, f.getBeanProvider(com.ash.drishtiplatform.framework.server.loads.LoadService.class),
                f.getBeanProvider(com.ash.drishtiplatform.framework.engine.time.BusinessDates.class),
                f.getBeanProvider(com.ash.drishtiplatform.framework.engine.source.SourceRegistry.class),
                f.getBeanProvider(com.ash.drishtiplatform.framework.jobs.JobService.class));
        try {
            assertThat(jobs.list()).extracting(com.ash.drishtiplatform.api.kernel.preview.JobView::id).containsExactlyInAnyOrder("host/hot-tick", "host/hot-keeper");
            assertThat(jobs.next("host/hot-tick")).contains(java.time.Instant.parse("2027-02-01T12:00:30Z"));   // 30 s after the start, as the tick was
            node.warmup().start();
            assertThat(jobs.show("host/hot-warmup").next()).as("06:00 New York plus the node's delay")
                    .isBetween(java.time.Instant.parse("2027-02-02T11:00:00Z"), java.time.Instant.parse("2027-02-02T11:00:59Z"));
        } finally {
            node.stop();
            jobs.close();
            executor.close();
        }
        assertThat(jobs.list()).as("the jobs go with the node").isEmpty();
    }

    @Test
    void theTickAndTheKeeperNeverRunAtTheSameTime() throws Exception {
        java.util.concurrent.atomic.AtomicReference<java.time.Instant> now = new java.util.concurrent.atomic.AtomicReference<>(java.time.Instant.parse("2027-02-01T12:00:00Z"));
        java.time.Clock clock = new java.time.Clock() {
            @Override
            public java.time.ZoneId getZone() {
                return java.time.ZoneOffset.UTC;
            }

            @Override
            public java.time.Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public java.time.Instant instant() {
                return now.get();
            }
        };
        var executor = new com.ash.drishtiplatform.framework.jobs.run.RunExecutor(new com.ash.drishtiplatform.framework.jobs.run.RunJournal(tmp.resolve("jobs2"), "n1",
                clock, java.time.Duration.ofDays(7)), com.ash.drishtiplatform.framework.jobs.run.JobSettings.DEFAULTS, clock).recover();
        var jobs = new com.ash.drishtiplatform.framework.jobs.JobService(new com.ash.drishtiplatform.framework.jobs.JobService.Ports(() -> "n1", job -> true,
                com.ash.drishtiplatform.framework.jobs.JobService.PauseLedger.inMemory(clock), (a, j, b, n, r) -> { }, null, d -> java.util.Optional.empty()),
                executor, com.ash.drishtiplatform.framework.jobs.JobService.Budgets.DEFAULTS, clock).startWithoutThread();
        java.util.concurrent.atomic.AtomicInteger inside = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicInteger most = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicInteger runs = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.CountDownLatch first = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        Runnable slow = () -> {
            most.accumulateAndGet(inside.incrementAndGet(), Math::max);
            runs.incrementAndGet();
            first.countDown();
            try {
                release.await(10, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            inside.decrementAndGet();
        };
        org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(getClass());
        try {
            HotMemoryConfiguration.every(jobs, HotMemoryConfiguration.TICK, java.time.Duration.ofSeconds(30), "tick", slow, log);
            HotMemoryConfiguration.every(jobs, HotMemoryConfiguration.KEEPER, java.time.Duration.ofSeconds(30), "keeper", slow, log);
            now.set(now.get().plusSeconds(30));
            jobs.tick();                                               // both due: one runs, the other waits for it
            assertThat(first.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            Thread.sleep(200);
            assertThat(runs).as("the second waits while the first runs").hasValue(1);
            release.countDown();
            assertThat(jobs.awaitIdle(null, java.time.Duration.ofSeconds(10))).isTrue();
            assertThat(runs).as("then it runs").hasValue(2);
            assertThat(most).as("never both at once").hasValue(1);
        } finally {
            jobs.close();
            executor.close();
        }
    }

    @Test
    void aHotFolderOnTheDataTmpFolderIsRefusedAtStart() throws Exception {
        Files.createDirectories(tmp.resolve("tmp"));
        MockEnvironment env = new MockEnvironment().withProperty("drishti.data.dir", tmp.toString()).withProperty("drishti.hot.dir", tmp.resolve("tmp").toString());
        assertThatThrownBy(() -> node(env)).isInstanceOf(HotPathRefused.class).hasMessageContaining("overlaps");
    }

    @Test
    void windowSmallerThanResidentIsRefusedInWords() {
        MockEnvironment env = new MockEnvironment().withProperty("drishti.data.dir", tmp.toString()).withProperty("drishti.hot.resident-dates", "20");
        assertThatThrownBy(() -> node(env)).hasMessageContaining("window-dates");
    }

    @Test
    void anEmptyWarmUpTimeTurnsTheClockOff() {
        assertThat(HotConfig.from(java.util.Map.of("drishti.hot.warmup.at", "")::get, tmp).warmupAt()).isEmpty();
        assertThat(HotConfig.from(java.util.Map.<String, String>of()::get, tmp).warmupAt()).isEqualTo("06:00");
    }
}
