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

import com.ash.drishtiplatform.framework.net.member.MemberState;
import com.ash.drishtiplatform.framework.net.security.NetHeaders;
import com.ash.drishtiplatform.framework.net.security.OnBehalfOf;
import com.ash.drishtiplatform.framework.net.transport.PeerHttp;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * One call to every other live member, once (2.9.7: a purge for the whole cluster, PO-6; a data-load announcement forwarded, PO-5).
 * Signed with the cluster key and carrying the hop header and an on-behalf-of token, as the shard and run calls do: the member runs it as
 * the same person, audits it in its own log, and, seeing the call came from a peer, never forwards it again (one hop). Members are called
 * in parallel on virtual threads; one that does not answer is reported, never retried here.
 */
public final class PeerCalls {

    /**
     * What one member answered: its id, the HTTP status (0: not reached), the body's bytes exactly as they came, and the headers it sent
     * (lower-case names). A forwarded answer is written back from these unchanged (data-transport design
     * forwarded byte for byte): an Arrow stream or a compressed body is never read as text.
     */
    public record Answer(String node, int status, byte[] bytes, Map<String, List<String>> headers) {

        public Answer {
            bytes = bytes == null ? new byte[0] : bytes;
            headers = headers == null ? Map.of() : headers;
        }

        /** An answer in words (a refusal, an error, a test's stand-in): UTF-8 text. */
        public Answer(String node, int status, String body) {
            this(node, status, body.getBytes(StandardCharsets.UTF_8), Map.of("content-type", List.of("text/plain;charset=UTF-8")));
        }

        /** A member's whole answer as it came (headers by lower-case name). */
        public static Answer of(String node, PeerHttp.Answer a) {
            return new Answer(node, a.status(), a.body(), a.headers());
        }

        /** A header the member sent (any case), or null. */
        public String header(String name) {
            for (Map.Entry<String, List<String>> e : headers.entrySet()) {
                if (e.getKey() != null && e.getKey().equalsIgnoreCase(name) && !e.getValue().isEmpty()) {
                    return e.getValue().get(0);
                }
            }
            return null;
        }

        public String contentType() {
            return header("Content-Type");
        }

        public String contentEncoding() {
            return header("Content-Encoding");
        }

        /** The body as text, for answers in words (JSON, a refusal); never for forwarding. */
        public String body() {
            return new String(bytes, StandardCharsets.UTF_8);
        }

        public Map<String, Object> toMap() {
            String body = body();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("node", node);
            m.put("status", status);
            m.put("answer", body.length() > 500 ? body.substring(0, 500) + "…" : body);
            return m;
        }

        /** Writes the answer back to a caller unchanged ({@link ForwardedAnswers}: status, the answer's headers, the bytes). */
        public void writeTo(String method, jakarta.servlet.http.HttpServletResponse res) throws java.io.IOException {
            ForwardedAnswers.write(res, method, status, headers, bytes);
        }
    }

    private final Supplier<NetService> net;

    public PeerCalls(Supplier<NetService> net) {
        this.net = net;
    }

    /** True while this server is a member of a running Drishti*net with others alive. */
    public boolean clustered() {
        NetService n = net.get();
        return n != null && n.running() && n.node().isPresent() && !n.nodeId().isEmpty();
    }

    /** The other members alive now. */
    public List<String> peers() {
        NetService n = net.get();
        if (!clustered()) {
            return List.of();
        }
        return n.node().map(x -> x.table().others().stream().filter(k -> k.member().state() == MemberState.ALIVE)
                .map(k -> k.member().nodeId()).toList()).orElse(List.of());
    }

    /** {@code method pathAndQuery} with {@code body} to every other live member for {@code p}; waits at most {@code timeout} for all. */
    public List<Answer> all(String method, String pathAndQuery, byte[] body, Principal p, Duration timeout) {
        NetService n = net.get();
        List<String> nodes = peers();
        List<CompletableFuture<Answer>> calls = new ArrayList<>();
        for (String node : nodes) {
            CompletableFuture<Answer> f = new CompletableFuture<>();
            Thread.ofVirtual().name("drishti-peer-call-" + node).start(() -> f.complete(one(n, node, method, pathAndQuery, body, p, timeout, JSON, JSON)));
            calls.add(f);
        }
        List<Answer> out = new ArrayList<>();
        for (int i = 0; i < calls.size(); i++) {
            try {
                out.add(calls.get(i).get(timeout.toMillis() + 1000, java.util.concurrent.TimeUnit.MILLISECONDS));
            } catch (Exception e) {
                out.add(new Answer(nodes.get(i), 0, "no answer: " + e));
            }
        }
        return out;
    }

    /** {@code method pathAndQuery} with {@code body} to one member for {@code p} (the pivot engine's partial states, a share of a view). */
    public Answer call(String node, String method, String pathAndQuery, byte[] body, Principal p, Duration timeout) {
        return one(net.get(), node, method, pathAndQuery, body, p, timeout, JSON, JSON);
    }

    /**
     * As {@link #call}, for a request forwarded whole: the body is labelled {@code contentType} and the answer asked as {@code accept}, the
     * caller's own headers (null: JSON), so the member answers what the caller asked for (an Arrow stream for {@code Accept: arrow}).
     */
    public Answer forward(String node, String method, String pathAndQuery, byte[] body, String contentType, String accept, Principal p, Duration timeout) {
        return one(net.get(), node, method, pathAndQuery, body, p, timeout, contentType == null ? JSON : contentType, accept == null ? JSON : accept);
    }

    private static final String JSON = "application/json";

    /** This member's id (blank when not a member). */
    public String self() {
        NetService n = net.get();
        return n == null ? "" : n.nodeId();
    }

    private static Answer one(NetService n, String node, String method, String pathAndQuery, byte[] body, Principal p, Duration timeout,
            String contentType, String accept) {
        try {
            String url = n.node().flatMap(x -> x.table().known(node)).map(k -> k.member().url()).orElseThrow();
            String request = NetCaller.current().map(NetCaller.Caller::requestId).orElseGet(() -> UUID.randomUUID().toString().substring(0, 13));
            Map<String, String> h = new LinkedHashMap<>();
            h.put(NetHeaders.HOP, "1");
            h.put(NetHeaders.REQUEST, request);
            h.put(NetHeaders.ON_BEHALF_OF, OnBehalfOf.mint(n.key(), p.user(), p.roles(), p.embedApp(), n.nodeId(), request, node));
            h.put("Content-Type", contentType);
            h.put("Accept", accept);
            return Answer.of(node, n.http().send(url, method, pathAndQuery, h, body, timeout));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Answer(node, 0, "interrupted");
        } catch (Exception e) {
            return new Answer(node, 0, String.valueOf(e.getMessage()));
        }
    }
}
