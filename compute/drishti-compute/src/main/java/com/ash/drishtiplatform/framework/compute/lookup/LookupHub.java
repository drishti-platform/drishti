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
package com.ash.drishtiplatform.framework.compute.lookup;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where {@code lookup} connectors meet the server: the {@link LookupHost} the server installs and the running connectors by name. Connector
 * plugins are made by the plugin loader with no arguments, so they find this one shared hub (the same pattern as the reactive connectors').
 */
public final class LookupHub {

    private static final LookupHub SHARED = new LookupHub();

    private volatile LookupHost host = LookupHost.NONE;
    private final Map<String, LookupSourcePlugin> connectors = new ConcurrentHashMap<>();

    /** The hub of this process. */
    public static LookupHub get() {
        return SHARED;
    }

    /** Installs the server's host; gives back the undo (no host again, unless a later install replaced this one). */
    public synchronized Runnable install(LookupHost h) {
        LookupHost mine = h == null ? LookupHost.NONE : h;
        host = mine;
        return () -> {
            synchronized (this) {
                if (host == mine) {
                    host = LookupHost.NONE;
                }
            }
        };
    }

    public LookupHost host() {
        return host;
    }

    void register(LookupSourcePlugin c) {
        connectors.put(c.name(), c);
    }

    void unregister(LookupSourcePlugin c) {
        connectors.remove(c.name(), c);
    }

    /** The running connector that looks up {@code kind}, if any (the first by name when two do). */
    public Optional<LookupSourcePlugin> forKind(String kind) {
        return connectors.values().stream().filter(c -> c.looksUp(kind)).sorted(java.util.Comparator.comparing(LookupSourcePlugin::name)).findFirst();
    }

    public List<LookupSourcePlugin> connectors() {
        return new ArrayList<>(connectors.values());
    }
}
