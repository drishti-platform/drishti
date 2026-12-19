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
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.api.hot.HotStamping;
import com.ash.drishtiplatform.api.hot.HotView;
import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.api.kernel.hot.HotMemory;
import com.ash.drishtiplatform.api.kernel.hot.HotStatus;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.server.ConnectorFixtures;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The very first start of a node, with an empty hot folder: the tables a module's target is built from are warm with nobody asking, and so are the
 * module's own files, the newest date first and the tables before them.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.connectors-dir=${drishti.test.dir}/connectors/hot-window", "drishti.rachana.hot-reload=false", "drishti.packs.enabled=finance",
        "drishti.loads.scheduler=false", "drishti.loads.dir=${drishti.test.dir}/loads-${random.uuid}", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.identity.iterations=1000", "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db",
        "drishti.hot.resident.mode=touch", "drishti.hot.freshness.interval=1h", "drishti.hot.warmup.at=", "drishti.hot.warmup.threads=1",
        "drishti.hot.target.books.window-dates=7"})
class HotFirstStartServerTest {

    static {
        ConnectorFixtures.copy("hot-window");
    }

    @TempDir static Path tmp;

    @DynamicPropertySource
    static void lake(DynamicPropertyRegistry r) throws Exception {
        HotWindowLake.commit(tmp, tmp.resolve("lake"), HotWindowLake.NEWEST, 22);
        r.add("test-connectors.hotwindow.root", () -> tmp.resolve("lake").toString());
        r.add("drishti.hot.dir", () -> tmp.resolve("hot").toString());
    }

    /** A module's files: one a date, and which thread built each. */
    static final class Books implements HotBuilder, HotStamping {
        final List<LocalDate> built = new CopyOnWriteArrayList<>();
        final List<String> by = new CopyOnWriteArrayList<>();
        final List<Boolean> tableFirst = new CopyOnWriteArrayList<>();
        HotMemory hot;

        @Override
        public Map<String, String> dayStamps(LocalDate date) {
            return Map.of(HotWindowLake.KIND, "1");
        }

        @Override
        public String formatId() {
            return "books-1";
        }

        @Override
        public String inputsDigest(HotInputs in) {
            return "b" + in.date();
        }

        @Override
        public void build(HotInputs in, Path out) throws IOException {
            built.add(in.date());
            by.add(Thread.currentThread().getName());
            tableFirst.add(hot.status(HotFilter.ALL).entries().stream().anyMatch(e -> e.target().equals("lake-hotwindow-trade") && e.date().equals(in.date())));
            Files.writeString(out, in.date().toString());
        }

        @Override
        public HotView open(Path file, HotMapper mapper) throws IOException {
            mapper.map(file);
            return new HotView() {
                @Override
                public void close() {
                }
            };
        }
    }

    @TestConfiguration
    static class AModule {
        @Bean
        Books books(HotMemoryConfiguration.HotNode node) {
            Books b = new Books();
            b.hot = node.service();
            node.service().register(new HotSpec("books", "sample", List.of(HotWindowLake.KIND), b, OptionalInt.empty(), OptionalInt.empty(), true));
            return b;
        }
    }

    @Autowired SourceRegistry sources;
    @Autowired HotMemoryConfiguration.HotNode hot;
    @Autowired Books books;

    private List<LocalDate> dates(String target) {
        return hot.service().status(HotFilter.ALL).entries().stream().filter(e -> e.target().equals(target)).map(HotStatus.Entry::date).sorted(Comparator.reverseOrder())
                .toList();
    }

    private static List<LocalDate> newest(int n) {
        return IntStream.range(0, n).mapToObj(HotWindowLake.NEWEST::minusDays).toList();
    }

    @Test
    void theModulesTablesAndItsFilesAreWarmBeforeAnyoneReads() throws Exception {
        long end = System.nanoTime() + 30_000_000_000L;
        while (!dates("lake-hotwindow-trade").equals(newest(15)) || !dates("books").equals(newest(7))) {
            assertThat(System.nanoTime()).as(() -> "the window is warm: " + dates("lake-hotwindow-trade") + " and " + dates("books")).isLessThan(end);
            Thread.sleep(20);
        }
        assertThat(books.built).as("the newest date first, each once").isEqualTo(newest(7));
        assertThat(books.by).as("by the warm-up's low-priority builders").allMatch(t -> t.startsWith("drishti-hot-build-"));
        assertThat(books.tableFirst).as("a date's table before the book made from it").containsOnly(true);
        try (HotLease l = hot.service().lease("books", HotWindowLake.NEWEST)) {
            assertThat(l.stamp()).isNotNull();
        }
        assertThat(books.built).as("the first reader finds it built").hasSize(7);
        assertThat(HotWindowLake.hot(sources, HotWindowLake.NEWEST.minusDays(14))).isTrue();
    }
}
