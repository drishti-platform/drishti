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

import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The router's carried sources as the APIs answer them: connector, asked, answered, text. */
public final class AsOfNotices {

    private AsOfNotices() {
    }

    public static List<Map<String, Object>> of(List<SourceRouter.Carried> carried) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (SourceRouter.Carried c : carried) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("connector", c.connector());
            m.put("asked", c.asked().toString());
            m.put("answered", c.answered() == null ? null : c.answered().toString());
            m.put("text", c.text());
            out.add(m);
        }
        return out;
    }
}
