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
package com.ash.drishtiplatform.framework.server.net;

import com.ash.drishtiplatform.framework.net.member.Member;
import com.ash.drishtiplatform.framework.net.member.MemberState;
import com.ash.drishtiplatform.framework.net.security.NetHeaders;
import com.ash.drishtiplatform.framework.net.security.OnBehalfOf;
import com.ash.drishtiplatform.framework.net.transport.PeerHttp;
import com.ash.drishtiplatform.framework.server.shard.ShardDirectory;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * BI runs on a Drishti*net cluster (docs/architecture/ARCHITECTURE.md §28 › BI runs: every BI query as a bounded, visible job (built in 2.6.7), section 13): {@link ShardDirectory} over the members that are alive, so a heavy run executes
 * on its model's owning node; calls to another node for one person (signed, the hop header, an on-behalf-of token: the owner computes it as that person,
 * with that person's row rules and masks). The lease loop, which renews this node's runs and adopts the runs of a dead node whose lease lapsed, is
 * {@code analytics.host.runs.RunLeases}. Members are called at the address they advertise, which is never a loopback one.
 */
public final class RunCluster {

    private final NetService net;

    public RunCluster(NetService net) {
        this.net = net;
    }

    /** True while this node is a member of a running cluster. */
    public boolean on() {
        return net.running() && net.node().isPresent() && !net.nodeId().isEmpty();
    }

    public String self() {
        return net.nodeId();
    }

    /** Whether a node is alive now (this node always is; suspect, dead and left ones are not). */
    public boolean alive(String node) {
        if (node == null) {
            return false;
        }
        if (node.equals(self())) {
            return true;
        }
        return net.node().flatMap(n -> n.table().known(node)).map(k -> k.member().state() == MemberState.ALIVE).orElse(false);
    }

    /** The other members that are alive, in a stable order. */
    public List<String> peers() {
        return net.node().map(n -> n.table().alive().stream().map(Member::nodeId).toList()).orElse(List.of());
    }

    /** The directory of model owners over the members known now (rendezvous hashing; a member not alive owns nothing). */
    public ShardDirectory directory() {
        List<String> all = new ArrayList<>();
        all.add(self());
        net.node().ifPresent(n -> n.table().others().forEach(k -> all.add(k.member().nodeId())));
        return new ShardDirectory(self(), all, this::alive);
    }

    /** The node that owns a model's heavy runs now. */
    public String owner(String modelKey) {
        return on() ? directory().owner(modelKey) : self();
    }

    private Optional<String> url(String node) {
        return net.node().flatMap(n -> n.table().known(node)).map(k -> k.member().url());
    }

    private Map<String, String> headers(String node, Principal p, String accept) {
        return headers(node, p, "application/json", accept);
    }

    private Map<String, String> headers(String node, Principal p, String contentType, String accept) {
        String request = NetCaller.current().map(NetCaller.Caller::requestId).orElseGet(() -> UUID.randomUUID().toString().substring(0, 13));
        Map<String, String> h = new LinkedHashMap<>();
        h.put(NetHeaders.HOP, "1");
        h.put(NetHeaders.REQUEST, request);
        h.put(NetHeaders.ON_BEHALF_OF, OnBehalfOf.mint(net.key(), p.user(), p.roles(), p.embedApp(), self(), request, node));
        h.put("Content-Type", contentType == null ? "application/json" : contentType);
        h.put("Accept", accept == null ? "application/json" : accept);
        return h;
    }

    /** One call to {@code node} for {@code p}, read whole; IOException when the node cannot be reached. */
    public PeerHttp.Answer call(String node, String method, String pathAndQuery, byte[] body, Principal p, Duration timeout) throws IOException {
        return call(node, method, pathAndQuery, body, null, null, p, timeout);
    }

    /**
     * As above for a request forwarded whole: the body labelled {@code contentType} and the answer asked as {@code accept}, the caller's own
     * headers (null: JSON), so the run's node answers what the caller asked for (an Arrow result for {@code Accept: arrow}).
     */
    public PeerHttp.Answer call(String node, String method, String pathAndQuery, byte[] body, String contentType, String accept, Principal p,
            Duration timeout) throws IOException {
        String base = url(node).orElseThrow(() -> new IOException("node " + node + " is not a known member"));
        try {
            return net.http().send(base, method, pathAndQuery, headers(node, p, contentType, accept), body, timeout);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted while calling " + node, e);
        }
    }

    /** A stream from {@code node} for {@code p} (the runs' events); the caller closes it. */
    public HttpResponse<InputStream> stream(String node, String pathAndQuery, Principal p) throws IOException {
        String base = url(node).orElseThrow(() -> new IOException("node " + node + " is not a known member"));
        try {
            return net.http().open(base, "GET", pathAndQuery, headers(node, p, "text/event-stream"), null, Duration.ofDays(1));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted while calling " + node, e);
        }
    }

    /** The forwarding timeout of the cluster (routing.forward-timeout), at least 10 s for a run's calls. */
    public Duration timeout() {
        Duration t = net.config().routing().forwardTimeout();
        return t.compareTo(Duration.ofSeconds(10)) < 0 ? Duration.ofSeconds(10) : t;
    }
}
