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
package com.ash.drishtiplatform.framework.enginehost;

import com.ash.drishtiplatform.api.engine.Visibility;
import com.ash.drishtiplatform.api.engine.host.EngineFile;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * A caller's node grants on an engine (engine specification 8.6 rule 8): the one home of the rule a module once kept for itself. The engine's
 * file names where the entries live ({@code access.grants.from}: {@code <from>.<role>[<node>]: <level>}); the grants are the union over the
 * caller's roles, the wider level winning ({@code positions} over {@code aggregate}; any other word reads as the narrowest). A caller none of
 * whose roles has an entry gets {@code access.grants.unlisted}: no node ({@code none}) or every node ({@code all}). A role that has an entry
 * is never widened by {@code unlisted}: when none of its entries names a usable node (a blank node id), it sees no node, and the log says why
 * once per role. The server itself and a server with security off see every node ({@link ViewerAccess#grants}).
 */
public final class NodeGrants {

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(NodeGrants.class);
    /**
     * The roles already logged as listed without a usable node ({@code <from>.<role>}): one line each, not one per request. It only grows, one
     * entry per such role of the site's settings (a handful at most), for the life of the process; a role fixed in the settings is not told again.
     */
    private static final java.util.Set<String> TOLD = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private NodeGrants() {
    }

    /** The caller's grants on an engine whose file is {@code file}; null when the file names no grants (the engine gets none). */
    public static Visibility.Grants of(EngineFile file, ViewerAccess viewer) {
        EngineFile.GrantsFrom from = file == null || file.access() == null ? null : file.access().grants();
        return from == null ? null : viewer.grants(from);
    }

    /**
     * The one rule of what node grants mean for a read of whole data: they limit the caller unless the engine's file names none (null) or they
     * are every node. A limited caller is never handed the host's whole file (the lease) nor a figure over every row of a kind the engine reads.
     */
    public static boolean limits(Visibility.Grants g) {
        return g != null && !g.all();
    }

    /** The grants' part of a visibility signature: empty when the file names none. */
    public static String signature(EngineFile file, ViewerAccess viewer) {
        Visibility.Grants g = of(file, viewer);
        return g == null ? "" : "grants{" + g.signature() + "}";
    }

    /**
     * The union over {@code roles} of each role's entries ({@code entries}: role to node to level, as the settings bind
     * {@code <from>.<role>[<node>]}), or {@code unlisted} when no role has one. A role with an entry but no usable node adds no node and keeps
     * the caller listed: with no node from any role the answer is {@link Visibility.Grants#NONE}, never {@code unlisted}.
     */
    public static Visibility.Grants union(EngineFile.GrantsFrom from, Collection<String> roles, Function<String, Map<String, String>> entries) {
        String widest = from.levels().get(from.levels().size() - 1);
        String narrowest = from.levels().get(0);
        SortedMap<String, String> out = new TreeMap<>();
        boolean listed = false;
        for (String role : roles == null ? java.util.List.<String>of() : roles) {
            Map<String, String> m = entries.apply(role);
            if (m == null) {
                continue;
            }
            listed = true;                                              // an entry, usable or not: unlisted no longer applies
            boolean usable = false;
            for (Map.Entry<String, String> e : m.entrySet()) {
                String node = e.getKey();
                if (node == null || node.isBlank()) {
                    continue;
                }
                usable = true;
                String l = e.getValue() == null ? "" : e.getValue().trim().toLowerCase(Locale.ROOT);
                if (l.equals(widest) || !out.containsKey(node)) {
                    out.put(node, l.equals(widest) ? widest : narrowest);
                }
            }
            if (!usable && TOLD.add(from.from() + "." + role)) {
                LOG.warn("{}.{} has an entry that names no usable node: the role sees no node through it (it is listed, so the engine file's "
                        + "access.grants.unlisted does not apply)", from.from(), role);
            }
        }
        if (out.isEmpty()) {                                            // no node: no role has an entry (unlisted), or none names a usable node (none)
            return !listed && "all".equals(from.unlisted()) ? Visibility.Grants.ALL : Visibility.Grants.NONE;
        }
        return new Visibility.Grants(false, out);
    }
}
