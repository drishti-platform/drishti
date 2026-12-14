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

import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;

/** Who may call what, and the audit of each call: the host's (roles, entitlements, the audit log). */
public interface FunctionGate {

    /** Whether the person may call the function. */
    boolean may(ComputeRequest.Viewer viewer, FunctionInfo function);

    /** One line per call: {@code outcome} is {@code ok}, {@code refused <code>} or {@code failed <code>}; never a row value. */
    void audit(ComputeRequest.Viewer viewer, String ref, String outcome, long millis);
}
