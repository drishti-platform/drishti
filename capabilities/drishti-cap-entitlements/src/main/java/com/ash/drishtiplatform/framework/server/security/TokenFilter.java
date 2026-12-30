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
package com.ash.drishtiplatform.framework.server.security;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.api.error.DrishtiException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Puts a {@link Principal} on every {@code /api/**} request. With security on, it requires a valid bearer
 * token and answers 401 problem+json otherwise; with security off, the caller is taken from
 * {@code X-Drishti-User} with every role.
 */
public final class TokenFilter extends OncePerRequestFilter {

    /** A verified personal token: who it stands for, its id for the audit trail and its scopes. */
    public record Grant(String tokenId, Principal principal, java.util.List<String> scopes, java.time.Instant expiresAt) {}

    /** Request attribute holding the {@link Grant} when the caller used a personal API token (absent for a session). */
    public static final String GRANT_ATTRIBUTE = "drishti.grant";

    private final SecurityProperties props;
    private final TokenVerifier verifier;
    private final TokenScopes scopes;
    /** Personal API tokens ({@code drk_…}): the grant they stand for, if any. */
    private final java.util.function.Function<String, java.util.Optional<Grant>> apiTokens;
    /** Whether the account behind a signed token still exists and is enabled (a token outlives a deleted or disabled user otherwise). */
    private final java.util.function.Predicate<Principal> account;
    /** Where a write (or a refused attempt) done with a personal token is recorded. */
    private final com.ash.drishtiplatform.framework.identity.AuditLog audit;
    /** Bearer kinds the filter does not know itself (the embed token), asked in order before its own. */
    private volatile java.util.List<BearerScheme> schemes = java.util.List.of();

    public TokenFilter(SecurityProperties props, TokenVerifier verifier) {
        this(props, verifier, t -> java.util.Optional.empty(), p -> true, null);
    }

    public TokenFilter(SecurityProperties props, TokenVerifier verifier, java.util.function.Function<String, java.util.Optional<Grant>> apiTokens,
            java.util.function.Predicate<Principal> account, com.ash.drishtiplatform.framework.identity.AuditLog audit) {
        this.account = account;
        this.props = props;
        this.verifier = verifier;
        this.apiTokens = apiTokens;
        this.scopes = new TokenScopes(props);
        this.audit = audit;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // the path that is served, not the raw request line (SEC-02): /api/v1;x/… and /api/%761/… are /api/v1/…
        String path = RequestPaths.routed(request);
        // what names the modules installed is told to a service identity or a signed-in session only: authenticated like an API call, so
        // the answer knows who asks ({@code /public/about} stays open for the server picker and answers without module ids when no
        // credential comes with it)
        if (path.startsWith("/public/modules/") || path.equals("/public/about") && (!props.enabled() || request.getHeader("Authorization") != null)) {
            return false;
        }
        // the exchange authenticates inside its own request; the key set is public
        return !path.startsWith("/api/v1/") || path.equals("/api/v1/embed/token") || path.equals("/api/v1/embed/jwks")
                || path.equals("/api/v1/version")      // the API's version: asked before any sign-in (the console's start-up handshake)
                || sandboxFrame(request.getMethod(), path);
    }

    /** The one path of the code sandbox's frame documents (GenUI L3 contract 4.4, addendum A2 Q3): a GET whose capability is its signed token. */
    static final java.util.regex.Pattern SANDBOX_FRAME = java.util.regex.Pattern.compile("/api/v1/genui/sandbox/frame/(?=.{3,1024}$)[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+");

    /**
     * Whether a request is a frame document request of the code sandbox: GET, exactly {@code /api/v1/genui/sandbox/frame/<token>}. It carries no
     * identity by design (the sandbox site has no session and the console edge forwards none); the route itself refuses one that carries a cookie or an
     * authorisation header, and serves nothing without a good, unused, unexpired token. No other path is let through.
     */
    static boolean sandboxFrame(String method, String path) {
        return "GET".equals(method) && SANDBOX_FRAME.matcher(path).matches();
    }

    /** Switches on other bearer kinds (the embed token of Drishti Elements); without them a bearer that is not a session or personal token is refused as before. */
    public TokenFilter withSchemes(java.util.List<BearerScheme> list) {
        this.schemes = java.util.List.copyOf(list);
        return this;
    }

    /**
     * Request attribute set by Drishti*net's call filter on a call whose cluster credential it verified: the calling node's id.
     * Such a call carries no bearer token; it runs as the user of its on-behalf-of token, or as the node itself (no roles).
     */
    public static final String NET_PEER_ATTRIBUTE = "drishti.net.peer";

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        if (req.getAttribute(NET_PEER_ATTRIBUTE) instanceof String peer) {
            if (!(req.getAttribute(Principal.ATTRIBUTE) instanceof Principal carried)) {
                req.setAttribute(Principal.ATTRIBUTE, new Principal("node:" + peer, java.util.List.of()));
            } else if (props.enabled() && !account.test(carried)) {
                // the user is carried, not trusted blindly: with registered-users-only the account must exist and be enabled here too
                res.setStatus(401);
                res.setContentType("application/problem+json");
                res.getWriter().write("{\"title\":\"unauthenticated\",\"status\":401,\"code\":\"DRS-5051\",\"detail\":\"the user of this forwarded call does not exist or is disabled on this node\"}");
                return;
            }
            chain.doFilter(req, res);
            return;
        }
        if (!props.enabled()) {
            req.setAttribute(Principal.ATTRIBUTE, Principal.anonymous(req.getHeader("X-Drishti-User")));
            chain.doFilter(req, res);
            return;
        }
        String auth = req.getHeader("Authorization");
        try {
            if (auth == null || !auth.startsWith("Bearer ")) {
                throw new DrishtiException(com.ash.drishtiplatform.api.error.ErrorCode.UNAUTHENTICATED, "missing bearer token");
            }
            String bearer = auth.substring(7).trim();
            for (BearerScheme scheme : schemes) {
                if (scheme.claims(bearer)) {
                    schemeCall(scheme, bearer, req, res, chain);
                    return;
                }
            }
            if (com.ash.drishtiplatform.framework.identity.ApiTokenStore.looksLikeToken(bearer)) {
                // a personal API token: it acts as its user, and only within the scopes it was given
                Grant g = apiTokens.apply(bearer).orElseThrow(() -> new DrishtiException(
                        com.ash.drishtiplatform.api.error.ErrorCode.UNAUTHENTICATED, "API token unknown, revoked or expired"));
                String method = req.getMethod();
                String path = RequestPaths.routed(req);
                TokenScopes.Verdict v = scopes.check(g.scopes(), method, path);
                if (v != TokenScopes.Verdict.ALLOWED) {
                    record(g, "token-denied", method, path, 403);
                    if (v == TokenScopes.Verdict.NEEDS_SCOPE && scopes.scopedRead(method, path)) {      // a read a scope opens: without it the thing is simply not there
                        res.setStatus(404);
                        res.setContentType("application/problem+json");
                        res.getWriter().write("{\"title\":\"not found\",\"status\":404,\"code\":\"DRS-404\",\"detail\":\"not found\"}");
                        return;
                    }
                    String detail = scopes.refusal(v, method, path);
                    res.setStatus(403);
                    res.setContentType("application/problem+json");
                    res.getWriter().write("{\"title\":\"forbidden\",\"status\":403,\"code\":\"DRS-5002\",\"detail\":\"" + detail + "\"}");
                    return;
                }
                req.setAttribute(Principal.ATTRIBUTE, g.principal());
                req.setAttribute(GRANT_ATTRIBUTE, g);
                boolean write = !scopes.reads(method, path);
                try {
                    chain.doFilter(req, res);
                } finally {
                    if (write) {
                        record(g, "token-write", method, path, res.getStatus());
                    }
                }
                return;
            }
            Principal signed = verifier.verify(bearer);
            if (!account.test(signed)) {
                throw new DrishtiException(com.ash.drishtiplatform.api.error.ErrorCode.UNAUTHENTICATED, "the account of this token does not exist or is disabled");
            }
            req.setAttribute(Principal.ATTRIBUTE, signed);
        } catch (DrishtiException e) {
            res.setStatus(401);
            res.setContentType("application/problem+json");
            res.getWriter().write("{\"title\":\"unauthenticated\",\"status\":401,\"code\":\"" + e.errorCode().code()
                    + "\",\"detail\":\"" + e.getMessage().replace("\"", "'") + "\"}");
            return;
        }
        chain.doFilter(req, res);
    }

    /** A bearer another scheme claims (the embed token): every check of {@link BearerScheme#admit}, on every call. */
    private void schemeCall(BearerScheme scheme, String bearer, HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        BearerScheme.Admitted a;
        try {
            a = scheme.admit(bearer, req.getHeader("Origin"), req.getMethod(), RequestPaths.routed(req));
        } catch (BearerScheme.Refusal e) {
            res.setStatus(e.status());
            res.setContentType("application/problem+json");
            if (e.retryAfterSeconds() > 0) {
                res.setHeader("Retry-After", Long.toString(e.retryAfterSeconds()));
            }
            res.getWriter().write("{\"title\":\"" + e.title() + "\",\"status\":" + e.status() + ",\"code\":\"" + e.code()
                    + "\",\"detail\":\"" + e.getMessage().replace("\"", "'") + "\"}");
            return;
        }
        req.setAttribute(Principal.ATTRIBUTE, a.principal());
        if (!a.attribute().isEmpty()) {
            req.setAttribute(a.attribute(), a.grant());
        }
        chain.doFilter(req, res);
    }

    private void record(Grant g, String action, String method, String path, int status) {
        if (audit == null) {
            return;
        }
        try {
            audit.record(g.principal().user(), action, path, "token " + g.tokenId() + " " + method + " " + path + " -> " + status);
        } catch (RuntimeException e) {
            logger.warn("could not audit a token write: " + e.getMessage());
        }
    }
}
