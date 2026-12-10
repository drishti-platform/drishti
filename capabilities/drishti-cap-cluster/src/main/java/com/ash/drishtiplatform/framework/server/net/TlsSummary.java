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
package com.ash.drishtiplatform.framework.server.net;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** The TLS a set of {@code tls.*} settings asks for, and when each configured certificate expires (a connector's or a peer's settings). */
public final class TlsSummary {

    private TlsSummary() {}

    /** The TLS the settings ask for and when each configured certificate expires; {@code null} when no {@code tls.*} setting is given. */
    public static Map<String, Object> of(Map<String, String> settings) {
        if (!com.ash.drishtiplatform.tools.net.TlsSettings.anyGiven(settings, "tls.")) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        try {
            var ts = com.ash.drishtiplatform.tools.net.TlsSettings.from(settings);
            out.put("enabled", ts.enabled());
            out.put("verifyHostname", ts.verifyHostname());
            out.put("protocols", ts.protocols());
            if (!ts.enabled()) {
                return out;
            }
            var material = com.ash.drishtiplatform.api.pluginkit.DrishtiTools.tls(ts);
            Instant now = Instant.now();
            out.put("certificates", material.certificates().stream().map(c -> {
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("source", c.source());
                x.put("subject", c.subject());
                x.put("notBefore", c.notBefore());
                x.put("notAfter", c.notAfter());
                x.put("daysLeft", c.daysLeft(now));
                x.put("expired", c.expired(now));
                return x;
            }).toList());
            out.put("warnings", material.warnings());
        } catch (RuntimeException e) {
            out.put("error", String.valueOf(e.getMessage()));
        }
        return out;
    }
}
