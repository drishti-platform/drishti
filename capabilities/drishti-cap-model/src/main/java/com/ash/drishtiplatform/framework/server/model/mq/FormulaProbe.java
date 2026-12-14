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

import java.util.List;
import java.util.ServiceLoader;

/**
 * The port through which the model layer asks the analytics engine about formulas (i10 W5.1): whether a name is a scalar function of the engine's formula
 * language, and whether a measure's formula is a plain sum (its total is the sum of its parts). The model layer holds no engine code; the engine implements this
 * and names itself in {@code META-INF/services/com.ash.drishtiplatform.framework.server.model.mq.FormulaProbe}. A model that is translated with no engine on the class
 * path is a wiring fault, refused in words.
 */
public interface FormulaProbe {

    /** A formula the engine refuses (the engine's own message). */
    final class Refused extends RuntimeException {
        public Refused(String message) {
            super(message);
        }
    }

    /** True when {@code name} is a scalar function of the formula language. */
    boolean scalar(String name);

    /** True when the formula's total is the sum of its parts; refused with {@link Refused} when the engine will not read the formula. */
    boolean plainSum(String measure, String formula, List<String> fields);

    /** The engine's probe; refused when none is on the class path (looked up once). */
    static FormulaProbe engine() {
        FormulaProbe p = Holder.ENGINE;
        if (p == null) {
            throw new IllegalStateException("no analytics engine on the class path: a model's measures cannot be translated to formulas");
        }
        return p;
    }

    /** Holds the provider found on first use. */
    final class Holder {
        private static final FormulaProbe ENGINE = ServiceLoader.load(FormulaProbe.class).findFirst().orElse(null);

        private Holder() {
        }
    }
}
