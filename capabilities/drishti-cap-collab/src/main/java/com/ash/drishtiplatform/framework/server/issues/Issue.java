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
package com.ash.drishtiplatform.framework.server.issues;

import java.time.LocalDate;
import java.util.List;

/**
 * One data issue (docs/guides/DATA_QUALITY.md, section 5): one per kind, business date and rule; four states, {@code open} to
 * {@code acknowledged} to {@code resolved} or {@code waived}, and back to open from resolved. Counts and at most 20 sample keys, never a
 * row of data; the keys are shown only to a reader whose row rules and masks let them see every row of the kind.
 *
 * @param source   {@code check}, {@code load}, {@code engine} or {@code person}
 * @param severity {@code warn} or {@code hold}
 */
public record Issue(String id, long seq, String title, String source, String pack, String kind, LocalDate date, String rule, List<String> columns,
        List<String> sampleKeys, String severity, String state, String owner, LocalDate due, String reasonCode, String reason, LocalDate waivedUntil,
        String openedBy, long openedAtMs, long updatedAtMs, String lastRun, long failing) {

    public static final String OPEN = "open";
    public static final String ACKNOWLEDGED = "acknowledged";
    public static final String RESOLVED = "resolved";
    public static final String WAIVED = "waived";
    public static final List<String> STATES = List.of(OPEN, ACKNOWLEDGED, RESOLVED, WAIVED);

    public Issue {
        columns = List.copyOf(columns == null ? List.of() : columns);
        sampleKeys = List.copyOf(sampleKeys == null ? List.of() : sampleKeys);
    }

    /** True while someone must act (open or acknowledged). */
    public boolean live() {
        return OPEN.equals(state) || ACKNOWLEDGED.equals(state);
    }

    /** The thread id of the issue's conversation on its kind ({@code issue:Q-12}). */
    public String threadEntity() {
        return "issue:" + id;
    }

    Issue with(String state, String owner, LocalDate due, String reasonCode, String reason, LocalDate waivedUntil, long atMs) {
        return new Issue(id, seq, title, source, pack, kind, date, rule, columns, sampleKeys, severity, state, owner, due, reasonCode, reason, waivedUntil,
                openedBy, openedAtMs, atMs, lastRun, failing);
    }

    Issue seen(String severity, String lastRun, long failing, List<String> sampleKeys, List<String> columns, long atMs) {
        return new Issue(id, seq, title, source, pack, kind, date, rule, columns, sampleKeys, severity, state, owner, due, reasonCode, reason, waivedUntil,
                openedBy, openedAtMs, atMs, lastRun, failing);
    }
}
