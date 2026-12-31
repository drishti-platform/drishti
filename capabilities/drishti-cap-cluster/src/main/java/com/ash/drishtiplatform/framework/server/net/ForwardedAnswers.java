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
 * the body byte for byte with its exact length. An Arrow stream is passed on only when it is whole ({@link ArrowFraming#complete}, on the
 * decoded bytes when it came compressed): one the answering node cut short is {@code 503 DRS-1032} in words, and not one of its bytes is passed.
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

    /** The words of {@code 503 DRS-1032} for an Arrow stream that ended before its end-of-stream marker. */
    public static final String CUT = "the node that answered sent an Arrow stream that ended before its end-of-stream marker: nothing of it is passed on; ask again";

    /**
     * Writes the answer to a call of {@code method} back: status, the passed headers, the bytes; an Arrow stream that is not whole is
     * {@code 503 DRS-1032} instead. An answer that has no body by its nature (to a {@code HEAD}, or {@code 204} and {@code 205}) is passed as
     * it is, whatever its content type says.
     */
    public static void write(HttpServletResponse res, String method, int status, Map<String, List<String>> headers, byte[] body) throws IOException {
        if (status >= 200 && status < 300 && !bodiless(method, status) && !whole(headers, body)) {
            NetCallFilter.problem(res, 503, "DRS-1032", CUT);
            return;
        }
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

    /** Whether the answer has no body by its nature: one to a {@code HEAD}, or a {@code 204} or {@code 205}. */
    static boolean bodiless(String method, int status) {
        return "HEAD".equalsIgnoreCase(method) || status == 204 || status == 205;
    }

    /** False only for an Arrow answer that is not a whole stream (its decoded bytes when compressed; an encoding it cannot undo is not whole). */
    static boolean whole(Map<String, List<String>> headers, byte[] body) {
        String type = first(headers, "content-type");
        if (type == null || !type.toLowerCase(Locale.ROOT).startsWith(ArrowFraming.ARROW)) {
            return true;
        }
        String encoding = first(headers, "content-encoding");
        byte[] b = body == null ? new byte[0] : body;
        if (encoding == null || encoding.isBlank() || encoding.equalsIgnoreCase("identity")) {
            return ArrowFraming.complete(b);
        }
        if (!encoding.strip().equalsIgnoreCase("gzip")) {
            return false;
        }
        try (java.util.zip.GZIPInputStream in = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(b))) {
            return ArrowFraming.complete(in.readAllBytes());
        } catch (IOException e) {
            return false;
        }
    }

    private static String first(Map<String, List<String>> headers, String name) {
        if (headers == null) {
            return null;
        }
        for (Map.Entry<String, List<String>> e : headers.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(name) && e.getValue() != null && !e.getValue().isEmpty()) {
                return e.getValue().get(0);
            }
        }
        return null;
    }
}
