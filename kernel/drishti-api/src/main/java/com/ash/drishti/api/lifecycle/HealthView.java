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
package com.ash.drishti.api.lifecycle;

import com.ash.engine.Health;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The one JSON form of a {@link Health} (docs/architecture/LIFECYCLE.md section 7, decision H2): {@code status}, {@code reasons},
 * {@code checkedAt} on every endpoint and page model, so no reader depends on the record's own component name ({@code state}). The engine
 * endpoint adds {@code state} beside it ({@link #withState}, kept for good: readers of the engine endpoint use {@code state}); and one line of words for the pages that show a sentence.
 */
public final class HealthView {

    private HealthView() {
    }

    /** {@code status}, {@code reasons}, {@code checkedAt}. */
    public static Map<String, Object> of(Health h) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", h.state().name());
        m.put("reasons", h.reasons());
        m.put("checkedAt", h.checkedAt().toString());
        return m;
    }

    /** As {@link #of}, with the engine endpoint's key {@code state} beside {@code status}. Kept on purpose (decision: it stays), not a leftover to drop. */
    public static Map<String, Object> withState(Health h) {
        Map<String, Object> m = of(h);
        m.put("state", h.state().name());
        return m;
    }

    /** One line, as the pages and the CLI show a part's health: {@code UP}, {@code UP (note)}, {@code DEGRADED: reason; reason}. */
    public static String line(Health h) {
        if (h.reasons().isEmpty()) {
            return h.state().name();
        }
        String words = String.join("; ", h.reasons());
        return h.state() == Health.State.UP ? "UP (" + words + ")" : h.state().name() + ": " + words;
    }
}
