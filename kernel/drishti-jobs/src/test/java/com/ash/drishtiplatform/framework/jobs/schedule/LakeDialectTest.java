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
package com.ash.drishtiplatform.framework.jobs.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The lake maintenance dialect: classic five-field cron as the lake's own scheduler read it (the fixture {@code schedules/lake-parser-fires.tsv}
 * holds its answers for the same lines and its refusals in its words), and the daylight-saving rule for fixed times.
 */
@Tag("kernel")
class LakeDialectTest {

    private static final ZoneId NY = ZoneId.of("America/New_York");
    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    private static List<String[]> fixture() throws IOException {
        try (InputStream in = LakeDialectTest.class.getResourceAsStream("/schedules/lake-parser-fires.tsv")) {
            List<String[]> out = new ArrayList<>();
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                if (!line.isBlank() && !line.startsWith("#")) {
                    out.add(line.split("\t", -1));
                }
            }
            return out;
        }
    }

    @Test
    void everyLineFiresAndIsRefusedAsTheLakesSchedulerDid() throws IOException {
        int fires = 0;
        int refused = 0;
        for (String[] row : fixture()) {
            if (row[0].equals("refused")) {
                assertThatThrownBy(() -> Schedules.parse(row[1], Schedules.Dialect.LAKE)).as(row[1]).isInstanceOf(IllegalArgumentException.class)
                        .hasMessage(row[2]);
                refused++;
                continue;
            }
            Schedule s = Schedules.parse(row[1], Schedules.Dialect.LAKE);
            ZonedDateTime t = LocalDateTime.parse(row[2]).atZone(ZoneOffset.UTC);
            List<String> got = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                t = s.next(t, ZoneOffset.UTC, null);
                if (t == null) {
                    break;
                }
                got.add(t.format(MINUTE));
            }
            assertThat(String.join(" ", got)).as(row[1] + " from " + row[2]).isEqualTo(row[3]);
            fires++;
        }
        assertThat(fires).isGreaterThan(100);
        assertThat(refused).isGreaterThan(10);
    }

    @Test
    void theFieldsAreReadOnceAsCronReadsThem() {
        Schedules.Classic c = Schedules.classic("0 9 * * 7");
        assertThat(c.weekdays().get(0)).as("7 is Sunday").isTrue();
        assertThat(c.weekdays().get(7)).isFalse();
        assertThat(Schedules.classic("0 0 13 * fri").day(java.time.LocalDate.parse("2027-08-06"))).as("a Friday that is not the 13th").isTrue();
        assertThat(Schedules.classic("0 0 13 * *").day(java.time.LocalDate.parse("2027-08-06"))).isFalse();
        assertThat(Schedules.classic("5/10 * * * *").minutes().stream().boxed().toList()).containsExactly(5, 15, 25, 35, 45, 55);
        assertThat(Schedules.classic("0  1   * * *").text()).isEqualTo("0 1 * * *");
    }

    @Test
    void aFixedTimeInTheGapFiresOnceShiftedAndInTheRepeatedHourOnce() {
        Schedule s = Schedules.parse("30 2 * * *", Schedules.Dialect.LAKE);
        ZonedDateTime spring = s.next(ZonedDateTime.of(2027, 3, 14, 0, 0, 0, 0, NY), NY, null);
        assertThat(spring.toInstant()).as("02:30 does not exist: 03:30 EDT").isEqualTo(ZonedDateTime.of(2027, 3, 14, 3, 30, 0, 0, NY).toInstant());
        assertThat(s.next(spring, NY, null).toLocalDateTime()).isEqualTo(LocalDateTime.of(2027, 3, 15, 2, 30));
        Schedule autumn = Schedules.parse("30 1 * * *", Schedules.Dialect.LAKE);
        ZonedDateTime first = autumn.next(ZonedDateTime.of(2027, 11, 7, 0, 0, 0, 0, NY), NY, null);
        assertThat(first.getOffset()).as("the first 01:30, in daylight time").isEqualTo(ZoneOffset.ofHours(-4));
        assertThat(autumn.next(first, NY, null).toLocalDateTime()).as("not again an hour later").isEqualTo(LocalDateTime.of(2027, 11, 8, 1, 30));
    }

    @Test
    void aLineOfEveryHourFiresAtEachRealInstant() {
        Schedule s = Schedules.parse("0 * * * *", Schedules.Dialect.LAKE);
        ZonedDateTime t = ZonedDateTime.of(2027, 11, 7, 0, 30, 0, 0, NY);
        List<String> got = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            t = s.next(t, NY, null);
            got.add(t.toOffsetDateTime().toString());
        }
        assertThat(got).containsExactly("2027-11-07T01:00-04:00", "2027-11-07T01:00-05:00", "2027-11-07T02:00-05:00", "2027-11-07T03:00-05:00");
        t = s.next(ZonedDateTime.of(2027, 3, 14, 1, 30, 0, 0, NY), NY, null);
        assertThat(t.toOffsetDateTime().toString()).as("02:00 does not exist").isEqualTo("2027-03-14T03:00-04:00");
    }
}
