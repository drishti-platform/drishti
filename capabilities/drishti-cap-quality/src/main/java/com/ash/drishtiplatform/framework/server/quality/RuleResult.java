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
package com.ash.drishtiplatform.framework.server.quality;

import java.util.List;

/**
 * The result of one rule in one run (a row of {@code quality_result}).
 *
 * @param rule       the rule's name
 * @param word       the rule word
 * @param onFail     warn or hold
 * @param state      {@code pass}, {@code warn} (a warn rule failed), {@code fail} (a hold rule failed) or {@code not-run}
 * @param checked    rows checked
 * @param failing    rows (or groups, or the difference for a count) that failed
 * @param value      the measured figure where one exists (the row count, the total), else null
 * @param limit      what it was held against, in words ({@code = 248,524 announced}, {@code 0}), or null
 * @param sampleKeys up to 20 keys of failing rows (never shown but through the reader's row rules)
 * @param words      the result in words: never a value of a row
 * @param fields     the columns the rule reads (a masked one hides the value from a reader)
 * @param source     {@code contract}, {@code engine} or {@code load}
 */
public record RuleResult(String rule, String word, String onFail, String state, long checked, long failing, Double value, String limit,
        List<String> sampleKeys, String words, List<String> fields, String source) {

    public static final String PASS = "pass";
    public static final String WARN = "warn";
    public static final String FAIL = "fail";
    public static final String NOT_RUN = "not-run";
    /** The most sample keys kept per failed rule. */
    public static final int SAMPLE = 20;

    public RuleResult {
        sampleKeys = List.copyOf(sampleKeys == null ? List.of() : sampleKeys);
        fields = List.copyOf(fields == null ? List.of() : fields);
    }

    /** A rule that could not run, and why: never a pass, never a hold. */
    static RuleResult notRun(Rule r, String why) {
        return new RuleResult(r.name(), r.word(), r.onFail(), NOT_RUN, 0, 0, null, null, List.of(), "not run: " + why, r.fields(), "contract");
    }

    /** The state of a rule that failed or passed. */
    static String stateOf(Rule r, boolean failed) {
        return !failed ? PASS : r.holds() ? FAIL : WARN;
    }

    /** True when this result failed (warn or fail). */
    public boolean failed() {
        return WARN.equals(state) || FAIL.equals(state);
    }
}
