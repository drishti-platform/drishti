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
package com.ash.drishtiplatform.framework.server.analytics.host.pivot;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.server.analytics.host.pivot.api.QueryForm;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** The pivot engine's request kinds by name: every {@link QueryForm} bean, found by {@link QueryForm#form()}. */
@Component
public class QueryForms {

    private final Map<String, QueryForm> byName = new LinkedHashMap<>();

    public QueryForms(List<QueryForm> forms) {
        for (QueryForm f : forms) {
            if (byName.put(f.form(), f) != null) {
                throw new IllegalStateException("two pivot query forms are called '" + f.form() + "'");
            }
        }
    }

    /** The form of a name; refused in words when none answers it. */
    public QueryForm get(String form) {
        QueryForm f = byName.get(form);
        if (f == null) {
            throw new DrishtiException(ErrorCode.PIVOT_NOT_FOUND, "no pivot request kind '" + form + "' here (" + String.join(", ", byName.keySet()) + ")");
        }
        return f;
    }
}
