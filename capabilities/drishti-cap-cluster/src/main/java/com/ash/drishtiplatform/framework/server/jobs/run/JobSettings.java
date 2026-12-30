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
package com.ash.drishtiplatform.framework.server.jobs.run;

import java.time.Duration;
import java.util.function.BiFunction;

/**
 * The run layer's site settings, named for their final home (Drishti Jobs; docs/admin/CONFIGURATION.md): how long ended runs are kept, the
 * limits per person and per contract, and the ceiling of any contract's timeout. Over a limit a start is refused in words ({@code ACT-429}),
 * never queued silently.
 *
 * @param keep                 how long ended runs stay readable ({@code drishti.jobs.keep}, default 7 days); older months are deleted
 * @param maxRunningPerPerson  runs of one person that run at once ({@code drishti.jobs.max-running-per-person}, default 2); more wait queued
 * @param maxQueuedPerPerson   runs of one person waiting ({@code drishti.jobs.max-queued-per-person}, default 10)
 * @param maxQueuedPerContract runs of one contract waiting, every person together ({@code drishti.jobs.max-queued-per-contract}, default 20)
 * @param maxTimeout           the most a contract's {@code timeout} may be ({@code drishti.jobs.max-timeout}, default 6 hours)
 */
public record JobSettings(Duration keep, int maxRunningPerPerson, int maxQueuedPerPerson, int maxQueuedPerContract, Duration maxTimeout) {

    public static final String KEEP = "drishti.jobs.keep";
    public static final String MAX_RUNNING_PER_PERSON = "drishti.jobs.max-running-per-person";
    public static final String MAX_QUEUED_PER_PERSON = "drishti.jobs.max-queued-per-person";
    public static final String MAX_QUEUED_PER_CONTRACT = "drishti.jobs.max-queued-per-contract";
    public static final String MAX_TIMEOUT = "drishti.jobs.max-timeout";

    /** The defaults (CONFIGURATION.md). */
    public static final JobSettings DEFAULTS = new JobSettings(Duration.ofDays(7), 2, 10, 20, Duration.ofHours(6));

    public JobSettings {
        if (keep == null || keep.isNegative() || keep.isZero()) {
            throw new IllegalArgumentException(KEEP + " is a positive duration");
        }
        if (maxRunningPerPerson < 1 || maxQueuedPerPerson < 0 || maxQueuedPerContract < 0) {
            throw new IllegalArgumentException(MAX_RUNNING_PER_PERSON + " is at least 1; the queue limits are at least 0");
        }
        if (maxTimeout == null || maxTimeout.isNegative() || maxTimeout.isZero()) {
            throw new IllegalArgumentException(MAX_TIMEOUT + " is a positive duration");
        }
    }

    /**
     * The settings from a property source ({@code (name, default) -> value}); durations as Spring reads them ({@code 7d}, {@code 6h}, {@code PT6H}).
     */
    public static JobSettings of(BiFunction<String, String, String> property) {
        return new JobSettings(duration(property.apply(KEEP, "7d"), KEEP), whole(property.apply(MAX_RUNNING_PER_PERSON, "2"), MAX_RUNNING_PER_PERSON),
                whole(property.apply(MAX_QUEUED_PER_PERSON, "10"), MAX_QUEUED_PER_PERSON), whole(property.apply(MAX_QUEUED_PER_CONTRACT, "20"),
                MAX_QUEUED_PER_CONTRACT), duration(property.apply(MAX_TIMEOUT, "6h"), MAX_TIMEOUT));
    }

    /** The timeout a run gets: the contract's, cut to the site's ceiling. */
    public Duration timeout(Duration declared) {
        return declared == null || declared.compareTo(maxTimeout) > 0 ? maxTimeout : declared;
    }

    static int whole(String v, String name) {
        try {
            return Integer.parseInt(v.strip());
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(name + " is a whole number (found " + v + ")");
        }
    }

    static Duration duration(String v, String name) {
        String s = v == null ? "" : v.strip();
        try {
            if (s.startsWith("P") || s.startsWith("p")) {
                return Duration.parse(s);
            }
            long n = Long.parseLong(s.substring(0, s.length() - 1));
            return switch (s.charAt(s.length() - 1)) {
                case 's' -> Duration.ofSeconds(n);
                case 'm' -> Duration.ofMinutes(n);
                case 'h' -> Duration.ofHours(n);
                case 'd' -> Duration.ofDays(n);
                default -> throw new IllegalArgumentException();
            };
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(name + " is a duration such as 7d, 6h or 30m (found " + v + ")");
        }
    }
}
