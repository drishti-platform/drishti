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
package com.ash.drishtiplatform.framework.server.jobs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.preview.JobDefinition;
import com.ash.drishtiplatform.api.kernel.preview.JobResult;
import com.ash.drishtiplatform.api.kernel.preview.JobSchedule;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.SwitchLedger;
import com.ash.drishtiplatform.framework.jobs.JobService;
import com.ash.drishtiplatform.framework.jobs.run.RunExecutor;
import com.ash.drishtiplatform.framework.server.genui.GenUiServiceConfiguration;
import com.ash.drishtiplatform.framework.server.placement.PlacementService;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The node's Jobs wiring: one run layer, shared by the GenUI job mode and the scheduler; pauses kept in the switches ledger (scope job)
 * and written by the Jobs admin controller only; placement's answer for cluster-once jobs.
 */
@Tag("kernel")
class JobsWiringTest {

    @TempDir Path data;

    /** What the GenUI service side takes: the RunExecutor bean of the context (as GenUiServiceConfiguration.genUiJobs does). */
    record TakesTheRunLayer(RunExecutor executor) {}

    @Configuration(proxyBeanMethods = false)
    static class Host {
        @Bean
        SwitchLedger ledger() {
            return ledgerInMemory();
        }

        @Bean
        AuditLog audit() {
            return mock(AuditLog.class);
        }

        @Bean
        TakesTheRunLayer genUiSide(RunExecutor executor) {
            return new TakesTheRunLayer(executor);
        }
    }

    /** A switches ledger in memory: set and find, as the real one keeps the newest entry per scope and name. */
    static SwitchLedger ledgerInMemory() {
        SwitchLedger ledger = mock(SwitchLedger.class);
        Map<String, SwitchLedger.Entry> entries = new ConcurrentHashMap<>();
        doAnswer(inv -> {
            Collection<SwitchLedger.Change> changes = inv.getArgument(0);
            List<SwitchLedger.Entry> made = new ArrayList<>();
            for (SwitchLedger.Change c : changes) {
                SwitchLedger.Entry e = new SwitchLedger.Entry(c.scope(), c.name(), c.grantee(), c.on(), inv.getArgument(1), inv.getArgument(2), 1L, "n1",
                        Instant.parse("2027-02-01T12:00:00Z"));
                entries.put(c.scope() + ":" + c.name(), e);
                made.add(e);
            }
            return made;
        }).when(ledger).set(anyCollection(), anyString(), anyString());
        when(ledger.find(anyString(), anyString())).thenAnswer(inv -> Optional.ofNullable(entries.get(inv.getArgument(0) + ":" + inv.getArgument(1))));
        return ledger;
    }

    @Test
    void oneRunLayerPerNodeAndTheGenUiSideGetsTheSameInstance() {
        new ApplicationContextRunner().withUserConfiguration(Host.class, JobsConfiguration.class)
                .withPropertyValues("drishti.data.dir=" + data)
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx.getBeansOfType(RunExecutor.class)).hasSize(1);
                    RunExecutor one = ctx.getBean(RunExecutor.class);
                    assertThat(ctx.getBean(TakesTheRunLayer.class).executor()).isSameAs(one);
                    java.lang.reflect.Field f = JobService.class.getDeclaredField("executor");
                    f.setAccessible(true);
                    assertThat(f.get(ctx.getBean(JobService.class))).isSameAs(one);
                });
        // the GenUI configuration makes no run layer of its own and takes the context's
        List<Method> makers = Arrays.stream(GenUiServiceConfiguration.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(Bean.class) && RunExecutor.class.isAssignableFrom(m.getReturnType())).toList();
        assertThat(makers).as("GenUiServiceConfiguration declares no RunExecutor bean").isEmpty();
        assertThat(Arrays.stream(GenUiServiceConfiguration.class.getDeclaredMethods()).filter(m -> m.getName().equals("genUiJobs")).findFirst().orElseThrow()
                .getParameterTypes()[0]).isEqualTo(RunExecutor.class);
    }

    @Test
    void aPauseIsAnOffEntryOfScopeJobWrittenByTheAdminController() throws Exception {
        SwitchLedger ledger = ledgerInMemory();
        new ApplicationContextRunner().withUserConfiguration(JobsConfiguration.class)
                .withBean(SwitchLedger.class, () -> ledger).withBean(AuditLog.class, () -> mock(AuditLog.class))
                .withPropertyValues("drishti.data.dir=" + data)
                .run(ctx -> {
                    JobService jobs = ctx.getBean(JobService.class);
                    jobs.register(JobDefinition.hostChore("host/purge", null, JobSchedule.at("daily 01:00", ZoneOffset.UTC), JobDefinition.Target.host("purge"),
                            JobDefinition.Where.EVERY_NODE), c -> JobResult.ok(""));
                    Entitlements entitlements = mock(Entitlements.class);
                    Principal admin = mock(Principal.class);
                    when(admin.user()).thenReturn("ana");
                    JobsAdminController c = new JobsAdminController(jobs, entitlements);
                    assertThat(c.pause("host", "purge", new JobsAdminController.Reason("month end"), admin).state()).isEqualTo("paused");
                    SwitchLedger.Entry e = ledger.find(SwitchLedger.JOB, "host/purge").orElseThrow();
                    assertThat(e.on()).isFalse();
                    assertThat(e.actor()).isEqualTo("ana");
                    assertThat(e.reason()).isEqualTo("month end");
                    assertThat(jobs.next("host/purge")).isEmpty();
                    assertThat(c.resume("host", "purge", null, admin).state()).isEqualTo("active");
                    assertThat(ledger.find(SwitchLedger.JOB, "host/purge").orElseThrow().on()).isTrue();
                    assertThatThrownBy(() -> c.pause("host", "nothing", null, admin)).isInstanceOf(DrishtiException.class).hasMessageContaining("no job host/nothing");
                    org.mockito.Mockito.doThrow(new DrishtiException(com.ash.drishtiplatform.api.error.ErrorCode.FORBIDDEN, "administrators only"))
                            .when(entitlements).requireAdmin(any());
                    assertThatThrownBy(() -> c.list(admin)).hasMessageContaining("administrators only");
                });
    }

    @Test
    void aLongJobIdIsKeptInTheLedgerAsItsHeadAndAHash() {
        String id = "banking/" + "x".repeat(100);
        String name = JobsAdminController.switchName(id);
        assertThat(name).hasSize(JobsAdminController.MAX_NAME).startsWith("banking/xxx").contains("~");
        assertThat(JobsAdminController.switchName("host/purge")).isEqualTo("host/purge");
        assertThat(JobsAdminController.switchName(id + "y")).isNotEqualTo(name);
    }

    @Test
    void placementAnswersForClusterOnceJobs() {
        PlacementService placement = mock(PlacementService.class);
        when(placement.ownsModuleFeed("market_data")).thenReturn(true);
        when(placement.ownsSingleton("host/inbox-purge")).thenReturn(false);
        when(placement.ownsSingleton("lake-maintenance.schedules")).thenReturn(true);
        JobSchedule h = JobSchedule.at("hourly", ZoneOffset.UTC);
        assertThat(JobsConfiguration.ownsHere(placement, JobDefinition.of("market_data/feed-refresh", null, h, JobDefinition.Target.feed("market_data")))).isTrue();
        assertThat(JobsConfiguration.ownsHere(placement, JobDefinition.hostChore("host/inbox-purge", null, h, JobDefinition.Target.host("p"),
                JobDefinition.Where.CLUSTER_ONCE))).isFalse();
        assertThat(JobsConfiguration.ownsHere(placement, JobDefinition.hostChore("host/lake-maintenance-a", null, h, JobDefinition.Target.host("m"),
                JobDefinition.Where.CLUSTER_ONCE).ownedBy("lake-maintenance.schedules"))).isTrue();
        assertThat(JobsConfiguration.ownsHere(null, JobDefinition.of("market_data/feed-refresh", null, h, JobDefinition.Target.feed("market_data")))).isTrue();
    }
}
