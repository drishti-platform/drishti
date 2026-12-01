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
package com.ash.drishti.kernel.api.services;

import java.util.List;
import java.util.Map;

/**
 * The hosted engines (docs/architecture/ENGINES_IN_DRISHTI.md), asked in process as {@code POST /api/v1/engines/{id}/output} answers
 * them: the same access, row rules, masks, licence and audit, for {@code p}. A module asks by engine id and output name and reads the
 * answer's tables as columns ({@link EngineAnswer}); it never names an engine's type (R2_CUT_PLAN section 2).
 */
public interface Engines {

    /** True when the engine is installed and running on this node. */
    boolean running(String engine);

    /**
     * An answer as the person may see it, read in place ({@link EngineAnswer}). Doubles are the engine's, unrounded.
     *
     * @throws Kernel.Refused the engine is not installed, not running, refuses the ask, or the person may not open it
     */
    EngineAnswer ask(Person p, String engine, List<String> outputs, Map<String, Object> params, Map<String, String> snapshot);

    /**
     * What readiness waits for of the engine (i9a heap A1), in words: its preparation at start queued or running, or a new date being
     * prepared; null when it waits for nothing (or the engine is not here).
     */
    default String preparing(String engine) {
        return null;
    }

    /**
     * Data of {@code kind} was just written by this server (an official capture published), after its connectors were told
     * ({@code SourceRegistry.written}): every engine that reads the kind looks at its inputs' data versions now instead of at its next
     * poll, so a session that read the kind before the write is stale (it answers, noted, until its successor is ready) and the answers
     * of the new version are kept under a new stamp. Returns how many engines read it.
     */
    default int inputsChanged(String kind) {
        return 0;
    }

    /** As {@link #ask(Person, String, List, Map, Map)}, for a module's request in hand (its {@code Principal}). */
    EngineAnswer ask(com.ash.drishti.kernel.api.security.Principal p, String engine, List<String> outputs, Map<String, Object> params,
            Map<String, String> snapshot);

    /**
     * As {@link #ask(com.ash.drishti.kernel.api.security.Principal, String, List, Map, Map)}, with row rules the module supplies for this ask:
     * {@code rowRules} maps a kind to a rule as a role's {@code rows:} writes it ({@code NETTING_SET in ('NS-1', 'NS-2')}). The engine reads the
     * kind's rows the person's role rule and this rule both pass: the one mechanism roles use, with the module as one more author. A module
     * whose own access levels decide what a person sees (the exposure access levels) hands them here instead of asking the operator to
     * write the same rule on the role; the answer is the figures of the visible rows, and another rule is another session's answers.
     *
     * @throws IllegalArgumentException a rule is not a row predicate
     */
    EngineAnswer ask(com.ash.drishti.kernel.api.security.Principal p, String engine, List<String> outputs, Map<String, Object> params,
            Map<String, String> snapshot, Map<String, String> rowRules);
}
