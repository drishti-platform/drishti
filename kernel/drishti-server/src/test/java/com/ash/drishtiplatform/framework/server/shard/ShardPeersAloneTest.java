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
package com.ash.drishtiplatform.framework.server.shard;

import static com.ash.drishtiplatform.framework.net.member.MemberState.ALIVE;
import static com.ash.drishtiplatform.framework.net.member.MemberState.DEAD;
import static com.ash.drishtiplatform.framework.net.member.MemberState.LEFT;
import static com.ash.drishtiplatform.framework.net.member.MemberState.SUSPECT;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Who counts as another member when a node drains before its stop: every member known, reachable or not, and the ones its configuration expects. */
@Tag("kernel")
class ShardPeersAloneTest {

    @Test
    void aNodeWithNoOtherMemberIsAlone() {
        assertThat(new ShardPeers("var-shards", () -> null, () -> null).alone()).as("no cluster service").isTrue();
        assertThat(ShardPeers.alone(false, Optional.empty(), List.of())).as("the cluster is off").isTrue();
        assertThat(ShardPeers.alone(true, Optional.of(false), List.of())).as("on, with nobody to join").isTrue();
        assertThat(ShardPeers.alone(true, Optional.of(false), List.of(LEFT))).as("the other one left on purpose").isTrue();
    }

    @Test
    void aMemberAwayOrStillStartingKeepsTheWait() {
        for (var s : List.of(ALIVE, SUSPECT, DEAD)) {
            assertThat(ShardPeers.alone(true, Optional.of(false), List.of(LEFT, s))).as("a " + s.wire() + " member is known").isFalse();
        }
        assertThat(ShardPeers.alone(true, Optional.of(true), List.of())).as("seeds that have not joined yet").isFalse();
        assertThat(ShardPeers.alone(true, Optional.empty(), List.of())).as("this node has not joined yet").isFalse();
    }
}
