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
package com.ash.drishtiplatform.framework.common.support;

import com.ash.drishtiplatform.api.PluginNotConfigured;
import com.ash.drishtiplatform.api.SourcePlugin;

/**
 * Thrown by {@link SourcePlugin#start} when the code a connector declares optional (its engine's class, which belongs to a module that
 * may not be installed) is not found. Before the server's modules have loaded the class may still come, so the connector waits; once
 * they have loaded without it, it is treated as {@link PluginNotConfigured}: the connector stays idle with an INFO line, not a failure.
 */
public final class OptionalAbsent extends RuntimeException {

    /** An optional class that is not there, saying which. */
    public OptionalAbsent(String message, Throwable cause) {
        super(message, cause, false, false);
    }
}
