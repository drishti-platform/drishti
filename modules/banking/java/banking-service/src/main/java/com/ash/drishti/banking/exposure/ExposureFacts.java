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
package com.ash.drishti.banking.exposure;

import com.ash.drishti.api.AsOf;
import com.ash.drishti.kernel.api.home.FactSource;
import com.ash.drishti.kernel.api.security.Principal;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * The exposure engine's answers for the Home facts (ONE_WAY_AUDIT F12): the counterparty tree and a netting set's or scope's exposure, as the
 * person, by the API's own methods. A path the facts do not use is refused in words.
 */
@Component
final class ExposureFacts implements FactSource {

    private final ExposureController api;

    ExposureFacts(ExposureController api) {
        this.api = api;
    }

    @Override
    public String engine() {
        return "exposure";
    }

    @Override
    public Object get(Principal p, LocalDate day, String path, Map<String, String> q) {
        AsOf asOf = AsOf.of(day);
        switch (path) {
            case "/tree":
                return api.tree(null, asOf, null, p);
            case "/scope":
                String scope = q.get("scope");
                if (scope == null || scope.isBlank()) {
                    throw new IllegalArgumentException("scope is needed");
                }
                return api.scope(scope, null, null, null, null, asOf, null, p);
            default:
                throw new IllegalArgumentException("the exposure engine gives no fact of " + path + " (/tree, /scope)");
        }
    }
}
