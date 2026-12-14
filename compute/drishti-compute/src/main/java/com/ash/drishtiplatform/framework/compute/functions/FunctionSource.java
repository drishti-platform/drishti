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
package com.ash.drishtiplatform.framework.compute.functions;

import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.api.engine.FunctionResult;
import java.util.List;

/** Where a catalogue's functions come from: a language or a host's own kind of function. A caller never sees which. */
public interface FunctionSource {

    /** {@code python} or {@code engine}: for logs and the clash words, never shown to a caller as a language. */
    String kind();

    /** Every function of the source, in every state. */
    List<FunctionInfo> list();

    /** Runs the call; the catalogue has resolved the reference, found it available and let the caller through. */
    FunctionResult call(FunctionCall c) throws EngineException;

    /** Switches a function this source switched off on again; true when it was. Default: a source never switches a function off. */
    default boolean clear(String ref) {
        return false;
    }

    /** The pool the function runs in, for Admin; null when the source has no pools. */
    default String pool(String ref) {
        return null;
    }
}
