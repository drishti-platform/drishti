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
package com.ash.drishtiplatform.framework.server.hot;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.server.hot.HotClusterGate.Event;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The warm-up of a Drishti*net member waits until it has joined and its members have settled; a change of members rolls the windows again. */
@Tag("kernel")
class HotClusterGateTest {

    /** A clock the test moves. */
    static final class Moving extends Clock {
        Instant now = Instant.parse("2026-12-21T12:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }

        void add(long seconds) {
            now = now.plusSeconds(seconds);
        }
    }

    private List<String> members;

    @Test
    void aServerThatIsNoMemberStartsAtOnce() {
        members = List.of();
        HotClusterGate gate = new HotClusterGate(() -> members, Duration.ofSeconds(10), new Moving());
        assertThat(gate.alone()).isTrue();
        assertThat(gate.tick()).isEqualTo(Event.FIRST);
        assertThat(gate.tick()).isEqualTo(Event.NONE);
    }

    @Test
    void aMemberStartsOnceJoinedAndItsMembersStayedTheSameForTheSettleTime() {
        Moving clock = new Moving();
        members = null;                                                  // to join, not joined yet
        HotClusterGate gate = new HotClusterGate(() -> members, Duration.ofSeconds(10), clock);
        assertThat(gate.alone()).isFalse();
        assertThat(gate.tick()).isEqualTo(Event.NONE);
        clock.add(5);
        members = List.of("b");                                          // joined, alone so far
        assertThat(gate.tick()).isEqualTo(Event.NONE);
        clock.add(1);
        members = List.of("b", "a");                                     // learned a peer: the settle time starts again
        assertThat(gate.tick()).isEqualTo(Event.NONE);
        clock.add(9);
        assertThat(gate.tick()).isEqualTo(Event.NONE);
        clock.add(1);
        assertThat(gate.tick()).isEqualTo(Event.FIRST);
        assertThat(gate.settled()).containsExactly("b", "a");
        clock.add(30);
        assertThat(gate.tick()).isEqualTo(Event.NONE);
    }

    @Test
    void aMemberThatLeftRollsTheWindowsAgainOnceTheMembersSettle() {
        Moving clock = new Moving();
        members = List.of("a", "b", "c");
        HotClusterGate gate = new HotClusterGate(() -> members, Duration.ofSeconds(10), clock);
        gate.tick();
        clock.add(10);
        assertThat(gate.tick()).isEqualTo(Event.FIRST);
        members = List.of("a", "c");                                     // b left
        assertThat(gate.tick()).isEqualTo(Event.NONE);
        clock.add(10);
        assertThat(gate.tick()).isEqualTo(Event.CHANGED);
        assertThat(gate.settled()).containsExactly("a", "c");
        clock.add(10);
        assertThat(gate.tick()).isEqualTo(Event.NONE);
        members = List.of("a", "b", "c");                                // b is back
        gate.tick();
        clock.add(10);
        assertThat(gate.tick()).isEqualTo(Event.CHANGED);
    }

    @Test
    void aChangeThatComesBackBeforeItSettledRollsNothing() {
        Moving clock = new Moving();
        members = List.of("a", "b");
        HotClusterGate gate = new HotClusterGate(() -> members, Duration.ofSeconds(10), clock);
        gate.tick();
        clock.add(10);
        assertThat(gate.tick()).isEqualTo(Event.FIRST);
        members = List.of("a");
        gate.tick();
        clock.add(3);
        members = List.of("a", "b");
        gate.tick();
        clock.add(20);
        assertThat(gate.tick()).isEqualTo(Event.NONE);
    }

    @Test
    void aMemberWaitsForTheMembersItExpectedBeforeTheWarmUp() {
        Moving clock = new Moving();
        members = List.of("main");                                       // restarted: its saved members b and c not back yet
        boolean[] here = {false};
        HotClusterGate gate = new HotClusterGate(new HotClusterGate.Members() {
            @Override
            public List<String> now() {
                return members;
            }

            @Override
            public boolean expectedHere() {
                return here[0];
            }
        }, Duration.ofSeconds(10), clock);
        gate.tick();
        clock.add(30);
        assertThat(gate.tick()).as("alone for longer than the settle time, but b and c expected").isEqualTo(Event.NONE);
        members = List.of("main", "b", "c");
        here[0] = true;
        assertThat(gate.tick()).isEqualTo(Event.NONE);
        clock.add(10);
        assertThat(gate.tick()).isEqualTo(Event.FIRST);
        assertThat(gate.settled()).containsExactly("main", "b", "c");
    }

    @Test
    void aMemberWhoseExpectedPeersNeverComeStartsAfterTheLongestWait() {
        Moving clock = new Moving();
        members = List.of("main");
        HotClusterGate gate = new HotClusterGate(new HotClusterGate.Members() {
            @Override
            public List<String> now() {
                return members;
            }

            @Override
            public boolean expectedHere() {
                return false;
            }
        }, Duration.ofSeconds(10), clock);
        gate.tick();
        clock.add(119);
        assertThat(gate.tick()).isEqualTo(Event.NONE);
        clock.add(1);
        assertThat(gate.tick()).isEqualTo(Event.FIRST);
    }

    @Test
    void aMemberThatNeverJoinsStartsAfterTheLongestWait() {
        Moving clock = new Moving();
        members = null;
        HotClusterGate gate = new HotClusterGate(() -> members, Duration.ofSeconds(10), clock);
        clock.add(119);
        assertThat(gate.tick()).isEqualTo(Event.NONE);
        clock.add(1);
        assertThat(gate.tick()).isEqualTo(Event.FIRST);
    }

    @Test
    void noSettleTimeStartsAtTheFirstListOfMembers() {
        Moving clock = new Moving();
        members = List.of("a", "b");
        HotClusterGate gate = new HotClusterGate(() -> members, Duration.ZERO, clock);
        assertThat(gate.tick()).isEqualTo(Event.FIRST);
    }
}
