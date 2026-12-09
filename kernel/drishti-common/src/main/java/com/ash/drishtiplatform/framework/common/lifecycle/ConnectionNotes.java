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
package com.ash.drishtiplatform.framework.common.lifecycle;

import com.ash.drishtiplatform.api.engine.Health;
import com.ash.drishtiplatform.tools.net.ProxySettings;
import com.ash.drishtiplatform.tools.net.TlsMaterial;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * The notes a connector's {@link Health} carries about its connection, in one place: a TLS certificate that expires soon (or has expired),
 * and the proxy in use (or configured and not used for its target). Each is one reason, beside the connector's own; a connector builds its
 * verdict with {@link #up} or adds {@link #of} to its own reasons.
 */
public final class ConnectionNotes {

    private ConnectionNotes() {
    }

    /** The connection's notes ({@code tls: TLS certificate ... expires in 12 days}, {@code via proxy corp:3128 (site default)}); either may be null. */
    public static List<String> of(TlsMaterial tls, ProxySettings proxy, String target, Instant now) {
        List<String> notes = new ArrayList<>(2);
        String expiry = tls == null ? "" : tls.expiryNote(now);
        if (!expiry.isEmpty()) {
            notes.add("tls: " + expiry);
        }
        String via = proxy == null ? "" : (target == null ? proxy.annotate("") : proxy.annotate("", target)).trim();
        if (!via.isEmpty()) {
            notes.add(via.startsWith("(") && via.endsWith(")") ? via.substring(1, via.length() - 1) : via);
        }
        return notes;
    }

    /** UP with the part's own notes, then the connection's. */
    public static Health up(Instant now, TlsMaterial tls, ProxySettings proxy, String target, List<String> notes) {
        List<String> all = new ArrayList<>(notes);
        all.addAll(of(tls, proxy, target, now));
        return new Health(Health.State.UP, all, now);
    }

    /** UP with the TLS note only (no proxy). */
    public static Health up(Instant now, TlsMaterial tls, String... notes) {
        return up(now, tls, null, null, List.of(notes));
    }

    /** DOWN for {@code why}, with the proxy noted (a connection through a proxy that failed says which proxy). */
    public static Health down(Instant now, ProxySettings proxy, String target, String why) {
        List<String> all = new ArrayList<>(List.of(why));
        all.addAll(of(null, proxy, target, now));
        return new Health(Health.State.DOWN, all, now);
    }
}
