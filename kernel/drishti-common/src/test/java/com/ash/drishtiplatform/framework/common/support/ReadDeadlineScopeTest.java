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
package com.ash.drishtiplatform.framework.common.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * {@link ReadDeadline} as a scoped value (i12, Java 25): the deadline is seen by the read inside {@link ReadDeadline#within}, is gone after
 * it, is not seen by a thread started inside it unless that thread binds its own (as the engine's read thread does), and a nested read
 * restores the outer deadline on leaving.
 */
@Tag("kernel")
class ReadDeadlineScopeTest {

    private static Optional<ReadDeadline> onVirtualThread() throws InterruptedException {
        AtomicReference<Optional<ReadDeadline>> seen = new AtomicReference<>();
        Thread.ofVirtual().start(() -> seen.set(ReadDeadline.current())).join();
        return seen.get();
    }

    @Test
    void visibleInsideGoneAfterNotInheritedAndRestoredAfterANestedRead() throws Exception {
        assertThat(ReadDeadline.current()).as("no deadline before").isEmpty();
        long far = System.nanoTime() + 60_000_000_000L;
        AtomicReference<Optional<ReadDeadline>> sibling = new AtomicReference<>();
        AtomicReference<Optional<ReadDeadline>> handedOff = new AtomicReference<>();
        ReadDeadline outer = ReadDeadline.within(far, () -> false, () -> {
            ReadDeadline d = ReadDeadline.current().orElseThrow();
            assertThat(d.abandoned()).isFalse();
            try {
                sibling.set(onVirtualThread());
                // the hand-off the engine makes (SourceRouter): the read thread binds its own deadline
                Thread.ofVirtual().start(() -> handedOff.set(ReadDeadline.within(far, () -> true, ReadDeadline::current))).join();
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
            ReadDeadline inner = ReadDeadline.within(System.nanoTime() - 1, null, () -> ReadDeadline.current().orElseThrow());
            assertThat(inner).isNotSameAs(d);
            assertThat(inner.abandoned()).as("the nested deadline has passed").isTrue();
            assertThat(ReadDeadline.current()).as("the outer deadline after the nested read").containsSame(d);
            return d;
        });
        assertThat(outer.remainingNanos()).isPositive();
        assertThat(sibling.get()).as("a thread started inside does not inherit the deadline").isEmpty();
        assertThat(handedOff.get()).as("a hand-off that binds its own sees it").isPresent();
        assertThat(handedOff.get().orElseThrow().abandoned()).as("the hand-off's own 'gone'").isTrue();
        assertThat(ReadDeadline.current()).as("gone after").isEmpty();
        assertThat(onVirtualThread()).isEmpty();
    }

    @Test
    void aBodyThatThrowsLeavesNoDeadlineBehind() {
        try {
            ReadDeadline.within(System.nanoTime() + 1_000_000_000L, null, () -> {
                throw new IllegalStateException("read failed");
            });
        } catch (IllegalStateException e) {
            assertThat(e).hasMessage("read failed");
        }
        assertThat(ReadDeadline.current()).isEmpty();
    }
}
