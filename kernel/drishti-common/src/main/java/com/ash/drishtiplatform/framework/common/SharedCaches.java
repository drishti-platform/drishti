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
package com.ash.drishtiplatform.framework.common;

import com.github.benmanes.caffeine.cache.Cache;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;

/**
 * The port through which a connector's process-wide caches join the server's memory budget (Admin, Caches). A plugin that holds shared caches
 * implements it and names itself in {@code META-INF/services/com.ash.drishtiplatform.framework.common.SharedCaches}; the capability that owns the
 * budget reads {@link #all()} and never names a plugin.
 */
public interface SharedCaches {

    /** The shared caches by pool name ({@code connector.parts}, ...): each joins the budget, the pool's share is its maximum. */
    Map<String, Cache<?, ?>> sharedCaches();

    /** The shared memory budget as it stands: each shared cache's size and cap in MB, and the heap. */
    Map<String, Object> sharedBudget();

    /** Every provider on the class path (none: no shared caches). */
    static List<SharedCaches> all() {
        return ServiceLoader.load(SharedCaches.class).stream().map(ServiceLoader.Provider::get).toList();
    }

    /** The caches of every provider, by pool name. */
    static Map<String, Cache<?, ?>> allCaches() {
        Map<String, Cache<?, ?>> out = new LinkedHashMap<>();
        all().forEach(p -> out.putAll(p.sharedCaches()));
        return out;
    }

    /** The budgets of every provider, merged. */
    static Map<String, Object> allBudgets() {
        Map<String, Object> out = new LinkedHashMap<>();
        all().forEach(p -> out.putAll(p.sharedBudget()));
        return out;
    }
}
