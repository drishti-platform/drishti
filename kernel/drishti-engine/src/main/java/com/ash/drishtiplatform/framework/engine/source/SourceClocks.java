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
package com.ash.drishtiplatform.framework.engine.source;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledExecutorService;

/**
 * Where a connector's scheduled tasks are timed: the server gives each connector (by name) a scheduler backed by its scheduler (Drishti
 * Jobs); the work runs on the registry's pool. Without one, every connector shares the registry's own scheduled pool.
 */
@FunctionalInterface
public interface SourceClocks {

    /** The scheduler a connector's context hands out ({@code SourceContext.scheduler()}); {@code work} is the pool its tasks run on. */
    ScheduledExecutorService forSource(String name, ExecutorService work);
}
