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
package com.ash.drishtiplatform.framework.server.enginehost;

import com.ash.drishtiplatform.framework.enginehost.EngineHost;
import com.ash.drishtiplatform.framework.enginehost.HostedEngine;
import com.ash.drishtiplatform.framework.enginehost.InputBinder;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.engines.EngineRegistry;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.api.engine.Answer;
import com.ash.drishtiplatform.api.engine.Descriptor;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.EngineStats;
import com.ash.drishtiplatform.api.engine.Health;
import com.ash.drishtiplatform.api.engine.RequestClass;
import com.ash.drishtiplatform.api.engine.host.EngineLib;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The hosted engines' API (engine specification 10.4, 7.4 to 7.6; docs/architecture/LIFECYCLE.md section 8). One generic endpoint family
 * reads the descriptor at run time; nothing is generated or written per engine (EN-22).
 *
 * <ul>
 *   <li>{@code GET /api/v1/engines}: the engines the caller may open; {@code GET /api/v1/engines/platform}: what this server provides.</li>
 *   <li>{@code GET /api/v1/engines/{id}}: its descriptor as a caller needs it; {@code /health}, {@code /stats}: from the health board.</li>
 *   <li>{@code POST /api/v1/engines/{id}/output} ({@code {outputs, params, snapshot}}) and {@code GET /api/v1/engines/{id}/outputs/{output}}
 *       (parameters as query parameters, {@code snapshot.<dimension>} for the snapshot): an answer, as the caller.</li>
 *   <li>{@code GET /api/v1/engines/{id}/outputs/{output}/live?since=}: a live output's rows or its changes by key and version.</li>
 *   <li>Administrators: {@code GET /api/v1/admin/engines/host} (the folder, the JARs, the licence, every engine's state, binding and words);
 *       {@code GET|POST /api/v1/admin/engines/{id}/lifecycle[/{init,start,suspend,resume,shutdown}]}; {@code /template}; {@code /asks/{name}}.</li>
 * </ul>
 *
 * Errors answer {@code {code, kind, detail}}: refused 400 (a transition the state does not allow 409), not permitted 403, a limit 429,
 * unavailable 503, cancelled or timed out 504, failed 500.
 */
@RestController
public class EngineHostController {

    private final EngineHost host;
    private final Entitlements entitlements;
    private final PackRegistry packs;
    private final EngineRegistry registry;

    private final GrantEntries grantEntries;

    public EngineHostController(EngineHost host, Entitlements entitlements, PackRegistry packs, EngineRegistry registry, GrantEntries grantEntries) {
        this.grantEntries = grantEntries;
        this.host = host;
        this.entitlements = entitlements;
        this.packs = packs;
        this.registry = registry;
    }

    /** A request's body: the outputs, the parameters, the snapshot's dimensions. */
    public record OutputBody(List<String> outputs, Map<String, Object> params, Map<String, String> snapshot) {}

    private PrincipalAccess viewer(Principal p) {
        return new PrincipalAccess(p, entitlements, packs, Map.of(), grantEntries);
    }

    @GetMapping("/api/v1/engines")
    public Map<String, Object> list(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("platform", host.platform());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (HostedEngine h : host.engines()) {
            Descriptor d = h.descriptor();
            if (d == null || h.file() == null) {
                continue;
            }
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("id", h.id());
            r.put("title", d.title());
            r.put("version", d.version());
            r.put("state", h.state());
            r.put("health", board(host, h).state().name());
            r.put("outputs", new ArrayList<>(d.outputs().keySet()));
            rows.add(r);
        }
        m.put("engines", rows);
        return m;
    }

    @GetMapping("/api/v1/engines/platform")
    public Map<String, Object> platform() {
        Map<String, Object> m = new LinkedHashMap<>();
        var pr = host.settings().provided();
        m.put("provides", host.platform());
        m.put("api", pr.api());
        m.put("tools", pr.tools());
        m.put("lake", pr.lake());
        m.put("rachana", pr.rachana());
        m.put("math", pr.math());
        // org.bytedeco (JavaCPP, the OpenBLAS preset, the natives of Drishti Math) is provided to engines too, one copy per JVM (engine SPEC 17.1): what the server bound
        com.ash.drishtiplatform.framework.compute.linalg.Blas.Status blas = com.ash.drishtiplatform.framework.compute.linalg.Blas.status();
        Map<String, Object> nat = new LinkedHashMap<>();
        nat.put("provided", "org.bytedeco.* (JavaCPP, OpenBLAS), parent-first, one copy per JVM");
        nat.put("openblas", blas.isNative() ? blas.version() : null);
        nat.put("linearAlgebra", blas.summary());
        m.put("native", nat);
        return m;
    }

    @GetMapping("/api/v1/engines/{id}")
    public ResponseEntity<Map<String, Object>> describe(@PathVariable String id, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return answer(() -> {
            HostedEngine h = host.require(id);
            Descriptor d = h.descriptor();
            if (d == null) {
                throw new EngineException("ENG-5030", EngineException.Kind.UNAVAILABLE, h.words());
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", d.id());
            m.put("version", d.version());
            m.put("title", d.title());
            m.put("about", d.about());
            m.put("publisher", d.publisher() == null ? null : d.publisher().name());
            m.put("snapshot", d.snapshot().stream().map(x -> Map.of("name", x.name(), "type", x.type())).toList());
            Map<String, Object> outputs = new LinkedHashMap<>();
            d.outputs().forEach((name, o) -> {
                Map<String, Object> om = new LinkedHashMap<>();
                om.put("title", o.title());
                om.put("table", "engine." + d.id() + "." + name);
                om.put("params", o.params());
                om.put("key", o.key());
                om.put("columns", o.columns().stream().map(c -> {
                    Map<String, Object> cm = new LinkedHashMap<>();
                    cm.put("name", c.name());
                    cm.put("type", c.type());
                    cm.put("measure", c.measure());
                    cm.put("label", c.label());
                    return cm;
                }).toList());
                outputs.put(name, om);
            });
            m.put("outputs", outputs);
            m.put("state", h.state());
            return m;
        });
    }

    @GetMapping("/api/v1/engines/{id}/health")
    public ResponseEntity<Map<String, Object>> health(@PathVariable String id) {
        return answer(() -> health(host, host.require(id)));
    }

    @GetMapping("/api/v1/engines/{id}/stats")
    public ResponseEntity<Map<String, Object>> stats(@PathVariable String id) {
        return answer(() -> stats(host.require(id)));
    }

    @PostMapping("/api/v1/engines/{id}/output")
    public ResponseEntity<Map<String, Object>> output(@PathVariable String id, @RequestBody OutputBody body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return answer(() -> ask(id, new HostedEngine.Ask(body.outputs(), body.params(), body.snapshot(), RequestClass.INTERACTIVE, false), p));
    }

    @GetMapping("/api/v1/engines/{id}/outputs/{output}")
    public ResponseEntity<Map<String, Object>> output(@PathVariable String id, @PathVariable String output, @RequestParam Map<String, String> query,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        Map<String, Object> params = new TreeMap<>();
        Map<String, String> snapshot = new TreeMap<>();
        query.forEach((k, v) -> {
            if (k.startsWith("snapshot.")) {
                snapshot.put(k.substring(9), v);
            } else {
                params.put(k, v);
            }
        });
        return answer(() -> ask(id, new HostedEngine.Ask(List.of(output), params, snapshot, RequestClass.INTERACTIVE, false), p));
    }

    @GetMapping("/api/v1/engines/{id}/outputs/{output}/live")
    public ResponseEntity<Map<String, Object>> live(@PathVariable String id, @PathVariable String output, @RequestParam(defaultValue = "-1") long since,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return answer(() -> {
            HostedEngine h = host.require(id);
            PrincipalAccess v = viewer(p);
            h.admitDirect(v, List.of(output));
            h.mayAsk(v, List.of(output));
            if (!v.admin() && h.binding().inputs().values().stream().flatMap(b -> b.kinds().stream()).anyMatch(k -> !v.mayOpen(k) || !v.rows(k).all())) {
                // a live output is computed as its named ask's identity: a caller with row rules on its inputs asks the output instead
                throw new EngineException("ENG-4003", EngineException.Kind.NOT_PERMITTED, p.user() + " reads " + id + " under row rules; ask "
                        + "/api/v1/engines/" + id + "/outputs/" + output + " for the rows they may see");
            }
            return host.outputs().live(id, output, since).orElseThrow(() -> new EngineException("ENG-5033", EngineException.Kind.UNAVAILABLE,
                    id + "." + output + " is not live here, or no named ask has answered it yet"));
        });
    }

    private Map<String, Object> ask(String id, HostedEngine.Ask ask, Principal p) throws EngineException {
        HostedEngine h = host.require(id);
        PrincipalAccess v = viewer(p);
        h.admitDirect(v, ask.outputs());
        try (AutoCloseable counted = registry.known(id) ? registry.enter(id) : () -> { }) {
            Answer a = h.ask(ask, v);
            return com.ash.drishtiplatform.framework.enginehost.AnswerShapes.plain(a);
        } catch (EngineException | RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new EngineException("ENG-9000", EngineException.Kind.FAILED, id + " failed: " + e.getMessage(), Map.of(), e);
        }
    }

    // ------------------------------------------------------------------------------------------------------------- administrators

    @GetMapping("/api/v1/admin/engines/host")
    public Map<String, Object> hostView(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("platform", host.platform());
        m.put("folder", host.settings().libPathsText());
        m.put("trust", host.settings().trust().name().toLowerCase(java.util.Locale.ROOT));
        var l = host.licence();
        if (l != null) {
            m.put("licence", Map.of("source", l.source(), "customer", l.customer(), "products", l.products(), "limits", l.limits(),
                    "problem", l.problem() == null ? "" : l.problem()));
        }
        m.put("jars", host.jars().stream().map(j -> Map.of("file", j.file(), "kind", j.kind(), "sha384", j.sha384() == null ? "" : j.sha384(), "engines", j.engines(),
                "publishers", j.publishers(), "certificate", j.certificate(), "notes", j.notes())).toList());
        m.put("engines", host.engines().stream().map(x -> card(host, x)).toList());
        m.put("packs", host.packNotes());
        return m;
    }

    /** One engine as Admin -> Engines shows it: state and words, version and JAR, binding (each input's tables and rule), sessions, triggers waiting. */
    public static Map<String, Object> card(EngineHost host, HostedEngine h) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("id", h.id());
        Descriptor d = h.descriptor();
        r.put("title", d == null ? h.id() : d.title());
        r.put("version", d == null ? "" : d.version());
        r.put("product", d == null ? "" : d.product());
        EngineLib.Entry e = h.entry();
        r.put("jar", e.jar() == null ? "" : e.jar().path().getFileName().toString());
        r.put("kind", e.jar() == null ? "" : e.jar().kind());
        r.put("state", h.state());
        r.put("lifecycle", h.lifecycle().name());
        r.put("words", h.words() == null ? "" : h.words());
        r.put("code", h.code() == null ? "" : h.code());
        r.put("since", h.since());
        r.put("isolation", h.isolation());
        r.put("health", health(host, h));
        List<Map<String, Object>> inputs = new ArrayList<>();
        for (InputBinder.Bound b : h.binding().inputs().values()) {
            Map<String, Object> im = new LinkedHashMap<>();
            im.put("input", b.input());
            im.put("contract", b.contract());
            im.put("tables", b.kinds());
            im.put("rule", b.rule());
            im.put("how", b.how());
            inputs.add(im);
        }
        r.put("inputs", inputs);
        r.put("sessions", h.sessionsOpen());
        List<Map<String, Object>> states = new ArrayList<>();                 // each session opening (with the engine's stage), ready or stale
        for (com.ash.drishtiplatform.api.engine.host.Sessions.State st : h.sessionStates()) {
            Map<String, Object> sm = new LinkedHashMap<>();
            sm.put("snapshot", st.key().snapshot().text());
            sm.put("state", st.state());
            sm.put("stage", st.stage() == null ? "" : st.stage());
            sm.put("since", st.since().toString());
            states.add(sm);
        }
        r.put("sessionStates", states);
        r.put("preparing", h.preparingNow());                                 // a prepare ask running: the date, since when, the stage
        r.put("memoryBytes", h.memoryBytes());
        r.put("budget", h.budgetView());                                      // its slice of the engines pool: floor, ceiling, borrowed, yields (S2)
        r.put("pinnedBytes", h.pinnedBytes());                                // switched off mid-call: mapped until the call ends (review D1, owner Q1)
        r.put("pinnedCalls", h.pinnedCalls());
        r.put("stuckStarts", h.stuckStarts());                                // lifecycle calls past their bound whose threads still run (review D2)
        List<String> stuckRequests = h.stuckRequests();                         // MK-2: requests that did not stop after cancel and interrupt (read-only)
        r.put("stuckRequests", stuckRequests.size());
        r.put("stuckWords", stuckRequests);
        r.put("waiting", h.waiting());
        r.put("kept", h.keptCard());                                          // its kept images, their files on disk and its builds (V1)
        r.put("problems", h.problems().stream().map(Object::toString).toList());
        return r;
    }

    @GetMapping("/api/v1/admin/engines/{id}/lifecycle")
    public ResponseEntity<Map<String, Object>> lifecycle(@PathVariable String id, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return answer(() -> card(host, host.require(id)));
    }

    @PostMapping("/api/v1/admin/engines/{id}/lifecycle/{action}")
    public ResponseEntity<Map<String, Object>> transition(@PathVariable String id, @PathVariable String action,
            @RequestParam(required = false) String reason, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return answer(() -> {
            host.transition(id, action, p.user(), reason);
            return card(host, host.require(id));
        });
    }

    @GetMapping(value = "/api/v1/admin/engines/{id}/template", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> template(@PathVariable String id, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        try {
            return ResponseEntity.ok(host.template(id));
        } catch (EngineException e) {
            return ResponseEntity.status(status(e)).contentType(MediaType.TEXT_PLAIN).body(e.code() + " " + e.getMessage());
        }
    }

    @PostMapping("/api/v1/admin/engines/{id}/asks/{name}")
    public ResponseEntity<Map<String, Object>> runAsk(@PathVariable String id, @PathVariable String name, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return answer(() -> com.ash.drishtiplatform.framework.enginehost.AnswerShapes.plain(host.require(id).runAsk(name, RequestClass.BATCH)));
    }

    // ------------------------------------------------------------------------------------------------------------- shapes

    /** The engine's verdict in the one JSON form ({@code status}, {@code reasons}, {@code checkedAt}), its older {@code state} beside it for one release. */
    static Map<String, Object> health(EngineHost host, HostedEngine h) {
        Map<String, Object> m = com.ash.drishtiplatform.api.lifecycle.HealthView.withState(board(host, h));
        m.put("lifecycle", h.lifecycle().name());
        return m;
    }

    /** The engine host's last poll of {@code h} (bounded, one call in flight): never the engine's own check on a request. */
    static Health board(EngineHost host, HostedEngine h) {
        return host.report().engines().stream().filter(e -> e.engineId().equals(h.id())).findFirst().map(com.ash.drishtiplatform.api.engine.host.HealthBoard.Entry::health)
                .orElse(Health.of(h.lifecycle(), java.time.Instant.now()));
    }

    static Map<String, Object> stats(HostedEngine h) {
        EngineStats s = h.stats();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("sinceStart", s.sinceStart());
        m.put("recent", s.recent());
        m.put("sessionsOpen", s.sessionsOpen());
        m.put("queueDepth", s.queueDepth());
        m.put("lastActivity", s.lastActivity() == null ? null : s.lastActivity().toString());
        m.put("takenAt", s.takenAt().toString());
        m.put("host", Map.of("refusedBeforeEngine", h.refusedByHost(), "rowsDelivered", h.rowsDelivered(), "sessionsOpen", h.sessionsOpen(),
                "memoryBytes", h.memoryBytes(), "pinnedBytes", h.pinnedBytes(), "pinnedCalls", h.pinnedCalls()));
        return m;
    }

    @FunctionalInterface
    private interface Call {
        Map<String, Object> run() throws EngineException;
    }

    private static ResponseEntity<Map<String, Object>> answer(Call call) {
        try {
            return ResponseEntity.ok(call.run());
        } catch (EngineException e) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("code", e.code());
            body.put("kind", e.kind().name());
            body.put("detail", e.getMessage());
            body.put("retry", e.retry());
            return ResponseEntity.status(status(e)).body(body);
        }
    }

    /** ENG-5025 (a snapshot being prepared, 7.2 rule 5) as the server's preparing answer: its title, the stage and when to ask again. */
    static com.ash.drishtiplatform.api.error.EnginePreparing preparing(EngineException e) {
        Map<String, String> d = e.detail();
        long retry;
        try {
            retry = Long.parseLong(d.getOrDefault("retry-after-seconds", "2"));
        } catch (NumberFormatException x) {
            retry = 2;
        }
        String snapshot = d.getOrDefault("snapshot", "");
        String date = snapshot.replaceAll(".*date=([0-9-]+).*", "$1");
        return new com.ash.drishtiplatform.api.error.EnginePreparing("Preparing " + (date.isBlank() ? "the data" : date),
                d.getOrDefault("stage", "opening") + " (since " + d.getOrDefault("since", "now") + ")", retry, e.getMessage());
    }

    static HttpStatus status(EngineException e) {
        if ("ENG-5020".equals(e.code())) {
            return HttpStatus.CONFLICT;
        }
        return switch (e.kind()) {
            case REFUSED -> HttpStatus.BAD_REQUEST;
            case NOT_PERMITTED -> HttpStatus.FORBIDDEN;
            case LIMIT -> HttpStatus.TOO_MANY_REQUESTS;
            case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
            case CANCELLED, TIMED_OUT -> HttpStatus.GATEWAY_TIMEOUT;
            case FAILED -> HttpStatus.INTERNAL_SERVER_ERROR;
        };
    }
}
