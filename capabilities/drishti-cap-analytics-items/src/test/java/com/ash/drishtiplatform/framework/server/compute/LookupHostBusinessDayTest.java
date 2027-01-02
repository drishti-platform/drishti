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
package com.ash.drishtiplatform.framework.server.compute;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.ash.drishtiplatform.lake.common.FileDates;
import java.time.LocalDate;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The lookup host's business day agrees with the loader's rule on every day of the week, across a month and a year end. */
@Tag("kernel")
class LookupHostBusinessDayTest {

    @Test
    void theBusinessDayIsTheLoadersOnEveryDayOfTheWeek() {
        for (LocalDate d = LocalDate.of(2026, 12, 20); d.isBefore(LocalDate.of(2027, 1, 20)); d = d.plusDays(1)) {
            assertEquals(FileDates.businessToday(d), LookupHostImpl.businessDay(d), d + " " + d.getDayOfWeek());
        }
    }

    @Test
    void aWeekendBelongsToTheFridayBefore() {
        assertEquals(LocalDate.of(2027, 1, 1), LookupHostImpl.businessDay(LocalDate.of(2027, 1, 2)));   // Saturday
        assertEquals(LocalDate.of(2027, 1, 1), LookupHostImpl.businessDay(LocalDate.of(2027, 1, 3)));   // Sunday
        assertEquals(LocalDate.of(2027, 1, 4), LookupHostImpl.businessDay(LocalDate.of(2027, 1, 4)));   // Monday
    }
}
