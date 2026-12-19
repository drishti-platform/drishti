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

import com.ash.drishtiplatform.rachana.el.check.Problem;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * BI's expression check reads Rachana's own catalogue, which does not hold the functions the platform and the started modules add to a Sutra
 * ({@code call()} of the function catalogue, a module's functions). Those were answered as "unknown function", which says they do not exist. This
 * names them for what they are: a function of a Sutra expression that BI's models, tables and rules do not run.
 */
public final class HostFunctionNotes {

    private static final Pattern UNKNOWN = Pattern.compile("unknown function '([^']+)'");

    private HostFunctionNotes() {}

    /** The problems with each "unknown function" of a host function said as what it is (same code, level and place). */
    public static List<Problem> explain(List<Problem> problems) {
        return explain(problems, DrishtiRachana.hostFunctions());
    }

    static List<Problem> explain(List<Problem> problems, Map<String, String> host) {
        if (host.isEmpty()) {
            return problems;
        }
        List<Problem> out = new ArrayList<>();
        for (Problem p : problems) {
            Matcher m = UNKNOWN.matcher(p.message());
            if (m.find() && host.containsKey(m.group(1))) {
                String name = m.group(1);
                out.add(new Problem(p.code(), p.level(), name + "() is a function of Sutra expressions (" + host.get(name)
                        + "); BI's models, tables and rules do not run it", "use it in a Sutra's value, rows or condition, or compute the figure in a measure",
                        p.start(), p.end()));
            } else {
                out.add(p);
            }
        }
        return out;
    }
}
