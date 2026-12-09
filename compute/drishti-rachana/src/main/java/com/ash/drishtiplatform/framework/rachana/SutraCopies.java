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
package com.ash.drishtiplatform.framework.rachana;

import com.ash.drishtiplatform.rachana.model.Sutra;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The one way the host copies a Sutra it has changed in part (a layout filled and labelled, a panel taken out as under construction, the title read
 * alone): every other member travels, including what the compile keeps for itself under {@code $} keys and {@code data}: its level, declarations,
 * state, page arguments, page, overlays and libraries. A copy that names only the listed members leaves a level 1.4 Sutra without them.
 *
 * <p>Passing {@code s.extensions()} on is not enough: Core's map lists only the profiles' keys (it reads as empty for a Sutra that has none), and a
 * constructor handed an empty-looking map starts again from none, so the compiled keys are read one by one here and put in a plain map.
 */
public final class SutraCopies {

    /** The keys the compile keeps for itself, which Core's extensions map reads but does not list. */
    private static final String[] COMPILED = {Sutra.LIBRARIES, Sutra.DECLARATIONS, Sutra.LEVEL, Sutra.STATE, Sutra.ARGS, Sutra.PAGE, Sutra.SUBMIT, Sutra.OVERLAYS,
            Sutra.ADVISORIES, Sutra.PLACES, com.ash.drishtiplatform.rachana.model.DataEntry.KEY};

    private SutraCopies() {}

    /** The extensions of {@code s} for a copy: the profiles' keys and every compiled key it holds. */
    public static Map<String, Object> extensions(Sutra s) {
        Map<String, Object> out = new LinkedHashMap<>(s.extensions());
        for (String k : COMPILED) {
            Object v = s.extension(k);
            if (v != null) {
                out.put(k, v);
            }
        }
        return out;
    }
}
