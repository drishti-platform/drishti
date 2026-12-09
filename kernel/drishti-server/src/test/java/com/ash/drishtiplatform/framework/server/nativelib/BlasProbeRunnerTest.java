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
package com.ash.drishtiplatform.framework.server.nativelib;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ash.drishtiplatform.framework.compute.linalg.Blas;
import com.ash.drishtiplatform.framework.compute.linalg.BlasProbe;
import com.ash.drishtiplatform.api.engine.host.process.Supervisor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * MK-7: the bundled OpenBLAS is proved in a child process before the server binds it. A dying child (exit 139) and a hanging one leave the
 * server on Java with the words and a verdict that stops a second start probing again; the real probe passes on Linux x86-64 and a second start
 * binds from the verdict without a child; a changed key probes again; nodes probing at once probe one at a time; the steps run in the spec's order.
 */
@Tag("kernel")
class BlasProbeRunnerTest {

    @TempDir
    Path tmp;

    private final List<Supervisor> open = new ArrayList<>();

    private BlasProbeRunner runner(Path cache, String entry, Duration timeout, String... args) {
        Supervisor s = new Supervisor(tmp.resolve("sup-" + open.size()), Supervisor.Os.current(), "no-python");
        open.add(s);
        return new BlasProbeRunner(s, cache, entry, timeout, List.of(args));
    }

    @org.junit.jupiter.api.AfterEach
    void close() {
        open.forEach(Supervisor::close);
    }

    /** A child that dies like a crashed native library. */
    public static final class DyingProbe {
        public static void main(String[] a) {
            Runtime.getRuntime().halt(139);
        }
    }

    /** A child that never answers. */
    public static final class HangingProbe {
        public static void main(String[] a) throws Exception {
            Thread.sleep(600_000);
        }
    }

    /** A child that passes after a pause, writing when it started and ended to the file it is given. */
    public static final class SlowProbe {
        public static void main(String[] a) throws Exception {
            java.nio.file.Files.writeString(Path.of(a[0]), "start\n", java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
            Thread.sleep(1200);
            java.nio.file.Files.writeString(Path.of(a[0]), "end\n", java.nio.file.StandardOpenOption.APPEND);
            System.out.println("OK test");
        }
    }

    /** The binding as the test sees it: what was asked, in order. */
    private static final class Fake implements BlasProbeRunner.Linkage {
        final List<String> calls = new CopyOnWriteArrayList<>();
        final CountDownLatch done = new CountDownLatch(1);

        @Override
        public void java(String reason) {
            calls.add("java: " + reason);
        }

        @Override
        public String nativeNow() {
            calls.add("native");
            return null;
        }
    }

    @Test
    void aDyingChildLeavesJavaWithTheWordsAndASecondStartDoesNotProbeAgain() {
        BlasProbeRunner r = runner(tmp.resolve("cache"), DyingProbe.class.getName(), Duration.ofSeconds(30));
        String words = r.probe("k1");
        assertThat(words).contains("did not pass its check in a child process (exit 139").contains("Java maths in use");
        assertThat(r.launched()).isEqualTo(1);
        assertThat(r.fit("k1")).isEqualTo(BlasProbeRunner.Fit.FAILED);
        assertThat(Files.exists(tmp.resolve("cache/probe-verdict.json"))).isTrue();
        BlasProbeRunner second = runner(tmp.resolve("cache"), DyingProbe.class.getName(), Duration.ofSeconds(30));
        Fake link = new Fake();
        assertThat(second.bind("k1", link, () -> { })).isEqualTo(BlasProbeRunner.Fit.FAILED);
        assertThat(link.calls).hasSize(1);
        assertThat(link.calls.get(0)).startsWith("java: ").contains("exit 139");
        assertThat(second.launched()).as("a second start does not probe again").isZero();
    }

    @Test
    void aHangingChildIsEndedAtTheTimeOutAndSaysSo() {
        BlasProbeRunner r = runner(tmp.resolve("cache"), HangingProbe.class.getName(), Duration.ofSeconds(2));
        long t0 = System.nanoTime();
        String words = r.probe("k1");
        assertThat(words).contains("no answer in 2 s");
        assertThat(Duration.ofNanos(System.nanoTime() - t0)).isLessThan(Duration.ofSeconds(30));
        assertThat(r.fit("k1")).isEqualTo(BlasProbeRunner.Fit.FAILED);
    }

    @Test
    void noVerdictServesJavaFirstThenProbesThenBindsNativeAndACachedOkBindsAtOnce() throws Exception {
        assumeTrue(System.getProperty("os.name").toLowerCase().contains("linux") && System.getProperty("os.arch").matches("amd64|x86_64"));
        Path cache = tmp.resolve("cache");
        Blas.Settings st = new Blas.Settings(Blas.Mode.AUTO, cache, 256L << 20, 1024L << 20);
        String key = BlasProbe.key(st);
        BlasProbeRunner r = runner(cache, BlasProbeRunner.ENTRY, Duration.ofSeconds(60), cache.toString(), String.valueOf(st.maxCallBytes()),
                String.valueOf(st.maxNativeBytes()));
        Fake link = new Fake();
        assertThat(r.bind(key, link, link.done::countDown)).isEqualTo(BlasProbeRunner.Fit.NONE);
        assertThat(link.calls).as("Java serves before the child answers").startsWith("java: the native library is being checked");
        assertThat(link.done.await(90, TimeUnit.SECONDS)).isTrue();
        assertThat(link.calls).containsExactly("java: the native library is being checked", "native");
        assertThat(r.launched()).isEqualTo(1);
        BlasProbeRunner again = runner(cache, BlasProbeRunner.ENTRY, Duration.ofSeconds(60));
        Fake second = new Fake();
        assertThat(again.bind(key, second, () -> { })).isEqualTo(BlasProbeRunner.Fit.OK);
        assertThat(second.calls).as("a fitting ok verdict binds native at once, no child").containsExactly("native");
        assertThat(again.launched()).isZero();
        String other = BlasProbe.key(new Blas.Settings(Blas.Mode.AUTO, cache, 128L << 20, 1024L << 20));
        assertThat(other).as("a changed key").isNotEqualTo(key);
        assertThat(again.fit(other)).as("a changed key probes again").isEqualTo(BlasProbeRunner.Fit.NONE);
        String changedFile = BlasProbe.key(st, "another-library-content");
        assertThat(changedFile).as("the library file's content is in the key").isNotEqualTo(key);
        assertThat(again.fit(changedFile)).as("changed content probes again").isEqualTo(BlasProbeRunner.Fit.NONE);
    }

    @Test
    void aChildThatCrashesBindsJavaWithTheWordsAfterTheProbe() throws Exception {
        BlasProbeRunner r = runner(tmp.resolve("cache"), DyingProbe.class.getName(), Duration.ofSeconds(30));
        Fake link = new Fake();
        r.bind("k1", link, link.done::countDown);
        assertThat(link.done.await(60, TimeUnit.SECONDS)).isTrue();
        assertThat(link.calls).hasSize(2);
        assertThat(link.calls.get(0)).isEqualTo("java: the native library is being checked");
        assertThat(link.calls.get(1)).startsWith("java: the bundled OpenBLAS did not pass its check in a child process (exit 139");
        assertThat(link.calls).doesNotContain("native");
    }

    @Test
    void theProbeRunsOnTheOneVirtualThreadNamedForIt() throws Exception {
        BlasProbeRunner r = runner(tmp.resolve("cache"), DyingProbe.class.getName(), Duration.ofSeconds(30));
        Thread t = r.probeAsync("k1", w -> { });
        assertThat(t.getName()).isEqualTo("drishti-blas-probe");
        assertThat(t.isVirtual()).isTrue();
        t.join(60_000);
    }

    @Test
    void nodesOfOneMachineProbeOneAtATime() throws Exception {
        Path cache = tmp.resolve("cache");
        Path trace = tmp.resolve("trace.txt");
        BlasProbeRunner a = runner(cache, SlowProbe.class.getName(), Duration.ofSeconds(30), trace.toString());
        BlasProbeRunner b = runner(cache, SlowProbe.class.getName(), Duration.ofSeconds(30), trace.toString());
        Thread ta = Thread.ofPlatform().start(() -> a.probe("node-a"));
        Thread tb = Thread.ofPlatform().start(() -> b.probe("node-b"));
        ta.join(60_000);
        tb.join(60_000);
        assertThat(Files.readAllLines(trace)).as("start, end, start, end: never two at once").containsExactly("start", "end", "start", "end");
        assertThat(a.launched() + b.launched()).isEqualTo(2);
        BlasProbeRunner c = runner(cache, SlowProbe.class.getName(), Duration.ofSeconds(30), trace.toString());
        Thread t1 = Thread.ofPlatform().start(() -> c.probe("same"));
        BlasProbeRunner d = runner(cache, SlowProbe.class.getName(), Duration.ofSeconds(30), trace.toString());
        Thread t2 = Thread.ofPlatform().start(() -> d.probe("same"));
        t1.join(60_000);
        t2.join(60_000);
        assertThat(c.launched() + d.launched()).as("the node that waited reads the verdict the first wrote").isEqualTo(1);
    }
}
