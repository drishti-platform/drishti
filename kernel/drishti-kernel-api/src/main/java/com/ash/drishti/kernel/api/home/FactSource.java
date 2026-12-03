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
package com.ash.drishti.kernel.api.home;

import com.ash.drishti.kernel.api.security.Principal;
import java.time.LocalDate;
import java.util.Map;

/**
 * What a module gives the Home facts of its engine (ONE_WAY_AUDIT F12): the engine's own answers to a path under its API
 * ({@code /tree}, {@code /scope}), as the person (their rights and masks apply, as on the API itself), on a business date. A module
 * registers one bean of this type per engine; the kernel's {@code FactService} runs a pack's {@code facts.yaml} steps through them.
 */
public interface FactSource {

    /** The engine's id, as a fact's step names it ({@code var}, {@code exposure}). */
    String engine();

    /**
     * The answer of {@code path} (an API path such as {@code /tree} with {@code params} as the API takes them) for the person on {@code day}: plain
     * data (maps, lists, numbers, text). A refusal or a path the engine does not give for facts is an exception: that answer is nothing and the
     * fact may not hold.
     */
    Object get(Principal person, LocalDate day, String path, Map<String, String> params);
}
