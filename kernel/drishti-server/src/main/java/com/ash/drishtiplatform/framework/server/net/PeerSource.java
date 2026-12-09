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

import com.ash.drishtiplatform.framework.common.Branding;
import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import com.ash.drishtiplatform.framework.net.security.NetHeaders;
import com.ash.drishtiplatform.framework.net.security.OnBehalfOf;
import com.ash.drishtiplatform.framework.net.transport.PeerHttp;
import com.ash.drishtiplatform.framework.server.http.AsOfResolver;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * One peer as a source (CLUSTER_GUIDE.md › Drishti*net: many servers, one Drishti, section 7, data forwarding): a read none of this node's sources answered is asked of the peer
 * ({@code GET /api/v1/net/fetch/{kind}/{id}}, signed, for the caller with a 30 s on-behalf-of token, the business date and "known at"
 * of the read), and the peer answers the raw document as that caller may see it (its masks applied). This node then renders it with its
 * own Sutra and applies its own masks again, so the page looks the same whichever node holds the data. Never registered with the
 * source registry: the router asks it only through its fallback, after the local sources.
 */
public final class PeerSource implements SourcePlugin {

    private final String nodeId;
    private final Supplier<String> url;
    private final NetService net;
    private final JsonCodec codec;
    private final ForwardLog log;
    private final PluginManifest manifest;

    PeerSource(String nodeId, Supplier<String> url, NetService net, JsonCodec codec, ForwardLog log) {
        this.nodeId = nodeId;
        this.url = url;
        this.net = net;
        this.codec = codec;
        this.log = log;
        this.manifest = new PluginManifest("net:" + nodeId, "1", Set.of(), new SourceCapabilities(true, false, false, true));
    }

    public String nodeId() {
        return nodeId;
    }

    @Override
    public PluginManifest manifest() {
        return manifest;
    }

    @Override
    public void start(SourceContext context) {
        // nothing to start: the peer is reached over signed HTTP
    }

    @Override
    public Optional<EntityDocument> fetch(EntityRef ref) throws Exception {
        return fetch(ref, AsOf.LATEST);
    }

    /** The headers of a call made for the current caller: the hop, the request id and the on-behalf-of token for this peer. */
    Map<String, String> forCaller(Principal p, String requestId) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put(NetHeaders.HOP, "1");
        h.put(NetHeaders.REQUEST, requestId);
        h.put(NetHeaders.ON_BEHALF_OF, OnBehalfOf.mint(net.key(), p.user(), p.roles(), p.embedApp(), net.nodeId(), requestId, nodeId));
        return h;
    }

    @Override
    public Optional<EntityDocument> fetch(EntityRef ref, AsOf asOf) throws Exception {
        NetCaller.Caller c = NetCaller.current().orElse(null);
        if (c == null || c.principal() == null) {
            return Optional.empty();                          // a background read acts for nobody: a peer is never asked for it
        }
        Map<String, String> headers = forCaller(c.principal(), c.requestId());
        if (asOf != null && !asOf.live() && asOf.businessDate() != null) {
            headers.put(AsOfResolver.HEADER, asOf.businessDate().toString());
        }
        if (asOf != null && asOf.knownAt() != null) {
            headers.put(AsOfResolver.KNOWN_AT_HEADER, asOf.knownAt().toString());
        }
        String path = "/api/v1/net/fetch/" + URLEncoder.encode(ref.kind(), StandardCharsets.UTF_8) + "/~?id=" + URLEncoder.encode(ref.id(), StandardCharsets.UTF_8);
        Duration timeout = net.config().routing().forwardTimeout();
        long t0 = System.nanoTime();
        PeerHttp.Answer a;
        try {
            a = net.http().send(url.get(), "GET", path, headers, null, timeout);
        } catch (IOException e) {
            log.record(nodeId, ref.kind(), "data", e instanceof java.net.http.HttpTimeoutException ? "timeout" : "failed", ms(t0), e.toString());
            throw e;
        }
        log.record(nodeId, ref.kind(), "data", ForwardLog.outcome(a.status()), ms(t0), ref.id());
        if (a.status() == 404) {
            return Optional.empty();
        }
        if (a.status() != 200) {
            throw new IOException("HTTP " + a.status() + " " + PeerHttp.brief(a.text()));
        }
        c.served().data(nodeId);
        return Optional.of(document(ref, net.http().json().readTree(a.body())));
    }

    /**
     * The entity over business dates from the peer in one call (DATA_ARCHITECTURE.md › History queries: an entity over time, section 12): {@code GET /api/v1/net/history/{kind}/~},
     * the dates asked, for the caller, as the peer may show them to that caller (masked there; this node masks again). The peer reads
     * only its own sources (one hop). A date the peer could not read comes back failed.
     */
    @Override
    public com.ash.drishtiplatform.api.HistoryRead history(com.ash.drishtiplatform.api.HistoryRequest r) throws Exception {
        NetCaller.Caller c = NetCaller.current().orElse(null);
        if (c == null || c.principal() == null) {
            return com.ash.drishtiplatform.api.HistoryRead.NONE;       // a background read acts for nobody: a peer is never asked for it
        }
        Map<String, String> headers = forCaller(c.principal(), c.requestId());
        if (r.knownAt() != null) {
            headers.put(AsOfResolver.KNOWN_AT_HEADER, r.knownAt().toString());
        }
        StringBuilder path = new StringBuilder("/api/v1/net/history/").append(URLEncoder.encode(r.ref().kind(), StandardCharsets.UTF_8))
                .append("/~?id=").append(URLEncoder.encode(r.ref().id(), StandardCharsets.UTF_8))
                .append("&from=").append(r.from()).append("&to=").append(r.to()).append("&lastDays=").append(r.lastDays());
        if (!r.dates().isEmpty()) {
            path.append("&dates=").append(String.join(",", r.dates().stream().map(LocalDate::toString).toList()));
        }
        if (!r.fields().isEmpty()) {
            path.append("&fields=").append(URLEncoder.encode(String.join(",", r.fields()), StandardCharsets.UTF_8));
        }
        Duration forward = net.config().routing().forwardTimeout();
        Duration timeout = r.budget().compareTo(forward) < 0 ? forward : r.budget();
        long t0 = System.nanoTime();
        PeerHttp.Answer a;
        try {
            a = net.http().send(url.get(), "GET", path.toString(), headers, null, timeout);
        } catch (IOException e) {
            log.record(nodeId, r.ref().kind(), "history", e instanceof java.net.http.HttpTimeoutException ? "timeout" : "failed", ms(t0), e.toString());
            throw e;
        }
        log.record(nodeId, r.ref().kind(), "history", ForwardLog.outcome(a.status()), ms(t0), r.ref().id());
        if (a.status() == 404) {
            return com.ash.drishtiplatform.api.HistoryRead.NONE;
        }
        if (a.status() != 200) {
            throw new IOException("HTTP " + a.status() + " " + PeerHttp.brief(a.text()));
        }
        JsonNode body = net.http().json().readTree(a.body());
        java.util.List<com.ash.drishtiplatform.api.HistoryDay> days = new java.util.ArrayList<>();
        for (JsonNode d : body.path("days")) {
            Integer versions = d.path("versions").isNumber() ? d.path("versions").asInt() : null;
            days.add(new com.ash.drishtiplatform.api.HistoryDay(LocalDate.parse(d.path("date").asText()), document(r.ref(), d), versions));
        }
        Map<LocalDate, String> failed = new LinkedHashMap<>();
        body.path("failed").fields().forEachRemaining(e -> failed.put(LocalDate.parse(e.getKey()), e.getValue().asText()));
        if (!days.isEmpty()) {
            c.served().data(nodeId);
        }
        return new com.ash.drishtiplatform.api.HistoryRead(days, Set.of(), failed);
    }

    /**
     * The live relay (CLUSTER_GUIDE.md › Drishti*net: many servers, one Drishti, section 8): one stream from the peer ({@code GET /api/v1/net/subscribe/{kind}/{id}}, server-sent events
     * of the entity's documents as the subscriber may see them there) feeding this node's topic, which every viewer here shares (per role set,
     * see the topic hub's partition). A stream that breaks is opened again after a second, with a fresh on-behalf-of token, until closed.
     */
    @Override
    public com.ash.drishtiplatform.api.Subscription subscribe(EntityRef ref, java.util.function.Consumer<EntityDocument> listener) {
        NetCaller.Caller c = NetCaller.current().orElse(null);
        if (c == null || c.principal() == null) {
            return com.ash.drishtiplatform.api.Subscription.NONE;
        }
        String path = "/api/v1/net/subscribe/" + URLEncoder.encode(ref.kind(), StandardCharsets.UTF_8) + "/~?id=" + URLEncoder.encode(ref.id(), StandardCharsets.UTF_8);
        return relay(path, ref.kind(), ref.id(), c.principal(), c.requestId(), body -> document(ref, body), listener);
    }

    /**
     * Every change of a kind this peer holds ({@code GET /api/v1/net/changes/{kind}}, its own records only, masked there for {@code p}): a
     * live table that spans the members follows each member so (docs/guides/USER_GUIDE.md, Drishti*net). Reopened as
     * {@link #subscribe} is.
     */
    public com.ash.drishtiplatform.api.Subscription subscribeKind(String kind, Principal p, java.util.function.Consumer<EntityDocument> listener) {
        String path = "/api/v1/net/changes/" + URLEncoder.encode(kind, StandardCharsets.UTF_8);
        return relay(path, kind, "*", p, "live-" + kind, body -> document(EntityRef.of(kind, body.path("id").asText()), body), listener);
    }

    private com.ash.drishtiplatform.api.Subscription relay(String path, String kind, String what, Principal p, String requestId,
            java.util.function.Function<JsonNode, EntityDocument> doc, java.util.function.Consumer<EntityDocument> listener) {
        java.util.concurrent.atomic.AtomicBoolean open = new java.util.concurrent.atomic.AtomicBoolean(true);
        java.util.concurrent.atomic.AtomicReference<InputStream> body = new java.util.concurrent.atomic.AtomicReference<>();
        EntityRef ref = EntityRef.of(kind, what);
        Thread relay = Thread.ofVirtual().name("drishti-net-relay-" + nodeId).start(() -> {
            while (open.get()) {
                long t0 = System.nanoTime();
                try {
                    var answer = net.http().open(url.get(), "GET", path, forCaller(p, requestId), null, Duration.ofSeconds(30));
                    if (answer.statusCode() != 200) {
                        answer.body().close();
                        log.record(nodeId, ref.kind(), "stream", ForwardLog.outcome(answer.statusCode()), ms(t0), ref.id());
                    } else {
                        log.record(nodeId, ref.kind(), "stream", "ok", ms(t0), ref.id());
                        body.set(answer.body());
                        read(answer.body(), doc, listener, open);
                    }
                } catch (IOException e) {
                    if (open.get()) {
                        log.record(nodeId, ref.kind(), "stream", "failed", ms(t0), e.toString());
                    }
                } catch (InterruptedException e) {
                    return;
                }
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
        return () -> {
            open.set(false);
            InputStream in = body.get();
            if (in != null) {
                try {
                    in.close();
                } catch (IOException e) {
                    // closing a stream the peer may have closed already
                }
            }
            relay.interrupt();
        };
    }

    private static final java.util.regex.Pattern DOC_EVENT = java.util.regex.Pattern.compile("^event:\\s*doc\\s*$");

    /** Reads {@code event: doc} events (one JSON document each) until the stream ends or is closed. */
    private void read(InputStream in, java.util.function.Function<JsonNode, EntityDocument> doc, java.util.function.Consumer<EntityDocument> listener,
            java.util.concurrent.atomic.AtomicBoolean open)
            throws IOException {
        try (var lines = new java.io.BufferedReader(new java.io.InputStreamReader(in, StandardCharsets.UTF_8))) {
            String event = null;
            StringBuilder data = new StringBuilder();
            String line;
            while (open.get() && (line = lines.readLine()) != null) {
                if (line.startsWith("event:")) {
                    event = DOC_EVENT.matcher(line).matches() ? "doc" : line.substring(6).trim();
                } else if (line.startsWith("data:")) {
                    data.append(line.substring(5).trim());
                } else if (line.isEmpty()) {
                    if ("doc".equals(event) && data.length() > 0) {
                        listener.accept(doc.apply(net.http().json().readTree(data.toString())));
                    }
                    event = null;
                    data.setLength(0);
                }
            }
        }
    }

    /** A document as a peer sends it: {@code {provenance, data, deleted}}. */
    private EntityDocument document(EntityRef ref, JsonNode body) {
        JsonNode pv = body.path("provenance");
        LocalDate date = pv.path("businessDate").isTextual() ? LocalDate.parse(pv.path("businessDate").asText()) : null;
        Instant fetched = pv.path("fetchedAt").isTextual() ? Instant.parse(pv.path("fetchedAt").asText()) : Instant.now();
        Provenance prov = new Provenance(pv.path("source").asText(""), pv.path("generation").asLong(0), fetched, pv.path("live").asBoolean(false), date);
        if (body.path("deleted").asBoolean(false)) {
            return EntityDocument.deleted(ref, prov);
        }
        return new EntityDocument(ref, codec.read(body.path("data").toString()), prov);
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000;
    }

    @Override
    public com.ash.drishtiplatform.api.engine.Health health() {
        return new com.ash.drishtiplatform.api.engine.Health(com.ash.drishtiplatform.api.engine.Health.State.UP, java.util.List.of(Branding.netName() + " peer " + nodeId), java.time.Instant.now());
    }
}
