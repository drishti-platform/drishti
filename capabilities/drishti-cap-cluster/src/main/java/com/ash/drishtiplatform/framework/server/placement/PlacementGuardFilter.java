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
package com.ash.drishtiplatform.framework.server.placement;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.module.runtime.placement.ModuleParts;
import com.ash.drishtiplatform.framework.server.net.NetCallFilter;
import com.ash.drishtiplatform.framework.server.net.NetCaller;
import com.ash.drishtiplatform.framework.server.net.PeerCalls;
import com.ash.drishtiplatform.framework.server.security.RequestPaths;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Optional;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The heavy-work guard (KERNEL_AND_MODULES.md section 4.11.3): a request for a module's part ({@code /api/v1/<prefix>/...}, the part by
 * its declared paths) runs on this node only when the part is placed here (a one-runner part: when this node owns it). Otherwise it is
 * forwarded, once, to a placed node that is up (the owner of a one-runner part), for the same person, asked with the caller's own
 * {@code Accept} and body type, and its answer passed back byte for byte with its content type and encoding (an Arrow stream stays one); with
 * no placed node up it is refused with {@code 503 DRS-1032}: unavailable, never run on an unplaced node. A request a peer forwarded that
 * this node is not placed for is refused the same way (one hop). Every answer says where the part ran ({@code X-Drishti-Placement}).
 * Today's in-process modules are placed on every node and pass untouched.
 */
public final class PlacementGuardFilter extends OncePerRequestFilter {

    /** The answer header naming the node that ran the request. */
    public static final String HEADER = "X-Drishti-Placement";
    private static final int MAX_BODY = 16 * 1024 * 1024;

    private final PlacementService placement;
    private final PeerCalls peers;

    public PlacementGuardFilter(PlacementService placement, PeerCalls peers) {
        this.placement = placement;
        this.peers = peers;
    }

    private Optional<Placed> module(HttpServletRequest req) {
        String path = RequestPaths.routed(req);
        return path.startsWith("/api/v1/") ? placed(placement, null, path) : Optional.empty();
    }

    /** A module's part that placement decides where it runs. */
    public record Placed(String module, String part) {
    }

    /**
     * The guard's rule for a path ({@code /api/v1/<prefix>/...}): the module's part that answers it, as the guard picks it; with no path,
     * {@code module}'s {@code api} part. Empty when the module runs in process (on every node) or placement does not know it.
     */
    public static Optional<Placed> placed(PlacementService placement, String module, String path) {
        if (path != null && path.startsWith("/api/v1/")) {
            String rest = path.substring("/api/v1/".length());
            String prefix = rest.contains("/") ? rest.substring(0, rest.indexOf('/')) : rest;
            return placement.byPrefix(prefix).filter(m -> !m.inProcess()).map(m -> new Placed(m.module(),
                    m.partFor(path.substring(("/api/v1/" + m.prefix()).length())).map(ModuleParts.Part::name).orElse("api")));
        }
        return placement.modules().stream().filter(m -> m.module().equals(module) && !m.inProcess()).findFirst()
                .map(m -> new Placed(m.module(), "api"));
    }

    /** The words of {@code 503 DRS-1032} when the part runs nowhere this node may send it. */
    public static String notHere(String module, String part, PlacementService.Route r, String self) {
        return r.node() == null ? r.reason() : module + "'s " + part + " is not placed on " + self + " (" + r.reason() + ")";
    }

    /** The words of {@code 503 DRS-1032} when the node it was sent to did not answer. */
    public static String unanswered(String module, String part, String node) {
        return module + "'s " + part + " is unavailable right now (" + node + " did not answer); try again later";
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return module(request).isEmpty();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        Placed m = module(req).orElse(null);
        if (m == null) {                                              // the module left between the two looks (a remove while the server runs)
            chain.doFilter(req, res);
            return;
        }
        String part = m.part();
        PlacementService.Route r = placement.route(m.module(), part);
        if (!r.here() && r.node() == null && module(req).isEmpty()) {     // it left between the looks (placement forgot a removed module)
            chain.doFilter(req, res);
            return;
        }
        if (r.here()) {
            res.setHeader(HEADER, placement.self());
            chain.doFilter(req, res);
            return;
        }
        boolean fromPeer = NetCaller.fromPeer() || req.getAttribute(NetCallFilter.PEER) != null;
        Principal p = req.getAttribute(Principal.ATTRIBUTE) instanceof Principal x ? x : null;
        if (r.node() == null || fromPeer || p == null || !peers.clustered()) {
            NetCallFilter.problem(res, 503, "DRS-1032", notHere(m.module(), part, r, placement.self()));
            return;
        }
        byte[] body = req.getInputStream().readNBytes(MAX_BODY + 1);
        if (body.length > MAX_BODY) {
            NetCallFilter.problem(res, 413, "DRS-5005", "a forwarded request is at most 16 MB");
            return;
        }
        String path = req.getRequestURI() + (req.getQueryString() == null ? "" : "?" + req.getQueryString());
        PeerCalls.Answer a = peers.forward(r.node(), req.getMethod(), path, body, req.getContentType(), req.getHeader("Accept"), p, Duration.ofSeconds(60));
        res.setHeader(HEADER, r.node());
        if (a.status() == 0) {
            NetCallFilter.problem(res, 503, "DRS-1032", unanswered(m.module(), part, r.node()));
            return;
        }
        a.writeTo(req.getMethod(), res);                       // byte for byte, its own content type and encoding, never read as text; a cut Arrow stream is 503 DRS-1032
    }
}
