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

package com.ash.drishtiplatform.framework.identity;

import com.ash.drishtiplatform.api.kernel.security.Principal;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * The console addresses a part of the server closes to a person, with the reason: the one place a link is judged before it is drawn. The
 * doors table (ModuleDoors) gives a module door under a closed address the state not-for-you with this reason, and the person's console
 * answer ({@code GET /api/v1/me/console}, {@code closed}) carries the list, so every link the console draws to one (a top-bar menu entry, a
 * Home card, a link inside a module's page) is drawn disabled with the reason, never a live link that answers 403. A module may still gate
 * its own pages; nothing depends on it. Each gate is a bean: the BI pages (the bi power), the live tables (the person's right to read each).
 */
public interface DoorGate {

    /**
     * One closed address: a path, everything under it when {@code prefix}, and the words said where it is drawn.
     *
     * @param address the console path ({@code /live/trade}, {@code /bi/})
     * @param prefix  true: every address under it is closed too
     * @param reason  the gate's words (why, and who grants it)
     */
    record Closed(String address, boolean prefix, String reason) {

        /** Whether this closes {@code href}: its path (the query and fragment are not part of the judgement), everything under the address
         *  when {@code prefix}. An address with a query (one door of {@code /doors/open}) closes that one address: the same path and the same
         *  decoded query parameters, in any order; {@code prefix} is then ignored. The cases: doors/closed-address-vectors.json. */
        public boolean covers(String href) {
            if (href == null) {
                return false;
            }
            if (address.indexOf('?') >= 0) {
                String[] a = address.split("\\?", 2);
                String[] h = href.split("#", 2)[0].split("\\?", 2);
                try {
                    return h.length == 2 && a[0].equals(h[0]) && query(a[1]).equals(query(h[1]));
                } catch (IllegalArgumentException malformed) {               // a broken % escape: not this address (never a throw in a sweep)
                    return false;
                }
            }
            String path = href.split("[?#]", 2)[0];
            if (prefix) {
                String bare = address.endsWith("/") ? address.substring(0, address.length() - 1) : address;
                return path.equals(bare) || path.startsWith(bare + "/");
            }
            return path.equals(address);
        }
    }

    /** A query's parameters decoded (form encoding: {@code +} is a space), each name with its values in order. */
    private static java.util.Map<String, List<String>> query(String q) {
        java.util.Map<String, List<String>> out = new java.util.TreeMap<>();
        for (String part : q.split("&")) {
            if (part.isEmpty()) {
                continue;
            }
            String[] kv = part.split("=", 2);
            String k = java.net.URLDecoder.decode(kv[0], java.nio.charset.StandardCharsets.UTF_8);
            String v = kv.length > 1 ? java.net.URLDecoder.decode(kv[1], java.nio.charset.StandardCharsets.UTF_8) : "";
            out.computeIfAbsent(k, x -> new java.util.ArrayList<>()).add(v);
        }
        return out;
    }

    /** The addresses this gate closes to the person (empty: none). */
    List<Closed> closed(Principal p);

    /**
     * Every gate's closed addresses for the person, in the gates' order. A gate that throws is caught on its own and logged: it closes nothing
     * this time and the other gates still answer, so the person's console answer never breaks on one gate (its pages keep their own checks).
     */
    static List<Closed> all(Collection<? extends DoorGate> gates, Principal p) {
        List<Closed> out = new java.util.ArrayList<>();
        for (DoorGate g : gates) {
            try {
                List<Closed> c = g.closed(p);
                if (c != null) {
                    out.addAll(c);
                }
            } catch (RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger(DoorGate.class).warn("door gate {} failed for {}: {}; it closes nothing this time", g.getClass().getName(),
                        p == null ? "nobody" : p.user(), e.toString());
            }
        }
        return List.copyOf(out);
    }

    /** The closed address that covers {@code href}, if one does. */
    static Optional<Closed> find(List<Closed> closed, String href) {
        return closed.stream().filter(c -> c.covers(href)).findFirst();
    }
}
