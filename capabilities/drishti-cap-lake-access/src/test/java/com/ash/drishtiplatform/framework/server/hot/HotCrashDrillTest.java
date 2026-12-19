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

import com.ash.drishtiplatform.api.hot.HotLease;
import com.ash.drishtiplatform.api.hot.HotUnavailable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.io.TempDir;

/**
 * Crash drills of the hot memory (i12 H13): a CHILD process runs a real hot memory over a real hot folder and stops at a chosen point of a build, a
 * swap or a clean-up; this test kills it with {@code kill -9} by its exact PID, then starts a new hot memory over the same folder and proves recovery:
 * the file is rebuilt or the date is served cold (never a torn mapped file), every hot file left on disk is whole, the clean-up finishes, and the
 * lake folder is byte-identical before and after (the clean-up never touches it). Each drill repeats five times.
 */
class HotCrashDrillTest {

    static final LocalDate D0 = HotCrashChild.D0;

    @TempDir
    Path tmp;
    Path hot;
    Path lake;
    Path signal;
    String lakeBefore;
    List<String> audit = new CopyOnWriteArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        hot = tmp.resolve("hot");
        lake = tmp.resolve("lake");
        signal = tmp.resolve("signal");
        Files.createDirectories(hot);
        Files.createDirectories(signal);
        Files.createDirectories(lake.resolve("desk/trade/_delta_log"));
        Files.writeString(lake.resolve("desk/trade/_delta_log/00000000000000000000.json"), "{\"commitInfo\":{}}");
        Files.write(lake.resolve("desk/trade/part-0001.parquet"), new byte[8192]);
        lakeBefore = fingerprint(lake);
    }

    @AfterEach
    void lakeIsUntouched() throws Exception {
        assertThat(fingerprint(lake)).as("the lake folder is byte-identical after the crash, the recovery and the clean-up").isEqualTo(lakeBefore);
    }

    /** Names, sizes, modification times and SHA-256 of every file under {@code dir}. */
    static String fingerprint(Path dir) throws Exception {
        List<String> lines = new ArrayList<>();
        try (Stream<Path> s = Files.walk(dir)) {
            for (Path f : s.sorted().toList()) {
                if (Files.isRegularFile(f)) {
                    lines.add(dir.relativize(f) + " " + Files.size(f) + " " + Files.getLastModifiedTime(f).toMillis() + " "
                            + java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(f))));
                } else {
                    lines.add(dir.relativize(f) + "/");
                }
            }
        }
        return String.join("\n", lines);
    }

    // ---- the child and the kill

    /** Starts the child in {@code mode}, waits until it says it is at the chosen point, kills it with kill -9 by its PID and returns its exit code. */
    private int crash(String mode) throws Exception {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Process p = new ProcessBuilder(java, "--add-opens=java.base/java.nio=ALL-UNNAMED", "-Xmx128m", "-cp", System.getProperty("java.class.path"),
                HotCrashChild.class.getName(), mode, hot.toString(), lake.toString(), signal.toString())
                .redirectErrorStream(true).redirectOutput(tmp.resolve("child-" + mode + ".log").toFile()).start();
        long pid = p.pid();
        try {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(90);
            while (!Files.exists(signal.resolve("ready"))) {
                assertThat(p.isAlive()).as("the child reached its stop point (log: " + Files.readString(tmp.resolve("child-" + mode + ".log")) + ")").isTrue();
                assertThat(System.nanoTime()).as("the child reached its stop point in time").isLessThan(deadline);
                Thread.sleep(10);
            }
            Process kill = new ProcessBuilder("kill", "-9", Long.toString(pid)).start();           // the exact PID of the child this test started
            assertThat(kill.waitFor()).isZero();
            assertThat(p.waitFor(30, TimeUnit.SECONDS)).as("the child is gone").isTrue();
        } finally {
            if (p.isAlive()) {
                p.destroyForcibly();                                                              // never reached when the kill worked
            }
        }
        assertThat(signal.resolve("finished")).as("the child was killed at its stop point, not finished").doesNotExist();
        return p.exitValue();
    }

    private HotMemoryService recovered() throws IOException {
        return HotCrashChild.recovered(hot, lake, signal, audit::add);
    }

    private List<Path> hotFiles() throws IOException {
        try (Stream<Path> s = Files.walk(hot)) {
            return s.filter(f -> f.toString().endsWith(".hot")).sorted().toList();
        }
    }

    private List<Path> parts() throws IOException {
        Path b = hot.resolve("building");
        if (!Files.isDirectory(b)) {
            return List.of();
        }
        try (Stream<Path> s = Files.list(b)) {
            return s.filter(f -> f.toString().endsWith(".part")).toList();
        }
    }

    private void everyHotFileIsWhole() throws IOException {
        for (Path f : hotFiles()) {
            assertThat(HotCrashChild.whole(f)).as(f + " is a whole hot file").isTrue();
        }
    }

    private int stampOf(HotMemoryService svc, LocalDate d) throws IOException {
        try (HotLease l = svc.lease("drill", d, "")) {
            return l.view(HotCrashChild.Drill.class).stamp;
        }
    }

    // ---- the drills

    @RepeatedTest(5)
    void killedWhileBuildingTheFirstFileTheNextStartRebuildsIt() throws Exception {
        assertThat(crash("build")).as("killed by SIGKILL").isEqualTo(137);
        assertThat(parts()).as("the build was cut off: a temporary file is left").isNotEmpty();
        assertThat(hotFiles()).as("and no hot file was ever published under its name").isEmpty();
        HotMemoryService svc = recovered();
        HotCleanup.Result r = svc.start();
        assertThat(r.deleted()).as("the start-up sweep removes the stale temporary file").isPositive();
        assertThat(parts()).isEmpty();
        assertThat(stampOf(svc, D0)).as("the date is rebuilt from its inputs").isEqualTo(1);
        assertThat(hotFiles()).hasSize(1);
        everyHotFileIsWhole();
    }

    @RepeatedTest(5)
    void killedWhileWritingTheReplacementTheOldFileStaysWholeAndTheNewStampRebuilds() throws Exception {
        assertThat(crash("swap-writing")).isEqualTo(137);
        assertThat(parts()).isNotEmpty();
        assertThat(hotFiles()).as("the file of the old stamp is untouched").hasSize(1);
        everyHotFileIsWhole();
        HotMemoryService svc = recovered();
        svc.start();
        assertThat(parts()).isEmpty();
        assertThat(stampOf(svc, D0)).as("the store moved to stamp 2 before the crash: the new inputs are served").isEqualTo(2);
        everyHotFileIsWhole();
        svc.sweep();
        assertThat(hotFiles()).as("the replaced file is cleaned up, the new one stays").hasSize(1);
        assertThat(stampOf(svc, D0)).isEqualTo(2);
    }

    @RepeatedTest(5)
    void killedAfterTheRenameBeforeTheSwapTheNewFileIsReusedWhole() throws Exception {
        assertThat(crash("swap-renamed")).isEqualTo(137);
        assertThat(hotFiles()).as("old and new file are both on disk, both whole").hasSize(2);
        everyHotFileIsWhole();
        java.util.Map<Path, Long> before = new java.util.HashMap<>();
        for (Path f : hotFiles()) {
            before.put(f, Files.getLastModifiedTime(f).toMillis());
        }
        HotMemoryService svc = recovered();
        svc.start();
        assertThat(stampOf(svc, D0)).isEqualTo(2);
        for (Path f : hotFiles()) {
            assertThat(Files.getLastModifiedTime(f).toMillis()).as(f.getFileName() + " was reused, not rewritten").isEqualTo(before.get(f));
        }
        assertThat(parts()).isEmpty();
        svc.sweep();
        assertThat(hotFiles()).as("the replaced file goes at the next clean-up").hasSize(1);
        everyHotFileIsWhole();
    }

    @RepeatedTest(5)
    void killedInTheMiddleOfTheStartUpSweepTheNextSweepFinishesIt() throws Exception {
        HotMemoryService seed = recovered();
        assertThat(stampOf(seed, D0)).isEqualTo(1);
        Path dateFolder = hot.resolve("mod/drill/2026-12-10");
        Files.createDirectories(dateFolder);
        Files.createDirectories(hot.resolve("building"));
        for (int i = 0; i < 4; i++) {
            Files.writeString(hot.resolve("building/stale-" + i + ".part"), "half a file");
            Files.writeString(dateFolder.resolve("drill1-000000000000000" + i + ".hot"), "legacy " + i);
        }
        assertThat(crash("sweep-start")).isEqualTo(137);
        HotMemoryService svc = recovered();
        svc.start();
        assertThat(parts()).as("the next start finishes the sweep").isEmpty();
        assertThat(hotFiles().stream().map(f -> f.getFileName().toString()).filter(n -> n.matches(".+-[A-Za-z0-9]{16}\\.hot")).toList()).isEmpty();
        assertThat(stampOf(svc, D0)).as("the whole file of the served date survived the sweep and the kill").isEqualTo(1);
        everyHotFileIsWhole();
    }

    @RepeatedTest(5)
    void killedInTheMiddleOfAWindowCleanUpTheNextOneLeavesOnlyTheWindowAndNothingTorn() throws Exception {
        assertThat(crash("sweep-roll")).isEqualTo(137);
        int left = hotFiles().size();
        assertThat(left).as("some files were deleted before the kill, some not").isBetween(1, 4);
        everyHotFileIsWhole();
        HotMemoryService svc = HotCrashChild.service(hot, lake, signal, null, "", 1, 1, audit::add);
        svc.heldDates(spec -> List.of(D0));
        svc.start();
        svc.sweep();
        assertThat(hotFiles().stream().map(f -> hot.relativize(f).getName(2).toString()).collect(Collectors.toSet())).as("only the window's date is left")
                .isSubsetOf("2026-12-16");
        assertThat(stampOf(svc, D0)).isEqualTo(1);
        assertThat(stampOf(svc, D0.minusDays(2))).as("a date that left the window is rebuilt on demand").isEqualTo(1);
        everyHotFileIsWhole();
        assertThat(audit.stream().filter(l -> l.contains("deleted")).allMatch(l -> l.contains("hot clean-up deleted mod/drill/")))
                .as("every deletion names a file under the hot folder").isTrue();
    }

    @RepeatedTest(5)
    void whenTheRebuildCannotBeDoneAfterACrashTheDateIsServedColdAndNothingTornRemains() throws Exception {
        assertThat(crash("swap-writing")).isEqualTo(137);
        Files.writeString(signal.resolve("stamp"), "full");                      // the disk is full: neither the build nor its retry can finish
        HotMemoryService svc = recovered();
        svc.start();
        assertThatThrownBy(() -> svc.lease("drill", D0, "")).as("the hot memory says COLD: the caller reads through the lake").isInstanceOf(HotUnavailable.class)
                .hasMessageContaining("COLD");
        assertThat(parts()).isEmpty();
        everyHotFileIsWhole();
        Files.writeString(signal.resolve("stamp"), "1");                         // space is back: the same hot memory serves the date hot again
        assertThat(stampOf(svc, D0)).isEqualTo(1);
    }

    @RepeatedTest(5)
    void aTornFileUnderItsFinalNameIsNeverServedItIsRebuilt() throws Exception {
        HotMemoryService seed = recovered();
        assertThat(stampOf(seed, D0)).isEqualTo(1);
        Path file = hotFiles().get(0);
        byte[] whole = Files.readAllBytes(file);
        Files.write(file, java.util.Arrays.copyOf(whole, whole.length / 2));     // a torn write: right name, half the bytes
        HotMemoryService svc = recovered();
        svc.start();
        assertThat(stampOf(svc, D0)).as("the torn file is detected on open and the date is rebuilt").isEqualTo(1);
        everyHotFileIsWhole();
        assertThat(parts()).isEmpty();
    }
}
