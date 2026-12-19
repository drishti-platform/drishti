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
package com.ash.drishtiplatform.framework.server.live;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The write-back's caller mark ({@link DrishtiChangeSink#as}) as a scoped value (i12, Java 25): seen by the sink inside the write, gone after it,
 * never seen by another thread (a change accepted elsewhere is refused as not made through a signed-in request), and a nested write as
 * another person restores the outer person on leaving.
 */
@Tag("kernel")
class DrishtiChangeSinkScopeTest {

    private static Principal onVirtualThread() throws InterruptedException {
        AtomicReference<Principal> seen = new AtomicReference<>(new Principal("sentinel", List.of()));
        Thread.ofVirtual().start(() -> seen.set(DrishtiChangeSink.caller())).join();
        return seen.get();
    }

    @Test
    void theCallerIsSeenInsideGoneAfterNotInheritedAndRestoredAfterANestedWrite() throws Exception {
        Principal ann = new Principal("ann", List.of("trader"));
        Principal kim = new Principal("kim", List.of("trader"));
        assertThat(DrishtiChangeSink.caller()).isNull();
        AtomicReference<Principal> sibling = new AtomicReference<>();
        AtomicReference<Principal> handedOff = new AtomicReference<>();
        String done = DrishtiChangeSink.as(ann, () -> {
            assertThat(DrishtiChangeSink.caller()).isSameAs(ann);
            try {
                sibling.set(onVirtualThread());
                Thread.ofVirtual().start(() -> handedOff.set(DrishtiChangeSink.as(ann, DrishtiChangeSink::caller))).join();
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
            assertThat(DrishtiChangeSink.as(kim, DrishtiChangeSink::caller)).isSameAs(kim);
            assertThat(DrishtiChangeSink.caller()).as("the outer person after a nested write").isSameAs(ann);
            return "written";
        });
        assertThat(done).isEqualTo("written");
        assertThat(sibling.get()).as("a thread started inside the write is not the caller").isNull();
        assertThat(handedOff.get()).as("a hand-off that marks its own write").isSameAs(ann);
        assertThat(DrishtiChangeSink.caller()).as("gone after the write").isNull();
        assertThat(onVirtualThread()).isNull();
    }

    @Test
    void aWriteThatThrowsLeavesNoCallerBehind() {
        Principal ann = new Principal("ann", List.of("trader"));
        try {
            DrishtiChangeSink.as(ann, () -> {
                throw new IllegalStateException("refused");
            });
        } catch (IllegalStateException e) {
            assertThat(e).hasMessage("refused");
        }
        assertThat(DrishtiChangeSink.caller()).isNull();
    }
}
