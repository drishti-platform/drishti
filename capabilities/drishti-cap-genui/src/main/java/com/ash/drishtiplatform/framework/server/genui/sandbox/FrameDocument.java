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
package com.ash.drishtiplatform.framework.server.genui.sandbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The frame document and its headers (L3 contract 1.0, section 4.4), exactly. The data blocks are JSON with {@code <}, {@code >}, {@code &},
 * U+2028 and U+2029 written as {@code \\uXXXX}, so nothing in them can close their element; the document holds no row and no secret: the
 * frame's configuration, the vocabulary, the worker text (prelude + bundle) and the frame runtime.
 */
public final class FrameDocument {

    /** The permissions policy: every powerful feature off. */
    static final String PERMISSIONS = "camera=(), microphone=(), geolocation=(), usb=(), serial=(), hid=(), bluetooth=(), payment=(), clipboard-read=(), "
            + "clipboard-write=(), display-capture=(), fullscreen=(), publickey-credentials-get=()";

    private static final ObjectMapper JSON = new ObjectMapper();

    /** The document's body and its headers, in the contract's order. */
    public record Built(String html, Map<String, String> headers) {}

    private FrameDocument() {
    }

    /** JSON text made safe inside a {@code <script type="application/json">} element. */
    static String block(String json) {
        StringBuilder b = new StringBuilder(json.length() + 16);
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            switch (c) {
                case '<' -> b.append("\\u003c");
                case '>' -> b.append("\\u003e");
                case '&' -> b.append("\\u0026");
                case '\u2028' -> b.append("\\u2028");
                case '\u2029' -> b.append("\\u2029");
                default -> b.append(c);
            }
        }
        return b.toString();
    }

    /** Text for the {@code <title>}: markup characters as entities. */
    static String title(String alt) {
        return alt.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    /**
     * The policy header, as the contract writes it: {@code script-src} names the node builder and the frame runtime, in that order (harness
     * mode adds the audit script's hash, nothing else).
     */
    static String policy(String nodesJs, String frameJs, String frameCss, String audit, String anc) {
        return "default-src 'none'; script-src " + SandboxFiles.policyHash(nodesJs) + " " + SandboxFiles.policyHash(frameJs)
                + (audit == null ? "" : " " + SandboxFiles.policyHash(audit))
                + "; worker-src blob:; style-src " + SandboxFiles.policyHash(frameCss) + "; img-src 'none'; font-src 'none'; connect-src 'none'; media-src 'none'; "
                + "object-src 'none'; frame-src 'none'; child-src 'none'; manifest-src 'none'; form-action 'none'; base-uri 'none'; frame-ancestors " + anc
                + "; sandbox allow-scripts; require-trusted-types-for 'script'; trusted-types drishti-boot; webrtc 'block'";
    }

    /**
     * @param files    the Elements files (usable)
     * @param p        the token's payload
     * @param alt      the panel's {@code alt}
     * @param bundle   the bundle's text
     * @param limits   {@code frameConfig.limits}
     * @param harness  harness mode
     */
    static Built build(SandboxFiles files, FrameToken.Payload p, String alt, String bundle, ObjectNode limits, boolean harness) {
        String worker = files.prelude() + "\n;\n" + bundle;
        ObjectNode config = JSON.createObjectNode();
        config.put("contract", SandboxSettings.CONTRACT);
        config.put("mid", p.mid());
        config.put("hostOrigin", p.anc());
        config.put("bundle", p.bundle());
        config.set("limits", limits);
        if (harness) {
            config.put("harness", true);
        }
        String workerJson;
        try {
            workerJson = JSON.writeValueAsString(worker);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        StringBuilder h = new StringBuilder(worker.length() + files.nodesJs().length() + files.frameJs().length() + 8192);
        h.append("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"utf-8\"><title>").append(title(alt)).append("</title><style>").append(files.frameCss())
                .append("</style></head>\n<body><div id=\"root\"></div>\n<script type=\"application/json\" id=\"drishti-config\">").append(block(config.toString()))
                .append("</script>\n<script type=\"application/json\" id=\"drishti-vocabulary\">").append(files.vocabularyBlock())
                .append("</script>\n<script type=\"application/json\" id=\"drishti-bundle\" data-sha256=\"")
                .append(BundleStore.hex(worker.getBytes(java.nio.charset.StandardCharsets.UTF_8))).append("\">").append(block(workerJson)).append("</script>\n");
        if (harness) {
            h.append("<script>").append(files.audit()).append("</script>");
        }
        h.append("<script>").append(files.nodesJs()).append("</script>");         // the one node builder first: the runtime builds with it
        h.append("<script>").append(files.frameJs()).append("</script></body></html>");
        return new Built(h.toString(), headers(files, p.anc(), harness));
    }

    /** The headers of a served frame, all of them, in the contract's order. */
    static Map<String, String> headers(SandboxFiles files, String anc, boolean harness) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("Content-Type", "text/html; charset=utf-8");
        m.put("Cache-Control", "no-store");
        m.put("Referrer-Policy", "no-referrer");
        m.put("X-Content-Type-Options", "nosniff");
        m.put("Cross-Origin-Opener-Policy", "same-origin");
        m.put("Permissions-Policy", PERMISSIONS);
        m.put("Content-Security-Policy", policy(files.nodesJs(), files.frameJs(), files.frameCss(), harness ? files.audit() : null, anc));
        return m;
    }
}
