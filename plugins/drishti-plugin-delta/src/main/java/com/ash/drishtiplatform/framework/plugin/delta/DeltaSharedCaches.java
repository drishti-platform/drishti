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
package com.ash.drishtiplatform.framework.plugin.delta;

import com.ash.drishtiplatform.framework.common.SharedCaches;
import com.github.benmanes.caffeine.cache.Cache;
import java.util.Map;

/** The Delta connectors' shared caches, offered to the memory budget through the {@link SharedCaches} port (found by ServiceLoader). */
public final class DeltaSharedCaches implements SharedCaches {

    @Override
    public Map<String, Cache<?, ?>> sharedCaches() {
        return DeltaSourcePlugin.sharedCaches();
    }

    @Override
    public Map<String, Object> sharedBudget() {
        return DeltaSourcePlugin.sharedBudget();
    }
}
