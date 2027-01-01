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

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The values an approval made to be shown once to its approver ({@link OnceToApprover}), each kept in this server's memory for
 * {@link #KEPT} at most and answered once: to the approver who approved, for the action and the subject it names. Never written anywhere; a
 * value not taken in time is gone (the approver asks for a new request). A newer value for the same approver, action and subject replaces it.
 */
public final class ApprovedOnce {

    /** How long a value waits for its approver. */
    public static final Duration KEPT = Duration.ofMinutes(15);

    private record Key(String approver, String action, String subject) {}

    private record Kept(String value, Instant until) {}

    private final Map<Key, Kept> kept = new ConcurrentHashMap<>();
    private final Clock clock;

    public ApprovedOnce() {
        this(Clock.systemUTC());
    }

    ApprovedOnce(Clock clock) {
        this.clock = clock;
    }

    void put(String approver, String action, String subject, String value) {
        Instant now = clock.instant();
        kept.values().removeIf(k -> !now.isBefore(k.until()));
        kept.put(key(approver, action, subject), new Kept(value, now.plus(KEPT)));
    }

    /** The value approved by {@code approver} for {@code action} on {@code subject}, once; empty when none waits (taken, too late, another's). */
    public Optional<String> take(String approver, String action, String subject) {
        Kept k = kept.remove(key(approver, action, subject));
        return k == null || !clock.instant().isBefore(k.until()) ? Optional.empty() : Optional.of(k.value());
    }

    /** The subjects whose value for {@code action} waits for {@code approver} now (the names only). */
    public java.util.List<String> subjects(String approver, String action) {
        Instant now = clock.instant();
        String who = norm(approver);
        return kept.entrySet().stream().filter(e -> e.getKey().approver().equals(who) && e.getKey().action().equals(action) && now.isBefore(e.getValue().until()))
                .map(e -> e.getKey().subject()).sorted().toList();
    }

    private static Key key(String approver, String action, String subject) {
        return new Key(norm(approver), action, norm(subject));
    }

    private static String norm(String s) {
        return s == null ? "" : s.strip().toLowerCase(Locale.ROOT);
    }
}
