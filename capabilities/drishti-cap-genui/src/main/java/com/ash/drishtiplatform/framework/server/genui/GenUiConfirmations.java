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
package com.ash.drishtiplatform.framework.server.genui;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * The confirmations of service actions (KV-D1 D1-6 step 5): a person reads the server's words for one request and gets a single-use token bound
 * to them, to the action and to the request's digest (its inputs other than secrets, and the reason); the change runs only when that token comes
 * back with the same request, once, before it expires. A token is 192 random bits, kept on the node that gave it (the console's session stays on
 * its node), never logged. At most {@link #PER_PERSON} wait per person; the oldest gives way.
 */
final class GenUiConfirmations {

    /** How long a confirmation waits, in seconds. */
    static final int TTL_SECONDS = 300;
    /** The most confirmations one person holds at once. */
    static final int PER_PERSON = 16;
    /** The most confirmations the node holds at once. */
    static final int MAX = 10_000;

    private static final SecureRandom RANDOM = new SecureRandom();

    private record Pending(String user, String action, String digest, long expires) {}

    /** Why a token was not accepted (the {@code ACT-410} words). */
    enum Refusal { NONE, UNKNOWN, EXPIRED, ANOTHER_PERSON, ANOTHER_REQUEST }

    private final Map<String, Pending> pending = new LinkedHashMap<>();
    private final LongSupplier clock;

    GenUiConfirmations(LongSupplier clock) {
        this.clock = clock;
    }

    /** A new single-use token for this person, action and request digest. */
    synchronized String issue(String user, String action, String digest) {
        long now = clock.getAsLong();
        sweep(now);
        long mine = pending.values().stream().filter(p -> p.user().equals(user)).count();
        if (mine >= PER_PERSON) {
            removeOldest(user);
        }
        if (pending.size() >= MAX) {
            Iterator<String> it = pending.keySet().iterator();
            it.next();
            it.remove();
        }
        byte[] raw = new byte[24];
        RANDOM.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        pending.put(key(token), new Pending(user, action, digest, now + TTL_SECONDS * 1000L));
        return token;
    }

    /**
     * Uses a token: {@link Refusal#NONE} when it is this person's, for this action and this request, and not expired; it is gone afterwards in
     * every case but "another person's" (so a stranger cannot burn it).
     */
    synchronized Refusal use(String token, String user, String action, String digest) {
        long now = clock.getAsLong();
        String k = key(token == null ? "" : token);
        Pending p = pending.get(k);
        if (p == null) {
            return Refusal.UNKNOWN;
        }
        if (!p.user().equals(user)) {
            return Refusal.ANOTHER_PERSON;
        }
        pending.remove(k);
        if (p.expires() < now) {
            return Refusal.EXPIRED;
        }
        if (!p.action().equals(action) || !p.digest().equals(digest)) {
            return Refusal.ANOTHER_REQUEST;
        }
        return Refusal.NONE;
    }

    /** How many confirmations wait (tests). */
    synchronized int size() {
        return pending.size();
    }

    /** The digest of a request: the action, the inputs other than secrets in a fixed order, and the reason. */
    static String digest(String action, Map<String, Object> plain, String reason) {
        StringBuilder b = new StringBuilder(action).append('\n');
        new java.util.TreeMap<>(plain).forEach((k, v) -> b.append(k).append('=').append(canonical(v)).append('\n'));
        b.append("reason=").append(reason == null ? "" : reason);
        return sha256(b.toString());
    }

    private static String canonical(Object v) {
        if (v instanceof Map<?, ?> m) {
            StringBuilder b = new StringBuilder("{");
            new java.util.TreeMap<>(m.entrySet().stream().collect(java.util.stream.Collectors.toMap(e -> String.valueOf(e.getKey()), Map.Entry::getValue)))
                    .forEach((k, x) -> b.append(k).append(':').append(canonical(x)).append(','));
            return b.append('}').toString();
        }
        if (v instanceof java.util.List<?> l) {
            StringBuilder b = new StringBuilder("[");
            l.forEach(x -> b.append(canonical(x)).append(','));
            return b.append(']').toString();
        }
        if (v instanceof java.math.BigDecimal d) {
            return d.stripTrailingZeros().toPlainString();
        }
        return v == null ? "null" : v.getClass().getSimpleName() + ":" + v;
    }

    private void sweep(long now) {
        pending.values().removeIf(p -> p.expires() < now);
    }

    private void removeOldest(String user) {
        Iterator<Map.Entry<String, Pending>> it = pending.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue().user().equals(user)) {
                it.remove();
                return;
            }
        }
    }

    private static String key(String token) {
        return sha256(token);                                         // the map holds digests of tokens, never a token
    }

    private static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
