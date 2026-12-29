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
package com.ash.drishtiplatform.framework.plugin.lake;

import com.ash.drishtiplatform.api.BulkRequest;
import com.ash.drishtiplatform.api.Handover;
import com.ash.drishtiplatform.api.HandoverTickets;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.util.Optional;

/**
 * The plugin's hand-over (i12 S7): a mapped file for a worker the host launched, a Flight ticket for everyone else. A ticket is bound to
 * the caller and to the request (the Flight request it stands for), is redeemed once and expires ({@link HandoverTickets}); the data is
 * then read through the Flight forms as the caller, so masks, entitlements, limits and admission are the Flight server's.
 * Settings (system properties): {@code drishti.source.handover.flight} (the Flight endpoint, e.g. grpc://host:port; empty = no Flight
 * hand-over), {@code drishti.source.handover.mapped} (true to give a mapped file to host-launched workers; default false),
 * {@code drishti.source.handover.ttl-seconds} (60).
 */
final class LakeHandover {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final LakeSourcePlugin p;
    private final HandoverTickets tickets;

    LakeHandover(LakeSourcePlugin p) {
        this(p, HandoverTickets.shared());
    }

    LakeHandover(LakeSourcePlugin p, HandoverTickets tickets) {
        this.p = p;
        this.tickets = tickets;
    }

    Optional<Handover> handover(BulkRequest r, String caller) {
        if (caller == null || caller.isBlank() || r.asOf() == null) {
            return Optional.empty();
        }
        if (Boolean.parseBoolean(System.getProperty("drishti.source.handover.mapped", "false")) && tickets.isHostLaunched(caller)
                && r.asOf().knownAt() == null) {
            Optional<com.ash.drishtiplatform.api.HotFile> m = p.lakeHot.mappedFile(r);
            if (m.isPresent()) {
                com.ash.drishtiplatform.api.HotFile f = m.get();
                String t = tickets.issue(caller, "mapped:" + r.kind(), f.release());
                return Optional.of(new Handover(Handover.Kind.MAPPED_FILE, f.file().toUri(), t, f.rows(), f.stamp()));
            }
        }
        String endpoint = System.getProperty("drishti.source.handover.flight", "").trim();
        if (endpoint.isEmpty()) {
            return Optional.empty();
        }
        ObjectNode q = JSON.createObjectNode().put("kind", r.kind());
        if (r.asOf().businessDate() != null) {
            q.put("on", r.asOf().businessDate().toString());
        }
        if (r.asOf().knownAt() != null) {
            q.put("known_at", r.asOf().knownAt().toString());
        }
        var cols = q.putArray("columns");
        r.columns().forEach(cols::add);
        if (!r.vectorColumns().isEmpty()) {
            q.put("vectors", r.vectorColumns().get(0));
        }
        return Optional.of(new Handover(Handover.Kind.FLIGHT, URI.create(endpoint), tickets.issue(caller, q.toString(), null), -1, null));
    }
}
