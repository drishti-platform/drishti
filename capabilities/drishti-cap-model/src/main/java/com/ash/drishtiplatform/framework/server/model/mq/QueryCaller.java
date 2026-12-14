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
package com.ash.drishtiplatform.framework.server.model.mq;

import com.ash.drishtiplatform.framework.server.model.dataset.Masks;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The reader: roles and attributes for the row rules, the masks, whether rules apply at all (security on), and the tables over kinds they may not open. */
public record QueryCaller(String user, Set<String> roles, boolean enforce, Map<String, List<Object>> attributes, Masks masks, Set<String> denied) {

    public QueryCaller(String user, Set<String> roles, boolean enforce, Map<String, List<Object>> attributes, Masks masks) {
        this(user, roles, enforce, attributes, masks, Set.of());
    }
}
