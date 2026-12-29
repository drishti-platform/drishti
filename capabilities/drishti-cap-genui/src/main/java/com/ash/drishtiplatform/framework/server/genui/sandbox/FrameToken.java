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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The frame token (L3 contract 1.0, section 4.3): {@code base64url(payload) "." base64url(HMAC-SHA-256(key, payload bytes))}, no padding, at
 * most 1 024 characters, the payload the schema's {@code frameTokenPayload} as compact JSON with its keys in the schema's order. The key is
 * HMAC-SHA-256 of the server's shared signing secret over {@code "drishti-genui-frame-token-1"} (addendum A2, Q2), so the token key is never
 * the secret itself and a token is no session token. The signature is compared in constant time. Single use is not here: the frame service
 * records each {@code mid} it served until its {@code exp}.
 */
public final class FrameToken {

    /** The label the token key is derived with. */
    static final String LABEL = "drishti-genui-frame-token-1";
    /** The longest token accepted. */
    public static final int MAX_CHARS = 1024;
    /** The payload keys, in the schema's order; nothing else is accepted. */
    static final List<String> KEYS = List.of("v", "mid", "sub", "sid", "app", "ver", "page", "panel", "bundle", "anc", "iat", "exp");

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern ID22 = Pattern.compile("[A-Za-z0-9_-]{22}");
    private static final Pattern SID = Pattern.compile("([A-Za-z0-9_-]{22})?");
    private static final Pattern NAME60 = Pattern.compile("[a-z][a-z0-9-]{0,59}");
    private static final Pattern VER = Pattern.compile("[A-Za-z0-9._-]{1,60}");
    private static final Pattern PANEL = Pattern.compile("[a-z][a-z0-9-]{0,39}");
    private static final Pattern BUNDLE = Pattern.compile("sha256:[0-9a-f]{64}");
    private static final Pattern B64 = Pattern.compile("[A-Za-z0-9_-]+");
    private static final SecureRandom RANDOM = new SecureRandom();

    /** One token's payload. */
    public record Payload(int v, String mid, String sub, String sid, String app, String ver, String page, String panel, String bundle, String anc, long iat, long exp) {

        String json() {
            ObjectNode o = JSON.createObjectNode();
            o.put("v", v);
            o.put("mid", mid);
            o.put("sub", sub);
            o.put("sid", sid);
            o.put("app", app);
            o.put("ver", ver);
            o.put("page", page);
            o.put("panel", panel);
            o.put("bundle", bundle);
            o.put("anc", anc);
            o.put("iat", iat);
            o.put("exp", exp);
            return o.toString();
        }

        /** Whether every field has the schema's form. */
        boolean wellFormed() {
            return v == 1 && ID22.matcher(nz(mid)).matches() && ID22.matcher(nz(sub)).matches() && SID.matcher(nz(sid)).matches() && NAME60.matcher(nz(app)).matches()
                    && VER.matcher(nz(ver)).matches() && NAME60.matcher(nz(page)).matches() && PANEL.matcher(nz(panel)).matches() && BUNDLE.matcher(nz(bundle)).matches()
                    && anc != null && !anc.isEmpty() && anc.length() <= 255 && iat > 0 && exp > iat;
        }
    }

    /** Why a token was not accepted, as the frame table's code. */
    public static final class Refused extends RuntimeException {
        private final String code;

        Refused(String code, String why) {
            super(why, null, false, false);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }

    private final byte[] key;

    /** @param secret the shared signing secret's bytes (never kept: only the derived key is) */
    public FrameToken(byte[] secret) {
        if (secret == null || secret.length < 32) {
            throw new IllegalArgumentException("the frame token needs a signing secret of at least 32 bytes");
        }
        this.key = hmac(secret, LABEL.getBytes(StandardCharsets.US_ASCII));
    }

    /** A token signer with a random key of this process (sign-in off: there is no shared secret; a frame is then served only by the node that minted it). */
    public static FrameToken random() {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        return new FrameToken(b);
    }

    /** 16 random bytes, base64url: a mount id. */
    public static String mid() {
        byte[] b = new byte[16];
        RANDOM.nextBytes(b);
        return b64(b);
    }

    /** The first 16 bytes of SHA-256 over the text, base64url (a person's {@code sub}). */
    public static String id16(String text) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return b64(java.util.Arrays.copyOf(h, 16));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public String mint(Payload p) {
        if (!p.wellFormed()) {
            throw new IllegalArgumentException("a frame token payload outside the schema");
        }
        byte[] body = p.json().getBytes(StandardCharsets.UTF_8);
        String t = b64(body) + "." + b64(hmac(key, body));
        if (t.length() > MAX_CHARS) {
            throw new IllegalArgumentException("the frame token would be longer than " + MAX_CHARS + " characters");
        }
        return t;
    }

    /**
     * The payload of a token whose form and signature are good and whose time is now ({@code iat ≤ now < exp}).
     *
     * @throws Refused {@code FRAME-401} (form, signature, version), {@code FRAME-410} (time)
     */
    public Payload verify(String token, long nowSeconds) {
        if (token == null || token.isEmpty() || token.length() > MAX_CHARS) {
            throw new Refused("FRAME-401", "no token, or too long");
        }
        int dot = token.indexOf('.');
        if (dot <= 0 || dot != token.lastIndexOf('.') || dot == token.length() - 1) {
            throw new Refused("FRAME-401", "not two parts");
        }
        String a = token.substring(0, dot);
        String s = token.substring(dot + 1);
        if (!B64.matcher(a).matches() || !B64.matcher(s).matches()) {
            throw new Refused("FRAME-401", "not base64url");
        }
        byte[] body;
        byte[] sig;
        try {
            body = Base64.getUrlDecoder().decode(a);
            sig = Base64.getUrlDecoder().decode(s);
        } catch (IllegalArgumentException e) {
            throw new Refused("FRAME-401", "not base64url");
        }
        if (!MessageDigest.isEqual(hmac(key, body), sig)) {
            throw new Refused("FRAME-401", "bad signature");
        }
        Payload p;
        try {
            JsonNode n = JSON.readTree(body);
            if (!(n instanceof ObjectNode o) || o.size() != KEYS.size()) {
                throw new Refused("FRAME-401", "payload outside the schema");
            }
            Iterator<String> names = o.fieldNames();
            for (String k : KEYS) {
                if (!names.hasNext() || !k.equals(names.next())) {
                    throw new Refused("FRAME-401", "payload keys out of order");
                }
            }
            if (!o.get("v").isInt() || !o.get("iat").isIntegralNumber() || !o.get("exp").isIntegralNumber()) {
                throw new Refused("FRAME-401", "payload outside the schema");
            }
            for (String k : KEYS.subList(1, 10)) {
                if (!o.get(k).isTextual()) {
                    throw new Refused("FRAME-401", "payload outside the schema");
                }
            }
            p = new Payload(o.get("v").intValue(), o.get("mid").textValue(), o.get("sub").textValue(), o.get("sid").textValue(), o.get("app").textValue(),
                    o.get("ver").textValue(), o.get("page").textValue(), o.get("panel").textValue(), o.get("bundle").textValue(), o.get("anc").textValue(),
                    o.get("iat").longValue(), o.get("exp").longValue());
        } catch (java.io.IOException e) {
            throw new Refused("FRAME-401", "payload not JSON");
        }
        if (!p.wellFormed()) {
            throw new Refused("FRAME-401", "payload outside the schema");
        }
        if (nowSeconds < p.iat() || nowSeconds >= p.exp()) {
            throw new Refused("FRAME-410", "expired or not yet valid");
        }
        return p;
    }

    static String b64(byte[] b) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static byte[] hmac(byte[] k, byte[] data) {
        try {
            Mac m = Mac.getInstance("HmacSHA256");
            m.init(new SecretKeySpec(k, "HmacSHA256"));
            return m.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
