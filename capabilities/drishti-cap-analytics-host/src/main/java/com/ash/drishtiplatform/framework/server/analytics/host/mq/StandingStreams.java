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
package com.ash.drishtiplatform.framework.server.analytics.host.mq;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The open streams of standing queries: one per person's live channel, its subscriptions added and removed while it stays open
 * ({@code GET /api/v1/bi/mq/stream}, {@code POST /api/v1/bi/mq/stream/{stream}}). A stream belongs to the person who opened it with the rights
 * they had then (user and roles): nobody else can see or change it. It holds ids only; delivery is the standing queries' own. Thread-safe.
 */
public final class StandingStreams {

    /** One open stream: its id, who opened it and the subscriptions it carries. */
    public static final class Stream {
        private final String id;
        private final Principal owner;
        private final Set<String> ids = ConcurrentHashMap.newKeySet();

        Stream(String id, Principal owner, Collection<String> ids) {
            this.id = id;
            this.owner = owner;
            this.ids.addAll(ids);
        }

        public String id() {
            return id;
        }

        public Principal owner() {
            return owner;
        }

        /** The subscriptions it carries now, in a stable order. */
        public List<String> ids() {
            return ids.stream().sorted().toList();
        }

        public void add(Collection<String> more) {
            ids.addAll(more);
        }

        public void remove(Collection<String> less) {
            ids.removeAll(less);
        }
    }

    private final Map<String, Stream> open = new ConcurrentHashMap<>();

    /** Opens a stream of {@code p} carrying {@code ids}; its id names {@code node} on a cluster. */
    public Stream open(Principal p, Collection<String> ids, String node) {
        Stream s = new Stream(StandingId.stream(node), p, ids);
        open.put(s.id(), s);
        return s;
    }

    /** The caller's open stream of that id (empty when there is none, or it is another person's, or theirs with other roles). */
    public Optional<Stream> of(Principal p, String id) {
        Stream s = id == null ? null : open.get(id);
        return s != null && StandingQueries.sameRights(s.owner, p) ? Optional.of(s) : Optional.empty();
    }

    public void close(String id) {
        open.remove(id);
    }

    /** A subscription that ended (closed by its person, or refused) leaves every stream that carried it. */
    void forget(String subscription) {
        open.values().forEach(s -> s.ids.remove(subscription));
    }

    public int size() {
        return open.size();
    }
}
