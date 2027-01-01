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
package com.ash.drishtiplatform.framework.server.api.access;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.preview.ActionHandler;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.User;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.server.api.UserAdministration;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The handlers of the kernel's user-administration actions ({@code kernel-contracts.yaml}). Each
 * changes accounts only through {@link UserAdministration}, the one service the admin routes of {@code IdentityController} also call, so both
 * doors leave the same state and the same follow-ups. Each check is the service's rule said before the change, as the person: an
 * administrator only; not oneself for delete, disable and removing one's own {@code admin}; never the last enabled administrator; known roles
 * and installed packs. A summary names the user and the change in words, never a password.
 */
@Configuration(proxyBeanMethods = false)
public class UserActionHandlers {

    /** The words of the last-administrator rule, as the service says it. */
    static String lastAdmin(String user) {
        return "'" + user + "' is the last enabled admin";
    }

    /** What every user handler shares: the services, the administrator check, the subject. */
    abstract static class Base implements ActionHandler {
        final UserService users;
        final UserAdministration administration;
        final Entitlements entitlements;
        final PackAccess packs;

        Base(UserService users, UserAdministration administration, Entitlements entitlements, PackAccess packs) {
            this.users = users;
            this.administration = administration;
            this.entitlements = entitlements;
            this.packs = packs;
        }

        /** The kernel's own declarations ({@code kernel-contracts.yaml}) alone may name these handlers. */
        @Override
        public final String owner() {
            return com.ash.drishtiplatform.framework.registry.ModuleManifest.CORE;
        }

        @Override
        public String entity(Input in) {
            String u = in.text("username");
            return u == null ? null : u.strip().toLowerCase(Locale.ROOT);
        }

        /** The administrator rule and the user's existence; then the handler's own rules. */
        @Override
        public final List<Problem> check(Principal who, Input in) {
            List<Problem> out = new ArrayList<>();
            if (!entitlements.isAdmin(who)) {
                out.add(Problem.of(null, "only an administrator changes user accounts"));
                return out;
            }
            rules(who, in, out);
            if (out.isEmpty() && this instanceof AccessChange a) {
                a.approvers(who, in, out);
            }
            return out;
        }

        abstract void rules(Principal who, Input in, List<Problem> out);

        Optional<User> user(Input in) {
            String u = entity(in);
            return u == null ? Optional.empty() : users.find(u);
        }

        /** The user named by {@code username}, or a problem said and empty. */
        Optional<User> existing(Input in, List<Problem> out) {
            Optional<User> u = user(in);
            if (u.isEmpty() && in.has("username")) {
                out.add(Problem.of("username", "there is no user " + entity(in)));
            }
            return u;
        }

        /** Whether another enabled administrator than {@code users} would remain. */
        boolean otherAdmins(Collection<String> leaving) {
            return users.list("").stream().anyMatch(x -> !leaving.contains(x.username()) && x.enabled() && x.roles().contains(UserService.ADMIN));
        }

        /** The service's own refusal as an outcome (its words carry no secret). */
        static Outcome refused(DrishtiException e) {
            return Outcome.refused(List.of(Problem.of(null, e.getMessage())));
        }
    }

    /** A change of roles or packs: four eyes by the contract, lowered only by the site's setting. */
    abstract static class AccessChange extends Base {
        final ApprovalPolicy policy;

        AccessChange(UserService users, UserAdministration administration, Entitlements entitlements, PackAccess packs, ApprovalPolicy policy) {
            super(users, administration, entitlements, packs);
            this.policy = policy;
        }

        @Override
        public int approval(int declared) {
            return policy.approval(declared);
        }

        /**
         * Where a second administrator is needed, someone must be able to approve: an active administrator other than the maker and other than
         * everyone the request changes. With nobody, the request is refused when it is asked ({@link #NO_APPROVER}); it is never filed to wait
         * for nobody, and never applied at once.
         */
        void approvers(Principal who, Input in, List<Problem> out) {
            if (policy.direct()) {
                return;
            }
            if (approversFor(users, who.user(), subjects(in)) == 0) {
                out.add(Problem.of(null, NO_APPROVER));
            }
        }

        @Override
        public String approvalSetting() {
            return policy.setting();
        }
    }

    /** The words of an access change nobody could approve. */
    public static final String NO_APPROVER = "nobody could approve this: the only other active administrator is a person it changes. Ways out: "
            + "that person asks for it themself, a third administrator asks for it, or, to break the glass, the site sets "
            + ApprovalPolicy.ACCESS + ": none (logged at start-up)";

    /** The active administrators who could approve a request of {@code maker} that changes {@code subjects}. */
    public static long approversFor(UserService users, String maker, Collection<String> subjects) {
        Set<String> out = new java.util.HashSet<>();
        out.add(maker == null ? "" : maker.strip().toLowerCase(Locale.ROOT));
        subjects.forEach(x -> out.add(x == null ? "" : x.strip().toLowerCase(Locale.ROOT)));
        return users.list("").stream().filter(u -> u.enabled() && u.roles().contains(UserService.ADMIN) && !out.contains(u.username())).count();
    }

    /** "give a, b; remove c" between two sets, or "no change". */
    static String change(String noun, Set<String> before, Set<String> after) {
        Set<String> add = new TreeSet<>(after);
        add.removeAll(before);
        Set<String> drop = new TreeSet<>(before);
        drop.removeAll(after);
        List<String> parts = new ArrayList<>();
        if (!add.isEmpty()) {
            parts.add("give the " + noun + (add.size() == 1 ? " " : "s ") + String.join(", ", add));
        }
        if (!drop.isEmpty()) {
            parts.add("remove " + String.join(", ", drop));
        }
        return parts.isEmpty() ? "no change to the " + noun + "s" : String.join("; ", parts);
    }

    static Set<String> set(List<String> l) {
        return l == null ? Set.of() : new LinkedHashSet<>(l);
    }

    // ------------------------------------------------------------------------------------------------------------ the handlers

    /** {@code kernel.users.create}: a new account with no roles and no packs (they are access changes, approved by a second administrator). */
    static final class Create extends Base {
        Create(UserService u, UserAdministration a, Entitlements e, PackAccess p) {
            super(u, a, e, p);
        }

        @Override
        public String id() {
            return "identity.users.create";
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            if (user(in).isPresent()) {
                out.add(Problem.of("username", "user " + entity(in) + " already exists"));
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            String name = in.text("display_name");
            boolean enabled = !Boolean.FALSE.equals(in.bool("enabled"));
            return "Create the user " + entity(in) + (name == null || name.isBlank() ? "" : " (" + name.strip() + ")") + ", "
                    + (enabled ? "enabled" : "disabled") + ", with no roles and no packs";
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            try {
                User u = administration.create(who.user(), in.text("username"), new UserService.Profile(in.text("display_name"), in.text("email"),
                        in.text("desk"), Set.of(), in.bool("enabled"), Set.of()), in.text("password"), in.bool("must_change_password"));
                return Outcome.done("Created " + u.username() + ", with no roles and no packs");
            } catch (DrishtiException e) {
                return refused(e);
            }
        }
    }

    /** {@code kernel.users.update-profile}: the name, email and desk; never roles, packs or sign-in. */
    static final class UpdateProfile extends Base {
        UpdateProfile(UserService u, UserAdministration a, Entitlements e, PackAccess p) {
            super(u, a, e, p);
        }

        @Override
        public String id() {
            return "identity.users.update-profile";
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            existing(in, out);
            if (!in.has("display_name") && !in.has("email") && !in.has("desk")) {
                out.add(Problem.of(null, "the request changes nothing (display_name, email or desk)"));
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            List<String> what = new ArrayList<>();
            for (String k : List.of("display_name", "email", "desk")) {
                if (in.has(k)) {
                    what.add(k.equals("display_name") ? "name" : k);
                }
            }
            return "Change the " + String.join(", ", what) + " of " + entity(in);
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            try {
                administration.update(who.user(), entity(in), new UserService.Profile(in.text("display_name"), in.text("email"), in.text("desk"), null,
                        null, null));
                return Outcome.done("Changed the profile of " + entity(in));
            } catch (DrishtiException e) {
                return refused(e);
            }
        }
    }

    /** {@code kernel.users.set-roles}: the whole set of a user's roles. */
    static final class SetRoles extends AccessChange {
        SetRoles(UserService u, UserAdministration a, Entitlements e, PackAccess p, ApprovalPolicy policy) {
            super(u, a, e, p, policy);
        }

        @Override
        public String id() {
            return "identity.users.set-roles";
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            Optional<User> u = existing(in, out);
            Set<String> roles = set(in.list("roles"));
            roleProblems("roles", roles, out);
            u.ifPresent(x -> adminProblems(who, x, roles, "roles", out, Set.of(x.username())));
        }

        void roleProblems(String field, Set<String> roles, List<Problem> out) {
            Set<String> known = users.knownRoles();
            for (String r : roles) {
                if (!known.contains(r)) {
                    out.add(Problem.of(field, "unknown role " + r + "; known: " + String.join(", ", new TreeSet<>(known))));
                }
            }
        }

        /** Not one's own admin; never the last enabled administrator ({@code leaving}: the users of the request losing admin). */
        void adminProblems(Principal who, User u, Set<String> roles, String field, List<Problem> out, Set<String> leaving) {
            boolean loses = u.roles().contains(UserService.ADMIN) && !roles.contains(UserService.ADMIN);
            if (loses && u.username().equals(who.user())) {
                out.add(Problem.of(field, "you cannot remove your own admin role"));
            } else if (loses && u.enabled() && !otherAdmins(leaving)) {
                out.add(Problem.of(field, lastAdmin(u.username())));
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            Set<String> before = user(in).map(User::roles).orElse(Set.of());
            String words = change("role", before, set(in.list("roles")));
            return Character.toUpperCase(words.charAt(0)) + words.substring(1) + " for " + entity(in);
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            try {
                User u = administration.update(who.user(), entity(in), new UserService.Profile(null, null, null, set(in.list("roles")), null, null));
                return Outcome.done(u.username() + " now has the roles " + (u.roles().isEmpty() ? "(none)" : String.join(", ", new TreeSet<>(u.roles()))));
            } catch (DrishtiException e) {
                return refused(e);
            }
        }
    }

    /** {@code kernel.users.set-packs}: the whole set of a user's packs (grants and removals alike need the second administrator). */
    static final class SetPacks extends AccessChange {
        SetPacks(UserService u, UserAdministration a, Entitlements e, PackAccess p, ApprovalPolicy policy) {
            super(u, a, e, p, policy);
        }

        @Override
        public String id() {
            return "identity.users.set-packs";
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            existing(in, out);
            List<String> installed = packs.installed();
            for (String p : set(in.list("packs"))) {
                if (!installed.contains(p)) {
                    out.add(Problem.of("packs", "pack " + p + " is not installed"));
                }
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            Set<String> before = user(in).map(u -> u.packs() == null ? Set.copyOf(packs.assigned(u.username())) : u.packs()).orElse(Set.of());
            String words = change("pack", before, set(in.list("packs")));
            return Character.toUpperCase(words.charAt(0)) + words.substring(1) + " for " + entity(in);
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            try {
                User u = administration.update(who.user(), entity(in), new UserService.Profile(null, null, null, null, null, set(in.list("packs"))));
                return Outcome.done(u.username() + " now has the packs " + (u.packs() == null || u.packs().isEmpty() ? "(none)"
                        : String.join(", ", new TreeSet<>(u.packs()))));
            } catch (DrishtiException e) {
                return refused(e);
            }
        }
    }

    /** {@code kernel.users.set-enabled}: sign-in on or off (off signs the user out everywhere). */
    static final class SetEnabled extends Base {
        final ApprovalPolicy policy;

        SetEnabled(UserService u, UserAdministration a, Entitlements e, PackAccess p, ApprovalPolicy policy) {
            super(u, a, e, p);
            this.policy = policy;
        }

        @Override
        public String id() {
            return "identity.users.set-enabled";
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            Optional<User> u = existing(in, out);
            if (u.isPresent() && Boolean.FALSE.equals(in.bool("enabled"))) {
                User x = u.get();
                if (x.username().equals(who.user())) {
                    out.add(Problem.of("enabled", "you cannot disable your own account"));
                } else if (x.enabled() && x.roles().contains(UserService.ADMIN) && !otherAdmins(Set.of(x.username()))) {
                    out.add(Problem.of("enabled", lastAdmin(x.username())));
                } else if (x.enabled() && x.roles().contains(UserService.ADMIN) && !policy.direct()) {
                    out.add(Problem.of("enabled", ADMIN_ENABLED_WAITS));
                }
            }
            if (u.isPresent() && Boolean.TRUE.equals(in.bool("enabled")) && !u.get().enabled() && u.get().roles().contains(UserService.ADMIN)
                    && !policy.direct()) {
                out.add(Problem.of("enabled", ADMIN_ENABLED_WAITS));
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            return Boolean.TRUE.equals(in.bool("enabled")) ? "Let " + entity(in) + " sign in again"
                    : "Disable " + entity(in) + " and sign them out everywhere";
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            try {
                User u = administration.setEnabled(who.user(), entity(in), Boolean.TRUE.equals(in.bool("enabled")));
                return Outcome.done(u.username() + (u.enabled() ? " may sign in" : " is disabled and signed out everywhere"));
            } catch (DrishtiException e) {
                return refused(e);
            }
        }
    }

    /** The words of disabling or enabling an administrator asked for directly where it needs a second administrator. */
    static final String ADMIN_ENABLED_WAITS = "disabling or enabling an administrator needs a second administrator on this site: ask with "
            + "kernel.users.set-admin-enabled";

    /**
     * {@code kernel.users.set-admin-enabled}: disable an administrator (signed out everywhere) or let a disabled one sign in again, approved by
     * another active administrator (never the maker, never the one it changes). Runs at once with a sole active administrator.
     */
    static final class SetAdminEnabled extends AccessChange {
        SetAdminEnabled(UserService u, UserAdministration a, Entitlements e, PackAccess p, ApprovalPolicy policy) {
            super(u, a, e, p, policy);
        }

        @Override
        public String id() {
            return "identity.users.set-admin-enabled";
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            Optional<User> u = existing(in, out);
            if (u.isEmpty()) {
                return;
            }
            User x = u.get();
            boolean enable = Boolean.TRUE.equals(in.bool("enabled"));
            if (!x.roles().contains(UserService.ADMIN)) {
                out.add(Problem.of("username", x.username() + " is not an administrator: kernel.users.set-enabled changes their sign-in"));
            } else if (enable && x.enabled()) {
                out.add(Problem.of("enabled", x.username() + " may sign in already"));
            } else if (!enable && x.username().equals(who.user())) {
                out.add(Problem.of("enabled", "you cannot disable your own account"));
            } else if (!enable && !x.enabled()) {
                out.add(Problem.of("enabled", x.username() + " is disabled already"));
            } else if (!enable && !otherAdmins(Set.of(x.username()))) {
                out.add(Problem.of("enabled", lastAdmin(x.username())));
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            return Boolean.TRUE.equals(in.bool("enabled")) ? "Let the administrator " + entity(in) + " sign in again"
                    : "Disable the administrator " + entity(in) + " and sign them out everywhere";
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            try {
                User u = administration.setEnabled(who.user(), entity(in), Boolean.TRUE.equals(in.bool("enabled")));
                return Outcome.done(u.username() + (u.enabled() ? " may sign in" : " is disabled and signed out everywhere"));
            } catch (DrishtiException e) {
                return refused(e);
            }
        }
    }

    /** The words of a password reset asked for directly where it needs a second administrator. */
    static final String RESET_WAITS = "a password reset needs a second administrator on this site: ask for a one-time password "
            + "(kernel.users.one-time-password); the approver sees it once";

    /**
     * {@code kernel.users.reset-password}: a password chosen by the administrator (a secret: never kept, logged or shown). Only where access
     * changes need no second administrator ({@code drishti.identity.access-change.approval: none}): a secret cannot wait for an approval, so
     * elsewhere the reset is {@link OneTimePassword}.
     */
    static final class ResetPassword extends Base {
        final ApprovalPolicy policy;

        ResetPassword(UserService u, UserAdministration a, Entitlements e, PackAccess p, ApprovalPolicy policy) {
            super(u, a, e, p);
            this.policy = policy;
        }

        @Override
        public String id() {
            return "identity.users.reset-password";
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            existing(in, out);
            if (!policy.direct()) {
                out.add(Problem.of(null, RESET_WAITS));
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            return "Reset the password of " + entity(in) + " and sign them out everywhere";
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            try {
                User u = administration.resetPassword(who.user(), entity(in), in.text("password"));
                return Outcome.done("The password of " + u.username() + " is reset; they are signed out everywhere");
            } catch (DrishtiException e) {
                return refused(e);
            }
        }
    }

    /**
     * {@code kernel.users.one-time-password}: a password reset a second administrator approves. The request names the user and carries no
     * password; the approval sets a random one-time password that signs in for {@code drishti.identity.one-time-password-expiry} (24 h) and must be
     * changed at that sign-in, signs the user out everywhere, and shows the password once to the approver ({@link OnceToApprover}). A rejected or
     * withdrawn request changes nothing. Where access changes need no second administrator it runs at once and the administrator sees it.
     */
    static final class OneTimePassword extends AccessChange implements com.ash.drishtiplatform.framework.server.genui.OnceToApprover {
        final java.time.Duration lasts;

        OneTimePassword(UserService u, UserAdministration a, Entitlements e, PackAccess p, ApprovalPolicy policy, java.time.Duration lasts) {
            super(u, a, e, p, policy);
            this.lasts = lasts;
        }

        @Override
        public String id() {
            return "identity.users.one-time-password";
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            existing(in, out);
        }

        @Override
        public String summary(Principal who, Input in) {
            return "Give " + entity(in) + " a one-time password (shown once to the administrator who approves; it signs in for " + words(lasts)
                    + " and must be changed then) and sign them out everywhere";
        }

        static String words(java.time.Duration d) {
            return d.toMinutes() % 60 == 0 ? d.toHours() + " h" : d.toMinutes() + " min";
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            try {
                UserService.OneTime t = administration.resetPasswordOnce(who.user(), entity(in), lasts);
                return Outcome.shownOnce("The password of " + t.user().username() + " is reset to a one-time password; they are signed out everywhere",
                        t.password());
            } catch (DrishtiException e) {
                return refused(e);
            }
        }
    }

    /** {@code kernel.users.delete}: the account and what belongs to it. */
    static final class Delete extends Base {
        Delete(UserService u, UserAdministration a, Entitlements e, PackAccess p) {
            super(u, a, e, p);
        }

        @Override
        public String id() {
            return "identity.users.delete";
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            Optional<User> u = existing(in, out);
            if (u.isPresent()) {
                User x = u.get();
                if (x.username().equals(who.user())) {
                    out.add(Problem.of("username", "you cannot delete your own account"));
                } else if (x.enabled() && x.roles().contains(UserService.ADMIN) && !otherAdmins(Set.of(x.username()))) {
                    out.add(Problem.of("username", lastAdmin(x.username())));
                }
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            return "Delete " + entity(in) + " with their preferences, designs, inbox and personal API tokens, and sign them out everywhere";
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            try {
                administration.delete(who.user(), entity(in));
                return Outcome.done("Deleted " + entity(in));
            } catch (DrishtiException e) {
                return refused(e);
            }
        }
    }

    /** {@code kernel.users.confirm-access}: one audit event {@value #CONFIRMED} naming the roles and packs seen; no store, no change. */
    static final class ConfirmAccess extends Base {
        /** The audit event's action. */
        static final String CONFIRMED = "identity.access.confirmed";

        ConfirmAccess(UserService u, UserAdministration a, Entitlements e, PackAccess p) {
            super(u, a, e, p);
        }

        @Override
        public String id() {
            return "identity.users.confirm-access";
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            existing(in, out);
        }

        @Override
        public String summary(Principal who, Input in) {
            return user(in).map(u -> "Keep " + u.username() + " with the roles " + words(u.roles()) + " and the packs " + words(packsOf(u)))
                    .orElse("Keep " + entity(in));
        }

        Set<String> packsOf(User u) {
            return u.packs() == null ? new TreeSet<>(packs.assigned(u.username())) : u.packs();
        }

        static String words(Set<String> s) {
            return s.isEmpty() ? "(none)" : String.join(", ", new TreeSet<>(s));
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            Optional<User> u = user(in);
            if (u.isEmpty()) {
                return Outcome.refused(List.of(Problem.of("username", "there is no user " + entity(in))));
            }
            users.recordAudit(who.user(), CONFIRMED, u.get().username(), "roles " + words(u.get().roles()) + "; packs " + words(packsOf(u.get())));
            return Outcome.done("Recorded: " + u.get().username() + " keeps their access");
        }
    }

    // ------------------------------------------------------------------------------------------------------------ beans

    @Bean
    ActionHandler userCreateHandler(UserService u, UserAdministration a, Entitlements e, PackAccess p) {
        return new Create(u, a, e, p);
    }

    @Bean
    ActionHandler userUpdateProfileHandler(UserService u, UserAdministration a, Entitlements e, PackAccess p) {
        return new UpdateProfile(u, a, e, p);
    }

    @Bean
    ActionHandler userSetRolesHandler(UserService u, UserAdministration a, Entitlements e, PackAccess p, @Qualifier(ApprovalPolicy.Beans.ACCESS_BEAN) ApprovalPolicy policy) {
        return new SetRoles(u, a, e, p, policy);
    }

    @Bean
    ActionHandler userSetPacksHandler(UserService u, UserAdministration a, Entitlements e, PackAccess p, @Qualifier(ApprovalPolicy.Beans.ACCESS_BEAN) ApprovalPolicy policy) {
        return new SetPacks(u, a, e, p, policy);
    }

    @Bean
    ActionHandler userSetEnabledHandler(UserService u, UserAdministration a, Entitlements e, PackAccess p,
            @Qualifier(ApprovalPolicy.Beans.ACCESS_BEAN) ApprovalPolicy policy) {
        return new SetEnabled(u, a, e, p, policy);
    }

    @Bean
    ActionHandler userSetAdminEnabledHandler(UserService u, UserAdministration a, Entitlements e, PackAccess p,
            @Qualifier(ApprovalPolicy.Beans.ACCESS_BEAN) ApprovalPolicy policy) {
        return new SetAdminEnabled(u, a, e, p, policy);
    }

    @Bean
    ActionHandler userResetPasswordHandler(UserService u, UserAdministration a, Entitlements e, PackAccess p,
            @Qualifier(ApprovalPolicy.Beans.ACCESS_BEAN) ApprovalPolicy policy) {
        return new ResetPassword(u, a, e, p, policy);
    }

    /** The setting of how long a one-time password signs in. */
    public static final String ONE_TIME_EXPIRY = "drishti.identity.one-time-password-expiry";

    @Bean
    ActionHandler userOneTimePasswordHandler(UserService u, UserAdministration a, Entitlements e, PackAccess p,
            @Qualifier(ApprovalPolicy.Beans.ACCESS_BEAN) ApprovalPolicy policy,
            @org.springframework.beans.factory.annotation.Value("${" + ONE_TIME_EXPIRY + ":24h}") java.time.Duration lasts) {
        if (lasts.isNegative() || lasts.isZero()) {
            throw new IllegalStateException(ONE_TIME_EXPIRY + " is a positive duration (found " + lasts + ")");
        }
        return new OneTimePassword(u, a, e, p, policy, lasts);
    }

    @Bean
    ActionHandler userDeleteHandler(UserService u, UserAdministration a, Entitlements e, PackAccess p) {
        return new Delete(u, a, e, p);
    }

    @Bean
    ActionHandler userConfirmAccessHandler(UserService u, UserAdministration a, Entitlements e, PackAccess p) {
        return new ConfirmAccess(u, a, e, p);
    }
}
