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
package com.ash.drishti.banking.var;

import com.ash.drishti.api.AsOf;
import com.ash.drishti.kernel.api.home.FactSource;
import com.ash.drishti.kernel.api.security.Principal;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/**
 * The VaR engine's answers for the Home facts (ONE_WAY_AUDIT F12): the tree, a scope's headline and a scope's contributions, as the person,
 * by the API's own methods, so the figures are the API's (limit status, masks and all) and no number is worked out here. A path the facts do
 * not use is refused in words.
 */
@Component
final class VarFacts implements FactSource {

    private final VarController api;

    VarFacts(VarController api) {
        this.api = api;
    }

    @Override
    public String engine() {
        return "var";
    }

    @Override
    public Object get(Principal p, LocalDate day, String path, Map<String, String> q) {
        AsOf asOf = AsOf.of(day);
        switch (path) {
            case "/tree":
                return api.tree(q.get("hierarchy"), q.get("ccy"), null, null, null, null, null, asOf, null, false, null, null, false, p);
            case "/scope":
                return api.headline(need(q, "scope"), q.get("ccy"), null, null, null, null, null, null, null, asOf, null, false, null, false, p);
            case "/scope/contributions":
                ResponseEntity<Object> r = api.contributions(need(q, "scope"), q.get("by"), null, q.get("ccy"), null, null, null, null, null, asOf, null, false,
                        null, false, p, null);
                return r.getBody();
            default:
                throw new IllegalArgumentException("the VaR engine gives no fact of " + path + " (/tree, /scope, /scope/contributions)");
        }
    }

    private static String need(Map<String, String> q, String name) {
        String v = q.get(name);
        if (v == null || v.isBlank()) {
            throw new IllegalArgumentException(name + " is needed");
        }
        return v;
    }
}
