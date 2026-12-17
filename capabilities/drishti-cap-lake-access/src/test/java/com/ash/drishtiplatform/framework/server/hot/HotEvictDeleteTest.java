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

import com.ash.drishtiplatform.api.hot.HotBuilder;
import com.ash.drishtiplatform.api.hot.HotInputs;
import com.ash.drishtiplatform.api.hot.HotLease;
import com.ash.drishtiplatform.api.hot.HotMapper;
import com.ash.drishtiplatform.api.hot.HotMapping;
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.api.hot.HotView;
import com.ash.drishtiplatform.api.kernel.hot.DeleteResult;
import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.api.kernel.hot.HotStatus;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A file under a lease is never unmapped or deleted (Fable ruling 3b): for a window exit, an admin delete and a swap, while a reader leases the file
 * it EXISTS, its entry is CLOSING and hidden from new leases, readers in flight finish with correct numbers; after the last lease closes the file is
 * unmapped (checked in {@code /proc/self/maps}), deleted, and one audit line says so. Real file mappings ({@link HotMappers}) and real files of 64 KB.
 */
class HotEvictDeleteTest {

    static final LocalDate D = LocalDate.of(2026, 12, 16);

    /** 64 KB of the one byte {@code stamp}; the view reads it back from the mapping. */
    static final class Mapped implements HotView {
        final ByteBuffer buf;

        Mapped(ByteBuffer b) {
            buf = b;
        }

        int sum() {
            int s = 0;
            ByteBuffer d = buf.duplicate();
            while (d.hasRemaining()) {
                s += d.get();
            }
            return s;
        }

        @Override
        public void close() {
        }
    }

    static final class BigBuilder implements HotBuilder {
        @Override
        public String formatId() {
            return "big-1";
        }

        @Override
        public String inputsDigest(HotInputs in) {
            return "d" + in.dayStamps().get("t");
        }

        @Override
        public void build(HotInputs in, Path out) throws IOException {
            byte[] b = new byte[64 * 1024];
            java.util.Arrays.fill(b, Byte.parseByte(in.dayStamps().get("t")));
            Files.write(out, b);
        }

        @Override
        public HotView open(Path file, HotMapper mapper) throws IOException {
            return new Mapped(mapper.map(file).buffer());
        }
    }

    @TempDir
    Path tmp;
    ExecutorService pool = Executors.newFixedThreadPool(2);
    AtomicReference<String> stamp = new AtomicReference<>("1");
    AtomicReference<List<LocalDate>> held = new AtomicReference<>();
    List<String> audit = new ArrayList<>();
    HotMemoryService svc;

    @BeforeEach
    void setUp() throws IOException {
        Map<String, String> cfg = Map.of("drishti.hot.resident-dates", "1", "drishti.hot.window-dates", "2", "drishti.hot.resident.mode", "off");
        svc = new HotMemoryService(HotConfig.from(cfg::get, tmp), new HotPaths(tmp.resolve("hot"), List.of()), HotMappers.files(),
                (spec, d) -> new HotInputs(spec.target(), d, Map.of("t", stamp.get()), Map.of()), pool, Clock.fixed(Instant.parse("2026-12-17T10:00:00Z"), ZoneOffset.UTC),
                l -> { synchronized (audit) { audit.add(l); } });
        svc.register(new HotSpec("var", "banking", List.of("t"), new BigBuilder(), OptionalInt.empty(), OptionalInt.empty(), false));
        held.set(IntStream.range(0, 5).mapToObj(D::minusDays).collect(Collectors.toList()));
        svc.heldDates(spec -> held.get());
    }

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    private Path file(LocalDate d) throws IOException {
        try (var s = Files.walk(tmp.resolve("hot/banking/var/" + d))) {
            return s.filter(f -> f.toString().endsWith(".hot")).findFirst().orElseThrow();
        }
    }

    private static boolean mapped(Path f) throws IOException {
        return Files.readAllLines(Path.of("/proc/self/maps")).stream().anyMatch(l -> l.contains(f.toAbsolutePath().toString()));
    }

    private HotStatus.Entry entry(LocalDate d, String state) {
        return svc.status(HotFilter.ALL).entries().stream().filter(e -> e.date().equals(d) && e.state().equals(state)).findFirst().orElseThrow();
    }

    private List<HotLease> readers(LocalDate d) throws IOException {
        List<HotLease> out = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            out.add(svc.lease("var", d));
        }
        return out;
    }

    private void closeAll(List<HotLease> ls) {
        ls.forEach(HotLease::close);
    }

    private long auditLines(String part) {
        synchronized (audit) {
            return audit.stream().filter(a -> a.contains(part)).count();
        }
    }

    @Test
    void anAdminDeleteWaitsForTheLastLease() throws Exception {
        svc.warm("var", D).get();
        List<HotLease> rs = readers(D);
        Path f = file(D);
        DeleteResult r = svc.delete(new HotFilter(Optional.empty(), Optional.of("var"), Optional.of(D), Optional.empty()));
        assertThat(r.marked()).isEqualTo(1);
        assertThat(f).as("a leased file is not deleted").exists();
        assertThat(mapped(f)).isTrue();
        assertThat(entry(D, "CLOSING").leases()).isEqualTo(3);
        for (HotLease l : rs) {
            assertThat(l.view(Mapped.class).sum()).as("a reader in flight reads correct numbers").isEqualTo(64 * 1024);
        }
        rs.get(0).close();
        rs.get(1).close();
        assertThat(f).exists();
        rs.get(2).close();
        assertThat(f).as("deleted after the last lease").doesNotExist();
        assertThat(mapped(f)).isFalse();
        assertThat(auditLines("hot delete")).isEqualTo(1);
        assertThat(auditLines("deleted after its last lease")).isEqualTo(1);
    }

    @Test
    void aDateBuiltAgainUnderTheSameNameKeepsItsFileWhenTheClosingEntryLetsGo() throws Exception {
        svc.warm("var", D).get();
        HotLease old = svc.lease("var", D);
        svc.delete(new HotFilter(Optional.empty(), Optional.of("var"), Optional.of(D), Optional.empty()));
        HotLease fresh = svc.lease("var", D);                              // a new entry of the same inputs: the same file name
        assertThat(entry(D, "CLOSING").leases()).isEqualTo(1);
        old.close();
        assertThat(file(D)).as("the live entry's file is not deleted by the closing one").exists();
        assertThat(fresh.view(Mapped.class).sum()).isEqualTo(64 * 1024);
        fresh.close();
    }

    @Test
    void aSwapRetiresTheOldFileAfterItsLastLease() throws Exception {
        svc.warm("var", D).get();
        List<HotLease> rs = readers(D);
        Path old = file(D);
        stamp.set("2");
        svc.warm("var", D).get();                                          // d2 swapped in; the d1 file is closing, leased
        assertThat(old).exists();
        assertThat(mapped(old)).isTrue();
        for (HotLease l : rs) {
            assertThat(l.view(Mapped.class).sum()).as("in-flight readers keep the numbers of their file").isEqualTo(64 * 1024);
        }
        try (HotLease now = svc.lease("var", D)) {
            assertThat(now.view(Mapped.class).sum()).as("new leases see the new file").isEqualTo(2 * 64 * 1024);
        }
        closeAll(rs);
        assertThat(old).doesNotExist();
        assertThat(mapped(old)).isFalse();
        assertThat(auditLines("deleted after its last lease")).isEqualTo(1);
    }

    @Test
    void aWindowExitWaitsForTheLastLease() throws Exception {
        svc.warm("var", D).get();
        List<HotLease> rs = readers(D);
        Path f = file(D);
        held.set(IntStream.range(1, 6).mapToObj(i -> D.plusDays(i)).collect(Collectors.toList()));   // five newer dates: D leaves the window
        svc.roll("var").get();
        assertThat(f).as("a leased file survives the roll").exists();
        for (HotLease l : rs) {
            assertThat(l.view(Mapped.class).sum()).isEqualTo(64 * 1024);
        }
        closeAll(rs);
        assertThat(mapped(f)).as("unmapped once the last lease closed").isFalse();
        assertThat(f).as("outside the window the file waits out the grace on disk").exists();
        Files.setLastModifiedTime(f, java.nio.file.attribute.FileTime.from(Instant.parse("2026-12-14T10:00:00Z")));
        svc.sweep();
        assertThat(f).as("older than the grace and outside the window: deleted").doesNotExist();
        assertThat(auditLines("deleted")).isGreaterThanOrEqualTo(1);
    }
}
