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

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.spec.KeySpec;
import java.util.HexFormat;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * PBKDF2-HMAC-SHA256 password hashing in the format {@code pbkdf2_sha256$iterations$saltHex$hashHex}
 * (the same format the console's tools produce). Verification is constant-time. Thread-safe.
 *
 * <p>A one-time password (set when a second administrator approves a password reset) is kept as {@code once$<epoch seconds>$} before that
 * hash: the instant it stops signing in travels with the credential itself, and the user's own next password replaces both.
 */
public final class PasswordHasher {

    private static final HexFormat HEX = HexFormat.of();
    /** The mark before a one-time password's hash. */
    static final String ONCE = "once$";
    private final SecureRandom random = new SecureRandom();
    private final int iterations;

    public PasswordHasher(int iterations) {
        this.iterations = iterations;
    }

    public String hash(String password) {
        byte[] salt = new byte[16];
        random.nextBytes(salt);
        return "pbkdf2_sha256$" + iterations + "$" + HEX.formatHex(salt) + "$" + HEX.formatHex(derive(password, salt, iterations));
    }

    /** The hash of a one-time password that signs in until {@code until} ({@link #onceUntil}). */
    public String hashOnce(String password, java.time.Instant until) {
        return ONCE + until.getEpochSecond() + "$" + hash(password);
    }

    /** The instant a one-time password stops signing in, or null for an ordinary password's hash. */
    public static java.time.Instant onceUntil(String stored) {
        if (stored == null || !stored.startsWith(ONCE)) {
            return null;
        }
        int end = stored.indexOf('$', ONCE.length());
        try {
            return java.time.Instant.ofEpochSecond(Long.parseLong(stored.substring(ONCE.length(), end)));
        } catch (RuntimeException e) {
            return java.time.Instant.EPOCH;                       // unreadable: already over
        }
    }

    /** Whether {@code stored} is a one-time password's hash whose time is over at {@code now}. */
    public static boolean onceExpired(String stored, java.time.Instant now) {
        java.time.Instant until = onceUntil(stored);
        return until != null && !now.isBefore(until);
    }

    /** Whether {@code password} matches {@code stored} (a one-time password's hash too, whatever its time: {@link #onceExpired} says that). */
    public boolean verify(String password, String stored) {
        if (password == null || stored == null) {
            return false;
        }
        if (stored.startsWith(ONCE)) {
            int end = stored.indexOf('$', ONCE.length());
            stored = end < 0 ? "" : stored.substring(end + 1);
        }
        String[] p = stored.split("\\$");
        if (p.length != 4 || !"pbkdf2_sha256".equals(p[0])) {
            return false;
        }
        try {
            byte[] expected = HEX.parseHex(p[3]);
            return MessageDigest.isEqual(expected, derive(password, HEX.parseHex(p[2]), Integer.parseInt(p[1])));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static byte[] derive(String password, byte[] salt, int iterations) {
        try {
            KeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, 256);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2 unavailable", e);
        }
    }
}
