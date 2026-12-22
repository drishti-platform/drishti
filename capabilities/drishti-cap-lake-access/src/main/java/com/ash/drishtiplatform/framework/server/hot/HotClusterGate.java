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

import com.ash.drishtiplatform.framework.net.member.MemberState;
import com.ash.drishtiplatform.framework.server.net.NetService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * When a Drishti*net member may build its warm-up window: a target that splits its dates among the members (one builder per date,
 * {@link com.ash.drishtiplatform.framework.common.support.HotBuildsAhead}) can only say which dates are its own once the member knows the cluster.
 * The gate holds the start-up warm-up until the node has joined and its list of members (alive and routable, itself included) has stayed the same
 * for {@code drishti.hot.warmup.cluster-settle}, with every member it expected when it joined (its seeds, the members saved before a restart)
 * among them, or until the longest wait (12 settle times, at least 2 minutes) has passed; after that, each time the list changes and settles again (a member joined or left), the window
 * is rolled again, so the dates of a member that left are built by the member they now fall to. A server that is no member starts at once.
 * The timer calls {@link #tick()}; nothing here waits.
 */
final class HotClusterGate {

    /** What the gate reads of Drishti*net. */
    interface Members {
        /**
         * Null while the node is to join and has not; an empty list when it is no member; else the sorted ids of the members alive and routable,
         * itself first.
         */
        List<String> now();

        /** True when every member the node expected when it joined (its seeds, the members saved before a restart) is alive and routable. */
        default boolean expectedHere() {
            return true;
        }
    }

    /** What one look found. */
    enum Event { NONE, FIRST, CHANGED }

    private final Members members;
    private final Duration settle;
    private final Duration most;
    private final Clock clock;
    private final Instant made;
    private List<String> last;
    private Instant since;
    private List<String> settled;
    private boolean started;

    /** @param settle how long the list stays the same; zero: at the first look that has a list (or none: no member) */
    HotClusterGate(Members members, Duration settle, Clock clock) {
        this.members = members;
        this.settle = settle.isNegative() ? Duration.ZERO : settle;
        this.most = this.settle.multipliedBy(12).compareTo(Duration.ofMinutes(2)) > 0 ? this.settle.multipliedBy(12) : Duration.ofMinutes(2);
        this.clock = clock;
        this.made = clock.instant();
    }

    /** The members of a Drishti*net node: none while the cluster is off or this server is not a member. */
    static Members of(Supplier<NetService> net) {
        return new Members() {
            @Override
            public List<String> now() {
                NetService n = net.get();
                if (n == null || !n.config().enabled()) {
                    return List.of();
                }
                if (n.awaitingJoin()) {
                    return null;
                }
                return n.node().map(node -> {
                    List<String> out = new ArrayList<>();
                    alive(node).map(m -> m.nodeId()).sorted().forEach(out::add);
                    out.addFirst(node.table().self().nodeId());
                    return List.copyOf(out);
                }).orElse(List.of());
            }

            @Override
            public boolean expectedHere() {
                NetService n = net.get();
                return n == null || n.node().map(node -> alive(node).map(m -> m.url()).toList().containsAll(node.expected())).orElse(true);
            }
        };
    }

    private static java.util.stream.Stream<com.ash.drishtiplatform.framework.net.member.Member> alive(NetService.Node node) {
        return node.table().others().stream().map(k -> k.member()).filter(m -> m.state() == MemberState.ALIVE && m.routable());
    }

    /** True when the server is no member now: the warm-up starts at once and nothing is watched. */
    boolean alone() {
        List<String> m = members.now();
        return m != null && m.isEmpty();
    }

    /** One look: {@link Event#FIRST} once, when the warm-up may start; {@link Event#CHANGED} each time the members changed and settled again. */
    synchronized Event tick() {
        Instant now = clock.instant();
        List<String> m = members.now();
        if (m == null) {
            if (!started && !now.isBefore(made.plus(most))) {
                started = true;                                          // never joined in time: built as a node alone would
                return Event.FIRST;
            }
            return Event.NONE;
        }
        if (!m.equals(last)) {
            last = m;
            since = now;
        }
        boolean stable = m.isEmpty() || !now.isBefore(since.plus(settle));
        if (!started) {
            stable &= m.isEmpty() || members.expectedHere();             // a member that joined with seeds or saved members waits for them (or the longest wait)
            if (stable || !now.isBefore(made.plus(most))) {
                started = true;
                settled = m;
                return Event.FIRST;
            }
            return Event.NONE;
        }
        if (stable && !m.equals(settled)) {
            settled = m;
            return Event.CHANGED;
        }
        return Event.NONE;
    }

    /** The members the last settled look found (empty before the first). */
    synchronized List<String> settled() {
        return settled == null ? List.of() : settled;
    }
}
