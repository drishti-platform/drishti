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
package com.ash.drishtiplatform.framework.engine.time;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.rachana.el.BusinessCalendar;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Turns what a user asked for into the concrete business date every source read uses. The default is a fixed today
 * when one is configured ({@code drishti.business-date.today}), else the newest business date the sources hold
 * data for (once {@link #heldNewest} is set), else today in the configured zone; always rolled back to a business
 * day of the configured calendar (weekends and holidays roll to the previous business day). Data dated after the
 * clock's today never moves the default past it. A requested date is rolled back the same way; dates in the future or beyond the
 * history window are refused. Thread-safe.
 */
public final class BusinessDates {

    private final BusinessCalendar calendar;
    private final ZoneId zone;
    private final BusinessDateProperties props;
    private final Clock clock;

    public BusinessDates(BusinessDateProperties props, Clock clock) {
        this.props = props;
        this.calendar = BusinessCalendar.of(props.calendar());
        this.zone = ZoneId.of(props.zone());
        this.clock = clock;
    }

    /** The zone business dates and "known at" times are read in. */
    public ZoneId zone() {
        return zone;
    }

    public BusinessCalendar calendar() {
        return calendar;
    }

    /** How long the newest held date is remembered before the sources are asked again. */
    private static final long HELD_TTL_MS = 15_000;

    private volatile Supplier<Optional<LocalDate>> heldNewest = Optional::empty;
    private volatile long heldAt;
    private volatile LocalDate heldCached;

    /**
     * Says where the newest business date the sources hold is found, so that a site with no configured today defaults to the data it has
     * (a frozen demo lake ends on a past date) rather than to a wall clock its data never reaches. Asked at most every 15 seconds.
     */
    public void heldNewest(Supplier<Optional<LocalDate>> newest) {
        this.heldNewest = newest == null ? Optional::empty : newest;
        this.heldAt = 0;
    }

    /** Today's business date: the fixed one, else the newest date held (never after the clock's today), else the clock's. */
    public LocalDate current() {
        LocalDate day = today();
        if (props.fixedToday() == null) {
            LocalDate held = held();
            if (held != null && held.isBefore(day)) {
                day = held;
            }
        }
        return calendar.onOrBefore(day);
    }

    /** True on a thread that is asking the sources: a source that asks for today meanwhile gets the clock's, never a loop. */
    private final ThreadLocal<Boolean> asking = new ThreadLocal<>();

    private LocalDate held() {
        if (asking.get() != null) {
            return null;
        }
        long now = clock.millis();
        if (now - heldAt >= HELD_TTL_MS || heldAt == 0) {
            asking.set(Boolean.TRUE);
            try {
                heldCached = heldNewest.get().orElse(null);
            } catch (RuntimeException e) {
                heldCached = null;                             // sources not ready, or one that cannot say: the clock's today
            } finally {
                asking.remove();
            }
            heldAt = now;
        }
        return heldCached;
    }

    /** Today's calendar date in the zone, or the fixed one ({@code drishti.business-date.today}). */
    private LocalDate today() {
        LocalDate fixed = props.fixedToday();
        return fixed != null ? fixed : LocalDate.now(clock.withZone(zone));
    }

    /**
     * The newest business date {@link #resolve} accepts as a picked date: business today (the fixed one, else the clock's), rolled back
     * to a business day. Anything that offers a date to pick (a search's "newest date with data") offers at most this one.
     */
    public LocalDate newestAccepted() {
        return calendar.onOrBefore(today());
    }

    public LocalDate earliest() {
        return calendar.onOrBefore(current().minus(props.history()));
    }

    /**
     * The concrete as-of for a request: a business date always set, rolled back to a business day. Live stays live
     * (today's date); a picked date stays a static snapshot.
     */
    public AsOf resolve(AsOf asked) {
        if (asked == null || asked.businessDate() == null) {
            return new AsOf(current(), asked == null ? null : asked.knownAt(), asked == null || asked.knownAt() == null);
        }
        LocalDate d = asked.businessDate();
        if (d.isAfter(today())) {
            throw new DrishtiException(ErrorCode.BAD_BUSINESS_DATE, "business date " + d + " is in the future");
        }
        if (d.isBefore(earliest())) {
            throw new DrishtiException(ErrorCode.BAD_BUSINESS_DATE, "business date " + d + " is before the history window (" + earliest() + ")");
        }
        return new AsOf(calendar.onOrBefore(d), asked.knownAt(), false);
    }

    /** Parses a request value: {@code 2026-09-30} (a static snapshot), or blank / {@code live} for live data. */
    public AsOf parse(String date, String knownAt) {
        LocalDate d;
        try {
            boolean live = date == null || date.isBlank() || date.trim().equalsIgnoreCase("live");
            d = live ? null : LocalDate.parse(date.trim());
        } catch (DateTimeParseException e) {
            throw new DrishtiException(ErrorCode.BAD_BUSINESS_DATE, "cannot read business date '" + date + "' (use yyyy-MM-dd)");
        }
        java.time.Instant k;
        try {
            k = knownAt == null || knownAt.isBlank() ? null : java.time.Instant.parse(knownAt.trim());
        } catch (DateTimeParseException e) {
            // QA1-13: a bad "known at" names itself, not the business date
            throw new DrishtiException(ErrorCode.BAD_BUSINESS_DATE, "knownAt '" + knownAt + "' is not an instant: use ISO-8601 with a time and a zone "
                    + "(2026-10-19T18:00:00Z)");
        }
        return resolve(new AsOf(d, k));
    }

    /** True when {@code asOf} is live data: views stream only then. A picked date, even today, is static. */
    public boolean isCurrent(AsOf asOf) {
        return asOf == null || asOf.isLatest();
    }

    /** Holidays between two dates (weekdays only), for the date picker. */
    public List<LocalDate> holidays(LocalDate from, LocalDate to) {
        java.util.TreeSet<LocalDate> out = new java.util.TreeSet<>();
        for (int y = from.getYear(); y <= to.getYear(); y++) {
            calendar.holidays(y).stream().filter(d -> !d.isBefore(from) && !d.isAfter(to)).forEach(out::add);
        }
        return List.copyOf(out);
    }
}
