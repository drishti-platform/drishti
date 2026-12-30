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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * {@code kernel.users.set-roles-many} (KV-D1 amended 12-29, ruling 2): the roles of up to 200 users in one request, one confirmation naming
 * the count and each change, one approval request, all or nothing. Checks each record with the single-user rules ({@link
 * UserActionHandlers.SetRoles}) and the last-administrator rule over the whole batch; the change is one atomic write of the user store
 * ({@link UserAdministration#setRolesMany}), never a run of single writes. As every access change: owned by the core, at least one approval
 * (unless the site's setting lowers it), and every user it names is a subject (none of them approves it; none of them may be named by another
 * waiting request). No level 1.12 page calls it ({@code records} input) and the code layer's bridge refuses it. Kept in its own file so that it
 * can be cut without touching the other handlers.
 */
@Configuration(proxyBeanMethods = false)
public class SetRolesMany {

    /** {@code kernel.users.set-roles-many}: up to 200 users' roles at once, all or nothing. */
    static final class Handler extends UserActionHandlers.AccessChange {
        private final UserActionHandlers.SetRoles one;

        Handler(UserService u, UserAdministration a, Entitlements e, PackAccess p, ApprovalPolicy policy) {
            super(u, a, e, p, policy);
            this.one = new UserActionHandlers.SetRoles(u, a, e, p, policy);
        }

        @Override
        public String id() {
            return "identity.users.set-roles-many";
        }

        /** No one record: the subjects name every user. */
        @Override
        public String entity(Input in) {
            return null;
        }

        @Override
        public List<String> subjects(Input in) {
            List<Map<String, Object>> rs = in.records("changes");
            if (rs == null) {
                return List.of();
            }
            return rs.stream().map(Handler::name).distinct().toList();
        }

        static String name(Map<String, Object> r) {
            return String.valueOf(r.get("username")).strip().toLowerCase(Locale.ROOT);
        }

        static Set<String> roles(Map<String, Object> r) {
            return r.get("roles") instanceof List<?> l ? new LinkedHashSet<>(l.stream().map(String::valueOf).toList()) : Set.of();
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            List<Map<String, Object>> rs = in.records("changes");
            if (rs == null) {
                return;
            }
            if (rs.size() > UserService.MAX_BATCH) {
                out.add(Problem.of("changes", "at most " + UserService.MAX_BATCH + " users in one request"));
                return;
            }
            Set<String> seen = new HashSet<>();
            Set<String> leaving = new HashSet<>();
            Map<Integer, User> found = new LinkedHashMap<>();
            for (int i = 0; i < rs.size(); i++) {
                String at = "changes[" + i + "]";
                String n = name(rs.get(i));
                if (!seen.add(n)) {
                    out.add(Problem.of(at + ".username", "names " + n + " a second time"));
                    continue;
                }
                Optional<User> u = users.find(n);
                if (u.isEmpty()) {
                    out.add(Problem.of(at + ".username", "there is no user " + n));
                    continue;
                }
                one.roleProblems(at + ".roles", roles(rs.get(i)), out);
                found.put(i, u.get());
                if (u.get().roles().contains(UserService.ADMIN) && !roles(rs.get(i)).contains(UserService.ADMIN)) {
                    leaving.add(n);
                }
            }
            found.forEach((i, u) -> one.adminProblems(who, u, roles(rs.get(i)), "changes[" + i + "].roles", out, leaving));
        }

        @Override
        public String summary(Principal who, Input in) {
            List<Map<String, Object>> rs = in.records("changes");
            List<String> parts = new ArrayList<>();
            for (Map<String, Object> r : rs) {
                String n = name(r);
                Set<String> before = users.find(n).map(User::roles).orElse(Set.of());
                parts.add(n + ": " + UserActionHandlers.change("role", before, roles(r)));
            }
            return "Change the roles of " + rs.size() + (rs.size() == 1 ? " user" : " users") + ": " + String.join("; ", parts);
        }

        /** One atomic write through the one service: a refusal changes nothing; any other failure reaches the pipeline, which audits it. */
        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            List<Map<String, Object>> rs = in.records("changes");
            Map<String, Set<String>> batch = new LinkedHashMap<>();
            for (Map<String, Object> r : rs) {
                batch.put(name(r), roles(r));
            }
            try {
                List<User> written = administration.setRolesMany(who.user(), batch);
                return Outcome.done("Changed the roles of " + written.size() + (written.size() == 1 ? " user" : " users"));
            } catch (DrishtiException e) {
                return Outcome.refused(List.of(Problem.of("changes", e.getMessage() + "; nothing was changed")));
            }
        }
    }

    @Bean
    ActionHandler userSetRolesManyHandler(UserService u, UserAdministration a, Entitlements e, PackAccess p, @Qualifier(ApprovalPolicy.Beans.ACCESS_BEAN) ApprovalPolicy policy) {
        return new Handler(u, a, e, p, policy);
    }
}
