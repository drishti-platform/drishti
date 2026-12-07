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
package com.ash.drishti.kernel.api.module;

import com.ash.drishti.kernel.api.security.Principal;
import java.util.Set;

/**
 * The port to a person's effective module set (entitled and activated, closed under requires). The module host implements it; a capability
 * that must list or call by the set (GenUI) reads it here and never reaches into the module host.
 */
@FunctionalInterface
public interface ActiveModules {

    /** The ids of the modules active for the person. */
    Set<String> active(Principal who);
}
