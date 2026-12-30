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
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.preview.ReadContract;
import com.ash.drishtiplatform.api.kernel.preview.ReadProvider;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.User;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.server.genui.GenUiActionRequests;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The providers of the kernel's user-administration reads ({@code kernel-contracts.yaml}): {@code kernel.users} ({@code identity.users}),
 * {@code kernel.roles} ({@code identity.roles}) and {@code kernel.role-requests} ({@code identity.access-requests}). Each answers as the person:
 * an administrator only (others get no row, though the read's {@code requires} already keeps them out), {@code self} marks the reader's own row.
 * Filters, search, sort and the window run here, on the server, over the declared columns.
 *
 * <p><b>Stale</b> (KV-D1 amended 12-29, ruling 5): no sign-in for {@value #STALE_DAYS} days or never, or disabled while holding a role or a
 * pack. <b>Reviewed</b> (ruling 4): the newest {@code identity.access.confirmed} audit event about the user, read by subject for the rows of the
 * window only (no store of its own); so {@code reviewedAt} and {@code reviewedBy} can be neither sorted nor filtered.
 */
@Configuration(proxyBeanMethods = false)
public class UserReadProviders {

    /** Days without a sign-in after which an account is stale. */
    public static final int STALE_DAYS = 90;
    /** How many of a user's newest audit events are read to find the last access review. */
    static final int REVIEW_WINDOW = 200;
    /** The actions whose waiting requests are access changes. */
    static final Set<String> ACCESS_ACTIONS = Set.of("kernel.users.set-roles", "kernel.users.set-packs", "kernel.users.set-roles-many");

    // ------------------------------------------------------------------------------------------------------------ shared window logic

    /** Filters, search, sort and the window over rows already built, on declared columns. */
    static ReadProvider.Page window(List<Map<String, Object>> all, ReadContract read, ReadProvider.Query q, Set<String> unsortable, String version) {
        for (ReadProvider.Sort s : q.sort()) {
            if (unsortable.contains(s.column())) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "the read " + read.name() + " cannot sort by " + s.column());
            }
        }
        for (String f : q.filters().keySet()) {
            if (unsortable.contains(f)) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "the read " + read.name() + " cannot filter on " + f);
            }
        }
        String needle = q.search().toLowerCase(Locale.ROOT);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> r : all) {
            if (!needle.isEmpty() && read.search().stream().noneMatch(c -> r.get(c) != null && String.valueOf(r.get(c)).toLowerCase(Locale.ROOT).contains(needle))) {
                continue;
            }
            if (q.filters().entrySet().stream().allMatch(f -> matches(r.get(f.getKey()), f.getValue()))) {
                rows.add(r);
            }
        }
        Comparator<Map<String, Object>> order = null;
        for (ReadProvider.Sort s : q.sort()) {
            Comparator<Map<String, Object>> c = (a, b) -> compare(sortKey(a.get(s.column())), sortKey(b.get(s.column())));
            c = s.descending() ? c.reversed() : c;
            order = order == null ? c : order.thenComparing(c);
        }
        if (order == null) {
            order = Comparator.comparing(r -> String.valueOf(r.get(read.key())));
        }
        rows.sort(order);
        int from = Math.min(q.start(), rows.size());
        int to = Math.min(rows.size(), from + q.size());
        return new ReadProvider.Page(new ArrayList<>(rows.subList(from, to)), rows.size(), version);
    }

    /** Equality: a list cell matches when it holds the value; a list filter means "any of". */
    static boolean matches(Object cell, Object filter) {
        if (filter instanceof List<?> any) {
            return any.stream().anyMatch(f -> matches(cell, f));
        }
        if (cell instanceof Collection<?> c) {
            return c.stream().anyMatch(x -> String.valueOf(x).equals(String.valueOf(filter)));
        }
        if (cell instanceof Number n && filter instanceof BigDecimal b) {
            return new BigDecimal(n.toString()).compareTo(b) == 0;
        }
        return cell != null && String.valueOf(cell).equals(String.valueOf(filter));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static int compare(Comparable x, Comparable y) {
        if (x == null || y == null) {
            return x == y ? 0 : x == null ? 1 : -1;                  // empty cells last
        }
        try {
            return x.compareTo(y);
        } catch (ClassCastException e) {
            return String.valueOf(x).compareTo(String.valueOf(y));
        }
    }

    @SuppressWarnings({"rawtypes"})
    private static Comparable sortKey(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Collection<?> c) {
            return String.join(",", c.stream().map(String::valueOf).sorted().toList());
        }
        if (v instanceof Number n) {
            return new BigDecimal(n.toString());
        }
        return v instanceof Comparable cmp ? cmp : String.valueOf(v);
    }

    // ------------------------------------------------------------------------------------------------------------ kernel.users

    /** {@code identity.users}: every account as {@code kernel.users} declares it. */
    static final class Users implements ReadProvider {
        private final UserService users;
        private final PackAccess packs;
        private final Entitlements entitlements;
        private final Supplier<Instant> clock;

        Users(UserService users, PackAccess packs, Entitlements entitlements, Supplier<Instant> clock) {
            this.users = users;
            this.packs = packs;
            this.entitlements = entitlements;
            this.clock = clock;
        }

        @Override
        public String id() {
            return "identity.users";
        }

        @Override
        public Page rows(Principal who, ReadContract read, Query q) {
            if (!entitlements.isAdmin(who)) {
                return new Page(List.of(), 0, "");
            }
            Instant now = clock.get();
            List<User> all = users.list("");
            List<Map<String, Object>> rows = new ArrayList<>();
            Instant newest = Instant.EPOCH;
            for (User u : all) {
                rows.add(row(u, who, now));
                if (u.updatedAt() != null && u.updatedAt().isAfter(newest)) {
                    newest = u.updatedAt();
                }
            }
            Page page = window(rows, read, q, Set.of("reviewedAt", "reviewedBy"), all.size() + "-" + newest.toEpochMilli());
            for (Map<String, Object> r : page.rows()) {
                reviewed(r);
            }
            return page;
        }

        Map<String, Object> row(User u, Principal who, Instant now) {
            Set<String> held = u.packs() == null ? new TreeSet<>(packs.assigned(u.username())) : new TreeSet<>(u.packs());
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("username", u.username());
            r.put("displayName", u.displayName());
            r.put("email", u.email());
            r.put("desk", u.desk());
            r.put("roles", List.copyOf(new TreeSet<>(u.roles())));
            r.put("packs", List.copyOf(held));
            r.put("enabled", u.enabled());
            r.put("locked", u.locked(now));
            r.put("mustChangePassword", u.mustChangePassword());
            r.put("lastLoginAt", u.lastLoginAt() == null ? null : u.lastLoginAt().toString());
            String why = staleWhy(u, held, now);
            r.put("stale", why != null);
            r.put("staleWhy", why);
            r.put("reviewedAt", null);
            r.put("reviewedBy", null);
            r.put("self", u.username().equals(who.user()));
            return r;
        }

        /** Why the account is stale, in words, or null. */
        static String staleWhy(User u, Set<String> packs, Instant now) {
            if (!u.enabled() && (!u.roles().isEmpty() || !packs.isEmpty())) {
                return "disabled while holding " + (!u.roles().isEmpty() ? "roles" : "packs");
            }
            if (u.lastLoginAt() == null) {
                return "never signed in";
            }
            if (Duration.between(u.lastLoginAt(), now).toDays() >= STALE_DAYS) {
                return "no sign-in for " + STALE_DAYS + " days";
            }
            return null;
        }

        private void reviewed(Map<String, Object> r) {
            String name = String.valueOf(r.get("username"));
            for (AuditLog.Event e : users.audit(REVIEW_WINDOW, name)) {
                if (UserActionHandlers.ConfirmAccess.CONFIRMED.equals(e.action()) && name.equals(e.subject())) {
                    r.put("reviewedAt", e.at() == null ? null : e.at().toString());
                    r.put("reviewedBy", e.actor());
                    return;
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------------ kernel.roles

    /** {@code identity.roles}: each role a user may be given, with how many hold it. */
    static final class Roles implements ReadProvider {
        private final UserService users;
        private final Entitlements entitlements;

        Roles(UserService users, Entitlements entitlements) {
            this.users = users;
            this.entitlements = entitlements;
        }

        @Override
        public String id() {
            return "identity.roles";
        }

        @Override
        public Page rows(Principal who, ReadContract read, Query q) {
            if (!entitlements.isAdmin(who)) {
                return new Page(List.of(), 0, "");
            }
            List<User> all = users.list("");
            List<Map<String, Object>> rows = new ArrayList<>();
            for (String role : new TreeSet<>(users.knownRoles())) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("name", role);
                r.put("users", all.stream().filter(u -> u.roles().contains(role)).count());
                rows.add(r);
            }
            return window(rows, read, q, Set.of(), String.valueOf(rows.hashCode()));
        }
    }

    // ------------------------------------------------------------------------------------------------------------ kernel.role-requests

    /** {@code identity.access-requests}: one row per user in a waiting access change (roles or packs). */
    static final class AccessRequests implements ReadProvider {
        private final ObjectProvider<GenUiActionRequests> requests;
        private final UserService users;
        private final PackAccess packs;
        private final Entitlements entitlements;

        AccessRequests(ObjectProvider<GenUiActionRequests> requests, UserService users, PackAccess packs, Entitlements entitlements) {
            this.requests = requests;
            this.users = users;
            this.packs = packs;
            this.entitlements = entitlements;
        }

        @Override
        public String id() {
            return "identity.access-requests";
        }

        @Override
        public Page rows(Principal who, ReadContract read, Query q) {
            GenUiActionRequests store = requests.getIfAvailable();
            if (!entitlements.isAdmin(who) || store == null) {
                return new Page(List.of(), 0, "");
            }
            List<Map<String, Object>> rows = new ArrayList<>();
            for (GenUiActionRequests.Request r : store.list(com.ash.drishtiplatform.framework.server.edit.ChangeRequests.AWAITING, null, null, 1000)) {
                if (!ACCESS_ACTIONS.contains(r.action())) {
                    continue;
                }
                if (r.action().equals("kernel.users.set-roles-many") && r.input().get("changes") instanceof List<?> l) {
                    for (Object o : l) {
                        if (o instanceof Map<?, ?> m) {
                            rows.add(row(r, String.valueOf(m.get("username")).toLowerCase(Locale.ROOT), "roles", m.get("roles")));
                        }
                    }
                } else {
                    boolean roles = r.action().equals("kernel.users.set-roles");
                    rows.add(row(r, r.entity(), roles ? "roles" : "packs", r.input().get(roles ? "roles" : "packs")));
                }
            }
            return window(rows, read, q, Set.of(), rows.size() + "-" + rows.hashCode());
        }

        private Map<String, Object> row(GenUiActionRequests.Request r, String user, String what, Object to) {
            User u = user == null ? null : users.find(user).orElse(null);
            List<String> from = u == null ? List.of() : what.equals("roles") ? List.copyOf(new TreeSet<>(u.roles()))
                    : List.copyOf(new TreeSet<>(u.packs() == null ? packs.assigned(u.username()) : u.packs()));
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", r.id() + ":" + user);
            m.put("request", r.id());
            m.put("action", r.action());
            m.put("username", user);
            m.put("from", from);
            m.put("to", to instanceof List<?> l ? l.stream().map(String::valueOf).sorted().toList() : List.of());
            m.put("by", r.by());
            m.put("at", r.at() == null ? null : r.at().toString());
            return m;
        }
    }

    // ------------------------------------------------------------------------------------------------------------ beans

    @Bean
    ReadProvider kernelUsersRead(UserService users, PackAccess packs, Entitlements entitlements) {
        return new Users(users, packs, entitlements, Instant::now);
    }

    @Bean
    ReadProvider kernelRolesRead(UserService users, Entitlements entitlements) {
        return new Roles(users, entitlements);
    }

    @Bean
    ReadProvider kernelAccessRequestsRead(ObjectProvider<GenUiActionRequests> requests, UserService users, PackAccess packs, Entitlements entitlements) {
        return new AccessRequests(requests, users, packs, entitlements);
    }
}
