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
package com.ash.drishtiplatform.framework.server.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Optional;
import java.util.TreeSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A search with no data offers the newest date with data, never one after business today (which the business-date check refuses). */
@Tag("kernel")
class SearchAnswersNoDataTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 30);

    @Test
    void aLatestDateOnOrBeforeTodayIsOfferedAsItIs() {
        assertThat(SearchAnswers.offerable(Optional.of(TODAY.minusDays(1)), () -> { throw new AssertionError("not asked"); }, TODAY))
                .contains(TODAY.minusDays(1));
        assertThat(SearchAnswers.offerable(Optional.of(TODAY), Optional::empty, TODAY)).contains(TODAY);
        assertThat(SearchAnswers.offerable(Optional.empty(), Optional::empty, TODAY)).isEmpty();
    }

    @Test
    void dataAfterTodayGivesWayToTheNewestHeldDateOnOrBeforeIt() {
        TreeSet<LocalDate> held = new TreeSet<>(java.util.List.of(TODAY.minusDays(6), TODAY.minusDays(2), TODAY.plusDays(1), TODAY.plusDays(5)));
        assertThat(SearchAnswers.offerable(Optional.of(TODAY.plusDays(5)), () -> Optional.of(held), TODAY)).contains(TODAY.minusDays(2));
    }

    @Test
    void dataOnlyAfterTodayOffersNothingAndUnlistedDatesOfferToday() {
        TreeSet<LocalDate> future = new TreeSet<>(java.util.List.of(TODAY.plusDays(1)));
        assertThat(SearchAnswers.offerable(Optional.of(TODAY.plusDays(1)), () -> Optional.of(future), TODAY)).isEmpty();
        assertThat(SearchAnswers.offerable(Optional.of(TODAY.plusDays(1)), Optional::empty, TODAY)).contains(TODAY);
    }
}
