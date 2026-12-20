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
package com.ash.drishtiplatform.framework.engine;

import com.ash.drishtiplatform.api.DataNode;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * Who a view is built for, passed with every call of the view pipeline and never kept anywhere shared (multi-user isolation: nothing
 * per person in a global, a cache key or a thread-local). The server makes one per request from the signed-in person.
 *
 * @param user the person's id, or null for a view built for nobody in particular (a warm-up, a tool): such a viewer reads no virtual table
 * @param roles the person's roles
 * @param attributes what a row rule may know of them ({@code user.name}, {@code user.roles}, {@code user.desk}, {@code user.desks},
 *     {@code user.email}), each a list
 * @param raw true when they hold the raw power (a column a table declares {@code masked} is then shown); without it such a column is
 *     masked, whatever the installation's own field masks are
 * @param redact their masks on a document (the identity when nothing is masked)
 * @param mayOpen the kinds they may open
 * @param mayView the records they may see under their row rules (kind and record; every record when none applies)
 * @param limits the kinds a row rule limits them to part of ({@code mayOpen} refuses them: KERNEL_AND_MODULES.md section 19.10)
 * @param refusal the host's answer to a Sutra's {@code requires: <permission>} (Rachana level 1.4, SPEC 2.11.15; {@link #denied}): null when they
 *     hold it, the words why not (the action is drawn disabled with them), or {@code ""} (left out); null hook: every permission held
 */
public record ViewerContext(String user, Set<String> roles, Map<String, List<Object>> attributes, boolean raw, UnaryOperator<DataNode> redact,
        Predicate<String> mayOpen, BiPredicate<String, DataNode> mayView, java.util.function.Function<String, String> refusal,
        com.ash.drishtiplatform.framework.engine.rachana.PageAsk ask, Predicate<String> limits) implements com.ash.drishtiplatform.rachana.bind.Masker {

    public ViewerContext(String user, Set<String> roles, Map<String, List<Object>> attributes, boolean raw, UnaryOperator<DataNode> redact,
            Predicate<String> mayOpen, BiPredicate<String, DataNode> mayView, java.util.function.Function<String, String> refusal) {
        this(user, roles, attributes, raw, redact, mayOpen, mayView, refusal, null, null);
    }

    public ViewerContext(String user, Set<String> roles, Map<String, List<Object>> attributes, boolean raw, UnaryOperator<DataNode> redact,
            Predicate<String> mayOpen, BiPredicate<String, DataNode> mayView) {
        this(user, roles, attributes, raw, redact, mayOpen, mayView, null);
    }

    public ViewerContext(String user, Set<String> roles, Map<String, List<Object>> attributes, boolean raw, UnaryOperator<DataNode> redact,
            Predicate<String> mayOpen) {
        this(user, roles, attributes, raw, redact, mayOpen, null);
    }

    /** Everything, unmasked, for nobody in particular: the pipeline's own reads (warm-ups, tests, tools). */
    public static final ViewerContext SYSTEM = new ViewerContext(null, Set.of(), Map.of(), true, UnaryOperator.identity(), k -> true);

    public ViewerContext {
        roles = roles == null ? Set.of() : Set.copyOf(roles);
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
        redact = redact == null ? UnaryOperator.identity() : redact;
        mayOpen = mayOpen == null ? k -> true : mayOpen;
        mayView = mayView == null ? (k, d) -> true : mayView;
        refusal = refusal == null ? permission -> null : refusal;
        ask = ask == null ? com.ash.drishtiplatform.framework.engine.rachana.PageAsk.NONE : ask;
        limits = limits == null ? k -> false : limits;
    }

    /** The same viewer, with the kinds a row rule limits them to part of: {@code mayOpen} refuses these, {@link #mayOpenKind} does not. */
    public ViewerContext limited(Predicate<String> kinds) {
        return new ViewerContext(user, roles, attributes, raw, redact, mayOpen, mayView, refusal, ask, kinds);
    }

    /** Whether they may open the kind, if only part of its records: for what applies their rule itself or decides by rules of its own. */
    public boolean mayOpenKind(String kind) {
        return mayOpen.test(kind) || limits.test(kind);
    }

    /** The same viewer for a request that asked {@code next} of the page (chrome, overlay, page arguments): the one hook every route passes it by. */
    public ViewerContext withAsk(com.ash.drishtiplatform.framework.engine.rachana.PageAsk next) {
        return new ViewerContext(user, roles, attributes, raw, redact, mayOpen, mayView, refusal, next, limits);
    }

    /** A viewer known only by their masks and kinds (no person): what callers that name no person pass. */
    public static ViewerContext of(UnaryOperator<DataNode> redact, Predicate<String> mayOpen) {
        return new ViewerContext(null, Set.of(), Map.of(), false, redact, mayOpen);
    }

    /** Rachana's mask hook: the caller's redaction of a document (the same object when nothing is masked). */
    @Override
    public com.ash.drishtiplatform.rachana.api.Node mask(com.ash.drishtiplatform.rachana.api.Node data) {
        return data == null ? null : redact.apply(DataNode.of(data));
    }

    /** Rachana's kind hook: whether the caller may open entities of {@code kind}. */
    @Override
    public boolean mayOpen(String kind) {
        return mayOpen.test(kind);
    }

    /**
     * Rachana's permission hook (level 1.4, SPEC 2.11.15): null when the viewer holds {@code permission}; the words why not; or {@code ""}
     * (no words: what needs it is left out). Drishti's answer comes from its roles ({@code Entitlements.viewer}).
     */
    @Override
    public String denied(String permission) {
        return permission == null || permission.isBlank() ? null : refusal.apply(permission);
    }

    /** Whether the viewer holds {@code permission} (a panel's {@code requires:}): the same answer as {@link #denied}, without words. */
    @Override
    public boolean permits(String permission) {
        return denied(permission) == null;
    }

    /** True when a person is named (a virtual table is read only for a named person: its rules are theirs). */
    public boolean named() {
        return user != null;
    }
}
