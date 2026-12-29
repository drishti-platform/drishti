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
package com.ash.drishtiplatform.framework.server.enginehost;

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.ScanRequest;
import com.ash.drishtiplatform.framework.engine.source.RowPredicate;
import com.ash.drishtiplatform.framework.enginehost.RowRule;
import com.ash.drishtiplatform.framework.enginehost.ViewerAccess;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.api.engine.Filter;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * A caller as the engine host sees them: the server's one access model (Entitlements) asked for each kind an engine reads, never a second
 * set of rules. Made per request; never kept beyond the per-viewer session it keys.
 */
final class PrincipalAccess implements ViewerAccess {

    private final Principal principal;
    private final Entitlements entitlements;
    private final PackRegistry packs;
    private final Map<String, RowRule> rules = new java.util.concurrent.ConcurrentHashMap<>();
    /** Where the caller's node grants are read from; null: they see no node. */
    private final GrantEntries grantEntries;
        /** Row rules a module supplies for this one ask, by kind (rule text): they narrow the role's own rule, never widen it. */
    private final Map<String, String> moduleRows;

    PrincipalAccess(Principal principal, Entitlements entitlements, PackRegistry packs) {
        this(principal, entitlements, packs, Map.of());
    }

    /**
     * As above, with row rules a module supplies for this ask ({@code moduleRows}: kind to rule text, as a role's {@code rows:}). The
     * person's rule on the kind is the role's rule and the module's together (both must pass): the one access model, one more author.
     *
     * @throws IllegalArgumentException when a rule is not a row predicate
     */
    PrincipalAccess(Principal principal, Entitlements entitlements, PackRegistry packs, Map<String, String> moduleRows) {
        this(principal, entitlements, packs, moduleRows, null);
    }

    /** As above, with the settings the caller's node grants are read from ({@link #grants}; null: no node). */
    PrincipalAccess(Principal principal, Entitlements entitlements, PackRegistry packs, Map<String, String> moduleRows, GrantEntries grantEntries) {
        this.grantEntries = grantEntries;
        this.principal = principal;
        this.entitlements = entitlements;
        this.packs = packs;
        this.moduleRows = moduleRows == null ? Map.of() : Map.copyOf(moduleRows);
        this.moduleRows.forEach((k, t) -> RowPredicate.parse(t));          // refused here, in words, never half way through an ask
    }

    @Override
    public String actor() {
        return principal.user();
    }

    @Override
    public Set<String> roles() {
        return new HashSet<>(principal.roles());
    }

    @Override
    public boolean admin() {
        return entitlements.isAdmin(principal);
    }

    @Override
    public boolean mayOpen(String kind) {
        return entitlements.mayOpenKind(principal, kind);
    }

    @Override
    public boolean mayOpenPack(String pack) {
        return packs != null && packs.packs().stream().filter(p -> p.name().equals(pack)).map(Pack::kinds).flatMap(List::stream).anyMatch(this::mayOpen);
    }

    @Override
    public RowRule rows(String kind) {
        return rules.computeIfAbsent(kind, k -> {
            RowRule role = entitlements.rowRule(principal, k).<RowRule>map(Predicate::new).orElse(RowRule.ALL);
            String module = moduleRows.get(k);
            return module == null || module.isBlank() ? role : new Both(role, new Predicate(RowPredicate.parse(module)));
        });
    }

    /** Two rules that must both pass: the role's own and the module's. */
    static final class Both implements RowRule {

        private final RowRule a;
        private final RowRule b;

        Both(RowRule a, RowRule b) {
            this.a = a;
            this.b = b;
        }

        @Override
        public boolean all() {
            return a.all() && b.all();
        }

        @Override
        public Set<String> fields() {
            Set<String> out = new HashSet<>(a.fields());
            out.addAll(b.fields());
            return out;
        }

        @Override
        public boolean test(Function<String, Object> row) {
            return a.test(row) && b.test(row);
        }

        @Override
        public String text() {
            return a.all() ? b.text() : b.all() ? a.text() : "(" + a.text() + ") and (" + b.text() + ")";
        }

        @Override
        public Optional<Filter> asFilter() {
            if (a.all()) {
                return b.asFilter();
            }
            if (b.all()) {
                return a.asFilter();
            }
            Optional<Filter> fa = a.asFilter();
            Optional<Filter> fb = b.asFilter();
            return fa.isPresent() && fb.isPresent() ? Optional.of(new Filter.And(List.of(fa.get(), fb.get()))) : Optional.empty();
        }
    }

    /** The union of the caller's roles' entries under {@code from} (one rule: {@link NodeGrants#union}); every node with security off. */
    @Override
    public com.ash.drishtiplatform.api.engine.Visibility.Grants grants(com.ash.drishtiplatform.api.engine.host.EngineFile.GrantsFrom from) {
        if (grantEntries == null) {
            return com.ash.drishtiplatform.api.engine.Visibility.Grants.NONE;
        }
        if (!grantEntries.securityOn()) {
            return com.ash.drishtiplatform.api.engine.Visibility.Grants.ALL;
        }
        Map<String, Map<String, String>> entries = grantEntries.entries(from.from());
        return com.ash.drishtiplatform.framework.enginehost.NodeGrants.union(from, principal.roles(), entries::get);
    }

    @Override
    public boolean masked(String field) {
        return entitlements.masked(principal, field);
    }

    /** A role's row rule ({@link RowPredicate}) as the host evaluates it over a row's fields. */
    static final class Predicate implements RowRule {

        private final RowPredicate p;

        Predicate(RowPredicate p) {
            this.p = p;
        }

        @Override
        public boolean all() {
            return p.all();
        }

        @Override
        public Set<String> fields() {
            return p.fields();
        }

        @Override
        public boolean test(Function<String, Object> row) {
            Map<String, Object> m = new HashMap<>();
            for (String f : p.fields()) {
                Object v = row.apply(f);
                if (v != null) {
                    m.put(f, v);
                }
            }
            return p.test(DataNode.of(m));
        }

        @Override
        public String text() {
            return p.text();
        }

        /** A rule of one field compared with constants ({@code DESK in $user.desks}, {@code SOURCE_SYSTEM = 'ENDUR'}) is a filter; others are not. */
        @Override
        public Optional<com.ash.drishtiplatform.api.engine.Filter> asFilter() {
            if (p.all()) {
                return Optional.of(Filter.ALL);
            }
            if (p.fields().size() != 1 || p.pushdown().size() != 1) {
                return Optional.empty();
            }
            ScanRequest.Filter f = p.pushdown().get(0);
            if (f.op() == ScanRequest.Op.EQ && f.values().size() == 1) {
                return Optional.of(new Filter.Eq(f.path(), String.valueOf(f.values().get(0))));
            }
            if (f.op() == ScanRequest.Op.IN) {
                return Optional.of(new Filter.In(f.path(), new HashSet<>(f.values().stream().map(String::valueOf).toList())));
            }
            return Optional.empty();
        }
    }
}
