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

import com.ash.drishtiplatform.api.kernel.preview.ReadContract;
import com.ash.drishtiplatform.api.kernel.preview.ReadProvider;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.SessionStore;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import com.ash.drishtiplatform.framework.registry.ModuleManifest;
import com.ash.drishtiplatform.framework.identity.ApiTokenStore;
import com.ash.drishtiplatform.framework.server.api.HealthController;
import com.ash.drishtiplatform.framework.server.api.PackAdminController;
import com.ash.drishtiplatform.framework.server.caches.CacheBoard;
import com.ash.drishtiplatform.framework.server.genui.ReadWindow;
import com.ash.drishtiplatform.framework.server.net.NetViews;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The providers of the kernel's administration reads ({@code admin-contracts.yaml}). Each answers what its admin route answers
 * to the same person, from the same service, and nothing for one who may not ask (the read's {@code requires} already keeps them out; the
 * provider asks again, as the route does). Filters, search, sort and the window run on the server ({@link ReadWindow}). Never a token's text, a
 * session's id or a password: the rows carry the columns the contract declares and no other.
 */
@Configuration(proxyBeanMethods = false)
public class AdminReadProviders {

    private static final ObjectMapper JSON = new ObjectMapper().registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    /** A provider whose rows are built whole for an administrator, then windowed; anyone else gets none. */
    abstract static class AdminOnly implements ReadProvider {
        final Entitlements entitlements;
        private final String id;

        AdminOnly(String id, Entitlements entitlements) {
            this.id = id;
            this.entitlements = entitlements;
        }

        @Override
        public final String id() {
            return id;
        }

        @Override
        public Page rows(Principal who, ReadContract read, Query q) {
            if (!entitlements.isAdmin(who)) {
                return new Page(List.of(), 0, "");
            }
            List<Map<String, Object>> all = new ArrayList<>();
            for (Map<String, Object> r : build(who)) {
                all.add(only(r, read.columns().keySet()));
            }
            return ReadWindow.window(all, read, q, unsortable(), all.size() + "-" + all.hashCode());
        }

        abstract List<Map<String, Object>> build(Principal who);

        Set<String> unsortable() {
            return Set.of();
        }
    }

    /** The row with only the declared columns (an instant as its text, a mapping or list of mappings as JSON text where a column is text). */
    static Map<String, Object> only(Map<String, Object> r, Collection<String> columns) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String c : columns) {
            out.put(c, plain(r.get(c)));
        }
        return out;
    }

    static Object plain(Object v) {
        if (v instanceof Instant || v instanceof java.time.LocalDate) {
            return v.toString();
        }
        if (v instanceof Map<?, ?>) {
            try {
                return JSON.writeValueAsString(v);
            } catch (JsonProcessingException e) {
                return null;
            }
        }
        if (v instanceof Collection<?> c) {
            return c.stream().map(String::valueOf).toList();
        }
        return v;
    }

    // ------------------------------------------------------------------------------------------------------------ kernel.tokens

    /** {@code kernel.tokens}: the reader's own tokens ({@code /me/tokens}); an administrator's every token ({@code /admin/tokens}). */
    static final class Tokens implements ReadProvider {
        private final ApiTokenStore tokens;
        private final Entitlements entitlements;

        Tokens(ApiTokenStore tokens, Entitlements entitlements) {
            this.tokens = tokens;
            this.entitlements = entitlements;
        }

        @Override
        public String id() {
            return "kernel.tokens";
        }

        @Override
        public Page rows(Principal who, ReadContract read, Query q) {
            List<ApiTokenStore.TokenView> seen = entitlements.isAdmin(who) ? tokens.all() : tokens.of(who.user());
            List<Map<String, Object>> all = new ArrayList<>();
            for (ApiTokenStore.TokenView t : seen) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("id", t.id());
                r.put("user", t.user());
                r.put("name", t.name());
                r.put("scopes", t.scopes());
                r.put("createdAt", t.createdAt());
                r.put("expiresAt", t.expiresAt());
                r.put("lastUsedAt", t.lastUsedAt());
                r.put("revokedAt", t.revokedAt());
                r.put("active", t.active());
                r.put("mine", who.user().equals(t.user()));
                all.add(only(r, read.columns().keySet()));
            }
            return ReadWindow.window(all, read, q, Set.of(), all.size() + "-" + all.hashCode());
        }
    }

    // ------------------------------------------------------------------------------------------------------------ kernel.modules, kernel.packs

    /** {@code kernel.modules}: every module this server knows, as Admin, Modules lists its switches. */
    static final class Modules extends AdminOnly {
        private final AccessRegistry registry;

        Modules(AccessRegistry registry, Entitlements entitlements) {
            super("kernel.modules", entitlements);
            this.registry = registry;
        }

        @Override
        List<Map<String, Object>> build(Principal who) {
            List<Map<String, Object>> out = new ArrayList<>();
            registry.modules().forEach(s -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", s.id());
                m.put("title", s.title());
                m.put("domain", s.domain());
                m.put("installed", s.installed());
                m.put("licensed", s.licensed());
                m.put("enabled", s.enabled());
                m.put("on", s.on());
                m.put("reason", s.reason());
                m.put("core", ModuleManifest.CORE.equals(s.id()));
                out.add(m);
            });
            return out;
        }
    }

    /** {@code kernel.packs}: the rows of {@code GET /admin/packs} (the route's own method: one answer, two doors). */
    static final class Packs extends AdminOnly {
        private final Supplier<PackAdminController> packs;

        Packs(Supplier<PackAdminController> packs, Entitlements entitlements) {
            super("kernel.packs", entitlements);
            this.packs = packs;
        }

        @Override
        List<Map<String, Object>> build(Principal who) {
            PackAdminController c = packs.get();
            return c == null ? List.of() : c.all(who);
        }
    }

    // ------------------------------------------------------------------------------------------------------------ kernel.caches, kernel.memory

    /** {@code kernel.caches}: the rows of Admin, Caches. */
    static final class Caches extends AdminOnly {
        private final Supplier<CacheBoard> board;

        Caches(Supplier<CacheBoard> board, Entitlements entitlements) {
            super("kernel.caches", entitlements);
            this.board = board;
        }

        @Override
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> build(Principal who) {
            CacheBoard b = board.get();
            return b == null ? List.of() : (List<Map<String, Object>>) b.list().getOrDefault("caches", List.of());
        }
    }

    /** {@code kernel.memory}: the memory figures of Admin, Caches, one row each (the numbers only). */
    static final class Memory extends AdminOnly {
        private final Supplier<CacheBoard> board;

        Memory(Supplier<CacheBoard> board, Entitlements entitlements) {
            super("kernel.memory", entitlements);
            this.board = board;
        }

        @Override
        List<Map<String, Object>> build(Principal who) {
            CacheBoard b = board.get();
            List<Map<String, Object>> out = new ArrayList<>();
            if (b != null && b.list().get("memory") instanceof Map<?, ?> mem) {
                mem.forEach((k, v) -> {
                    if (v instanceof Number n) {
                        out.add(Map.of("name", String.valueOf(k), "bytes", n.longValue()));
                    }
                });
            }
            return out;
        }
    }

    // ------------------------------------------------------------------------------------------------------------ kernel.health, kernel.members

    /** {@code kernel.health}: the server's verdict, then each connector, pack, engine and module of {@code GET /admin/health}. */
    static final class Health extends AdminOnly {
        private final Supplier<HealthController> health;

        Health(Supplier<HealthController> health, Entitlements entitlements) {
            super("kernel.health", entitlements);
            this.health = health;
        }

        @Override
        List<Map<String, Object>> build(Principal who) {
            HealthController h = health.get();
            if (h == null) {
                return List.of();
            }
            Map<String, Object> all = h.health(who);
            List<Map<String, Object>> out = new ArrayList<>();
            out.add(row("server", "server", all.get("status"), null));
            each(all.get("sources"), r -> out.add(row("connector", r.get("name"), r.get("status"), r.get("health"))));
            each(all.get("packs"), r -> out.add(row("pack", r.get("name"), r.get("status"), r.get("problem"))));
            each(all.get("components"), r -> out.add(row(String.valueOf(r.get("type")), r.get("name"), r.get("status"),
                    r.get("reasons") instanceof Collection<?> c ? String.join("; ", c.stream().map(String::valueOf).toList()) : r.get("reasons"))));
            return out;
        }

        static Map<String, Object> row(String type, Object name, Object status, Object words) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", type + ":" + name);
            m.put("type", type);
            m.put("name", name == null ? null : String.valueOf(name));
            m.put("status", status == null ? null : String.valueOf(status));
            m.put("words", words == null || String.valueOf(words).isBlank() ? null : String.valueOf(words));
            return m;
        }

        @SuppressWarnings("unchecked")
        static void each(Object rows, java.util.function.Consumer<Map<String, Object>> f) {
            if (rows instanceof List<?> l) {
                l.forEach(o -> {
                    if (o instanceof Map<?, ?> m) {
                        f.accept((Map<String, Object>) m);
                    }
                });
            }
        }
    }

    /** {@code kernel.members}: the member table of {@code GET /net/members} (this server alone when it runs no cluster: no rows). */
    static final class Members extends AdminOnly {
        private final Supplier<NetViews> views;

        Members(Supplier<NetViews> views, Entitlements entitlements) {
            super("kernel.members", entitlements);
            this.views = views;
        }

        @Override
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> build(Principal who) {
            NetViews v = views.get();
            return v == null ? List.of() : (List<Map<String, Object>>) v.members().getOrDefault("members", List.of());
        }

    }

    // ------------------------------------------------------------------------------------------------------------ kernel.jobs

    /** {@code kernel.jobs}: the jobs of this server's scheduler, as {@code GET /admin/jobs} lists them, with a one-line health of each module's jobs. */
    static final class Jobs extends AdminOnly {
        private final Supplier<com.ash.drishtiplatform.framework.jobs.JobService> jobs;

        Jobs(Supplier<com.ash.drishtiplatform.framework.jobs.JobService> jobs, Entitlements entitlements) {
            super("kernel.jobs", entitlements);
            this.jobs = jobs;
        }

        @Override
        List<Map<String, Object>> build(Principal who) {
            com.ash.drishtiplatform.framework.jobs.JobService j = jobs.get();
            if (j == null) {
                return List.of();
            }
            List<com.ash.drishtiplatform.api.kernel.preview.JobView> views = j.list();
            Map<String, String> byModule = moduleHealth(views);
            List<Map<String, Object>> out = new ArrayList<>();
            for (com.ash.drishtiplatform.api.kernel.preview.JobView v : views) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", v.id());
                m.put("title", v.title());
                m.put("module", v.module());
                m.put("state", v.state());
                m.put("why", v.why() == null || v.why().isBlank() ? null : v.why());
                m.put("schedule", v.schedule());
                m.put("next", v.next());
                m.put("lastStart", v.lastStart());
                m.put("lastState", v.lastState());
                m.put("lastSeconds", v.lastDuration() == null ? null : v.lastDuration().toMillis() / 1000.0);
                m.put("node", v.node());
                m.put("health", v.health());
                m.put("moduleHealth", byModule.get(v.module()));
                out.add(m);
            }
            return out;
        }

        /** Each module's jobs in one line: "4 jobs, all ok", or "4 jobs: 1 paused, 1 not active, 1 unhealthy". */
        static Map<String, String> moduleHealth(List<com.ash.drishtiplatform.api.kernel.preview.JobView> views) {
            Map<String, int[]> n = new java.util.TreeMap<>();
            for (com.ash.drishtiplatform.api.kernel.preview.JobView v : views) {
                int[] c = n.computeIfAbsent(v.module(), k -> new int[4]);
                c[0]++;
                if ("paused".equals(v.state())) {
                    c[1]++;
                } else if (!"active".equals(v.state())) {
                    c[2]++;
                }
                if (v.health() != null && !"ok".equalsIgnoreCase(v.health())) {
                    c[3]++;
                }
            }
            Map<String, String> out = new LinkedHashMap<>();
            n.forEach((module, c) -> {
                String head = c[0] + (c[0] == 1 ? " job" : " jobs");
                List<String> parts = new ArrayList<>();
                if (c[1] > 0) {
                    parts.add(c[1] + " paused");
                }
                if (c[2] > 0) {
                    parts.add(c[2] + " not active");
                }
                if (c[3] > 0) {
                    parts.add(c[3] + " unhealthy");
                }
                out.put(module, parts.isEmpty() ? head + ", all ok" : head + ": " + String.join(", ", parts));
            });
            return out;
        }
    }

    // ------------------------------------------------------------------------------------------------------------ kernel.audit, kernel.sessions

    /** {@code kernel.audit}: the audit trail of {@code GET /admin/audit} (the newest {@value #LIMIT}, or those about the filtered subject). */
    static final class Audit extends AdminOnly {
        static final int LIMIT = 1000;
        private final UserService users;

        Audit(UserService users, Entitlements entitlements) {
            super("kernel.audit", entitlements);
            this.users = users;
        }

        @Override
        public Page rows(Principal who, ReadContract read, Query q) {
            if (!entitlements.isAdmin(who)) {
                return new Page(List.of(), 0, "");
            }
            Object subject = q.filters().get("subject");
            List<AuditLog.Event> events = users.audit(LIMIT, subject instanceof String s ? s : "");
            List<Map<String, Object>> all = new ArrayList<>();
            int i = 0;
            for (AuditLog.Event e : events) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("key", (e.at() == null ? "" : e.at().toEpochMilli()) + "-" + (i++));
                r.put("at", e.at());
                r.put("actor", e.actor());
                r.put("action", e.action());
                r.put("subject", e.subject());
                r.put("detail", e.detail());
                all.add(only(r, read.columns().keySet()));
            }
            if (q.sort().isEmpty()) {
                q = new Query(q.start(), q.size(), List.of(new Sort("at", true)), q.filters(), q.search());
            }
            return ReadWindow.window(all, read, q, Set.of(), all.size() + "-" + (events.isEmpty() ? "" : String.valueOf(events.get(0).at())));
        }

        @Override
        List<Map<String, Object>> build(Principal who) {
            return List.of();
        }
    }

    /** {@code kernel.sessions}: the sessions that stand on this server, each by a short reference (never its id or its hash whole). */
    static final class Sessions extends AdminOnly {
        private final SessionStore sessions;

        Sessions(SessionStore sessions, Entitlements entitlements) {
            super("kernel.sessions", entitlements);
            this.sessions = sessions;
        }

        @Override
        List<Map<String, Object>> build(Principal who) {
            List<Map<String, Object>> out = new ArrayList<>();
            for (SessionStore.Stored s : sessions.standing()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("key", s.idHash().substring(0, 12));
                m.put("user", s.user());
                m.put("createdAt", s.createdAt());
                m.put("expiresAt", s.expiresAt());
                m.put("self", who.user().equals(s.user()));
                out.add(m);
            }
            return out;
        }
    }

    // ------------------------------------------------------------------------------------------------------------ beans

    static <T> Supplier<T> lazy(ObjectProvider<T> p) {
        return p::getIfAvailable;
    }

    @Bean
    ReadProvider kernelTokensRead(ApiTokenStore tokens, Entitlements entitlements) {
        return new Tokens(tokens, entitlements);
    }

    @Bean
    ReadProvider kernelModulesRead(AccessRegistry registry, Entitlements entitlements) {
        return new Modules(registry, entitlements);
    }

    @Bean
    ReadProvider kernelPacksRead(ObjectProvider<PackAdminController> packs, Entitlements entitlements) {
        return new Packs(lazy(packs), entitlements);
    }

    @Bean
    ReadProvider kernelCachesRead(ObjectProvider<CacheBoard> board, Entitlements entitlements) {
        return new Caches(lazy(board), entitlements);
    }

    @Bean
    ReadProvider kernelMemoryRead(ObjectProvider<CacheBoard> board, Entitlements entitlements) {
        return new Memory(lazy(board), entitlements);
    }

    @Bean
    ReadProvider kernelHealthRead(ObjectProvider<HealthController> health, Entitlements entitlements) {
        return new Health(lazy(health), entitlements);
    }

    @Bean
    ReadProvider kernelMembersRead(ObjectProvider<NetViews> views, Entitlements entitlements) {
        return new Members(lazy(views), entitlements);
    }

    @Bean
    ReadProvider kernelJobsRead(ObjectProvider<com.ash.drishtiplatform.framework.jobs.JobService> jobs, Entitlements entitlements) {
        return new Jobs(lazy(jobs), entitlements);
    }

    @Bean
    ReadProvider kernelAuditRead(UserService users, Entitlements entitlements) {
        return new Audit(users, entitlements);
    }

    @Bean
    ReadProvider kernelSessionsRead(SessionStore sessions, Entitlements entitlements) {
        return new Sessions(sessions, entitlements);
    }
}
