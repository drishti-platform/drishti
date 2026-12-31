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
package com.ash.drishtiplatform.framework.server.api.admin;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.hot.HotMemory;
import com.ash.drishtiplatform.api.kernel.preview.ActionHandler;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.SessionStore;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import com.ash.drishtiplatform.framework.registry.ModuleManifest;
import com.ash.drishtiplatform.framework.server.api.ApiTokenController;
import com.ash.drishtiplatform.framework.server.api.access.ApprovalPolicy;
import com.ash.drishtiplatform.framework.identity.ApiTokenStore;
import com.ash.drishtiplatform.framework.server.api.CacheController;
import com.ash.drishtiplatform.framework.server.api.PackAdminController;
import com.ash.drishtiplatform.framework.server.modules.ModuleAdminController;
import com.ash.drishtiplatform.framework.server.net.NetAdminController;
import com.ash.drishtiplatform.framework.server.net.NetService;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The handlers of the kernel's administration actions ({@code admin-contracts.yaml}). Each makes its change through the
 * method its admin route calls (the route's own method where the route holds the follow-ups and the audit line), so the route and the action
 * leave the same state, the same follow-ups and the same audit lines. Each check is the route's rule said before the change, as the
 * person; a summary names the subject and the change in words. A token's text is shown once to the person who made it and never kept.
 */
@Configuration(proxyBeanMethods = false)
public class AdminActionHandlers {

    /** What every administration handler shares: the core's, the subject from one input. */
    abstract static class Admin implements ActionHandler {
        final Entitlements entitlements;
        private final String id;
        private final String subject;

        Admin(String id, String subject, Entitlements entitlements) {
            this.id = id;
            this.subject = subject;
            this.entitlements = entitlements;
        }

        @Override
        public final String id() {
            return id;
        }

        /** The kernel's own declarations alone may name these handlers. */
        @Override
        public final String owner() {
            return ModuleManifest.CORE;
        }

        @Override
        public String entity(Input in) {
            String s = subject == null ? null : in.text(subject);
            return s == null ? null : s.strip();
        }

        /** Not a person: no one is kept from approving it as its subject. */
        @Override
        public List<String> subjects(Input in) {
            return List.of();
        }

        /** The administrator rule, then the handler's own rules. */
        @Override
        public List<Problem> check(Principal who, Input in) {
            List<Problem> out = new ArrayList<>();
            if (adminOnly() && !entitlements.isAdmin(who)) {
                out.add(Problem.of(null, "only an administrator makes this change"));
                return out;
            }
            rules(who, in, out);
            return out;
        }

        boolean adminOnly() {
            return true;
        }

        void rules(Principal who, Input in, List<Problem> out) {
        }

        /** The words of a refusal for the person: a DRS error's message without its code (the code belongs to the route's answer). */
        static String words(RuntimeException e) {
            String m = String.valueOf(e.getMessage());
            if (e instanceof DrishtiException d && d.errorCode() != null && m.startsWith(d.errorCode().code() + " ")) {
                return m.substring(d.errorCode().code().length() + 1);
            }
            return m;
        }

        static Outcome refused(RuntimeException e) {
            return Outcome.refused(List.of(Problem.of(null, words(e))));
        }
    }

    /** An administration change the site's policy may lower ({@link ApprovalPolicy}). */
    abstract static class SiteApproved extends Admin {
        final ApprovalPolicy policy;

        SiteApproved(String id, String subject, Entitlements entitlements, ApprovalPolicy policy) {
            super(id, subject, entitlements);
            this.policy = policy;
        }

        @Override
        public int approval(int declared) {
            return policy.approval(declared);
        }

        @Override
        public String approvalSetting() {
            return policy.setting();
        }
    }

    static Integer whole(Object v) {
        return v instanceof Number n ? Integer.valueOf(n.intValue()) : null;
    }

    // ------------------------------------------------------------------------------------------------------------ tokens

    /** {@code kernel.tokens.issue}: a personal API token for oneself, by the rules of {@code POST /me/tokens}; its text shown once. */
    static final class IssueToken extends Admin {
        private final Supplier<ApiTokenController> route;
        private final ApiTokenStore tokens;

        IssueToken(Supplier<ApiTokenController> route, ApiTokenStore tokens, Entitlements e) {
            super("kernel.tokens.issue", "name", e);
            this.route = route;
            this.tokens = tokens;
        }

        @Override
        boolean adminOnly() {
            return false;
        }

        /** No record: the token's name is free text the person wrote; the store's own audit line names the token by its id. */
        @Override
        public String entity(Input in) {
            return null;
        }

        ApiTokenController.NewToken request(Input in) {
            return new ApiTokenController.NewToken(in.text("name"), whole(in.get("days")), in.list("scopes"));
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            ApiTokenController r = route.get();
            if (r == null) {
                out.add(Problem.of(null, "personal API tokens are not offered on this server"));
                return;
            }
            try {
                r.writeScopes(request(in), who);
            } catch (DrishtiException e) {
                out.add(Problem.of(null, words(e)));
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            List<String> scopes = in.list("scopes") == null ? List.of() : in.list("scopes");
            Integer days = whole(in.get("days"));
            return "Make the token " + in.text("name") + " for " + who.user() + ": " + (scopes.isEmpty() ? "read only" : "read and " + String.join(", ", scopes))
                    + ", " + (days == null ? "no expiry" : "expiring in " + days + (days == 1 ? " day" : " days")) + ". Its text is shown to you once.";
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            try {
                List<String> write = route.get().writeScopes(request(in), who);
                ApiTokenStore.Created c = tokens.create(who.user(), in.text("name"), whole(in.get("days")), write);
                return Outcome.shownOnce("Made the token " + c.token().name() + " (" + c.token().id() + "): copy its text now, it is not shown again",
                        c.secret());
            } catch (DrishtiException e) {
                return refused(e);
            }
        }
    }

    /** {@code kernel.tokens.revoke}: one's own token ({@code DELETE /me/tokens/{id}}), or anyone's for an administrator ({@code /admin/tokens/{id}}). */
    static final class RevokeToken extends Admin {
        private final Supplier<ApiTokenController> route;
        private final ApiTokenStore tokens;

        RevokeToken(Supplier<ApiTokenController> route, ApiTokenStore tokens, Entitlements e) {
            super("kernel.tokens.revoke", "id", e);
            this.route = route;
            this.tokens = tokens;
        }

        @Override
        boolean adminOnly() {
            return false;
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            String id = entity(in);
            boolean admin = entitlements.isAdmin(who);
            boolean known = (admin ? tokens.all() : tokens.of(who.user())).stream().anyMatch(t -> t.id().equals(id) && t.active());
            if (!known) {
                out.add(Problem.of("id", admin ? "no active token " + id : "no active token " + id + " of yours"));
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            String id = entity(in);
            return tokens.all().stream().filter(t -> t.id().equals(id)).findFirst()
                    .map(t -> "Revoke the token " + t.name() + " (" + t.id() + ") of " + t.user()).orElse("Revoke the token " + id);
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            String id = entity(in);
            try {
                boolean own = tokens.of(who.user()).stream().anyMatch(t -> t.id().equals(id));
                if (own) {
                    route.get().revokeMine(id, who);
                } else {
                    route.get().revoke(id, who);
                }
                return Outcome.done("Revoked the token " + id);
            } catch (DrishtiException e) {
                return refused(e);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------------ modules, packs

    /** {@code kernel.modules.set-enabled}: the switch of {@code POST /admin/modules} (the switch ledger, every node; audited there). */
    static final class SetModuleEnabled extends SiteApproved {
        private final Supplier<ModuleAdminController> route;
        private final AccessRegistry registry;

        SetModuleEnabled(Supplier<ModuleAdminController> route, AccessRegistry registry, Entitlements e, ApprovalPolicy policy) {
            super("kernel.modules.set-enabled", "module", e, policy);
            this.route = route;
            this.registry = registry;
        }

        @Override
        public String entity(Input in) {
            String m = super.entity(in);
            return m == null ? null : ModuleManifest.id(m);
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            String id = entity(in);
            if (ModuleManifest.CORE.equals(id)) {
                out.add(Problem.of("module", "the core is always on"));
            } else if (registry.module(id).isEmpty()) {
                out.add(Problem.of("module", "no module '" + id + "' here"));
            } else if (route.get() == null) {
                out.add(Problem.of(null, "modules cannot be switched on this server"));
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            String id = entity(in);
            String title = registry.module(id).map(s -> s.title() + " (" + id + ")").orElse(id);
            return "Switch " + title + (Boolean.TRUE.equals(in.bool("enabled")) ? " on" : " off") + " on every node, because: " + in.text("reason");
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            try {
                Map<String, Object> s = route.get().change(new ModuleAdminController.Change(entity(in), in.bool("enabled"), in.text("reason")), who);
                return Outcome.done(entity(in) + " is " + (Boolean.TRUE.equals(s.get("enabled")) ? "switched on" : "switched off")
                        + (Boolean.TRUE.equals(s.get("on")) ? " and runs here" : ""));
            } catch (DrishtiException | IllegalStateException e) {
                return refused(e);
            }
        }
    }

    /** {@code kernel.modules.set-access}: a role granted or denied the module ({@code POST /admin/modules} with a grantee; audited there). */
    static final class SetModuleAccess extends SiteApproved {
        private final Supplier<ModuleAdminController> route;
        private final AccessRegistry registry;

        SetModuleAccess(Supplier<ModuleAdminController> route, AccessRegistry registry, Entitlements e, ApprovalPolicy policy) {
            super("kernel.modules.set-access", "module", e, policy);
            this.route = route;
            this.registry = registry;
        }

        @Override
        public String entity(Input in) {
            String m = super.entity(in);
            return m == null ? null : ModuleManifest.id(m);
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            String id = entity(in);
            String role = in.text("role") == null ? "" : in.text("role").strip();
            if (ModuleManifest.CORE.equals(id)) {
                out.add(Problem.of("module", "the core is open to everyone"));
            } else if (registry.module(id).isEmpty()) {
                out.add(Problem.of("module", "no module '" + id + "' here"));
            }
            if (!role.equals("*") && !role.matches("[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}")) {
                out.add(Problem.of("role", "a role's name, or * for everyone"));
            }
            if (route.get() == null) {
                out.add(Problem.of(null, "module access cannot be changed on this server"));
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            String role = in.text("role").strip();
            String whom = role.equals("*") ? "everyone" : "the role " + role;
            return (Boolean.TRUE.equals(in.bool("granted")) ? "Grant " : "Deny ") + entity(in) + " to " + whom + ", because: " + in.text("reason");
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            try {
                Map<String, Object> s = route.get().change(new ModuleAdminController.Change(entity(in), in.bool("granted"), in.text("reason"),
                        "role:" + in.text("role").strip()), who);
                return Outcome.done(entity(in) + ": " + s.get("access") + " to " + s.get("grantee"));
            } catch (DrishtiException | IllegalStateException e) {
                return refused(e);
            }
        }
    }

    /** {@code kernel.packs.set-enabled}: the switch of {@code PUT /admin/packs/{name}}. */
    static final class SetPackEnabled extends SiteApproved {
        private final Supplier<PackAdminController> route;

        SetPackEnabled(Supplier<PackAdminController> route, Entitlements e, ApprovalPolicy policy) {
            super("kernel.packs.set-enabled", "pack", e, policy);
            this.route = route;
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            if (route.get() == null) {
                out.add(Problem.of(null, "packs cannot be switched on this server"));
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            return "Switch the pack " + entity(in) + (Boolean.TRUE.equals(in.bool("enabled")) ? " on" : " off");
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            try {
                Map<String, Object> s = route.get().change(entity(in), new PackAdminController.Switch(in.bool("enabled")), who);
                return Outcome.done("The pack " + entity(in) + " is " + (Boolean.TRUE.equals(s.get("enabled")) ? "on" : "off"));
            } catch (DrishtiException | IllegalArgumentException | IllegalStateException e) {
                return refused(e);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------------ caches

    /** {@code kernel.caches.clear}: a purge of {@code POST /admin/caches/{name}/purge} (this server, or every member; audited on each). */
    static final class ClearCache extends Admin {
        private final Supplier<CacheController> route;

        ClearCache(Supplier<CacheController> route, Entitlements e) {
            super("kernel.caches.clear", "cache", e);
            this.route = route;
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            if (route.get() == null) {
                out.add(Problem.of(null, "caches cannot be purged on this server"));
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            String c = entity(in);
            Object d = in.get("date");
            return "Purge " + ("all".equals(c) ? "every cache" : "the cache " + c) + (d == null ? "" : " for " + d)
                    + (Boolean.TRUE.equals(in.bool("everywhere")) ? " on every member of the cluster" : " on this server");
        }

        @Override
        @SuppressWarnings("unchecked")
        public Outcome apply(Principal who, Input in, Run run) {
            try {
                Object d = in.get("date");
                Map<String, Object> out = route.get().purge(entity(in), d == null ? null : String.valueOf(d),
                        Boolean.TRUE.equals(in.bool("everywhere")) ? "cluster" : "server", who);
                List<String> purged = (List<String>) out.getOrDefault("purged", List.of());
                Map<String, Object> o = new LinkedHashMap<>();
                o.put("purged", purged.size());
                return Outcome.done("Purged " + String.join(", ", purged), o);
            } catch (DrishtiException e) {
                return refused(e);
            }
        }
    }

    /** {@code kernel.caches.warm} (job): a hot target's book built for a business date now, as a module that asks for it would. */
    static final class WarmCache extends Admin {
        private final Supplier<HotMemory> hot;

        WarmCache(Supplier<HotMemory> hot, Entitlements e) {
            super("kernel.caches.warm", "target", e);
            this.hot = hot;
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            if (hot.get() == null) {
                out.add(Problem.of(null, "hot memory is off on this server"));
            }
            try {
                LocalDate.parse(String.valueOf(in.get("date")));
            } catch (RuntimeException e) {
                out.add(Problem.of("date", "a business date such as 2026-12-30"));
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            return "Warm " + entity(in) + " for " + in.get("date");
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            HotMemory h = hot.get();
            LocalDate date = LocalDate.parse(String.valueOf(in.get("date")));
            String variant = in.text("variant");
            run.step(1, 1, "building " + entity(in) + " for " + date);
            CompletableFuture<?> f = variant == null || variant.isBlank() ? h.warm(entity(in), date) : h.warm(entity(in), date, variant.strip());
            try {
                while (!f.isDone()) {
                    if (run.cancelled()) {
                        return Outcome.refused(List.of(Problem.of(null, "stopped when asked; the build already started finishes for whoever asks next")));
                    }
                    try {
                        f.get(1, TimeUnit.SECONDS);
                    } catch (java.util.concurrent.TimeoutException e) {
                        // asked again below
                    }
                }
                f.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return Outcome.refused(List.of(Problem.of(null, "interrupted")));
            } catch (java.util.concurrent.ExecutionException e) {
                Throwable c = e.getCause() == null ? e : e.getCause();
                return Outcome.refused(List.of(Problem.of(null, "the build failed: " + c.getClass().getSimpleName())));
            }
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("target", entity(in));
            o.put("date", date.toString());
            return Outcome.done(entity(in) + " is warm for " + date, o);
        }
    }

    // ------------------------------------------------------------------------------------------------------------ members

    /** {@code kernel.members.remove}: {@code DELETE /net/members/{id}} (audited there); never this server itself. */
    static final class RemoveMember extends SiteApproved {
        private final Supplier<NetAdminController> route;
        private final Supplier<NetService> net;

        RemoveMember(Supplier<NetAdminController> route, Supplier<NetService> net, Entitlements e, ApprovalPolicy policy) {
            super("kernel.members.remove", "node", e, policy);
            this.route = route;
            this.net = net;
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            NetService n = net.get();
            if (route.get() == null || n == null || !n.running()) {
                out.add(Problem.of(null, "this server runs no cluster"));
            } else if (entity(in).equals(n.nodeId())) {
                out.add(Problem.of("node", "this server cannot take itself out: leave from it, or remove it from another member"));
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            return "Take " + entity(in) + " out of the cluster's member table (if it is alive it joins again)";
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            try {
                route.get().remove(entity(in), who);
                return Outcome.done(entity(in) + " is out of the member table");
            } catch (DrishtiException | IllegalArgumentException | IllegalStateException e) {
                return refused(e);
            }
        }
    }

    /** {@code kernel.members.set-drained}: {@code POST /net/drain} or {@code /net/undrain} on this server (audited there). */
    static final class SetDrained extends SiteApproved {
        private final Supplier<NetAdminController> route;

        SetDrained(Supplier<NetAdminController> route, Entitlements e, ApprovalPolicy policy) {
            super("kernel.members.set-drained", null, e, policy);
            this.route = route;
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            if (route.get() == null) {
                out.add(Problem.of(null, "this server runs no cluster"));
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            return Boolean.TRUE.equals(in.bool("drained")) ? "Drain this server: it takes no forwarded work until undrained"
                    : "Undrain this server: it takes forwarded work again";
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            try {
                if (Boolean.TRUE.equals(in.bool("drained"))) {
                    route.get().drain(who);
                    return Outcome.done("This server is drained");
                }
                route.get().undrain(who);
                return Outcome.done("This server takes forwarded work again");
            } catch (DrishtiException | IllegalStateException e) {
                return refused(e);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------------ sessions

    /** {@code kernel.sessions.end}: every session of the user ended, on every node ({@link SessionStore#endAll}, audited there); never oneself. */
    static final class EndSessions extends Admin {
        private final SessionStore sessions;
        private final UserService users;

        EndSessions(SessionStore sessions, UserService users, Entitlements e) {
            super("kernel.sessions.end", "username", e);
            this.sessions = sessions;
            this.users = users;
        }

        @Override
        public String entity(Input in) {
            String u = super.entity(in);
            return u == null ? null : u.toLowerCase(Locale.ROOT);
        }

        /** The user signed out may not approve it (none asked today: approval none). */
        @Override
        public List<String> subjects(Input in) {
            String u = entity(in);
            return u == null ? List.of() : List.of(u);
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            String u = entity(in);
            if (u.equals(who.user().toLowerCase(Locale.ROOT))) {
                out.add(Problem.of("username", "this would sign you out: sign out instead"));
            } else if (users.find(u).isEmpty()) {
                out.add(Problem.of("username", "there is no user " + u));
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            return "Sign " + entity(in) + " out of every session, on every node";
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            long n = sessions.endAll(entity(in), who.user(), "signed out by an administrator");
            return Outcome.done(entity(in) + ": " + n + (n == 1 ? " session" : " sessions") + " ended");
        }
    }

    /**
     * {@code kernel.jobs.run|pause|resume|skip-next}: one operator action on a job of this server's scheduler, through the method of its
     * route ({@code POST /admin/jobs/<module>/<name>/<verb>}), which audits it ({@code job-<verb>}) as the route does.
     */
    static final class JobAction extends Admin {
        private final String verb;
        private final Supplier<com.ash.drishtiplatform.framework.server.jobs.JobsAdminController> route;
        private final Supplier<com.ash.drishtiplatform.framework.jobs.JobService> jobs;

        JobAction(String verb, Supplier<com.ash.drishtiplatform.framework.server.jobs.JobsAdminController> route,
                Supplier<com.ash.drishtiplatform.framework.jobs.JobService> jobs, Entitlements e) {
            super("kernel.jobs." + verb, "job", e);
            this.verb = verb;
            this.route = route;
            this.jobs = jobs;
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            com.ash.drishtiplatform.framework.jobs.JobService j = jobs.get();
            String id = entity(in);
            if (route.get() == null || j == null) {
                out.add(Problem.of(null, "this server has no scheduler"));
            } else if (id == null || id.indexOf('/') < 1 || j.list().stream().noneMatch(v -> v.id().equals(id))) {
                out.add(Problem.of("job", "there is no job " + id + " on this server"));
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            String id = entity(in);
            return switch (verb) {
                case "run" -> "Run the job " + id + " now, on this server";
                case "pause" -> "Pause the job " + id + ": its schedule fires no more until it is resumed";
                case "resume" -> "Resume the job " + id + " from its next time";
                default -> "Skip the next scheduled fire of the job " + id;
            };
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            String id = entity(in);
            int slash = id.indexOf('/');
            String module = id.substring(0, slash);
            String name = id.substring(slash + 1);
            String r = in.text("reason");
            var reason = new com.ash.drishtiplatform.framework.server.jobs.JobsAdminController.Reason(r == null ? "" : r);
            var c = route.get();
            try {
                Map<String, Object> o = new LinkedHashMap<>();
                switch (verb) {
                    case "run" -> {
                        String runId = String.valueOf(c.run(module, name, reason, who).get("run"));
                        o.put("run", runId);
                        if ("waiting".equals(runId)) {
                            return Outcome.done(id + " waits: a run of it or of its group is going, or no slot is free; it starts when one ends", o);
                        }
                        var rec = jobs.get().run(runId).orElse(null);
                        if (rec != null && (com.ash.drishtiplatform.framework.jobs.run.RunRecord.REFUSED.equals(rec.state())
                                || com.ash.drishtiplatform.framework.jobs.run.RunRecord.SKIPPED.equals(rec.state()))) {
                            return Outcome.refused(List.of(Problem.of(null, id + " did not run (" + rec.state() + "): " + rec.words())));
                        }
                        String state = rec == null ? "running" : rec.state();
                        o.put("state", state);
                        return Outcome.done(id + " started (run " + runId + ", " + state + ")", o);
                    }
                    case "pause" -> c.pause(module, name, reason, who);
                    case "resume" -> c.resume(module, name, reason, who);
                    default -> c.skipNext(module, name, reason, who);
                }
                var v = jobs.get().show(id);
                o.put("state", v.state());
                return Outcome.done(id + ": " + v.state() + (v.next() == null ? "" : ", next " + v.next()), o);
            } catch (DrishtiException e) {
                return refused(e);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------------ beans

    static <T> Supplier<T> lazy(ObjectProvider<T> p) {
        return p::getIfAvailable;
    }

    @Bean
    ActionHandler kernelTokensIssueHandler(ObjectProvider<ApiTokenController> route, ApiTokenStore tokens, Entitlements e) {
        return new IssueToken(lazy(route), tokens, e);
    }

    @Bean
    ActionHandler kernelTokensRevokeHandler(ObjectProvider<ApiTokenController> route, ApiTokenStore tokens, Entitlements e) {
        return new RevokeToken(lazy(route), tokens, e);
    }

    @Bean
    ActionHandler kernelModulesSetEnabledHandler(ObjectProvider<ModuleAdminController> route, AccessRegistry registry, Entitlements e, @Qualifier(ApprovalPolicy.Beans.OPERATIONS_BEAN) ApprovalPolicy p) {
        return new SetModuleEnabled(lazy(route), registry, e, p);
    }

    @Bean
    ActionHandler kernelModulesSetAccessHandler(ObjectProvider<ModuleAdminController> route, AccessRegistry registry, Entitlements e, @Qualifier(ApprovalPolicy.Beans.ACCESS_BEAN) ApprovalPolicy p) {
        return new SetModuleAccess(lazy(route), registry, e, p);
    }

    @Bean
    ActionHandler kernelPacksSetEnabledHandler(ObjectProvider<PackAdminController> route, Entitlements e, @Qualifier(ApprovalPolicy.Beans.OPERATIONS_BEAN) ApprovalPolicy p) {
        return new SetPackEnabled(lazy(route), e, p);
    }

    @Bean
    ActionHandler kernelCachesClearHandler(ObjectProvider<CacheController> route, Entitlements e) {
        return new ClearCache(lazy(route), e);
    }

    @Bean
    ActionHandler kernelCachesWarmHandler(ObjectProvider<HotMemory> hot, Entitlements e) {
        return new WarmCache(lazy(hot), e);
    }

    @Bean
    ActionHandler kernelMembersRemoveHandler(ObjectProvider<NetAdminController> route, ObjectProvider<NetService> net, Entitlements e, @Qualifier(ApprovalPolicy.Beans.OPERATIONS_BEAN) ApprovalPolicy p) {
        return new RemoveMember(lazy(route), lazy(net), e, p);
    }

    @Bean
    ActionHandler kernelMembersSetDrainedHandler(ObjectProvider<NetAdminController> route, Entitlements e, @Qualifier(ApprovalPolicy.Beans.OPERATIONS_BEAN) ApprovalPolicy p) {
        return new SetDrained(lazy(route), e, p);
    }

    @Bean
    ActionHandler kernelSessionsEndHandler(SessionStore sessions, UserService users, Entitlements e) {
        return new EndSessions(sessions, users, e);
    }

    @Bean
    ActionHandler kernelJobsRunHandler(ObjectProvider<com.ash.drishtiplatform.framework.server.jobs.JobsAdminController> route,
            ObjectProvider<com.ash.drishtiplatform.framework.jobs.JobService> jobs, Entitlements e) {
        return new JobAction("run", lazy(route), lazy(jobs), e);
    }

    @Bean
    ActionHandler kernelJobsPauseHandler(ObjectProvider<com.ash.drishtiplatform.framework.server.jobs.JobsAdminController> route,
            ObjectProvider<com.ash.drishtiplatform.framework.jobs.JobService> jobs, Entitlements e) {
        return new JobAction("pause", lazy(route), lazy(jobs), e);
    }

    @Bean
    ActionHandler kernelJobsResumeHandler(ObjectProvider<com.ash.drishtiplatform.framework.server.jobs.JobsAdminController> route,
            ObjectProvider<com.ash.drishtiplatform.framework.jobs.JobService> jobs, Entitlements e) {
        return new JobAction("resume", lazy(route), lazy(jobs), e);
    }

    @Bean
    ActionHandler kernelJobsSkipNextHandler(ObjectProvider<com.ash.drishtiplatform.framework.server.jobs.JobsAdminController> route,
            ObjectProvider<com.ash.drishtiplatform.framework.jobs.JobService> jobs, Entitlements e) {
        return new JobAction("skip-next", lazy(route), lazy(jobs), e);
    }
}
