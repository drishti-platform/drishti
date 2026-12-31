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
package com.ash.drishtiplatform.framework.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Microkernel guards MK-G8, MK-G9, MK-G11 and MK-G14 (docs/architecture/MICROKERNEL.md, section "Guards"): threads, waits, catches and clocks. Each has a
 * shrinking baseline ({@code guards/<id>.baseline}, see {@link GuardBaseline}); a line is {@code file : kind xN}, so one more hit in a
 * file is a NEW violation too.
 */
@Tag("kernel")
class MicrokernelThreadGuardsTest {

    private static final String DH = "kernel/drishti-engine-host/src/main/";

    private static boolean modules(String rel) {
        return rel.startsWith("modules/");
    }

    /** Where the kernel calls engine or module code: the engine host, the module runtime and the server's module and engine hosting. */
    private static boolean hosting(String rel) {
        return rel.startsWith(DH) || rel.startsWith("kernel/drishti-module-runtime/src/main/")
                || rel.startsWith("capabilities/drishti-cap-module-host/src/main/java/com/ash/drishtiplatform/framework/server/modules/")
                || rel.startsWith("capabilities/drishti-cap-cluster/src/main/java/com/ash/drishtiplatform/framework/server/engines/");
    }

    /** MK-G8: no thread outside the kernel's executors, in a module or the engine host. */
    @Test
    void g8NoThreadOutsideTheKernelsExecutors() {
        Map<String, Pattern> kinds = Map.of(
                "Thread.of*", Pattern.compile("\\bThread\\s*\\.\\s*(?:ofVirtual|ofPlatform|startVirtualThread)\\b"),
                "Executors.*", Pattern.compile("\\bExecutors\\s*\\.\\s*\\w+"),
                "new Thread", Pattern.compile("\\bnew\\s+Thread\\s*\\("),
                "new pool", Pattern.compile("\\bnew\\s+(?:ThreadPoolExecutor|ScheduledThreadPoolExecutor|ForkJoinPool)\\b"),
                "common pool", Pattern.compile("\\bForkJoinPool\\s*\\.\\s*commonPool\\b|\\bCompletableFuture\\s*\\.\\s*(?:supply|run)Async\\s*\\("),
                "parallelStream", Pattern.compile("\\.\\s*parallelStream\\s*\\(|\\.\\s*parallel\\s*\\(\\s*\\)"));
        Set<String> found = GuardSources.hits(GuardSources.main(r -> modules(r) || r.startsWith(DH)), kinds, r -> false);
        GuardBaseline.check("mk-g8", "no thread outside the kernel's executors: no Thread.of*, Executors.*, new Thread, common pool or parallelStream in a module or the engine host", found);
    }

    /** MK-G9: the kernel never waits on engine or module code without a bound: no Future.get(), join(), lock(), await() or take() without a time-out. */
    @Test
    void g9NoUnboundedWait() {
        Map<String, Pattern> kinds = Map.of(
                "Future.get()", Pattern.compile("(?i)\\b\\w*(?:future|fut|task|pending|reply|promise|answer)\\w*\\s*\\.\\s*get\\s*\\(\\s*\\)"),
                "join()", Pattern.compile("\\.\\s*join\\s*\\(\\s*\\)"),
                "lock()", Pattern.compile("\\.\\s*(?:lock|lockInterruptibly)\\s*\\(\\s*\\)"),
                "await()", Pattern.compile("\\.\\s*await\\s*\\(\\s*\\)"),
                "take()/acquire()", Pattern.compile("\\.\\s*(?:take|acquire)\\s*\\(\\s*\\)"),
                "wait()", Pattern.compile("\\.\\s*wait\\s*\\(\\s*\\)"));
        Set<String> found = GuardSources.hits(GuardSources.main(MicrokernelThreadGuardsTest::hosting), kinds, r -> false);
        GuardBaseline.check("mk-g9", "ratchet, not proof (a source regex: it cannot tell a host-map lock from a wait on engine code, and misses synchronized): the kernel never waits on engine or module code without a time-out (no Future.get(), join(), lock(), await(), take() without a bound)", found);
    }

    /**
     * MK-G11: errors ({@code Throwable}, {@code Error}) are caught in three places across the family: {@code EngineInstance} and
     * {@code Supervisor} (drishti-engine, guarded there) and, in this repository, only {@code ModuleCallGuard}
     * ({@code kernel/drishti-server/.../server/modules/host/ModuleCallGuard.java}, built by the module call guard lane, decision O4).
     * Until that class exists the allowance matches no file; every catch below is a baseline line.
     */
    @Test
    void g11ErrorsCaughtInThreePlaces() {
        Map<String, Pattern> kinds = Map.of(
                "catch Throwable/Error", Pattern.compile("\\bcatch\\s*\\([^)]*\\b(?:Throwable|Error|VirtualMachineError)\\b[^)]*\\)"));
        String guardFile = "/com/ash/drishtiplatform/framework/server/modules/host/ModuleCallGuard.java";
        List<GuardSources.Source> guard = GuardSources.main(r -> r.endsWith(guardFile));
        assertThat(guard).as("exactly one ModuleCallGuard.java is scanned").hasSize(1);
        assertThat(kinds.get("catch Throwable/Error").matcher(guard.get(0).code()).find())
                .as("the module call guard catches Throwable: the allowance matches a real catch").isTrue();
        Set<String> found = GuardSources.hits(GuardSources.main(r -> true), kinds, r -> r.endsWith(guardFile));
        GuardBaseline.check("mk-g11", "catch (Throwable|Error|VirtualMachineError) only in ModuleCallGuard (server/modules/host, the module call guard) in this repository; EngineInstance and Supervisor are guarded in drishti-engine", found);
    }

    /**
     * A connector's periodic task through its own {@code SourceContext.scheduler()} is not a private clock: the host backs that scheduler with
     * Drishti Jobs (a period of 30 s or more is a job row). A call counts as one when its receiver is {@code <name>.scheduler()} and the file
     * declares {@code <name>} as a {@code SourceContext}; any other receiver (a scheduled executor of the file's own) still counts.
     */
    static final Pattern CONTEXT_SCHEDULER_CALL = Pattern.compile("\\b(\\w+)\\s*\\.\\s*scheduler\\s*\\(\\s*\\)\\s*\\.\\s*(scheduleAtFixedRate|scheduleWithFixedDelay)\\s*\\(");

    /** The file with its calls on a connector context's Jobs-backed scheduler renamed out of the guard's reach, every other call kept. */
    static GuardSources.Source withoutContextSchedulerCalls(GuardSources.Source s) {
        java.util.regex.Matcher m = CONTEXT_SCHEDULER_CALL.matcher(s.code());
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            boolean context = Pattern.compile("\\bSourceContext\\s+" + Pattern.quote(m.group(1)) + "\\b").matcher(s.code()).find();
            String call = m.group();
            m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(context ? call.replace(m.group(2), "jobsTimed") : call));
        }
        m.appendTail(out);
        return new GuardSources.Source(s.rel(), out.toString());
    }

    static Map<String, Pattern> g14Kinds() {
        return Map.of(
                "Thread.sleep", Pattern.compile("\\bThread\\s*\\.\\s*sleep\\s*\\("),
                "TimeUnit sleep", Pattern.compile("\\bTimeUnit\\s*\\.\\s*\\w+\\s*\\.\\s*sleep\\s*\\("),
                "parkNanos", Pattern.compile("\\bparkNanos\\s*\\("),
                "scheduled executor", Pattern.compile("\\b(?:newScheduledThreadPool|newSingleThreadScheduledExecutor)\\s*\\(|\\bnew\\s+ScheduledThreadPoolExecutor\\b"),
                "fixed rate or delay", Pattern.compile("\\.\\s*(?:scheduleAtFixedRate|scheduleWithFixedDelay)\\s*\\("),
                "Timer", Pattern.compile("\\bnew\\s+(?:java\\.util\\.)?Timer\\s*\\("),
                "@Scheduled", Pattern.compile("@(?:Scheduled|EnableScheduling)\\b"),
                "TaskScheduler", Pattern.compile("\\b(?:ThreadPoolTaskScheduler|TaskScheduler)\\b"),
                "cron parser", Pattern.compile("\\b(?:CronExpression|CronTrigger)\\b"));
    }

    @Test
    void g14CountsAPrivateSchedulerButNotAConnectorsJobsBackedOne() {
        GuardSources.Source allowed = new GuardSources.Source("plugins/x/src/main/java/A.java",
                "class A { private SourceContext ctx; void start(SourceContext ctx) { ctx.scheduler().scheduleWithFixedDelay(this::scan, 1, 1, SECONDS); } }");
        GuardSources.Source own = new GuardSources.Source("plugins/x/src/main/java/B.java",
                "class B { ScheduledExecutorService ex = Executors.newScheduledThreadPool(1); void go() { ex.scheduleAtFixedRate(this::scan, 1, 1, SECONDS); } }");
        GuardSources.Source notAContext = new GuardSources.Source("plugins/x/src/main/java/C.java",
                "class C { Holder ctx; void go() { ctx.scheduler().scheduleAtFixedRate(this::scan, 1, 1, SECONDS); } }");
        Set<String> found = GuardSources.hits(List.of(allowed, own, notAContext).stream().map(MicrokernelThreadGuardsTest::withoutContextSchedulerCalls).toList(),
                g14Kinds(), r -> false);
        assertThat(found).containsExactlyInAnyOrder("plugins/x/src/main/java/B.java : scheduled executor x1", "plugins/x/src/main/java/B.java : fixed rate or delay x1",
                "plugins/x/src/main/java/C.java : fixed rate or delay x1");
    }

    /**
     * MK-G14: Drishti Jobs is the one scheduler. No private clock (a scheduled executor, a {@code Timer}, {@code @Scheduled}, a
     * {@code TaskScheduler}, a fixed-rate or fixed-delay task) and no sleep loop ({@code Thread.sleep}, a {@code TimeUnit} sleep,
     * {@code parkNanos}) outside {@code kernel/drishti-jobs}. Counted per file, so one more sleep in a file is a new violation; a clock that
     * moves onto Jobs deletes its line.
     */
    @Test
    void g14NoPrivateClockOutsideJobs() {
        Map<String, Pattern> kinds = g14Kinds();
        Set<String> found = GuardSources.hits(GuardSources.main(r -> true).stream().map(MicrokernelThreadGuardsTest::withoutContextSchedulerCalls).toList(), kinds,
                r -> r.startsWith("kernel/drishti-jobs/"));
        GuardBaseline.check("mk-g14", "Drishti Jobs is the one scheduler: no private clock (scheduled executor, Timer, @Scheduled, TaskScheduler, fixed-rate or fixed-delay task), no cron parser of its own (CronExpression, CronTrigger: Schedules reads every schedule text) and no sleep loop (Thread.sleep, TimeUnit sleep, parkNanos) outside kernel/drishti-jobs, counted per file; a connector's periodic task on its own SourceContext scheduler (backed by Jobs) does not count", found);
    }
}
