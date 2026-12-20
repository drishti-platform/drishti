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
package com.ash.drishtiplatform.framework.server.analytics.host.query;

import java.util.function.Supplier;

/**
 * What the work on this thread is (wave B, docs/architecture/ARCHITECTURE.md §28 sections 6.3 and 6.7): its work class (who waits for whom), and the budget of the
 * question that asked (rows read, milliseconds: {@code options.budget}). Set around a model query, a standing query's maintenance, a refresh; read by the
 * engine's admission, its cost estimate and its time limit. A thread's own context, never shared between requests.
 */
public final class QueryContext {

    /** Who waits for whom: an interactive question before a standing query's maintenance before background work. */
    public enum WorkClass {
        INTERACTIVE, STANDING, BACKGROUND
    }

    /** The context of one piece of work. */
    public record Ctx(WorkClass workClass, Long budgetRows, Long budgetMillis, java.time.Duration admissionWait) {
        public static final Ctx INTERACTIVE = new Ctx(WorkClass.INTERACTIVE, null, null);

        /** A context that waits for a place as long as the query settings say ({@code drishti.analytics.query.admission}). */
        public Ctx(WorkClass workClass, Long budgetRows, Long budgetMillis) {
            this(workClass, budgetRows, budgetMillis, null);
        }
    }

    /** Bound for the extent of {@link #with} (a scoped value, Java 25): never left behind on a pooled thread, restored on leaving a nested scope. */
    private static final ScopedValue<Ctx> CURRENT = ScopedValue.newInstance();

    private QueryContext() {}

    /** The context of this thread (interactive when nobody set one). */
    public static Ctx current() {
        Ctx c = CURRENT.isBound() ? CURRENT.get() : null;
        return c == null ? Ctx.INTERACTIVE : c;
    }

    /**
     * Runs {@code work} in {@code ctx}, restoring the context before it. The context is this thread's only: work handed to another thread
     * binds its own ({@code with} on that thread), as before.
     */
    public static <T> T with(Ctx ctx, Supplier<T> work) {
        return ScopedValue.where(CURRENT, ctx).call(work::get);
    }
}
