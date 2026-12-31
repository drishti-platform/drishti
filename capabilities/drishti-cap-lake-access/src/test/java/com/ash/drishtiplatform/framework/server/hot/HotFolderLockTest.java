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
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.api.hot.HotStamping;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

/** A hot folder has one owner: a second server is refused and touches nothing, nodes of one data folder have a folder each, and a folder is taken again after its owner. */
@Tag("kernel")
class HotFolderLockTest {

    private static final LocalDate D = LocalDate.of(2026, 12, 16);

    @TempDir
    Path tmp;

    static final class Stamped extends HotMemoryServiceTest.TextBuilder implements HotStamping {
        @Override
        public Map<String, String> dayStamps(LocalDate date) {
            return Map.of("t", "1");
        }
    }

    private final Stamped builder = new Stamped();

    private static HotMemoryConfiguration.HotNode start(Map<String, String> settings, Stamped builder) throws IOException {
        MockEnvironment env = new MockEnvironment().withProperty("drishti.hot.resident.mode", "touch");
        settings.forEach(env::setProperty);
        var f = new StaticListableBeanFactory();
        var node = new HotMemoryConfiguration().hotNode(env, f.getBeanProvider(com.ash.drishtiplatform.framework.server.loads.LoadService.class),
                f.getBeanProvider(com.ash.drishtiplatform.framework.engine.time.BusinessDates.class), f.getBeanProvider(com.ash.drishtiplatform.framework.engine.source.SourceRegistry.class),
                f.getBeanProvider(com.ash.drishtiplatform.framework.jobs.JobService.class));
        node.service().register(new HotSpec("tvar", "sample", List.of("t"), builder, OptionalInt.empty(), OptionalInt.empty(), false));
        return node;
    }

    private HotMemoryConfiguration.HotNode node(String id) throws IOException {
        return start(Map.of("drishti.data.dir", tmp.toString(), "drishti.net.node-id", id), builder);
    }

    /** Two ports the operating system calls free; only their numbers are used, as names. */
    private static List<String> freePorts() throws IOException {
        try (var one = new java.net.ServerSocket(0); var two = new java.net.ServerSocket(0)) {
            return List.of("" + one.getLocalPort(), "" + two.getLocalPort());
        }
    }

    private static void read(HotMemoryConfiguration.HotNode n) throws IOException {
        try (HotLease l = n.service().lease("tvar", D)) {
            assertThat(l.view(HotMemoryServiceTest.TextView.class).text).isEqualTo("stamp-1");
        }
    }

    private static Map<String, Long> hotFiles(Path root) throws IOException {
        Map<String, Long> out = new TreeMap<>();
        try (Stream<Path> s = Files.walk(root)) {
            for (Path f : s.filter(f -> f.toString().endsWith(".hot")).toList()) {
                out.put(root.relativize(f).toString(), Files.getLastModifiedTime(f).toMillis());
            }
        }
        return out;
    }

    @Test
    void aSecondServerOnTheFolderIsRefusedInWordsAndTouchesNothing() throws Exception {
        Path shared = tmp.resolve("shared");
        var first = start(Map.of("drishti.data.dir", tmp.toString(), "drishti.net.node-id", "a", "drishti.hot.dir", shared.toString()), builder);
        try {
            read(first);
            Map<String, Long> before = hotFiles(shared);
            assertThat(before).hasSize(1);
            assertThatThrownBy(() -> start(Map.of("drishti.data.dir", tmp.toString(), "drishti.net.node-id", "b", "drishti.hot.dir", shared.toString()), builder))
                    .isInstanceOf(HotPathRefused.class).hasMessageContaining(shared.toRealPath().toString()).hasMessageContaining("node a, process " + ProcessHandle.current().pid())
                    .hasMessageContaining("drishti.hot.dir").hasMessageContaining("drishti.net.node-id");
            assertThat(hotFiles(shared)).isEqualTo(before);
            assertThat(first.service().sweep().unknown()).as("the lock's own file is known").isEmpty();
            read(first);
        } finally {
            first.stop();
        }
    }

    @Test
    void nodesOfOneDataFolderKeepTheirOwnFiles() throws Exception {
        var a = node("node-a");
        var b = node("node-b");
        List<String> ports = freePorts();
        var c = start(Map.of("drishti.data.dir", tmp.toString(), "server.port", ports.get(0)), builder);      // no node id: host and port
        var d = start(Map.of("drishti.data.dir", tmp.toString(), "server.port", ports.get(1)), builder);
        try {
            List<HotMemoryConfiguration.HotNode> all = List.of(a, b, c, d);
            assertThat(all.stream().map(n -> n.service().root()).distinct()).hasSize(4).allMatch(p -> p.getParent().endsWith("hot"));
            for (var n : all) {
                read(n);
            }
            assertThat(hotFiles(tmp)).hasSize(4);
            a.service().start();
            a.service().delete(com.ash.drishtiplatform.api.kernel.hot.HotFilter.ALL);
            assertThat(hotFiles(tmp)).as("only its own").hasSize(3);
            read(b);
        } finally {
            for (var n : List.of(a, b, c, d)) {
                n.stop();
            }
        }
    }

    @Test
    void afterACleanStopTheFolderIsTakenAgainAndItsFilesAreReused() throws Exception {
        var first = node("node-a");
        read(first);
        Map<String, Long> before = hotFiles(tmp);
        HotLease late = first.service().lease("tvar", D);
        first.service().delete(com.ash.drishtiplatform.api.kernel.hot.HotFilter.ALL);      // asked while a reader holds it: it goes with the reader
        first.stop();
        var again = node("node-a");
        try {
            read(again);
            assertThat(builder.builds).as("built once, by the first").hasValue(1);
            late.close();                                                                   // the old server's last reader: the file is the new one's now
            assertThat(hotFiles(tmp)).isEqualTo(before);
            assertThatThrownBy(() -> first.service().lease("tvar", D)).as("a closed memory builds nothing").isInstanceOf(IOException.class).hasMessageContaining("closed");
            read(again);
        } finally {
            again.stop();
        }
    }

    @Test
    void afterAKillTheFolderIsTakenAgainAndItsFilesAreReused() throws Exception {
        Path ready = tmp.resolve("ready");
        Process p = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "--add-opens=java.base/java.nio=ALL-UNNAMED", "-Xmx128m",
                "-Djava.io.tmpdir=" + System.getProperty("java.io.tmpdir"), "-Ddrishti.home=" + com.ash.drishtiplatform.api.pluginkit.Roots.home(), "-cp", System.getProperty("java.class.path"), Child.class.getName(), tmp.toString(), ready.toString())
                .redirectErrorStream(true).redirectOutput(tmp.resolve("child.log").toFile()).start();
        try {
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
            while (!Files.exists(ready) && p.isAlive() && System.nanoTime() < end) {
                p.waitFor(20, TimeUnit.MILLISECONDS);
            }
            assertThat(ready).as(Files.readString(tmp.resolve("child.log"))).exists();
            Map<String, Long> before = hotFiles(tmp);
            assertThat(before).hasSize(1);
            assertThatThrownBy(() -> node("node-a")).isInstanceOf(HotPathRefused.class).hasMessageContaining("process " + p.pid());
            p.destroyForcibly();                                                            // SIGKILL: nothing is released by the process itself
            assertThat(p.waitFor(30, TimeUnit.SECONDS)).isTrue();
            var again = node("node-a");
            try {
                read(again);
                assertThat(builder.builds).as("the killed server's file is reused").hasValue(0);
                assertThat(hotFiles(tmp)).isEqualTo(before);
            } finally {
                again.stop();
            }
        } finally {
            p.destroyForcibly();
        }
    }

    /** A server that holds its folder until it is killed. */
    public static final class Child {
        public static void main(String[] args) throws Exception {
            read(start(Map.of("drishti.data.dir", args[0], "drishti.net.node-id", "node-a"), new Stamped()));
            Path made = Files.writeString(Path.of(args[1] + ".tmp"), "x");
            Files.move(made, Path.of(args[1]), StandardCopyOption.ATOMIC_MOVE);
            new CountDownLatch(1).await();
        }
    }
}
