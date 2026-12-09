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
package com.ash.drishtiplatform.framework.server.switches;

import com.ash.drishtiplatform.framework.identity.SwitchLedger;
import com.ash.drishtiplatform.framework.net.member.Member;
import com.ash.drishtiplatform.framework.net.member.MemberState;
import com.ash.drishtiplatform.framework.net.member.MemberTable;
import com.ash.drishtiplatform.framework.net.transport.PeerHttp;
import com.ash.drishtiplatform.framework.server.net.NetService;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Spreads the switches ledger across Drishti*net (docs/guides/ADMIN_GUIDE.md, "Several servers"). The ledger's hash rides this node's member
 * entry in gossip; every {@link #LOOK_MS} this node compares it with each live peer's, and pulls the entries of a peer whose hash differs
 * ({@code GET /api/v1/net/switches}, signed) and merges them: the newer by (stamp, node) wins, written to this node's database before it
 * takes effect. Both sides of a difference pull, so a node that rejoins after missing changes, or one that changed something while it was
 * cut off, converges with the others within a gossip round or two (anti-entropy on join and rejoin). Without the cluster the ledger is
 * simply the node's own.
 */
public final class SwitchSync implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(SwitchSync.class);
    /** How often the peers' hashes are compared (cheap). */
    static final long LOOK_MS = 250;
    /** A peer that still differs after a pull is asked again no sooner than this. */
    static final long RETRY_MS = 1_000;

    private final NetService net;
    private final SwitchLedger ledger;
    private final Map<String, Long> pulledAt = new ConcurrentHashMap<>();
    private volatile Thread loop;
    private volatile boolean closed;

    public SwitchSync(NetService net, SwitchLedger ledger) {
        this.net = net;
        this.ledger = ledger;
        ledger.onChange(moved -> net.switchesHash(ledger.hash()));
        if (ledger.companion() != null) {
            ledger.companion().onChange(moved -> net.switchesHash(ledger.hash()));      // an Admin-edited document moved: the hash changes too
            ledger.companion().node(ledger::node);                                      // stamped with the node id the cluster knows this node by
        }
        net.switchesHash(ledger.hash());
        net.onChange(n -> ensureRunning());
        ensureRunning();
    }

    private void ensureRunning() {
        Thread t = loop;
        if (!closed && net.running() && (t == null || !t.isAlive())) {
            Thread next = Thread.ofVirtual().name("drishti-net-switches").unstarted(this::run);
            loop = next;
            next.start();
        }
    }

    private void run() {
        while (!closed && !Thread.currentThread().isInterrupted() && net.node().isPresent()) {
            try {
                round();
            } catch (RuntimeException e) {
                LOG.warn("net: switches round failed: {}", e.toString());
            }
            try {
                Thread.sleep(LOOK_MS);
            } catch (InterruptedException e) {
                return;
            }
        }
        loop = null;
    }

    /** One pass: pull from every live peer whose hash differs from this node's; the number of entries applied. */
    public int round() {
        NetService.Node n = net.node().orElse(null);
        if (n == null) {
            return 0;
        }
        net.switchesHash(ledger.hash());
        int applied = 0;
        long now = System.currentTimeMillis();
        for (MemberTable.Known k : n.table().others()) {
            Member m = k.member();
            if (m.state() != MemberState.ALIVE || m.protocol() != Member.PROTOCOL || m.switchesHash().isBlank()
                    || m.switchesHash().equals(ledger.hash()) || now - pulledAt.getOrDefault(m.nodeId(), 0L) < RETRY_MS) {
                continue;
            }
            pulledAt.put(m.nodeId(), now);
            Wire theirs = pull(m);
            if (theirs != null) {
                applied += apply(ledger, theirs, m.nodeId());
            }
        }
        pulledAt.keySet().removeIf(id -> n.table().known(id).isEmpty());
        return applied;
    }

    /**
     * Applies what a peer sent: the switches first, then the Admin-edited documents. A document may lean on a switch (a module's entitlement
     * rows are switches, its module-set document is a document), so the switches are in place before the document that needs them takes effect;
     * a node never has a module installed whose rows have not arrived yet (under {@code open} that module would be open to everyone). The number
     * of entries and documents applied.
     */
    static int apply(SwitchLedger ledger, Wire theirs, String from) {
        int applied = 0;
        List<SwitchLedger.Entry> got = ledger.merge(theirs.entries());
        if (!got.isEmpty()) {
            LOG.info("net: {} switch change(s) learned from {}: {}", got.size(), from,
                    got.stream().map(e -> e.scope() + " " + e.name() + (e.on() ? " on" : " off")).toList());
        }
        applied += got.size();
        if (ledger.companion() != null && !theirs.documents().isEmpty()) {
            applied += ledger.companion().merge(theirs.documents()).size();
        }
        return applied;
    }

    /** What a peer answers: its switches and its Admin-edited documents. */
    record Wire(List<SwitchLedger.Entry> entries, List<com.ash.drishtiplatform.framework.identity.OverrideStore.Doc> documents) {}

    private Wire pull(Member m) {
        try {
            PeerHttp.Answer a = net.http().control(m.url(), "GET", "/api/v1/net/switches", Map.of(), null, Duration.ofSeconds(3));
            if (a.status() != 200) {
                LOG.debug("net: switches of {} refused: HTTP {}", m.nodeId(), a.status());
                return null;
            }
            var body = net.http().json().readTree(a.body());
            return new Wire(fromWire(body), documentsFromWire(body));
        } catch (IOException e) {
            LOG.debug("net: switches of {} not read: {}", m.nodeId(), e.toString());
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    /** The ledger as a peer reads it: {@code {node, hash, entries: [...]}}, times as epoch milliseconds. */
    public static Map<String, Object> toWire(String node, SwitchLedger ledger) {
        List<Map<String, Object>> entries = new ArrayList<>();
        for (SwitchLedger.Entry e : ledger.entries()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("scope", e.scope());
            m.put("name", e.name());
            m.put("grantee", e.grantee());
            m.put("on", e.on());
            m.put("reason", e.reason());
            m.put("actor", e.actor());
            m.put("stamp", e.stamp());
            m.put("node", e.node());
            m.put("at", e.at() == null ? 0 : e.at().toEpochMilli());
            entries.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("node", node);
        out.put("hash", ledger.hash());
        out.put("entries", entries);
        List<Map<String, Object>> documents = new ArrayList<>();
        if (ledger.companion() != null) {
            for (com.ash.drishtiplatform.framework.identity.OverrideStore.Doc d : ledger.companion().entries()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("scope", d.scope());
                m.put("name", d.name());
                m.put("document", d.document());
                m.put("removed", d.removed());
                m.put("version", d.version());
                m.put("stamp", d.stamp());
                m.put("node", d.node());
                m.put("actor", d.actor());
                m.put("reason", d.reason());
                m.put("at", d.at() == null ? 0 : d.at().toEpochMilli());
                documents.add(m);
            }
        }
        out.put("overrides", documents);
        return out;
    }

    static List<com.ash.drishtiplatform.framework.identity.OverrideStore.Doc> documentsFromWire(JsonNode body) {
        List<com.ash.drishtiplatform.framework.identity.OverrideStore.Doc> out = new ArrayList<>();
        for (JsonNode e : body.path("overrides")) {
            long at = e.path("at").asLong(0);
            out.add(new com.ash.drishtiplatform.framework.identity.OverrideStore.Doc(e.path("scope").asText(null), e.path("name").asText(null), e.path("document").asText(""),
                    e.path("removed").asBoolean(false), e.path("version").asLong(0), e.path("stamp").asLong(0), e.path("node").asText(""),
                    e.path("actor").asText(""), e.path("reason").asText(""), at == 0 ? null : Instant.ofEpochMilli(at)));
        }
        return out;
    }

    static List<SwitchLedger.Entry> fromWire(JsonNode body) {
        List<SwitchLedger.Entry> out = new ArrayList<>();
        for (JsonNode e : body.path("entries")) {
            long at = e.path("at").asLong(0);
            out.add(new SwitchLedger.Entry(e.path("scope").asText(null), e.path("name").asText(null), e.path("grantee").asText("*"),
                    e.path("on").asBoolean(true), e.path("reason").asText(""), e.path("actor").asText(""), e.path("stamp").asLong(0),
                    e.path("node").asText(""), at == 0 ? null : Instant.ofEpochMilli(at)));
        }
        return out;
    }

    @Override
    public void close() {
        closed = true;
        Thread t = loop;
        if (t != null) {
            t.interrupt();
        }
    }
}
