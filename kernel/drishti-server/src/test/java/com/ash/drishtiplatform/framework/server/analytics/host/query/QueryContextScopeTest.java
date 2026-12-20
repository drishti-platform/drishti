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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * {@link QueryContext} as a scoped value (i12, Java 25): the context is seen by the work inside {@link QueryContext#with}, is interactive again
 * after it, is not seen by a thread started inside it unless that thread binds its own (as a refresh or a run does), and a nested context
 * restores the outer one on leaving.
 */
@Tag("kernel")
class QueryContextScopeTest {

    private static QueryContext.Ctx onVirtualThread() throws InterruptedException {
        AtomicReference<QueryContext.Ctx> seen = new AtomicReference<>();
        Thread.ofVirtual().start(() -> seen.set(QueryContext.current())).join();
        return seen.get();
    }

    @Test
    void theContextIsSeenInsideGoneAfterNotInheritedAndRestoredAfterANestedOne() throws Exception {
        QueryContext.Ctx standing = new QueryContext.Ctx(QueryContext.WorkClass.STANDING, 10L, 20L);
        QueryContext.Ctx background = new QueryContext.Ctx(QueryContext.WorkClass.BACKGROUND, null, null);
        assertThat(QueryContext.current()).isSameAs(QueryContext.Ctx.INTERACTIVE);
        AtomicReference<QueryContext.Ctx> sibling = new AtomicReference<>();
        AtomicReference<QueryContext.Ctx> handedOff = new AtomicReference<>();
        String done = QueryContext.with(standing, () -> {
            assertThat(QueryContext.current()).isSameAs(standing);
            try {
                sibling.set(onVirtualThread());
                Thread.ofVirtual().start(() -> handedOff.set(QueryContext.with(background, QueryContext::current))).join();
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
            assertThat(QueryContext.with(background, QueryContext::current)).isSameAs(background);
            assertThat(QueryContext.current()).as("the outer context after a nested one").isSameAs(standing);
            return "ran";
        });
        assertThat(done).isEqualTo("ran");
        assertThat(sibling.get()).as("a thread started inside is interactive").isSameAs(QueryContext.Ctx.INTERACTIVE);
        assertThat(handedOff.get()).as("a hand-off that binds its own context").isSameAs(background);
        assertThat(QueryContext.current()).as("interactive after").isSameAs(QueryContext.Ctx.INTERACTIVE);
        assertThat(onVirtualThread()).isSameAs(QueryContext.Ctx.INTERACTIVE);
    }

    @Test
    void workThatThrowsLeavesNoContextBehind() {
        try {
            QueryContext.with(new QueryContext.Ctx(QueryContext.WorkClass.BACKGROUND, null, null), () -> {
                throw new IllegalStateException("query failed");
            });
        } catch (IllegalStateException e) {
            assertThat(e).hasMessage("query failed");
        }
        assertThat(QueryContext.current()).isSameAs(QueryContext.Ctx.INTERACTIVE);
    }
}
