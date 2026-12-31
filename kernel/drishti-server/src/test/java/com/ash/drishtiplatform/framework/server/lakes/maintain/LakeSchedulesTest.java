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
package com.ash.drishtiplatform.framework.server.lakes.maintain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A lake maintenance schedule's time: given as days and a time, cron text or after every build, shown in short words. */
@Tag("kernel")
class LakeSchedulesTest {

    @Test
    void theWordsThePageShows() {
        assertThat(LakeSchedules.friendly("30 2 * * 2-6")).isEqualTo("Tue–Sat 02:30");
        assertThat(LakeSchedules.friendly("0 7 * * 1-5")).isEqualTo("Mon–Fri 07:00");
        assertThat(LakeSchedules.friendly("0 7 * * *")).isEqualTo("every day 07:00");
        assertThat(LakeSchedules.friendly("*/15 * * * *")).isEqualTo("cron */15 * * * *");
        assertThat(LakeSchedules.friendly("0 9 * * 0,6")).isEqualTo("Sat, Sun 09:00");
        assertThat(LakeSchedules.friendly("0 9 * * 5,6,0")).isEqualTo("Fri–Sun 09:00");
        assertThat(LakeSchedules.friendly("0 9 1 * *")).isEqualTo("cron 0 9 1 * *");
        assertThat(LakeSchedules.friendly("after-build")).isEqualTo("after every build of the table");
        assertThat(LakeSchedules.friendly("nonsense")).isEqualTo("nonsense");
    }

    @Test
    void theTimeAScheduleIsKeptWith() {
        assertThat(LakeSchedules.cronOf(List.of("tue", "wed", "thu", "fri", "sat"), "02:30")).isEqualTo("30 2 * * 2,3,4,5,6");
        assertThat(LakeSchedules.cronOf(List.of("Monday", "sun", "tue", "wed", "thu", "fri", "sat"), "7:05")).isEqualTo("5 7 * * *");
        assertThatThrownBy(() -> LakeSchedules.cronOf(List.of(), "02:30")).hasMessage("pick at least one weekday");
        assertThatThrownBy(() -> LakeSchedules.cronOf(List.of("mon"), "25:00")).hasMessage("'25:00' is not a time of day (HH:MM)");
        assertThat(LakeSchedules.when(Map.of("afterBuild", true))).isEqualTo("after-build");
        assertThat(LakeSchedules.when(Map.of("cron", " 30  2 * * mon "))).isEqualTo("30 2 * * mon");
        assertThatThrownBy(() -> LakeSchedules.when(Map.of("cron", "30 2 * *"))).hasMessageContaining("needs five fields");
        assertThat(LakeSchedules.when(Map.of("days", List.of("mon"), "at", "02:30"))).isEqualTo("30 2 * * 1");
    }

    @Test
    void theNextFireIsShownInTheScheduleZone() {
        assertThat(LakeMaintenanceService.next("30 2 * * *", false, ZoneId.of("America/New_York"))).matches("[A-Z][a-z]{2} \\d{4}-\\d{2}-\\d{2} 02:30");
        assertThat(LakeMaintenanceService.next("30 2 * * *", true, ZoneId.of("UTC"))).as("paused").isNull();
        assertThat(LakeMaintenanceService.next("after-build", false, ZoneId.of("UTC"))).isNull();
        assertThat(LakeMaintenanceService.next("bad", false, ZoneId.of("UTC"))).isNull();
    }
}
