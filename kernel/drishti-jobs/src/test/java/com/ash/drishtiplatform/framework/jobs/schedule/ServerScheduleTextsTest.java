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

import com.ash.drishtiplatform.api.kernel.preview.ScheduleTexts;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A module asks the server's one parser through the kernel API: the same verdict and the same words as the place's own dialect. */
@Tag("kernel")
class ServerScheduleTextsTest {

    @Test
    void theKernelApisReaderIsTheServersParser() {
        ScheduleTexts texts = ScheduleTexts.server();
        assertThat(texts.problem("business-days 07:30", ScheduleTexts.Place.SUBSCRIPTION)).isEmpty();
        assertThat(texts.problem("weekly mon 08:00 business", ScheduleTexts.Place.SUBSCRIPTION)).isEmpty();
        assertThat(texts.problem("hourly", ScheduleTexts.Place.REPORT)).isEmpty();
        assertThat(texts.problem("0 30 7 * * MON-FRI", ScheduleTexts.Place.JOB)).isEmpty();
        assertThat(texts.problem("daily at 07:30", ScheduleTexts.Place.REFRESH)).isEmpty();
        assertThat(texts.problem("weekly mon 08:00", ScheduleTexts.Place.REPORT)).as("a subscription text is not a report's").isPresent();
        for (ScheduleTexts.Place place : ScheduleTexts.Place.values()) {
            String words = texts.problem("every blue moon", place).orElseThrow();
            Schedules.Dialect dialect = Schedules.Dialect.valueOf(place.name());
            assertThatThrownBy(() -> Schedules.parse("every blue moon", dialect)).as(place.name()).hasMessage(words);
        }
    }
}
