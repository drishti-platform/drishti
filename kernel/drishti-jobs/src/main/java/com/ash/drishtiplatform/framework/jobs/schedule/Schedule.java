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

import com.ash.drishtiplatform.rachana.el.BusinessCalendar;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Optional;

/**
 * One parsed schedule ({@link Schedules#parse}): the next fire after an instant, in a zone, with a business calendar for the texts that
 * name business days. Immutable and thread-safe.
 */
public interface Schedule {

    /** The text as it was accepted (normalised spacing; lower case where the old parsers lowered it). */
    String text();

    /** True for {@code after-load [kind]}: not a clock but an event, the data load that finished ready. */
    boolean afterLoad();

    /** For {@code after-load KIND}: the kind that must have loaded; null for any load or a timed schedule. */
    String loadKind();

    /**
     * The next fire strictly after {@code after}, in {@code zone}; null for {@code after-load} or when there is none. {@code calendar} is
     * read only by business-day texts and may be null for the others.
     */
    ZonedDateTime next(ZonedDateTime after, ZoneId zone, BusinessCalendar calendar);

    /** {@link #next(ZonedDateTime, ZoneId, BusinessCalendar)} on instants. */
    default Optional<Instant> next(Instant after, ZoneId zone, BusinessCalendar calendar) {
        return Optional.ofNullable(next(after.atZone(zone), zone, calendar)).map(ZonedDateTime::toInstant);
    }
}
