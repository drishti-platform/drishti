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
package com.ash.drishtiplatform.framework.enginehost;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.testkit.EngineFaultJar;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.host.BudgetPool;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Design S2 (i9b review B3, spec S2h): each hosted engine's budget is a slice of the host's one engines pool, never a share of the heap read
 * by the host. A slice is a floor (always given) with a loan from the pool's room up to its ceiling; heap pressure takes the loans back; a
 * neighbour inside its floor takes them back too; a quarantined engine gives its bytes back and leaves the pool; shares that sum over the
 * pool are scaled, explicit {@code memory-mb} over it is off in words ({@code ENG-1016}, T-S2-4). The fault engines hold bytes on
 * {@code hold:<bytes>}.
 */
@Tag("kernel")
class EngineSlicesTest {

    static final long MB = 1L << 20;
    static final long HEAP = 100 * MB;

    /** An engine file of the fault JAR with these {@code limits} lines. */
    static String file(String id, String limits) {
        return "drishti:\n  engines:\n    " + id + ":\n      enabled: true\n      access:\n        visibility: row-rules\n      limits:\n"
                + "        start-timeout: 30\n" + limits;
    }

    static EngineHost host(Path root, long pool, String faulty, String neighbour) throws IOException {
        EngineFaultJar.build(Files.createDirectories(root.resolve("lib/engines")));
        Path config = Files.createDirectories(root.resolve("config/engines"));
        Files.writeString(config.resolve(EngineFaultJar.FAULTY + ".yaml"), file(EngineFaultJar.FAULTY, faulty));
        Files.writeString(config.resolve(EngineFaultJar.NEIGHBOUR + ".yaml"), file(EngineFaultJar.NEIGHBOUR, neighbour));
        EngineHost host = FaultHome.host(EngineHostSettings.of(k -> null, root, root.resolve("config"), root.resolve("data")));
        host.memory(HEAP, pool);
        return host;
    }

    static HostedEngine.Ask hold(long bytes) {
        return FaultHome.ask("hold:" + bytes);
    }

    static long borrowed(HostedEngine h) {
        return ((Number) h.budgetView().get("borrowedBytes")).longValue();
    }

    static long used(HostedEngine h) {
        return ((Number) h.budgetView().get("usedBytes")).longValue();
    }

    @Test
    void anEngineOverItsFloorBorrowsAndHeapPressureTakesTheLoanBack(@TempDir Path root) throws Exception {
        EngineHost host = host(root, 40 * MB, "        memory-share: 0.1\n", "        memory-share: 0.1\n");
        try {
            host.start();
            HostedEngine faulty = host.require(EngineFaultJar.FAULTY);
            FaultHome.assertRunning(faulty);
            assertThat(faulty.slice().floor()).as(faulty.slice().words()).isEqualTo(10 * MB);
            assertThat(faulty.slice().ceiling()).as("a share alone has no ceiling but the pool").isEqualTo(Long.MAX_VALUE);
            faulty.ask(hold(15 * MB), FaultHome.ANN);
            assertThat(used(faulty)).isEqualTo(15 * MB);
            assertThat(borrowed(faulty)).as("over its floor of 10 MB: a loan from the pool").isEqualTo(5 * MB);
            assertThat(host.pool().used()).isEqualTo(15 * MB);

            assertThat(host.yieldWarm(Long.MAX_VALUE)).as("heap pressure: the loan given back").isGreaterThanOrEqualTo(5 * MB);
            assertThat(borrowed(faulty)).isZero();
            assertThat(faulty.sessionsOpen()).as("its warm session closed (no call held it)").isZero();
            assertThat(host.pool().used()).isZero();
            faulty.ask(hold(MB), FaultHome.ANN);
            assertThat(used(faulty)).as("the engine still serves after the yield").isEqualTo(MB);
        } finally {
            host.close();
        }
    }

    @Test
    void aNeighbourInsideItsFloorTakesTheLoanBackAndAReservationPastTheCeilingIsRefused(@TempDir Path root) throws Exception {
        EngineHost host = host(root, 40 * MB, "        memory-share: 0.1\n        memory-mb: 36\n", "        memory-share: 0.2\n");
        try {
            host.start();
            HostedEngine faulty = host.require(EngineFaultJar.FAULTY);
            HostedEngine neighbour = host.require(EngineFaultJar.NEIGHBOUR);
            faulty.ask(hold(35 * MB), FaultHome.ANN);
            assertThat(borrowed(faulty)).as("35 MB on a floor of 10 MB, under its ceiling of 36 MB").isEqualTo(25 * MB);

            neighbour.ask(hold(15 * MB), FaultHome.ANN);                 // inside its floor of 20 MB: always given
            assertThat(used(neighbour)).isEqualTo(15 * MB);
            assertThat(borrowed(faulty)).as("the pool went over: the borrower gave its loan back to the neighbour's floor").isZero();
            assertThat(host.pool().used()).isLessThanOrEqualTo(host.pool().total());

            assertThatThrownBy(() -> faulty.ask(hold(40 * MB), FaultHome.ANN)).isInstanceOfSatisfying(EngineException.class, e -> {
                assertThat(e.code()).isEqualTo("ENG-5002");
                assertThat(e.getMessage()).as("refused in words").contains("more than the engine may ever hold");
            });
            assertThat(((Number) faulty.budgetView().get("refusals")).longValue()).isEqualTo(1);
        } finally {
            host.close();
        }
    }

    @Test
    void aQuarantinedEngineGivesItsBytesBackAndLeavesThePool(@TempDir Path root) throws Exception {
        EngineHost host = host(root, 40 * MB, "        memory-share: 0.1\n", "        memory-share: 0.1\n");
        try {
            host.start();
            HostedEngine faulty = host.require(EngineFaultJar.FAULTY);
            HostedEngine neighbour = host.require(EngineFaultJar.NEIGHBOUR);
            faulty.ask(hold(15 * MB), FaultHome.ANN);
            neighbour.ask(hold(2 * MB), FaultHome.ANN);
            BudgetPool pool = host.pool();
            assertThat(pool.used()).isEqualTo(17 * MB);
            assertThat(pool.members()).hasSize(2);

            assertThatThrownBy(() -> faulty.ask(FaultHome.ask("oom"), FaultHome.ANN)).isInstanceOfSatisfying(EngineException.class,
                    e -> assertThat(e.code()).isEqualTo("ENG-5027"));
            assertThat(pool.used()).as("the quarantined engine's 15 MB came back; the neighbour's stay").isEqualTo(2 * MB);
            long until = System.nanoTime() + 10_000_000_000L;           // the release runs on the quarantined generation's own thread: the bytes first, the leave last
            while (pool.members().size() > 1 && System.nanoTime() < until) {
                Thread.sleep(20);
            }
            assertThat(pool.members()).as("its budget left the pool").hasSize(1);
            assertThat(used(faulty)).isZero();
            neighbour.ask(hold(30 * MB), FaultHome.ANN);                 // the room it held is the neighbour's to borrow
            assertThat(used(neighbour)).isEqualTo(32 * MB);
        } finally {
            host.close();
        }
    }

    @Test
    void sharesOverThePoolAreScaledAndExplicitMemoryOverItIsOffInWords(@TempDir Path root) throws Exception {
        EngineHost scaled = host(root.resolve("a"), 20 * MB, "        memory-share: 0.2\n", "        memory-share: 0.2\n");
        try {
            scaled.start();
            for (String id : new String[] {EngineFaultJar.FAULTY, EngineFaultJar.NEIGHBOUR}) {
                HostedEngine h = scaled.require(id);
                assertThat(h.slice().floor()).as("two shares of 20 MB on a pool of 20 MB: each scaled to half").isEqualTo(10 * MB);
                assertThat(h.slice().words()).contains("scaled to 50%");
                FaultHome.assertRunning(h);
            }
        } finally {
            scaled.close();
        }
        EngineHost explicit = host(root.resolve("b"), 40 * MB, "        memory-mb: 30\n", "        memory-mb: 30\n");
        try {
            explicit.start();
            HostedEngine first = explicit.require(EngineFaultJar.FAULTY);
            HostedEngine second = explicit.require(EngineFaultJar.NEIGHBOUR);
            FaultHome.assertRunning(first);
            assertThat(first.slice().floor()).isEqualTo(30 * MB);
            assertThat(first.slice().ceiling()).as("memory-mb alone: floor and ceiling").isEqualTo(30 * MB);
            assertThat(second.startable()).isFalse();
            assertThat(second.code()).isEqualTo("ENG-1016");
            assertThat(second.words()).as(second.words()).contains("does not fit the engines pool of 40 MB").contains("memory-mb sum 60 MB");
        } finally {
            explicit.close();
        }
    }

    @Test
    void anEngineFileWithoutMemoryTakesTheDefaultShareNeverAQuarterOfTheHeap(@TempDir Path root) throws Exception {
        EngineHost host = host(root, 40 * MB, "", "");
        try {
            host.start();
            HostedEngine faulty = host.require(EngineFaultJar.FAULTY);
            assertThat(faulty.slice().floor()).isEqualTo((long) (HEAP * EngineHost.DEFAULT_SHARE));
            assertThat(faulty.slice().words()).contains("the default share");
        } finally {
            host.close();
        }
    }

    /**
     * Lane P5: the six engine files the build ships (Drishti Risk's market-risk and ccr, the four platform engines) name their floors as shares
     * of the heap; with every one of the six switched on they fit the engines pool (heap x (squeeze-at 0.85 - cache share 0.35 - in-flight
     * share 0.25) = a quarter) at 1024m and at 1536m, so the host never writes its scaling line for the shipped files.
     */
    @Test
    void theShippedEngineFilesFitTheEnginesPoolAtOneAndAHalfGigabytesAndAt1024m() throws IOException {
        String root = System.getProperty("lake.repo.root");       // anchored on lake.repo.root (TestPathsGuardTest), never the working folder
        if (root == null) {
            throw new IllegalStateException("lake.repo.root is not set: run the test through Maven (the root pom names it)");
        }
        Path folder = Path.of(root).resolve("config/engines").normalize();
        java.util.regex.Pattern share = java.util.regex.Pattern.compile("(?m)^\\s+memory-share:\\s*([0-9.]+)");
        java.util.Map<String, Double> shares = new java.util.TreeMap<>();
        try (java.util.stream.Stream<Path> files = Files.list(folder)) {
            for (Path f : files.filter(x -> x.getFileName().toString().endsWith(".yaml")).toList()) {
                java.util.regex.Matcher m = share.matcher(Files.readString(f));
                if (m.find()) {
                    shares.put(f.getFileName().toString().replace(".yaml", ""), Double.parseDouble(m.group(1)));
                }
            }
        }
        assertThat(shares.keySet()).as("every file of the shipped engines that names a floor").containsExactly("capacity",
                "indicators", "python");   // the platform engines (a domain application ships its own engine files)
        double sum = shares.values().stream().mapToDouble(Double::doubleValue).sum();
        for (long heapMb : new long[] {1024, 1536}) {
            long heap = heapMb * MB;
            long pool = (long) (heap * (0.85 - 0.35 - 0.25));
            long floors = shares.values().stream().mapToLong(v -> (long) (heap * v)).sum();
            assertThat(floors).as("the floors at " + heapMb + "m (" + sum + " of the heap) against the engines pool of " + (pool >> 20) + " MB").isLessThanOrEqualTo(pool);
        }
    }

    /** A share alone (market-risk's default now): no ceiling but the pool; reservations beyond the pool are refused, and a neighbour's floor stays reservable. */
    @Test
    void aShareAloneHasNoCeilingButThePoolAndTheSecondReservationBeyondItIsRefused(@TempDir Path root) throws Exception {
        EngineHost host = host(root, 40 * MB, "        memory-share: 0.1\n        memory-mb: 0\n", "        memory-share: 0.2\n");
        try {
            host.start();
            HostedEngine faulty = host.require(EngineFaultJar.FAULTY);
            HostedEngine neighbour = host.require(EngineFaultJar.NEIGHBOUR);
            assertThat(faulty.slice().ceiling()).as("memory-mb 0: no ceiling").isEqualTo(Long.MAX_VALUE);
            faulty.ask(hold(30 * MB), FaultHome.ANN);                  // 20 MB over its floor, borrowed from the pool
            neighbour.ask(hold(15 * MB), FaultHome.ANN);               // the neighbour's own floor is still given
            assertThat(used(neighbour)).isEqualTo(15 * MB);
            assertThatThrownBy(() -> faulty.ask(hold(45 * MB), FaultHome.ANN)).as("beyond the pool of 40 MB: no ceiling of its own, the pool is the limit")
                    .isInstanceOfSatisfying(EngineException.class, e -> assertThat(e.code()).isEqualTo("ENG-5002"));
            assertThat(used(neighbour)).as("the neighbour's floor is still its own").isEqualTo(15 * MB);
        } finally {
            host.close();
        }
    }

    /** 32 GB of heap: the engines pool is 8 GB; two builds of a million VaR rows (16 MB + 1,536 bytes a row, about 1.5 GB each) are both given, by arithmetic. */
    @Test
    void twoMillionRowVarBuildsBothFitTheEnginesPoolOfA32GigabyteHeap() throws Exception {
        long gb = 1L << 30;
        long pool = (long) (32 * gb * (0.85 - 0.35 - 0.25));
        assertThat(pool).isEqualTo(8 * gb);
        long build = 16 * MB + 1_536L * 1_000_000;
        var shared = new BudgetPool(pool);
        var market = new com.ash.drishtiplatform.api.engine.host.Budget((long) (32 * gb * 0.10), Long.MAX_VALUE, shared);
        try (var first = market.reserve(build, "build 1"); var second = market.reserve(build, "build 2")) {
            assertThat(market.used()).isEqualTo(2 * build);
            assertThat(shared.used()).isEqualTo(2 * build).isLessThan(pool);
            assertThat(market.refusals()).isZero();
        }
    }
}
