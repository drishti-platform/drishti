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

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

/**
 * One rule of a kind as the quality engine runs it: compiled from the kind's data contract ({@code validation:}, or implied by
 * {@code fields:}) with the site's override applied.
 *
 * @param name      the stable id ({@code name:} in the contract, default {@code <rule>:<field or key>})
 * @param word      the rule word ({@code required}, {@code unique}, {@code enum}, {@code pattern}, {@code link}, {@code range},
 *                  {@code type}, {@code row-count}, {@code total}, {@code schema}, {@code vector-length})
 * @param onFail    {@code warn} or {@code hold}
 * @param tolerance the share of rows allowed to fail (0 to 1); for {@code total} an amount, or a share when {@code percent}
 * @param percent   for {@code total}: the tolerance is a share of the other side
 * @param fields    the columns the rule reads (the key columns for {@code unique})
 * @param spec      the rule as written (its other keys)
 * @param implied   true when the rule comes from {@code fields:} rather than {@code validation:}
 */
public record Rule(String name, String word, String onFail, double tolerance, boolean percent, List<String> fields, JsonNode spec, boolean implied) {

    public static final String WARN = "warn";
    public static final String HOLD = "hold";

    public Rule {
        fields = List.copyOf(fields);
        onFail = HOLD.equals(onFail) ? HOLD : WARN;
    }

    /** True when a failure of this rule places a data hold. */
    public boolean holds() {
        return HOLD.equals(onFail);
    }

    /** The rule with another on-fail and tolerance (the site's override). */
    public Rule with(String onFail, Double tolerance, Boolean percent) {
        return new Rule(name, word, onFail == null ? this.onFail : onFail, tolerance == null ? this.tolerance : tolerance,
                percent == null ? this.percent : percent, fields, spec, implied);
    }

    /** The rule in words, for a page or a notice: never a value of a row. */
    public String words() {
        String f = String.join(", ", fields);
        return switch (word) {
            case "required" -> "every row fills " + f;
            case "unique" -> "the key " + f + " is unique" + (spec.hasNonNull("per") ? " per " + spec.get("per").asText() : "");
            case "enum" -> f + " is one of the listed values";
            case "pattern" -> f + " matches its pattern";
            case "range" -> f + " is in range" + (spec.has("min") ? " from " + spec.get("min").asText() : "") + (spec.has("max") ? " to " + spec.get("max").asText() : "");
            case "link" -> f + " names a known " + spec.path("kind").asText();
            case "type" -> f + " is of type " + spec.path("type").asText();
            case "row-count" -> spec.has("against") ? "the row count matches the " + ("announced".equals(spec.get("against").asText()) ? "load's announced rows" : "previous dates") : "the row count is in range";
            case "total" -> "the total of " + f + " matches " + (spec.has("kind") ? spec.get("kind").asText() + "." + spec.path("field").asText(f) : "the previous dates");
            case "schema" -> "the columns the contract requires are present";
            case "vector-length" -> "vectors of " + f + " have the expected length";
            default -> word + " on " + f;
        };
    }
}
