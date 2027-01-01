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

import com.ash.drishtiplatform.api.kernel.preview.ScheduleTexts;
import java.util.Optional;

/** The kernel API's schedule reader ({@link ScheduleTexts}) over the server's one parser ({@link Schedules}), found through the ServiceLoader. */
public final class ServerScheduleTexts implements ScheduleTexts {

    @Override
    public Optional<String> problem(String text, Place place) {
        Schedules.Dialect dialect = switch (place) {
            case REPORT -> Schedules.Dialect.REPORT;
            case SUBSCRIPTION -> Schedules.Dialect.SUBSCRIPTION;
            case REFRESH -> Schedules.Dialect.REFRESH;
            case JOB -> Schedules.Dialect.JOB;
        };
        try {
            Schedules.parse(text, dialect);
            return Optional.empty();
        } catch (IllegalArgumentException e) {
            return Optional.of(e.getMessage() == null ? "the schedule does not read" : e.getMessage());
        }
    }
}
