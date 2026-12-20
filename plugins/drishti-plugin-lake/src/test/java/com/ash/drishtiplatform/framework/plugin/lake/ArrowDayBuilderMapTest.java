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
package com.ash.drishtiplatform.framework.plugin.lake;
import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.engine.Lease;
import com.ash.drishtiplatform.api.hot.HotInputs;
import com.ash.drishtiplatform.api.hot.HotMapper;
import com.ash.drishtiplatform.api.hot.HotMapping;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The arrow-day-1 reader maps each column buffer on its own (a file of any size), and reads a column over the cap cold with the reason named (i12 H7-2). */
@Tag("kernel")
class ArrowDayBuilderMapTest {
    private static final long CAP = 8192;                        // a test's small value for the 1.9 GB one mapping

    @TempDir
    Path dir;

    /** Maps sections of the file for real and records their lengths. */
    private static final class Sections implements HotMapper {
        final List<long[]> seen = new ArrayList<>();

        @Override
        public HotMapping map(Path file) {
            throw new AssertionError("the reader maps sections, never the whole file");
        }

        @Override
        public HotMapping map(Path file, long offset, long length) throws IOException {
            seen.add(new long[] {offset, length});
            try (FileChannel ch = FileChannel.open(file, StandardOpenOption.READ)) {
                return new HotMapping(ch.map(FileChannel.MapMode.READ_ONLY, offset, length), () -> { });
            }
        }
    }

    private static final Lease OPEN = new Lease() {
        @Override
        public String version() {
            return "t";
        }

        @Override
        public boolean open() {
            return true;
        }
    };

    private ArrowDayBuilder.Mapped open(Path file, ArrowDayBuilder.Day day, Sections sections) throws IOException {
        ArrowDayBuilder b = new ArrowDayBuilder("t", new ArrowDayBuilder.Host() {
            @Override
            public Map<String, String> dayStamps(LocalDate date) {
                return Map.of();
            }

            @Override
            public ArrowDayBuilder.Day read(LocalDate date, Map<String, String> stamps) {
                return day;
            }
        }, CAP);
        b.build(new HotInputs("t", LocalDate.of(2026, 12, 1), Map.of(), Map.of()), file);
        return (ArrowDayBuilder.Mapped) b.open(file, sections);
    }

    private static ArrowDayBuilder.Day day(int rows, int textBytes) {
        String[] ids = new String[rows];
        double[] a = new double[rows];
        double[] c = new double[rows];
        String[] doc = new String[rows];
        double[][] v = new double[rows][];
        for (int i = 0; i < rows; i++) {
            ids[i] = "id" + i;
            a[i] = i * 1.5;
            c[i] = -i;
            doc[i] = "x".repeat(textBytes) + i;
            v[i] = i % 7 == 0 ? null : new double[] {i, i + 0.5, i + 0.25};
        }
        Map<String, double[]> numbers = new LinkedHashMap<>();
        numbers.put("a", a);
        numbers.put("c", c);
        return new ArrowDayBuilder.Day(ids, numbers, Map.of("doc", doc), Map.of("curve", v));
    }

    @Test
    void aFileOverTheCapMapsFullyWhenEachColumnFits() throws Exception {
        Path file = dir.resolve("big.arrow");
        Sections sections = new Sections();
        ArrowDayBuilder.Mapped m = open(file, day(300, 1), sections);        // 300 rows: numbers 2400 B each, vector 7200 B, text data under the cap
        assertThat(java.nio.file.Files.size(file)).as("the file is over the cap").isGreaterThan(CAP);
        assertThat(m.coldNotes()).isEmpty();
        assertThat(m.numberPaths()).containsExactly("a", "c");
        assertThat(m.textPaths()).containsExactly("doc");
        assertThat(m.vectorNames()).containsExactly("curve");
        assertThat(sections.seen).allSatisfy(s -> assertThat(s[1]).isLessThanOrEqualTo(CAP));
        var cols = m.columns(List.of("a", "doc", "c"), OPEN);
        assertThat(cols.numbers("a").get(299)).isEqualTo(299 * 1.5);
        assertThat(cols.numbers("c").get(10)).isEqualTo(-10);
        assertThat(cols.text("doc", 123)).isEqualTo("x123");
        assertThat(cols.text(com.ash.drishtiplatform.api.BulkRead.ID_COLUMN, 299)).isEqualTo("id299");
        var vectors = m.vectors("curve", OPEN);
        assertThat(vectors).isNotNull();
    }

    @Test
    void oneColumnOverTheCapReadsColdWithTheReasonNamedAndTheRestStaysHot() throws Exception {
        Path file = dir.resolve("oversize.arrow");
        ArrowDayBuilder.Mapped m = open(file, day(100, 100), new Sections());   // the doc column's data is about 10 KB: over the cap
        assertThat(m.textPaths()).doesNotContain("doc");
        assertThat(m.numberPaths()).containsExactly("a", "c");
        assertThat(m.vectorNames()).containsExactly("curve");
        assertThat(m.coldNotes()).singleElement().satisfies(n -> assertThat(n).contains("doc").contains("COLD").contains("more than one mapping"));
        assertThat(m.sizeLimits()).as("no setting changes it").isEqualTo(m.coldNotes());
        assertThat(m.columns(List.of("a"), OPEN).numbers("a").get(99)).isEqualTo(99 * 1.5);
    }

    @Test
    void aVectorColumnOverOneMappingIsASizeNobodyCanChange() throws Exception {
        long column = ArrowDayBuilder.MAX_BYTES + 1;
        ArrowDayBuilder.Day d = day(10, 1);
        ArrowDayBuilder.Mapped m = open(dir.resolve("million.arrow"), new ArrowDayBuilder.Day(d.ids(), d.numbers(), d.texts(), Map.of(),
                Map.of("curve", new ArrowDayBuilder.Needs(column, column))), new Sections());
        assertThat(m.vectorNames()).isEmpty();
        assertThat(m.coldNotes()).singleElement().satisfies(n -> assertThat(n).contains("curve").contains("COLD").contains("no setting changes it"));
        assertThat(m.sizeLimits()).isEqualTo(m.coldNotes());
    }
}
