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
package com.ash.drishti.server.engines;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishti.api.compute.ComputeEngine;
import com.ash.drishti.api.error.DrishtiException;
import com.ash.drishti.api.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

/**
 * The registry (ADMIN_GUIDE.md sections 5 to 8, tests EngineRegistryTest, EngineSwitchLiveTest and EngineDependencyTest): an engine
 * off at start makes no thread and holds nothing, on it does; every dependency refusal with its words (DRS-1021), --with-needs and
 * --with-dependents; a file with frtb-sa on and var off starts with frtb-sa blocked (DRS-1022) and everything else up; off drains the
 * requests in flight then releases; the in-memory lake on says "restart needed"; History and the audit log; an edit by hand takes effect.
 */
@Tag("module")
@Tag("module-banking")
class EngineRegistryTest {

    @TempDir Path dir;

    /** A fake engine that starts a thread named after it, holds 64 MB while it runs and counts its starts and stops. */
    static class Fake implements ComputeEngine {
        final String id;
        volatile Boolean running;
        volatile Thread thread;
        int starts;
        int stops;

        Fake(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public void start() {
            starts++;
            thread = Thread.ofPlatform().name("drishti-test-" + id + "-pool").daemon(true).start(() -> {
                try {
                    Thread.sleep(Long.MAX_VALUE);
                } catch (InterruptedException e) {
                    // stopped
                }
            });
        }

        @Override
        public void stop() {
            stops++;
            Thread t = thread;
            if (t != null) {
                t.interrupt();
                try {
                    t.join(2000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            thread = null;
        }

        @Override
        public long memoryBytes() {
            return thread == null ? 0 : 64L << 20;
        }

        @Override
        public List<String> threadPrefixes() {
            return List.of("drishti-test-" + id + "-");
        }

        @Override
        public void running(boolean on) {
            running = on;
        }

        @Override
        public Boolean running() {
            return running;
        }
    }

    final List<String> audited = new ArrayList<>();
    /** The switch ledger's engine entries of this node (what Admin records after an apply: {@link #admin}). */
    final Map<String, com.ash.drishti.identity.SwitchLedger.Entry> ledger = new java.util.concurrent.ConcurrentHashMap<>();

    final com.ash.drishti.server.switches.Switchboard board = new com.ash.drishti.server.switches.Switchboard() {
        @Override
        public java.util.Optional<com.ash.drishti.identity.SwitchLedger.Entry> engine(String id) {
            return java.util.Optional.ofNullable(ledger.get(id));
        }

        @Override
        public java.util.Optional<com.ash.drishti.identity.SwitchLedger.Entry> connector(String name) {
            return java.util.Optional.empty();
        }

        @Override
        public String node() {
            return "n-aaaaaaaaaa";
        }
    };

    EngineRegistry registry(Map<String, Object> props, Fake... fakes) {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("Config resource 'file [" + dir.resolve("engines") + "/var.yaml]' via location 'x'", props));
        EngineCatalogue c = EngineCatalogue.load();
        EngineFiles files = new EngineFiles(dir.resolve("engines"), n -> null);
        return new EngineRegistry(c, new EngineSwitches(c, env), files, board, new EngineHistory(dir.resolve("history.jsonl")),
                new com.ash.drishti.identity.AuditLog() {
                    @Override
                    public void record(String actor, String action, String subject, String detail) {
                        audited.add(action + " " + subject + " " + actor);
                    }

                    @Override
                    public List<Event> recent(int limit, String subject) {
                        return List.of();
                    }
                }, () -> "node-a", Duration.ofSeconds(2),
                List.of(fakes));
    }

    final List<Fake> made = new ArrayList<>();

    Fake[] all() {
        Fake[] f = {new Fake("var"), new Fake("exposure"), new Fake("sensitivities"), new Fake("frtb-sa"), new Fake("simm"), new Fake("memory-lake")};
        made.addAll(List.of(f));
        return f;
    }

    /** Every fake's thread ends with its test, so no test counts another's threads (the counts are by thread name, JVM-wide). */
    @org.junit.jupiter.api.AfterEach
    void stopTheFakes() {
        made.stream().filter(x -> x.thread != null).forEach(Fake::stop);
    }

    @Test
    void anEngineOffAtStartMakesNoThreadAndHoldsNothingWhileOneOnDoes() {
        Fake[] f = all();
        EngineRegistry r = registry(Map.of("drishti.engines.exposure.enabled", "false"), f);
        assertThat(r.state("var")).isEqualTo(EngineRegistry.State.RUNNING);
        assertThat(r.state("exposure")).isEqualTo(EngineRegistry.State.OFF);
        assertThat(r.state("memory-lake")).as("off as shipped").isEqualTo(EngineRegistry.State.OFF);
        assertThat(f[1].starts).isZero();
        assertThat(ComputeEngine.threadsNamed(f[1].threadPrefixes())).isZero();
        assertThat(f[1].memoryBytes()).isZero();
        assertThat(ComputeEngine.threadsNamed(f[0].threadPrefixes())).isEqualTo(1);
        assertThat(f[0].memoryBytes()).isEqualTo(64L << 20);
        assertThatThrownBy(() -> r.enter("exposure")).isInstanceOf(EngineOffException.class)
                .hasMessageContaining("DRS-1020 Exposure is not running on this server");
        r.apply(List.of(new EngineRegistry.Change("var", false)), "tidy", "ann", false, true);
        assertThat(ComputeEngine.threadsNamed(f[0].threadPrefixes())).as("its threads end").isZero();
    }

    @Test
    void theDependenciesAreEnforcedWithWordsAndTheFlagsAddWhatIsNeeded() {
        Fake[] f = all();
        EngineRegistry r = registry(Map.of(), f);
        assertThatThrownBy(() -> r.apply(List.of(new EngineRegistry.Change("var", false)), "market-risk elsewhere", "ann", false, false))
                .isInstanceOf(DrishtiException.class).extracting(e -> ((DrishtiException) e).errorCode()).isEqualTo(ErrorCode.ENGINE_DEPENDENCY);
        assertThatThrownBy(() -> r.apply(List.of(new EngineRegistry.Change("sensitivities", false)), "x", "ann", false, false))
                .hasMessageContaining("Sensitivities is needed by FRTB-SA and SIMM on this server. Turn them off first, or all three together.");
        assertThat(r.running("var")).as("nothing changed").isTrue();
        // FRTB-SA off, then VaR off: allowed; FRTB-SA on again is refused while VaR is off
        r.apply(List.of(new EngineRegistry.Change("frtb-sa", false), new EngineRegistry.Change("var", false)), "capital on node b", "ann", false, false);
        assertThatThrownBy(() -> r.apply(List.of(new EngineRegistry.Change("frtb-sa", true)), "back", "ann", false, false))
                .hasMessageContaining("FRTB-SA needs VaR on this server: its scopes (desks, books, limit letters) are VaR's")
                .hasMessageContaining("Turn on VaR first, or both together.");
        var out = r.apply(List.of(new EngineRegistry.Change("frtb-sa", true)), "back", "ann", true, false);
        assertThat(out).extracting(EngineRegistry.Outcome::engine).containsExactly("var", "frtb-sa");
        assertThat(r.running("frtb-sa")).isTrue();
        out = r.apply(List.of(new EngineRegistry.Change("sensitivities", false)), "x", "ann", false, true);
        assertThat(out).extracting(EngineRegistry.Outcome::engine).containsExactly("simm", "frtb-sa", "sensitivities");
        assertThat(r.history().newestFirst(50)).anyMatch(c -> "refused".equals(c.outcome()) && c.detail().contains("needed by"));
        assertThat(audited).anyMatch(a -> a.startsWith("engine-refused engine/var"));
        assertThat(audited).anyMatch(a -> a.startsWith("engine-disabled engine/sensitivities ann"));
        assertThatThrownBy(() -> r.apply(List.of(new EngineRegistry.Change("var", true)), " ", "ann", false, false))
                .hasMessageContaining("give a reason");
    }

    @Test
    void frtbOnWithVarOffStartsBlockedAndEverythingElseUp() {
        Fake[] f = all();
        EngineRegistry r = registry(Map.of("drishti.engines.var.enabled", "false", "drishti.engines.frtb-sa.enabled", "true"), f);
        assertThat(r.state("frtb-sa")).isEqualTo(EngineRegistry.State.BLOCKED);
        assertThat(r.reason("frtb-sa")).isEqualTo("FRTB-SA needs VaR on this server, which is off");
        assertThat(f[3].starts).isZero();
        assertThat(r.running()).containsExactly("exposure", "sensitivities", "simm");
    }

    @Test
    void offDrainsTheRequestInFlightThenReleasesAndOnAnswersAgain() throws Exception {
        Fake[] f = all();
        EngineRegistry r = registry(Map.of(), f);
        AutoCloseable inFlight = r.enter("exposure");
        CountDownLatch done = new CountDownLatch(1);
        Thread.ofVirtual().start(() -> {
            r.apply(List.of(new EngineRegistry.Change("exposure", false)), "moved to node b", "ann", false, false);
            done.countDown();
        });
        Thread.sleep(150);
        assertThat(r.state("exposure")).isEqualTo(EngineRegistry.State.STOPPING);
        assertThatThrownBy(() -> r.enter("exposure")).as("the next request").isInstanceOf(EngineOffException.class);
        assertThat(f[1].stops).as("not released while a request runs").isZero();
        inFlight.close();
        assertThat(done.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(f[1].stops).isEqualTo(1);
        assertThat(f[1].memoryBytes()).isZero();
        assertThat(r.history().newestFirst(1).get(0).detail()).contains("1 request(s) in flight finished; 64 MB released");
        r.apply(List.of(new EngineRegistry.Change("exposure", true)), "back", "ann", false, false);
        r.enter("exposure").close();
    }

    @Test
    void theInMemoryLakeOnIsRecordedInTheLedgerAndWaitsForARestart() throws Exception {
        Fake[] f = all();
        EngineRegistry r = registry(Map.of(), f);
        var out = r.apply(List.of(new EngineRegistry.Change("memory-lake", true)), "news feed must not touch disk", "a.sinha", false, false);
        assertThat(out.get(0).outcome()).isEqualTo("restart needed");
        assertThat(r.restartNeeded("memory-lake")).contains("by a.sinha");
        assertThat(r.state("memory-lake")).isEqualTo(EngineRegistry.State.OFF);
        assertThat(out.get(0).detail()).isEqualTo("recorded in the switch ledger; it starts at the next restart");
        assertThat(dir.resolve("engines/memory-lake.yaml")).as("no engine file is written").doesNotExist();
        assertThat(r.ledgerNode()).as("the grantee Admin records the entry for").isEqualTo("n-aaaaaaaaaa");
    }

    @Test
    void anEditByHandTakesEffectWithoutALedgerEntryAndIsRecordedButNotAppliedUnderOne() throws Exception {
        Fake[] f = all();
        EngineRegistry r = registry(Map.of(), f);
        String shipped = Files.readString(Path.of(com.ash.lake.tck.TestRoots.repo(), "modules/banking/engines/simm.yaml"), StandardCharsets.UTF_8);   // the module's default
        Path file = Files.createDirectories(dir.resolve("engines")).resolve("simm.yaml");
        Files.writeString(file, shipped.replace("${DRISHTI_SIMM_ENABLED:true}", "${DRISHTI_SIMM_ENABLED:false}"));
        r.scan();
        assertThat(r.running("simm")).as("no ledger entry: the file's edit takes effect").isFalse();
        var last = r.history().newestFirst(1).get(0);
        assertThat(last.change()).isEqualTo("edited in the file (off)");
        assertThat(last.who()).isEmpty();
        assertThat(last.why()).isEmpty();
        assertThat(last.outcome()).isEqualTo("live");

        r.apply(List.of(new EngineRegistry.Change("simm", true)), "IM back on this node", "ann", false, false);
        ledger.put("simm", new com.ash.drishti.identity.SwitchLedger.Entry("engine", "simm", "n-aaaaaaaaaa", true, "IM back on this node", "ann", 1,
                "n-aaaaaaaaaa", java.time.Instant.now()));                      // what Admin records after the apply
        assertThat(r.running("simm")).isTrue();
        Files.writeString(file, shipped.replace("${DRISHTI_SIMM_ENABLED:true}", "${DRISHTI_SIMM_ENABLED:false}") + "# off again by hand\n");
        r.scan();
        assertThat(r.running("simm")).as("the ledger's entry stays in force").isTrue();
        last = r.history().newestFirst(1).get(0);
        assertThat(last.change()).isEqualTo("edited in the file (off)");
        assertThat(last.outcome()).isEqualTo("not applied");
        assertThat(last.detail()).contains("the switch ledger's entry (on, by ann").contains("stays in force");
        assertThat(audited).anyMatch(a -> a.startsWith("engine-file-edited engine/simm"));
    }

    /** Admin -> Engines' answer within its budget (owner 2026-11-09: the page took "forever"): one engine's figures slow on purpose. */
    @Test
    @SuppressWarnings("unchecked")
    void aSlowEnginesFiguresNeverHoldTheEnginesAnswer() {
        Fake[] f = all();
        f[0] = new Fake("var") {
            @Override
            public long memoryBytes() {
                try {
                    Thread.sleep(5_000);                      // a probe that hangs
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return 1;
            }
        };
        EngineRegistry r = registry(Map.of(), f);
        EngineAdminController c = new EngineAdminController(r, new EngineCluster(r, () -> null, () -> null), null, null);
        long t0 = System.nanoTime();
        Map<String, Object> view = c.view();
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertThat(ms).as("the answer's time").isLessThan(1_000);
        List<Map<String, Object>> rows = (List<Map<String, Object>>) view.get("engines");
        Map<String, Object> var = rows.stream().filter(x -> "var".equals(x.get("id"))).findFirst().orElseThrow();
        assertThat(var.get("answering")).isEqualTo(false);
        assertThat(var.get("state")).isEqualTo("running");
        Map<String, Object> exp = rows.stream().filter(x -> "exposure".equals(x.get("id"))).findFirst().orElseThrow();
        assertThat(exp.get("answering")).isEqualTo(true);
        assertThat(exp.get("memoryBytes")).isEqualTo(64L << 20);
        assertThat(exp.get("threads")).as("the same count as one look per engine").isEqualTo(ComputeEngine.threadsNamed(f[1].threadPrefixes()));
    }
}
