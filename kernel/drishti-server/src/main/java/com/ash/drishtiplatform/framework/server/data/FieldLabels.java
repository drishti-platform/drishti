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

import com.ash.drishtiplatform.framework.inference.Semantics;

/** The label of a field path, as every list, history and live table shows it. */
public final class FieldLabels {

    private FieldLabels() {
    }

    /** The label of the leaf's own field: {@code legs[FIXED].notional} is labelled as {@code notional} would be. */
    public static String label(String path) {
        String last = path.substring(path.lastIndexOf('.') + 1);
        int bracket = last.indexOf('[');
        String field = bracket >= 0 ? last.substring(0, bracket) : last;
        String label = Semantics.humanize(field.isEmpty() ? path : field);
        return bracket >= 0 && last.endsWith("]") ? label + " " + last.substring(bracket) : label;
    }
}
