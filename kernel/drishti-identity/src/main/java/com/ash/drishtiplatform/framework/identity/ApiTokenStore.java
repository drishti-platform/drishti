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

import com.ash.drishtiplatform.tools.codec.Hashes;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.identity.db.ApiTokenEntity;
import com.ash.drishtiplatform.framework.identity.db.IdentityRepositories;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Personal API tokens: {@code drk_<id>_<secret>}, created by a user for scripts, notebooks and spreadsheets. The secret
 * is shown once and only its SHA-256 is stored; verification compares in constant time. A token acts as its user (their
 * roles and packs at the time of each call) and, unless it was given write scopes at creation, only reads; the scopes are
 * stored with the token, the server decides what each scope allows, and a token never exceeds its user's current roles. Verified tokens are cached for a few seconds, so a busy
 * script does not query the database on every call; revoking clears the cache at once.
 */
public final class ApiTokenStore {

    /** What a caller sees about a token: never its secret. */
    public record TokenView(String id, String user, String name, Instant createdAt, Instant expiresAt, Instant lastUsedAt,
            Instant revokedAt, boolean active, List<String> scopes) {}

    /** A verified token: its id (for the audit trail), its user and its scopes ({@code read} when none were chosen). */
    public record Verified(String id, String user, List<String> scopes, Instant expiresAt) {}

    /** A new token: the full text, shown once. */
    public record Created(TokenView token, String secret) {}

    private static final Pattern FORMAT = Pattern.compile("drk_([A-Za-z0-9]{12})_([A-Za-z0-9_-]{43})");
    private static final int MAX_PER_USER = 20;
    private static final Duration CACHE = Duration.ofSeconds(30);
    private final IdentityRepositories.ApiTokens tokens;
    private final TransactionTemplate tx;
    private final AuditLog audit;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();
    private final Map<String, Instant> lastWritten = new ConcurrentHashMap<>();

    /**
     * A token as it is kept (its secret's SHA-256, never the secret), for Drishti*net, which copies tokens to the other nodes of a cluster
     * (CLUSTER_GUIDE.md › Drishti*net: many servers, one Drishti, section 11): a script's token then works on every node. {@code scopes} as stored (null: read).
     */
    public record Stored(String id, String user, String name, String secretHash, Instant createdAt, Instant expiresAt, Instant revokedAt,
            String scopes) {}

    /** Told of every token created or revoked here. */
    public interface Listener {
        void written(Stored token);
    }

    private final List<Listener> listeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    public void listen(Listener l) {
        listeners.add(l);
    }

    private static Stored stored(ApiTokenEntity e) {
        return new Stored(e.id, e.username, e.name, e.secretHash, e.createdAt, e.expiresAt, e.revokedAt, e.scopes);
    }

    /** Every token kept here (what a node that joins the cluster is given). */
    public List<Stored> stored() {
        return tokens.findAllByOrderByCreatedAtDesc().stream().map(ApiTokenStore::stored).toList();
    }

    /**
     * A token another node created or revoked: added when it is not here, revoked here when it was there (a revocation is never undone).
     * Audited as {@code actor}; no listener is told, so it is not sent back. True when something changed.
     */
    public boolean adopt(Stored t, String actor) {
        if (t == null || t.id() == null || t.user() == null || t.secretHash() == null || t.createdAt() == null) {
            return false;
        }
        String change = tx.execute(s -> {
            ApiTokenEntity e = tokens.findById(t.id()).orElse(null);
            if (e == null) {
                e = new ApiTokenEntity();
                e.id = t.id();
                e.username = t.user();
                e.name = t.name() == null ? "" : t.name();
                e.secretHash = t.secretHash();
                e.createdAt = t.createdAt();
                e.expiresAt = t.expiresAt();
                e.revokedAt = t.revokedAt();
                e.scopes = t.scopes();
                tokens.save(e);
                return "token-copied";
            }
            if (t.revokedAt() != null && e.revokedAt == null) {
                e.revokedAt = t.revokedAt();
                tokens.save(e);
                return "token-revoked";
            }
            return null;
        });
        cache.remove(t.id());
        if (change != null) {
            audit.record(actor, change, t.user(), t.id());
        }
        return change != null;
    }

    private record Cached(String user, String hash, Instant expiresAt, Instant until, List<String> scopes) {}

    public ApiTokenStore(IdentityRepositories.ApiTokens tokens, TransactionTemplate tx, AuditLog audit) {
        this.tokens = tokens;
        this.tx = tx;
        this.audit = audit;
    }

    public static boolean looksLikeToken(String bearer) {
        return bearer != null && bearer.startsWith("drk_");
    }

    public Created create(String user, String name, Integer days) {
        return create(user, name, days, List.of());
    }

    /** Creates a token with the given scopes (empty: {@code read}); which scopes exist is the caller's rule. */
    public Created create(String user, String name, Integer days, List<String> scopes) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty() || n.length() > 100) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "give the token a name of 1-100 characters (what uses it)");
        }
        if (days != null && (days < 1 || days > 366)) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "a token lasts 1-366 days (or leave it blank for no expiry)");
        }
        if (tokens.findByUsernameOrderByCreatedAtDesc(user).stream().filter(t -> t.revokedAt == null).count() >= MAX_PER_USER) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "at most " + MAX_PER_USER + " active tokens; revoke one first");
        }
        String id = randomText(9).replace("-", "a").replace("_", "b").substring(0, 12);
        String secret = randomText(32);
        ApiTokenEntity e = new ApiTokenEntity();
        e.id = id;
        e.username = user;
        e.name = n;
        e.secretHash = sha256(secret);
        e.createdAt = Instant.now();
        e.expiresAt = days == null ? null : e.createdAt.plus(Duration.ofDays(days));
        e.scopes = scopes == null || scopes.isEmpty() ? null : String.join(",", scopes);
        tx.executeWithoutResult(s -> tokens.save(e));
        listeners.forEach(l -> l.written(stored(e)));
        audit.record(user, "token-created", user, id + " " + n + (days == null ? "" : " for " + days + " days") + " scopes " + scopesOf(e.scopes));
        return new Created(view(e), "drk_" + id + "_" + secret);
    }

    /** The token (id, user, scopes), or empty when it is unknown, wrong, revoked or expired. */
    public Optional<Verified> verify(String bearer) {
        Matcher m = FORMAT.matcher(bearer == null ? "" : bearer.trim());
        if (!m.matches()) {
            return Optional.empty();
        }
        String id = m.group(1);
        Instant now = Instant.now();
        Cached c = cache.get(id);
        if (c == null || now.isAfter(c.until())) {
            ApiTokenEntity e = tokens.findById(id).orElse(null);
            if (e == null || e.revokedAt != null) {
                cache.remove(id);
                return Optional.empty();
            }
            c = new Cached(e.username, e.secretHash, e.expiresAt, now.plus(CACHE), scopesOf(e.scopes));
            cache.put(id, c);
        }
        if (c.expiresAt() != null && now.isAfter(c.expiresAt())) {
            return Optional.empty();
        }
        if (!MessageDigest.isEqual(c.hash().getBytes(StandardCharsets.US_ASCII), sha256(m.group(2)).getBytes(StandardCharsets.US_ASCII))) {
            return Optional.empty();
        }
        touch(id, now);
        return Optional.of(new Verified(id, c.user(), c.scopes(), c.expiresAt()));
    }

    /** Records the last use at most once a minute per token, so verification stays a read. */
    private void touch(String id, Instant now) {
        Instant before = lastWritten.get(id);
        if (before != null && Duration.between(before, now).toSeconds() < 60) {
            return;
        }
        lastWritten.put(id, now);
        try {
            tx.executeWithoutResult(s -> tokens.findById(id).ifPresent(e -> {
                e.lastUsedAt = now;
                tokens.save(e);
            }));
        } catch (RuntimeException ignored) {
            // the use is still allowed; only the "last used" time is late
        }
    }

    public List<TokenView> of(String user) {
        return tokens.findByUsernameOrderByCreatedAtDesc(user).stream().map(ApiTokenStore::view).toList();
    }

    public List<TokenView> all() {
        return tokens.findAllByOrderByCreatedAtDesc().stream().map(ApiTokenStore::view).toList();
    }

    /** Revokes a token; {@code owner} null lets an administrator revoke anyone's. */
    public boolean revoke(String id, String owner, String actor) {
        Stored revoked = tx.execute(s -> tokens.findById(id)
                .filter(e -> owner == null || e.username.equals(owner))
                .filter(e -> e.revokedAt == null)
                .map(e -> {
                    e.revokedAt = Instant.now();
                    tokens.save(e);
                    return stored(e);
                }).orElse(null));
        boolean done = revoked != null;
        cache.remove(id);
        if (done) {
            listeners.forEach(l -> l.written(revoked));
            audit.record(actor, "token-revoked", owner == null ? "" : owner, id);
        }
        return done;
    }

    /** Removes a user's tokens (called when the user is deleted). */
    public void forget(String user) {
        tx.executeWithoutResult(s -> tokens.deleteByUsername(user));
        cache.clear();
    }

    private static TokenView view(ApiTokenEntity e) {
        boolean active = e.revokedAt == null && (e.expiresAt == null || Instant.now().isBefore(e.expiresAt));
        return new TokenView(e.id, e.username, e.name, e.createdAt, e.expiresAt, e.lastUsedAt, e.revokedAt, active, scopesOf(e.scopes));
    }

    /** Stored scopes as a list; a token made before scopes existed has none and reads. */
    static List<String> scopesOf(String stored) {
        return stored == null || stored.isBlank() ? List.of("read") : List.of(stored.split(","));
    }

    private String randomText(int bytes) {
        byte[] b = new byte[bytes];
        random.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static String sha256(String s) {
        return Hashes.sha256Hex(s);
    }
}
