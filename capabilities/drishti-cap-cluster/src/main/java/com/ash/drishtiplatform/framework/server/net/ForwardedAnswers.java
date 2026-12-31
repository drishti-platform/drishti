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

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The one way a forwarded answer is written back to the caller (the placement guard, a BI run's forwarding, an engine's forwarding;
 * data-transport design: forwarded answers are byte-safe): the status, every header the answering node sent but the connection's own (hop-by-hop, the length, the
 * date and server, the cluster's {@code X-Drishti-Net-*}), so {@code Content-Type}, {@code Content-Encoding}, {@code Vary},
 * {@code Cache-Control}, {@code Content-Disposition}, {@code Location}, {@code Retry-After} and the answer's own headers pass unchanged, and
 * the body byte for byte with its exact length.
 */
public final class ForwardedAnswers {

    /** The headers that belong to one connection, never to the answer. */
    static final Set<String> DROP = Set.of("connection", "keep-alive", "transfer-encoding", "content-length", "date", "server", "upgrade",
            "proxy-connection", "te", "trailer");

    private ForwardedAnswers() {}

    /** Whether a header (any case) is passed back. */
    public static boolean passed(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return !DROP.contains(n) && !n.startsWith("x-drishti-net") && !n.startsWith(":");
    }

    /** Writes the answer back: status, the passed headers, the bytes. */
    public static void write(HttpServletResponse res, int status, Map<String, List<String>> headers, byte[] body) throws IOException {
        res.setStatus(status);
        if (headers != null) {
            headers.forEach((k, v) -> {
                if (k != null && passed(k)) {
                    if (k.equalsIgnoreCase("content-type") && !v.isEmpty()) {
                        res.setContentType(v.get(0));
                    } else {
                        v.forEach(x -> res.addHeader(k, x));
                    }
                }
            });
        }
        byte[] b = body == null ? new byte[0] : body;
        res.setContentLength(b.length);
        res.getOutputStream().write(b);
        res.getOutputStream().flush();
    }
}
