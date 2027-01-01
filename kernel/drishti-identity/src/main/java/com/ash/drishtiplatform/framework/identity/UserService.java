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

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * User management: sign-in with lockout, self-service password change, and administration (create,
 * update, enable/disable, reset password, delete). Every change is audited. There is always at least one
 * enabled admin: the last one cannot be disabled, demoted or deleted.
 *
 * <p>Concurrency: every change is a read-modify-write of the <em>current</em> record under that user's lock, so a
 * sign-in finishing late can never write back a stale copy over an admin's change, and parallel wrong guesses are
 * all counted (lockout cannot be raced). Administrative changes also hold one admin lock, so the last-admin rule is
 * checked and applied atomically. Lock order is always admin, then user. Locks are {@link ReentrantLock}s, which
 * do not pin virtual threads.
 */
public final class UserService {

    public static final String ADMIN = "admin";
    private static final Logger LOG = LoggerFactory.getLogger(UserService.class);
    private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9._-]{2,63}");
    private static final Pattern EMAIL = Pattern.compile("^$|^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    /**
     * What an admin may set on create or update.
     *
     * @param displayName display name
     * @param email email, optional
     * @param desk desk
     * @param roles roles
     * @param enabled may sign in
     */
    public record Profile(String displayName, String email, String desk, Set<String> roles, Boolean enabled, Set<String> packs) {

        public Profile(String displayName, String email, String desk, Set<String> roles, Boolean enabled) {
            this(displayName, email, desk, roles, enabled, null);
        }
    }

    private final UserStore store;
    private final PasswordHasher hasher;
    private final AuditLog audit;
    private final IdentityProperties props;
    private final RoleNames knownRoles;
    private final String dummyHash;
    private final ReentrantLock adminLock = new ReentrantLock();
    private final ConcurrentHashMap<String, ReentrantLock> userLocks = new ConcurrentHashMap<>();

    public UserService(UserStore store, PasswordHasher hasher, AuditLog audit, IdentityProperties props, Set<String> knownRoles) {
        this(store, hasher, audit, props, RoleNames.of(knownRoles));
    }

    /** {@code knownRoles} is asked at every change, so roles administrators add are usable at once. */
    public UserService(UserStore store, PasswordHasher hasher, AuditLog audit, IdentityProperties props, RoleNames knownRoles) {
        this.store = store;
        this.hasher = hasher;
        this.audit = audit;
        this.props = props;
        this.knownRoles = knownRoles;
        this.dummyHash = hasher.hash("timing-equaliser");
    }

    /** Published demo accounts (user name to password) whose password still signs in: they raise the same warning as the development admin. */
    private final java.util.Map<String, String> demoDefaults = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile boolean seededThisStart;

    /** Whether this start created the first administrator (the user store was empty): the demo accounts follow the same rule. */
    public boolean seededThisStart() {
        return seededThisStart;
    }

    /** Declares an account whose password is published (demo profile only): {@link #defaultAdminPasswordInUse} stays true while it signs in. */
    public void registerDemoDefault(String username, String password) {
        demoDefaults.put(norm(username), password);
    }

    /** Creates the development admin when there are no users at all. Returns true when it did. */
    public boolean seedIfEmpty() {
        if (!props.seedAdmin() || !store.all().isEmpty()) {
            return false;
        }
        // the hash takes a while on purpose; a node of a cluster may receive the cluster's users meanwhile (Drishti*net), so the store is
        // asked again in the same step as the write: a seed written over them replaced the cluster's administrator with a new one
        String hash = hasher.hash(props.seedPassword());
        Instant now = Instant.now();
        if (!store.putIfEmpty(new User(props.seedUsername(), props.seedDisplayName(), "", "Administration", new LinkedHashSet<>(props.seedRoles()),
                true, false, hash, 0, null, now, now, null, now, null))) {
            return false;
        }
        seededThisStart = true;
        audit.record("system", "user-seeded", props.seedUsername(), "development admin created because the user store was empty");
        if (props.seedPasswordIsDefault()) {
            LOG.warn("Created development admin '{}' with the default password. Change it before any shared use.", props.seedUsername());
        } else {
            LOG.info("Created the first administrator '{}' with the password from the configuration (drishti.identity.seed-password)", props.seedUsername());
        }
        return true;
    }

    /** Whether the seeded admin can still sign in with the default password (the console shows a warning); a disabled account cannot, so it clears the warning. */
    public boolean defaultAdminPasswordInUse() {
        return !defaultPasswordUsers().isEmpty();
    }

    /** The accounts that can still sign in with a published password (the development admin, the demo accounts), by name. */
    public List<String> defaultPasswordUsers() {
        List<String> out = new java.util.ArrayList<>();
        if (props.seedPasswordIsDefault() && signsInWith(props.seedUsername(), props.seedPassword())) {
            out.add(props.seedUsername());
        }
        new java.util.TreeMap<>(demoDefaults).forEach((name, password) -> {
            if (signsInWith(name, password)) {
                out.add(name);
            }
        });
        return out;
    }

    /** Whether the account exists, is enabled and signs in with {@code password} (a published one: the production start check asks). */
    public boolean signsInWith(String username, String password) {
        return store.find(norm(username)).map(u -> u.enabled() && hasher.verify(password, u.passwordHash())
                && !PasswordHasher.onceExpired(u.passwordHash(), Instant.now())).orElse(false);
    }

    // ---- sign-in and self service --------------------------------------------------------------

    public User authenticate(String username, String password) {
        String name = norm(username);
        if (store.find(name).isEmpty()) {
            hasher.verify(password == null ? "" : password, dummyHash);
            audit.record(name, "login-failed", name, "unknown user");
            throw new DrishtiException(ErrorCode.BAD_CREDENTIALS, "unknown user or wrong password");
        }
        return asUser(name, () -> signIn(name, password));
    }

    private User signIn(String name, String password) {
        Instant now = Instant.now();
        User u = store.find(name).orElse(null);    // re-read under the lock: the current record, not a stale copy
        if (u == null) {
            throw new DrishtiException(ErrorCode.BAD_CREDENTIALS, "unknown user or wrong password");
        }
        if (u.locked(now)) {
            audit.record(name, "login-refused", name, "locked until " + u.lockedUntil());
            throw new DrishtiException(ErrorCode.ACCOUNT_LOCKED, "account locked after repeated failures; try again later");
        }
        if (!hasher.verify(password == null ? "" : password, u.passwordHash())) {
            int attempts = u.failedAttempts() + 1;
            Instant until = attempts >= props.maxFailedAttempts() ? now.plus(props.lockout()) : null;
            store.put(u.withFailure(until == null ? attempts : 0, until));
            audit.record(name, until == null ? "login-failed" : "locked", name, "attempt " + attempts);
            throw new DrishtiException(ErrorCode.BAD_CREDENTIALS, "unknown user or wrong password");
        }
        if (!u.enabled()) {
            audit.record(name, "login-refused", name, "disabled");
            throw new DrishtiException(ErrorCode.BAD_CREDENTIALS, "this account is disabled");
        }
        if (PasswordHasher.onceExpired(u.passwordHash(), now)) {
            audit.record(name, "login-refused", name, "one-time password expired");
            throw new DrishtiException(ErrorCode.BAD_CREDENTIALS, ONCE_EXPIRED);
        }
        User signedIn = u.withLogin(now);
        store.put(signedIn);
        audit.record(name, "login", name, "");
        return signedIn;
    }

    public User changeOwnPassword(String username, String current, String next) {
        return asUser(norm(username), () -> changePassword(username, current, next));
    }

    private User changePassword(String username, String current, String next) {
        User u = require(username);
        if (!hasher.verify(current == null ? "" : current, u.passwordHash())) {
            audit.record(username, "password-change-failed", username, "wrong current password");
            throw new DrishtiException(ErrorCode.BAD_CREDENTIALS, "current password is wrong");
        }
        if (PasswordHasher.onceExpired(u.passwordHash(), Instant.now())) {
            audit.record(username, "password-change-failed", username, "one-time password expired");
            throw new DrishtiException(ErrorCode.BAD_CREDENTIALS, ONCE_EXPIRED);
        }
        checkPassword(next, username);
        if (hasher.verify(next, u.passwordHash())) {
            throw new DrishtiException(ErrorCode.WEAK_PASSWORD, "the new password must differ from the current one");
        }
        User changed = u.withPassword(hasher.hash(next), false, Instant.now());
        store.put(changed);
        audit.record(username, "password-changed", username, "");
        return changed;
    }

    /**
     * A sign-in vouched for by a single sign-on provider (the server has verified its ID token). The user is created
     * on first sign-in (with no usable password); afterwards the provider's name, email and, when
     * {@code replaceRoles}, roles are applied. A user disabled here stays out whatever the provider says, and the
     * provider can never demote the last enabled admin.
     */
    public User federated(String providerUser, String display, String email, Set<String> roles, boolean replaceRoles, String provider) {
        String name = federatedName(providerUser);
        return asAdmin(name, () -> {
            Instant now = Instant.now();
            User u = store.find(name).orElse(null);
            if (u == null) {
                User created = new User(name, blank(display, name), blank(email, ""), "", new LinkedHashSet<>(roles), true, false,
                        hasher.hash(java.util.UUID.randomUUID() + ":" + System.nanoTime()), 0, null, now, now, null, now, null).withLogin(now);
                store.put(created);
                audit.record("system", "user-provisioned", name, "first single sign-on from " + provider + ", roles " + roles);
                audit.record(name, "login-sso", name, provider);
                return created;
            }
            if (!u.enabled()) {
                audit.record(name, "login-refused", name, "disabled (single sign-on from " + provider + ")");
                throw new DrishtiException(ErrorCode.BAD_CREDENTIALS, "this account is disabled");
            }
            User next = u.with(blank(display, u.displayName()), email == null || email.isBlank() ? u.email() : email, u.desk(),
                    replaceRoles ? new LinkedHashSet<>(roles) : u.roles(), true, now);
            try {
                guardLastAdmin(u, next);
            } catch (DrishtiException lastAdmin) {
                next = u.with(next.displayName(), next.email(), u.desk(), u.roles(), true, now);   // keep the last admin an admin
            }
            User signedIn = next.withLogin(now);
            store.put(signedIn);
            audit.record(name, "login-sso", name, provider + (replaceRoles && !u.roles().equals(signedIn.roles()) ? ", roles now " + signedIn.roles() : ""));
            return signedIn;
        });
    }

    /** A provider's user name as a Drishti user name: lower case, anything outside a-z 0-9 . _ - becomes '-'. */
    public static String federatedName(String providerUser) {
        String n = norm(providerUser).replaceAll("[^a-z0-9._-]", "-").replaceAll("^[^a-z0-9]+", "");
        if (n.length() > 64) {
            n = n.substring(0, 64);
        }
        if (!NAME.matcher(n).matches()) {
            throw new DrishtiException(ErrorCode.BAD_CREDENTIALS, "the provider's user name cannot be used here");
        }
        return n;
    }

    // ---- administration ------------------------------------------------------------------------

    public List<User> list(String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return store.all().stream().filter(u -> q.isEmpty() || u.username().contains(q)
                || (u.displayName() != null && u.displayName().toLowerCase(Locale.ROOT).contains(q))
                || (u.email() != null && u.email().toLowerCase(Locale.ROOT).contains(q))
                || u.roles().contains(q)).toList();
    }

    public java.util.Optional<User> find(String username) {
        return store.find(norm(username));
    }

    public User require(String username) {
        return store.find(norm(username)).orElseThrow(() -> new DrishtiException(ErrorCode.USER_NOT_FOUND, "no user '" + username + "'"));
    }

    /** Whether new users must change their password at first sign-in when the admin does not say. */
    public boolean forceChangeOnCreate() {
        return props.forcePasswordChangeOnCreate();
    }

    public User create(String actor, String username, Profile p, String password, boolean mustChange) {
        return asAdmin(norm(username), () -> create0(actor, username, p, password, mustChange));
    }

    private User create0(String actor, String username, Profile p, String password, boolean mustChange) {
        String name = norm(username);
        if (!NAME.matcher(name).matches()) {
            throw new DrishtiException(ErrorCode.INVALID_USER, "user name must be 3-64 of a-z 0-9 . _ - and start with a letter or digit");
        }
        if (store.find(name).isPresent()) {
            throw new DrishtiException(ErrorCode.USER_EXISTS, "user '" + name + "' already exists");
        }
        validate(p);
        checkPassword(password, name);
        Instant now = Instant.now();
        User u = new User(name, blank(p.displayName(), name), blank(p.email(), ""), blank(p.desk(), ""), p.roles(),
                p.enabled() == null || p.enabled(), mustChange, hasher.hash(password), 0, null, now, now, null, now, p.packs());
        store.put(u);
        audit.record(actor, "user-created", name, "roles " + u.roles());
        return u;
    }

    public User update(String actor, String username, Profile p) {
        return asAdmin(norm(username), () -> update0(actor, username, p));
    }

    private User update0(String actor, String username, Profile p) {
        User u = require(username);
        validate(p);
        boolean enabled = p.enabled() == null ? u.enabled() : p.enabled();
        User next = u.with(blank(p.displayName(), u.displayName()), p.email() == null ? u.email() : p.email().trim(),
                p.desk() == null ? u.desk() : p.desk().trim(), p.roles() == null ? u.roles() : p.roles(), enabled, Instant.now());
        if (p.packs() != null) {
            next = next.withPacks(p.packs(), Instant.now());
        }
        guardLastAdmin(u, next);
        store.put(next);
        recordWritten(actor, "user-updated", u.username(), "roles " + next.roles() + ", enabled " + next.enabled());
        return next;
    }

    /** The most users one {@link #setRolesMany} changes. */
    public static final int MAX_BATCH = 200;

    /**
     * Sets the roles of several users at once, all or nothing: every user must exist and every role be known, no name twice, at most
     * {@link #MAX_BATCH}, and an enabled administrator must remain after the whole batch. Then one atomic write of the store
     * ({@link UserStore#putAll}) and one audit event per user. Holds the admin lock and each user's lock (in name order) throughout.
     *
     * @param roles the new set of roles of each user, by user name
     * @return the users as written, in the order given
     */
    public List<User> setRolesMany(String actor, java.util.Map<String, Set<String>> roles) {
        if (roles.isEmpty() || roles.size() > MAX_BATCH) {
            throw new DrishtiException(ErrorCode.INVALID_USER, "a batch changes 1 to " + MAX_BATCH + " users (found " + roles.size() + ")");
        }
        java.util.Map<String, Set<String>> byName = new java.util.LinkedHashMap<>();
        roles.forEach((name, set) -> {
            if (byName.put(norm(name), set == null ? Set.of() : Set.copyOf(set)) != null) {
                throw new DrishtiException(ErrorCode.INVALID_USER, "'" + norm(name) + "' is named twice in the batch");
            }
        });
        adminLock.lock();
        List<ReentrantLock> held = new java.util.ArrayList<>();
        try {
            for (String name : new java.util.TreeSet<>(byName.keySet())) {
                ReentrantLock l = userLocks.computeIfAbsent(name, n -> new ReentrantLock());
                l.lock();
                held.add(l);
            }
            return setRolesMany0(actor, byName);
        } finally {
            for (int i = held.size() - 1; i >= 0; i--) {
                held.get(i).unlock();
            }
            adminLock.unlock();
        }
    }

    private List<User> setRolesMany0(String actor, java.util.Map<String, Set<String>> byName) {
        Instant now = Instant.now();
        java.util.Map<String, User> after = new java.util.LinkedHashMap<>();
        for (java.util.Map.Entry<String, Set<String>> e : byName.entrySet()) {
            User u = require(e.getKey());
            validate(new Profile(null, null, null, e.getValue(), null, null));
            after.put(u.username(), u.with(u.displayName(), u.email(), u.desk(), e.getValue(), u.enabled(), now));
        }
        boolean adminBefore = store.all().stream().anyMatch(u -> u.enabled() && u.roles().contains(ADMIN));
        boolean adminAfter = store.all().stream().map(u -> after.getOrDefault(u.username(), u)).anyMatch(u -> u.enabled() && u.roles().contains(ADMIN));
        if (adminBefore && !adminAfter) {
            throw new DrishtiException(ErrorCode.LAST_ADMIN, "the batch would leave no enabled admin");
        }
        List<User> written = List.copyOf(after.values());
        store.putAll(written);
        for (User u : written) {
            recordWritten(actor, "user-updated", u.username(), "roles " + u.roles() + ", enabled " + u.enabled() + " (batch of " + written.size() + ")");
        }
        return written;
    }

    /**
     * The audit event of a change already written: a failure of the audit does not turn a change that happened into a reported failure (the
     * caller's follow-ups, such as forgetting cached packs and rights, must still run); it is logged as "written, audit incomplete".
     */
    private void recordWritten(String actor, String action, String subject, String detail) {
        try {
            audit.record(actor, action, subject, detail);
        } catch (RuntimeException e) {
            LOG.error("User {} changed by {}: written, audit incomplete ({}: {})", subject, actor, action, e.getClass().getName());
        }
    }

    public User setEnabled(String actor, String username, boolean enabled) {
        return asAdmin(norm(username), () -> setEnabled0(actor, username, enabled));
    }

    private User setEnabled0(String actor, String username, boolean enabled) {
        User u = require(username);
        if (!enabled && u.username().equals(actor)) {
            throw new DrishtiException(ErrorCode.INVALID_USER, "you cannot disable your own account");
        }
        User next = u.with(u.displayName(), u.email(), u.desk(), u.roles(), enabled, Instant.now());
        guardLastAdmin(u, next);
        store.put(next);
        audit.record(actor, enabled ? "user-enabled" : "user-disabled", u.username(), "");
        return next;
    }

    /**
     * Sets a new password chosen by an admin and clears any lockout. The user is asked to change it at next
     * sign-in only when {@code force-password-change-on-reset} is configured.
     */
    public User resetPassword(String actor, String username, String password) {
        return asAdmin(norm(username), () -> resetPassword0(actor, username, password));
    }

    private User resetPassword0(String actor, String username, String password) {
        User u = require(username);
        checkPassword(password, u.username());
        boolean mustChange = props.forcePasswordChangeOnReset() && !u.username().equals(actor);
        User next = u.withPassword(hasher.hash(password), mustChange, Instant.now());
        store.put(next);
        audit.record(actor, "password-reset", u.username(), "");
        return next;
    }

    /** The words of a sign-in with a one-time password whose time is over. */
    public static final String ONCE_EXPIRED = "this one-time password has expired: ask an administrator for a new password reset";

    /**
     * A password reset a second administrator approved: a random one-time password, signing in for {@code lasts} and to be changed at that
     * sign-in (the user chooses their own then). The password is answered once and never kept, logged or audited.
     *
     * @param user the account as it now is
     * @param password the one-time password, to be shown once to the approver
     */
    public record OneTime(User user, String password) {
        @Override
        public String toString() {
            return "OneTime[" + user.username() + "]";
        }
    }

    /** Sets a one-time password for {@code username} that signs in for {@code lasts}; see {@link OneTime}. */
    public OneTime resetPasswordOnce(String actor, String username, java.time.Duration lasts) {
        return asAdmin(norm(username), () -> {
            User u = require(username);
            String password = oneTimePassword(u.username());
            Instant now = Instant.now();
            User next = u.withPassword(hasher.hashOnce(password, now.plus(lasts)), true, now);
            store.put(next);
            audit.record(actor, "password-reset-one-time", u.username(), "signs in until " + now.plus(lasts));
            return new OneTime(next, password);
        });
    }

    private static final java.security.SecureRandom RANDOM = new java.security.SecureRandom();
    /** Letters and digits a person reads back without doubt (no 0/O, 1/l/I). */
    private static final String READABLE = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    /** Twenty readable characters (more when the length rule asks) with letters and digits, never the user name. */
    private String oneTimePassword(String username) {
        int length = Math.max(20, props.minPasswordLength());
        while (true) {
            StringBuilder b = new StringBuilder(length);
            for (int i = 0; i < length; i++) {
                b.append(READABLE.charAt(RANDOM.nextInt(READABLE.length())));
            }
            String p = b.toString();
            if (p.chars().anyMatch(Character::isLetter) && p.chars().anyMatch(Character::isDigit) && !p.equalsIgnoreCase(username)) {
                return p;
            }
        }
    }

    public void delete(String actor, String username) {
        asAdmin(norm(username), () -> {
            delete0(actor, username);
            return null;
        });
        userLocks.remove(norm(username));
    }

    private void delete0(String actor, String username) {
        User u = require(username);
        if (u.username().equals(actor)) {
            throw new DrishtiException(ErrorCode.INVALID_USER, "you cannot delete your own account");
        }
        guardLastAdmin(u, null);
        store.delete(u.username());
        audit.record(actor, "user-deleted", u.username(), "");
    }

    /** Records an administrative action that is not about a user (e.g. purging a cache). */
    public void recordAudit(String actor, String action, String subject, String detail) {
        audit.record(actor, action, subject, detail);
    }

    public List<AuditLog.Event> audit(int limit, String subject) {
        return audit.recent(Math.min(Math.max(limit, 1), 1000), subject);
    }

    public Set<String> knownRoles() {
        return knownRoles.get();
    }

    // ---- locking -------------------------------------------------------------------------------

    private <T> T asUser(String name, Supplier<T> body) {
        ReentrantLock lock = userLocks.computeIfAbsent(name, n -> new ReentrantLock());
        lock.lock();
        try {
            return body.get();
        } finally {
            lock.unlock();
        }
    }

    private <T> T asAdmin(String name, Supplier<T> body) {
        adminLock.lock();
        try {
            return asUser(name, body);
        } finally {
            adminLock.unlock();
        }
    }

    // ---- rules ---------------------------------------------------------------------------------

    /** The active administrators: enabled accounts with the role {@code admin} (a second one is what four eyes on access needs). */
    public int activeAdmins() {
        return (int) store.all().stream().filter(u -> u.enabled() && u.roles().contains(ADMIN)).count();
    }

    private void guardLastAdmin(User before, User after) {
        boolean wasActiveAdmin = before.enabled() && before.roles().contains(ADMIN);
        boolean staysActiveAdmin = after != null && after.enabled() && after.roles().contains(ADMIN);
        if (wasActiveAdmin && !staysActiveAdmin) {
            long others = store.all().stream()
                    .filter(u -> !u.username().equals(before.username()) && u.enabled() && u.roles().contains(ADMIN)).count();
            if (others == 0) {
                throw new DrishtiException(ErrorCode.LAST_ADMIN, "'" + before.username() + "' is the last enabled admin");
            }
        }
    }

    private void validate(Profile p) {
        if (p.roles() != null) {
            Set<String> known = knownRoles.get();
            for (String r : p.roles()) {
                if (!known.contains(r)) {
                    throw new DrishtiException(ErrorCode.INVALID_USER, "unknown role '" + r + "'; known: " + new java.util.TreeSet<>(known));
                }
            }
        }
        if (p.email() != null && !EMAIL.matcher(p.email().trim()).matches()) {
            throw new DrishtiException(ErrorCode.INVALID_USER, "email is not valid");
        }
    }

    void checkPassword(String password, String username) {
        if (password == null || password.length() < props.minPasswordLength()) {
            throw new DrishtiException(ErrorCode.WEAK_PASSWORD, "passwords need at least " + props.minPasswordLength() + " characters");
        }
        if (!password.chars().anyMatch(Character::isLetter) || !password.chars().anyMatch(Character::isDigit)) {
            throw new DrishtiException(ErrorCode.WEAK_PASSWORD, "passwords need letters and digits");
        }
        if (password.equalsIgnoreCase(username)) {
            throw new DrishtiException(ErrorCode.WEAK_PASSWORD, "the password must differ from the user name");
        }
    }

    private static String norm(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }

    private static String blank(String v, String fallback) {
        String clean = v == null ? null : v.replaceAll("[\\p{Cntrl}]+", " ").trim();   // no line breaks in a name (mail headers, text parts)
        return clean == null || clean.isBlank() ? fallback : clean;
    }
}
