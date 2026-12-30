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
package com.ash.drishtiplatform.framework.server.data;

import java.time.LocalDate;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * The one stamping point of the data quality mark (docs/guides/DATA_QUALITY.md, section 6), beside the stale mark: an answer of a kind as of
 * a date gets {@code marks.quality} when the kind's state on that date is warned, failed or held. Data quality installs the source at start
 * (it sits above this capability) and takes it out when it closes; none installed, nothing is stamped. The page infers nothing: it draws the pills from the mark.
 */
public final class QualityStamp {

    private static final BiFunction<String, LocalDate, Map<String, Object>> NONE = (kind, date) -> null;
    private static final java.util.concurrent.atomic.AtomicReference<BiFunction<String, LocalDate, Map<String, Object>>> SOURCE =
            new java.util.concurrent.atomic.AtomicReference<>(NONE);

    private QualityStamp() {}

    /**
     * Installs data quality's mark of a kind on a date (null when there is nothing to say: passed, not checked). Answers what takes it out
     * again: run it when its owner closes, so a closed server context leaves nothing behind in this static (it takes out only its own source,
     * never one a later context installed).
     */
    public static Runnable install(BiFunction<String, LocalDate, Map<String, Object>> marks) {
        BiFunction<String, LocalDate, Map<String, Object>> mine = marks == null ? NONE : marks;
        SOURCE.set(mine);
        return () -> SOURCE.compareAndSet(mine, NONE);
    }

    /** Adds {@code quality} to {@code marks} for {@code kind} as of the marks' {@code asOf} date (no date or no kind: nothing added). */
    public static void stamp(Map<String, Object> marks, String kind) {
        if (marks == null || kind == null || kind.isBlank()) {
            return;
        }
        Object asOf = marks.get("asOf");
        LocalDate date;
        try {
            String s = asOf == null ? "" : String.valueOf(asOf).strip();
            date = s.length() < 10 ? null : LocalDate.parse(s.substring(0, 10));
        } catch (java.time.format.DateTimeParseException e) {
            date = null;
        }
        if (date == null) {
            return;
        }
        try {
            Map<String, Object> q = SOURCE.get().apply(kind, date);
            if (q != null) {
                marks.put("quality", q);
            }
        } catch (RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger(QualityStamp.class).debug("no data quality mark for {} {}: {}", kind, date, e.getMessage());
        }
    }
}
