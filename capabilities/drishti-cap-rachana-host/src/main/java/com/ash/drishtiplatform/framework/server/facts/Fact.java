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
package com.ash.drishtiplatform.framework.server.facts;

import com.ash.drishtiplatform.rachana.el.Expr;
import java.util.List;
import java.util.Map;

/**
 * One fact a pack declares ({@code config/facts.yaml}, {@code facts: 2}): the steps that fetch and compute, what makes it surprising
 * ({@code when}), and the words and picture filled from the result. No number is written in a fact.
 */
record Fact(String id, String pack, String domain, String title, List<String> needs, List<Step> steps, Expr when, FactText text, FactText why,
        Picture picture, FactText open, String what, String knowledge) {

    /** What a step does. */
    enum Kind { ENGINE, SEARCH, RAW, LET, PICK }

    /**
     * One step: its result is the name {@code as}. {@code engine} is the fetch's engine id; {@code target} the API path or search text
     * (a {@link FactText}); {@code rawKind}/{@code rawId} a raw record; {@code expr} a let's value or a pick's rows; {@code each} repeats a
     * fetch over a list ({@code it} is the element, the result is {@code [{it, ans}]}).
     */
    record Step(String name, Kind kind, String engine, FactText target, FactText rawKind, FactText rawId, Map<String, FactText> params, Expr each,
            int limit, Expr expr, Expr where, Expr order, boolean desc) {}

    /** A bar of a bars picture. */
    record Bar(FactText label, Expr value, String tone, String format) {}

    /** The picture: bars, one part of a whole (share) or a small line chart. */
    record Picture(String type, FactText caption, FactText label, List<Bar> bars, Expr value, Expr of, String format, Expr values, Expr labels,
            Expr mark) {}
}
