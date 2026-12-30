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
package com.ash.drishtiplatform.framework.server.genui.sandbox;

import java.util.List;
import java.util.Map;

/**
 * {@code check_code} (L3 contract 1.0, sections 6.3 and 6.4): hygiene of one bundle against the declaration of the panel it is for. It is a
 * layer, never the boundary. The bundle store accepts a bundle only with {@code ok} for that panel's declaration and records the checker's
 * version with it. Until the checker is installed ({@link #NONE}) nothing is accepted, so nothing can be served.
 */
public interface CodeCheck {

    /** One problem: its code ({@code RCH-2190}..{@code 2199}), where it is and the words. */
    record Problem(String code, int line, int column, String message) {}

    /**
     * The verdict: ok, the bundle's name ({@code sha256:<hex>}), the problems, and the facts the check reports of the bundle ({@code inputEvents},
     * {@code interactive}, {@code capture}, {@code canvas}, {@code measure}: names only), recorded with the pass (addendum A3), the stored
     * declaration's hash, and the ladder's words ({@code RGK-212}: the bundle draws without interaction; null when it interacts). The ladder
     * does not change {@code ok} (a bundle is stored either way); the application check refuses a generated page's code panel with it.
     */
    record Result(boolean ok, String hash, List<Problem> problems, Map<String, Object> facts, String declaration, String ladder) {
        public Result {
            problems = List.copyOf(problems);
            facts = facts == null ? Map.of() : java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(facts));
        }

        public Result(boolean ok, String hash, List<Problem> problems, Map<String, Object> facts) {
            this(ok, hash, problems, facts, null, null);
        }

        public Result(boolean ok, String hash, List<Problem> problems) {
            this(ok, hash, problems, Map.of());
        }
    }

    /** @param codePanel the stored declaration (L3 {@code codePanel}) as plain JSON values */
    Result check(String scriptText, Map<String, Object> codePanel);

    /** The checker's version, recorded with each accepted bundle. */
    String version();

    /** No checker installed: every bundle is refused with {@code RCH-2190} and words that say why. */
    CodeCheck NONE = new CodeCheck() {
        @Override
        public Result check(String scriptText, Map<String, Object> codePanel) {
            return new Result(false, BundleStore.name(scriptText), List.of(new Problem("RCH-2190", 0, 0, "check_code is not installed on this server: no bundle is accepted")));
        }

        @Override
        public String version() {
            return "none";
        }
    };
}
