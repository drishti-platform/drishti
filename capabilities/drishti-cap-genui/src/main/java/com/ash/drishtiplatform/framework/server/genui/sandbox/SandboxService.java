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
package com.ash.drishtiplatform.framework.server.genui.sandbox;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AccessLog;
import com.ash.drishtiplatform.framework.server.genui.GenUiActions;
import com.ash.drishtiplatform.framework.server.genui.GenUiApps;
import com.ash.drishtiplatform.framework.server.genui.GenUiException;
import com.ash.drishtiplatform.framework.server.genui.GenUiLayers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/**
 * The server side of the code sandbox (L3 contract 1.0, section 4): {@code status}, {@code mount}, the frame service, the bridge
 * ({@code read}, {@code request}) and {@code confirm}. It <b>decides</b>, and only from what is stored: the application version, page and code
 * panel by their names (a body that claims a declaration, a right, a table or a query is not read), intersected with the caller's rights as the
 * services every screen uses decide them. A write is never done here: an approved confirmation goes through the one write front door
 * ({@link GenUiActions#submit}), which checks the rights again.
 *
 * <p>Nothing per person is kept in a shared cache: the rates are counted per person, application, version and panel; a confirmation belongs to
 * its person; every answer is read for the caller. The audit records names, hashes and codes, never a row, an input value or a token.
 */
public final class SandboxService implements GenUiLayers.SandboxHealth {

    /** The audit's kind: the record is the application's name. */
    public static final String KIND = "genui-code";
    /** The largest body and answer. */
    public static final int MAX_BYTES = 1_048_576;

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Pattern APP = Pattern.compile("[a-z][a-z0-9-]{0,59}");
    private static final Pattern VER = Pattern.compile("[A-Za-z0-9._-]{1,60}");
    private static final Pattern PANEL = Pattern.compile("[a-z][a-z0-9-]{0,39}");
    private static final Pattern MID = Pattern.compile("[A-Za-z0-9_-]{22}");
    private static final Pattern BIND_KEY = Pattern.compile("[a-z][a-zA-Z0-9_-]{0,39}");
    private static final Pattern ACTION = Pattern.compile("[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*){1,5}");
    private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    private static final Set<String> MOUNT_KEYS = Set.of("app", "version", "page", "panel");
    private static final Set<String> READ_KEYS = Set.of("app", "version", "page", "panel", "mid", "call", "name", "window", "bind");
    private static final Set<String> REQUEST_KEYS = Set.of("app", "version", "page", "panel", "mid", "call", "action", "input");

    /** A refusal: the contract's code, the HTTP status it travels with, and the words. */
    public static final class Refusal extends RuntimeException {
        private final String code;
        private final int status;

        public Refusal(int status, String code, String why) {
            super(why, null, false, false);
            this.status = status;
            this.code = code;
        }

        public String code() {
            return code;
        }

        public int status() {
            return status;
        }

        public Map<String, Object> body() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("ok", false);
            m.put("code", code);
            String w = getMessage() == null ? code : getMessage();
            m.put("error", w.length() > 200 ? w.substring(0, 200) : w);
            return m;
        }
    }

    /** The person behind a user id as they stand now (exists, enabled, their roles), or empty. */
    public interface Accounts {
        Optional<Principal> standing(String user);
    }

    /** The facts of a frame request as the console edge saw them, and the request's own identity headers. */
    public record FrameFacts(String site, String dest, String cookie, String auth, boolean hasCookie, boolean hasAuthorization) {}

    /** A frame answer: the status, the body and every header. */
    public record FrameAnswer(int status, String body, Map<String, String> headers) {}

    private record Confirm(String user, String app, String ver, String page, String panel, String action, JsonNode input, long expiresMs) {}

    private final SandboxSettings settings;
    private final SandboxFiles files;
    private final FrameToken tokens;
    private final CodePanels panels;
    private final BundleStore bundles;
    private final MountLedger mounts;
    private final SandboxData data;
    private final GenUiActions actions;
    private final GenUiApps apps;
    private final CodeCheck checker;
    private final Accounts accounts;
    private final Consumer<AccessLog.Event> audit;
    private final LongSupplier clock;
    private final ConcurrentHashMap<String, Deque<Long>> rates = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Confirm> confirms = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> openConfirm = new ConcurrentHashMap<>();
    private volatile String lastFrameRefusal;

    public SandboxService(SandboxSettings settings, SandboxFiles files, FrameToken tokens, CodePanels panels, BundleStore bundles, MountLedger mounts, SandboxData data,
            GenUiActions actions, GenUiApps apps, CodeCheck checker, Accounts accounts, Consumer<AccessLog.Event> audit, LongSupplier clock) {
        this.settings = settings;
        this.files = files;
        this.tokens = tokens;
        this.panels = panels;
        this.bundles = bundles;
        this.mounts = mounts;
        this.data = data;
        this.actions = actions;
        this.apps = apps;
        this.checker = checker == null ? CodeCheck.NONE : checker;
        this.accounts = accounts;
        this.audit = audit;
        this.clock = clock;
    }

    public SandboxSettings settings() {
        return settings;
    }

    // ---- status ------------------------------------------------------------------------------------------------------------------

    /** The code and reason that stop the sandbox now, or null when it stands (contract 4.5). */
    private String[] stop() {
        List<String> p = settings.problems();
        if (!p.isEmpty()) {
            String first = p.get(0);
            String code = first.startsWith("the code layer is off") ? "SBX-100" : first.startsWith("no sandbox origin") ? "SBX-101"
                    : first.startsWith("drishti.genui.sandbox.console.origin") ? "SBX-105" : first.contains("origin") || first.contains("host") ? "SBX-102" : "BR-503";
            return new String[] {code, first};
        }
        if (files.problem() != null) {
            return new String[] {"BR-503", files.problem()};
        }
        return null;
    }

    /** {@code statusAnswer}. */
    public Map<String, Object> status() {
        String[] stop = stop();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", stop == null);
        if (stop != null) {
            m.put("code", stop[0]);
            m.put("reason", cut(stop[1], 200));
        } else if (lastFrameRefusal != null) {
            m.put("reason", cut(lastFrameRefusal, 200));
        }
        m.put("contract", SandboxSettings.CONTRACT);
        m.put("origin", settings.origin());
        List<Map<String, Object>> b = new ArrayList<>();
        settings.browsers().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> {
            Map<String, Object> one = new LinkedHashMap<>();                 // the schema's order, for a stable answer
            one.put("family", e.getKey());
            one.put("min", e.getValue());
            b.add(one);
        });
        m.put("browsers", b);
        return m;
    }

    /** The {@code health()} row's words: the reason, or "ok" (amber words in harness mode, red after a frame refused as not cross-site). */
    /** Whether the health row is up: nothing stops the sandbox and the last frame was not refused. */
    public boolean healthy() {
        return stop() == null && lastFrameRefusal == null;
    }

    public String healthWords() {
        String[] stop = stop();
        if (stop != null) {
            return stop[1];
        }
        if (lastFrameRefusal != null) {
            return lastFrameRefusal;
        }
        return settings.harness() ? "ok (harness mode: test builds only)" : "ok";
    }

    @Override
    public GenUiLayers.Sandbox now(String origin) {
        String[] stop = stop();
        if (stop != null) {
            return new GenUiLayers.Sandbox(false, stop[1]);
        }
        if (origin != null && !SandboxSettings.normal(origin.strip()).equals(settings.origin())) {
            return new GenUiLayers.Sandbox(false, "the sandbox service answers for " + settings.origin() + ", not " + origin);
        }
        return new GenUiLayers.Sandbox(true, null);
    }

    private void requireUp(String code) {
        String[] stop = stop();
        if (stop != null) {
            throw new Refusal(200, code == null ? stop[0] : code, stop[1]);
        }
    }

    // ---- mount -------------------------------------------------------------------------------------------------------------------

    /** {@code mountRequest} → {@code mountAnswer}. {@code pageOrigin} is the console page's origin as the console edge saw it. */
    public Map<String, Object> mount(Principal who, JsonNode body, String pageOrigin) {
        requireUp(null);
        String origin = pageOrigin == null ? "" : SandboxSettings.normal(pageOrigin.strip());
        if (origin.isEmpty() || !settings.consoleOrigins().contains(origin)) {
            record(who.user(), "genui.code.mount", null, "code=SBX-105");
            throw new Refusal(200, "SBX-105", "this console origin is not listed for the sandbox (drishti.genui.sandbox.console.origin)");
        }
        if (!(body instanceof ObjectNode o) || !exactKeys(o, MOUNT_KEYS) || !names(o)) {
            throw new Refusal(200, "BR-400", "the body is not a mount request");
        }
        String app = o.get("app").textValue();
        String version = o.get("version").textValue();
        String page = o.get("page").textValue();
        String panel = o.get("panel").textValue();
        CodePanels.Found f = panels.find(who, app, version, page, panel).orElse(null);
        if (f == null) {
            record(who.user(), "genui.code.mount", app, "version=" + version + " page=" + page + " panel=" + panel + " code=SBX-107");
            throw new Refusal(200, "SBX-107", "this code panel is not offered to you");
        }
        long now = clock.getAsLong();
        long iat = now / 1000;
        String mid = FrameToken.mid();
        FrameToken.Payload p = new FrameToken.Payload(1, mid, FrameToken.id16(who.user()), "", app, f.ver(), page, panel, f.bundle(), origin, iat, iat + settings.tokenTtl());
        String token = tokens.mint(p);
        mounts.record(new MountLedger.Mount(mid, who.user(), app, f.ver(), page, panel, p.exp() * 1000), now);
        record(who.user(), "genui.code.mount", app, detail(f, mid) + " code=ok");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("contract", SandboxSettings.CONTRACT);
        out.put("mid", mid);
        out.put("frame", settings.origin() + "/frame/v1/" + token);
        out.put("panel", panelView(who, f));
        out.put("review", f.approved() ? "approved" : "not-reviewed");
        out.put("limits", hostLimits());
        if (settings.harness()) {
            out.put("harness", true);                                      // absent, never false, when the mode is off
        }
        return out;
    }

    private Map<String, Object> panelView(Principal who, CodePanels.Found f) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", f.id());
        m.put("alt", f.panel().get("alt"));
        m.put("why", f.panel().get("why"));
        m.put("bundle", f.bundle());
        m.put("reads", List.copyOf(f.reads().keySet()));
        Map<String, Object> state = new LinkedHashMap<>();
        Map<String, String> in = new LinkedHashMap<>();
        f.stateIn().forEach(id -> in.put(id, f.stateTypes().get(id)));
        Map<String, String> out = new LinkedHashMap<>();
        f.stateOut().forEach(id -> out.put(id, f.stateTypes().get(id)));
        state.put("in", in);
        state.put("out", out);
        m.put("state", state);
        m.put("emits", f.emits());
        List<Map<String, Object>> acts = new ArrayList<>();
        for (String a : f.actions()) {
            String label = label(who, a);
            if (label != null && f.appActions().contains(a)) {
                acts.add(Map.of("name", a, "label", label));
            }
        }
        m.put("actions", acts);
        m.put("height", Math.max(60, Math.min(settings.heightMax(), f.height() == null ? 240 : f.height())));
        return m;
    }

    /** The action's title when it is offered to the person, else null. */
    private String label(Principal who, String action) {
        try {
            Object t = actions.describe(who, action).get("title");
            return cut(t == null ? action : String.valueOf(t), 120);
        } catch (GenUiException e) {
            return null;
        }
    }

    Map<String, Object> hostLimits() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("startMs", settings.startMs());
        m.put("beatMs", 2000);
        m.put("messageBytes", 1_048_576);
        m.put("messagesPerSecond", 50);
        m.put("floodDrops", 100);
        m.put("oversizeStop", 3);
        m.put("minHeight", 60);
        m.put("maxHeight", settings.heightMax());
        m.put("gestureMs", 5000);
        m.put("approveDelayMs", 600);
        return m;
    }

    // ---- the frame service -------------------------------------------------------------------------------------------------------

    /** The frame document for one token, or the refusal as {@code text/plain} with the code alone (contract 4.4). Each answer is audited. */
    public FrameAnswer frame(String token, FrameFacts facts) {
        String user = null;
        String app = null;
        String mid = null;
        try {
            if (facts.hasCookie() || facts.hasAuthorization() || !"cross-site".equals(facts.site()) || !"iframe".equals(facts.dest()) || !"0".equals(facts.cookie())
                    || !"0".equals(facts.auth())) {
                if (facts.site() != null && !"cross-site".equals(facts.site())) {
                    lastFrameRefusal = "last frame refused: not cross-site";
                }
                return refuseFrame(403, "FRAME-403", null, null, null);
            }
            if (stop() != null) {
                return refuseFrame(503, "FRAME-503", null, null, null);
            }
            FrameToken.Payload p;
            try {
                p = tokens.verify(token, clock.getAsLong() / 1000);
            } catch (FrameToken.Refused r) {
                return refuseFrame(r.code().equals("FRAME-410") ? 410 : 403, r.code(), null, null, null);
            }
            mid = p.mid();
            app = p.app();
            MountLedger.Mount m = mounts.get(mid).orElse(null);
            if (m == null || !FrameToken.id16(m.user()).equals(p.sub()) || !m.app().equals(p.app()) || !m.version().equals(p.ver()) || !m.page().equals(p.page())
                    || !m.panel().equals(p.panel())) {
                return refuseFrame(403, "FRAME-423", null, app, mid);
            }
            user = m.user();
            if (!mounts.take(mid, clock.getAsLong())) {
                return refuseFrame(409, "FRAME-409", user, app, mid);
            }
            Principal who = accounts.standing(user).orElse(null);
            if (who == null) {
                return refuseFrame(403, "FRAME-423", user, app, mid);
            }
            CodePanels.Found f = panels.find(who, p.app(), p.ver(), p.page(), p.panel()).orElse(null);
            BundleStore.Stored b = f == null || !f.bundle().equals(p.bundle()) ? null : bundles.get(p.bundle()).orElse(null);
            String checker = f == null || b == null ? null : bundles.checker(p.bundle(), f.declHash()).orElse(null);
            if (checker == null || !settings.consoleOrigins().contains(p.anc())) {
                return refuseFrame(409, "FRAME-412", user, app, mid);
            }
            if (BundleStore.HARNESS.equals(checker) && !settings.harness()) {
                // a bundle the containment harness stored unchecked is never served once harness mode is off
                return refuseFrame(409, "FRAME-412", user, app, mid + " checker=" + BundleStore.HARNESS);
            }
            ObjectNode limits = files.limits().deepCopy() instanceof ObjectNode l ? l : JSON.createObjectNode();
            limits.put("nodes", settings.nodes());
            limits.put("beatMs", 2000);
            limits.put("startMs", settings.startMs());
            limits.put("gestureMs", 5000);
            FrameDocument.Built doc = FrameDocument.build(files, p, String.valueOf(f.panel().get("alt")), b.text(), limits, settings.harness());
            if (lastFrameRefusal != null) {
                lastFrameRefusal = null;
            }
            record(user, "genui.code.frame", app, detail(f, mid) + " code=served");
            return new FrameAnswer(200, doc.html(), doc.headers());
        } catch (RuntimeException e) {
            return refuseFrame(503, "FRAME-503", user, app, mid);
        }
    }

    private FrameAnswer refuseFrame(int status, String code, String user, String app, String mid) {
        try {
            record(user == null ? "-" : user, "genui.code.frame", app, (mid == null ? "" : "mid=" + mid + " ") + "code=" + code);
        } catch (RuntimeException e) {
            // the refusal stands even when the audit cannot be written
        }
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Content-Type", "text/plain; charset=utf-8");
        h.put("Cache-Control", "no-store");
        h.put("X-Content-Type-Options", "nosniff");
        return new FrameAnswer(status, code, h);
    }

    // ---- the bridge --------------------------------------------------------------------------------------------------------------

    /** {@code bridgeRequest} → {@code bridgeAnswer}. */
    public Map<String, Object> bridge(Principal who, JsonNode body) {
        String app = body instanceof ObjectNode o && o.get("app") instanceof JsonNode a && a.isTextual() ? a.textValue() : null;
        try {
            if (!(body instanceof ObjectNode o) || !(o.get("call") instanceof JsonNode c) || !c.isTextual()) {
                throw new Refusal(200, "BR-400", "the body is not a bridge request");
            }
            return switch (c.textValue()) {
                case "read" -> read(who, o);
                case "request" -> request(who, o);
                default -> throw new Refusal(200, "BR-400", "unknown call");
            };
        } catch (Refusal r) {
            record(who.user(), "genui.code.bridge", app == null || !APP.matcher(app).matches() ? null : app, "code=" + r.code());
            throw r;
        }
    }

    private Map<String, Object> read(Principal who, ObjectNode o) {
        if (!exactKeys(o, READ_KEYS) || !names(o) || !midOk(o) || !(o.get("name") instanceof JsonNode n) || !n.isTextual() || !PANEL.matcher(n.textValue()).matches()) {
            throw new Refusal(200, "BR-400", "the body is not a read");
        }
        JsonNode w = o.get("window");
        if (!(w instanceof ObjectNode win) || !exactKeys(win, Set.of("start", "size")) || !win.get("start").canConvertToInt() || !win.get("start").isIntegralNumber()
                || !win.get("size").isIntegralNumber() || !win.get("size").canConvertToInt()) {
            throw new Refusal(200, "BR-400", "window is {start, size}");
        }
        int start = win.get("start").intValue();
        int size = win.get("size").intValue();
        if (start < 0 || start > 100_000_000 || size < 1 || size > 500) {
            throw new Refusal(200, "BR-400", "window: start 0..100000000, size 1..500");
        }
        if (!(o.get("bind") instanceof ObjectNode bind) || bind.size() > 64) {
            throw new Refusal(200, "BR-400", "bind is an object of at most 64 values");
        }
        requireUp("BR-503");
        CodePanels.Found f = found(who, o);
        String entry = f.reads().get(n.textValue());
        if (entry == null) {
            throw new Refusal(200, "BR-403", "this read is not declared by the panel");
        }
        rate(who, f, "read", settings.readsPerMinute());
        Map<String, Object> values = bind(bind, f.pageState());
        @SuppressWarnings("unchecked")
        Map<String, Object> e = (Map<String, Object>) f.data().get(entry);
        SandboxData.Rows rows;
        try {
            rows = data.read(who, e, values, start, size);
        } catch (SandboxData.Refused r) {
            throw new Refusal(200, r.code(), r.getMessage());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("rows", rows.rows());
        out.put("total", rows.total());
        try {
            if (JSON.writeValueAsBytes(out).length > MAX_BYTES) {
                throw new Refusal(200, "BR-413", "the answer is over 1 MB: ask for a smaller window");
            }
        } catch (com.fasterxml.jackson.core.JsonProcessingException x) {
            throw new IllegalStateException(x);
        }
        return out;
    }

    /** The page state of a read, each value of its declared type ({@code null} for an unset one); anything else is {@code BR-422}. */
    static Map<String, Object> bind(ObjectNode bind, Map<String, String> declared) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Iterator<Map.Entry<String, JsonNode>> it = bind.fields(); it.hasNext();) {
            Map.Entry<String, JsonNode> e = it.next();
            String k = e.getKey();
            JsonNode v = e.getValue();
            if (!BIND_KEY.matcher(k).matches()) {
                throw new Refusal(200, "BR-400", "a bind name outside the schema");
            }
            String type = declared.get(k);
            if (type == null) {
                throw new Refusal(200, "BR-422", "bind names a state the page does not declare: " + k);
            }
            if (v.isNull()) {
                out.put(k, null);
                continue;
            }
            Object value = switch (type) {
                case "text" -> v.isTextual() && v.textValue().length() <= 2000 ? v.textValue() : null;
                case "number" -> v.isNumber() && Double.isFinite(v.doubleValue()) ? v.numberValue() : null;
                case "boolean" -> v.isBoolean() ? v.booleanValue() : null;
                case "date" -> v.isTextual() && DATE.matcher(v.textValue()).matches() ? v.textValue() : null;
                case "list" -> list(v);
                default -> null;
            };
            if (value == null) {
                throw new Refusal(200, "BR-422", "bind " + k + " is not of the declared type " + type);
            }
            out.put(k, value);
        }
        return out;
    }

    private static List<String> list(JsonNode v) {
        if (!v.isArray() || v.size() > 200) {
            return null;
        }
        List<String> out = new ArrayList<>();
        for (JsonNode x : v) {
            if (!x.isTextual() || x.textValue().length() > 200) {
                return null;
            }
            out.add(x.textValue());
        }
        return out;
    }

    private Map<String, Object> request(Principal who, ObjectNode o) {
        if (!exactKeys(o, REQUEST_KEYS) || !names(o) || !midOk(o) || !(o.get("action") instanceof JsonNode a) || !a.isTextual() || a.textValue().length() > 80
                || !ACTION.matcher(a.textValue()).matches() || !(o.get("input") instanceof ObjectNode input) || input.size() > 40) {
            throw new Refusal(200, "BR-400", "the body is not a request");
        }
        requireUp("BR-503");
        CodePanels.Found f = found(who, o);
        String action = a.textValue();
        String label = f.actions().contains(action) && f.appActions().contains(action) ? label(who, action) : null;
        if (label == null) {
            throw new Refusal(200, "BR-403", "this action is not declared by the panel and the application, or not yours");
        }
        String refused = actions.bridgeRefusal(action);            // no secret, file or records input, no job or upload
        if (refused != null) {
            throw new Refusal(200, "BR-403", refused);
        }
        rate(who, f, "request", settings.requestsPerMinute());
        String open = openKey(who, f);
        long now = clock.getAsLong();
        if (holds(open, now)) {
            throw new Refusal(200, "BR-409", "a confirmation is already open for this panel");
        }
        Map<String, Object> dry = actions.dryRun(who, action, input);
        if (!Boolean.TRUE.equals(dry.get("ok"))) {
            throw new Refusal(200, "BR-422", "the input is outside the action's contract");
        }
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String token = FrameToken.b64(raw);
        String key = BundleStore.hex(token.getBytes(StandardCharsets.US_ASCII));
        Confirm c = new Confirm(who.user(), f.version().app(), f.ver(), f.page(), f.id(), action, input.deepCopy(), now + settings.confirmTtl() * 1000L);
        synchronized (confirms) {
            if (holds(open, now)) {
                throw new Refusal(200, "BR-409", "a confirmation is already open for this panel");
            }
            openConfirm.put(open, key);
            confirms.put(key, c);
        }
        record(who.user(), "genui.code.request", f.version().app(), detail(f, null) + " action=" + action + " code=confirm");
        Map<String, Object> conf = new LinkedHashMap<>();
        conf.put("token", token);
        conf.put("summary", summary(String.valueOf(dry.getOrDefault("confirm", label)), input));
        conf.put("action", action);
        conf.put("label", label);
        conf.put("expires", settings.confirmTtl());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("confirm", conf);
        return out;
    }

    /** The contract's {@code confirm} words with {@code {field}} filled in from the input, as plain text, at most 500 characters. */
    static String summary(String words, ObjectNode input) {
        StringBuilder b = new StringBuilder();
        java.util.regex.Matcher m = Pattern.compile("\\{([A-Za-z][A-Za-z0-9_.-]{0,39})}").matcher(words == null ? "" : words);
        while (m.find()) {
            JsonNode v = input.get(m.group(1));
            if (v == null && input.get("input") instanceof ObjectNode in) {
                v = in.get(m.group(1));
            }
            String text = v == null || v.isContainerNode() ? m.group() : v.asText();
            m.appendReplacement(b, java.util.regex.Matcher.quoteReplacement(text));
        }
        m.appendTail(b);
        return cut(neutral(b.toString()), 500);
    }

    /**
     * Text a person reads in a confirmation, made inert: control characters, format characters (bidi embeddings, overrides and isolates,
     * zero-width characters: {@code \p{Cf}}) and the line and paragraph separators become a space, so the words cannot be reordered or hidden.
     */
    static String neutral(String text) {
        return text == null ? "" : text.replaceAll("[\\p{Cc}\\p{Cf}\\u2028\\u2029]", " ");
    }

    /** {@code confirmRequest} → {@code confirmAnswer}. */
    public Map<String, Object> confirm(Principal who, JsonNode body) {
        if (!(body instanceof ObjectNode o) || !exactKeys(o, Set.of("token", "decision")) || !o.get("token").isTextual() || !o.get("decision").isTextual()
                || !Set.of("approve", "cancel").contains(o.get("decision").textValue())) {
            record(who.user(), "genui.code.confirm", null, "code=BR-400");
            throw new Refusal(200, "BR-400", "the body is not a confirmation");
        }
        String token = o.get("token").textValue();
        String key = token.length() > 100 ? "" : BundleStore.hex(token.getBytes(StandardCharsets.UTF_8));
        long now = clock.getAsLong();
        Confirm c;
        synchronized (confirms) {
            sweep(now);
            c = confirms.get(key);
            if (c != null && c.expiresMs() > now && c.user().equals(who.user())) {
                confirms.remove(key);
                openConfirm.remove(c.user() + "\u0000" + c.app() + "\u0000" + c.ver() + "\u0000" + c.panel(), key);
            } else {
                c = null;
            }
        }
        if (c == null) {
            record(who.user(), "genui.code.confirm", null, "code=BR-410");
            throw new Refusal(200, "BR-410", "no such confirmation");
        }
        String detail = "version=" + c.ver() + " page=" + c.page() + " panel=" + c.panel() + " action=" + c.action();
        if ("cancel".equals(o.get("decision").textValue())) {
            record(who.user(), "genui.code.decision", c.app(), detail + " decision=cancel");
            return answer(false, "cancelled");
        }
        try {
            requireUp("BR-503");
            CodePanels.Found f = panels.find(who, c.app(), c.ver(), c.page(), c.panel()).orElseThrow(() -> new Refusal(200, "BR-404", "the code panel is gone"));
            if (!f.actions().contains(c.action()) || !f.appActions().contains(c.action()) || label(who, c.action()) == null) {
                throw new Refusal(200, "BR-403", "this action is no longer declared, or no longer yours");
            }
            Map<String, Object> sent = actions.submit(who, c.action(), c.input());
            String outcome = sent.get("answer") instanceof Map<?, ?> a ? String.valueOf(a.get("outcome")) : "";
            if (!"sent".equals(outcome)) {
                throw new Refusal(200, "BR-422", "the front door refused the change");
            }
            boolean waits = sent.get("changes") instanceof List<?> l && l.stream().anyMatch(x -> x instanceof Map<?, ?> m && "awaiting".equals(m.get("state")));
            record(who.user(), "genui.code.decision", c.app(), detail + " decision=approve code=" + (waits ? "pending-approval" : "done"));
            return waits ? answer(false, "pending-approval") : answer(true, "done");
        } catch (Refusal r) {
            record(who.user(), "genui.code.decision", c.app(), detail + " decision=approve code=" + r.code());
            throw r;
        } catch (GenUiException e) {
            record(who.user(), "genui.code.decision", c.app(), detail + " decision=approve code=BR-403");
            throw new Refusal(200, "BR-403", "this action is not yours");
        }
    }

    private static Map<String, Object> answer(boolean done, String status) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", true);
        m.put("done", done);
        m.put("status", status);
        return m;
    }

    // ---- bundles -----------------------------------------------------------------------------------------------------------------

    /**
     * Stores a bundle for one code panel's declaration (author with {@code genui:code}): accepted only with {@code check_code}'s ok for exactly
     * that declaration, recorded with the checker's version. Answers {@code {ok, bundle, problems}}.
     */
    public Map<String, Object> publish(Principal who, String script, JsonNode codePanel) {
        return store(who, script, codePanel, false);
    }

    /**
     * Harness mode only (the containment suite): stores a bundle as {@link #publish} does but without {@code check_code}, its pass recorded
     * with the checker {@link BundleStore#HARNESS}, so the suite measures the sandbox and not the checker. Such a bundle is served only while
     * harness mode is on (the frame service refuses it otherwise), and harness mode is refused on a production site.
     */
    public Map<String, Object> publishUnchecked(Principal who, String script, JsonNode codePanel) {
        if (!settings.harness() || settings.production() || stop() != null) {      // never on a production site, never while the sandbox is down
            throw new GenUiException(404, "DRS-404", "not found");
        }
        return store(who, script, codePanel, true);
    }

    private Map<String, Object> store(Principal who, String script, JsonNode codePanel, boolean unchecked) {
        if (!apps.holds(who, GenUiApps.CODE_AUTHOR)) {
            throw new GenUiException(403, "DRS-403", "storing a bundle needs the permission " + GenUiApps.CODE_AUTHOR);
        }
        if (script == null || script.isEmpty() || script.getBytes(StandardCharsets.UTF_8).length > settings.bundleMaxBytes() || script.startsWith("\uFEFF")) {
            throw new GenUiException(422, "RCH-2190", "a bundle is one UTF-8 script without a byte-order mark, at most " + settings.bundleMaxBytes() + " bytes");
        }
        Map<String, Object> decl = codePanel instanceof ObjectNode n ? CodePanels.stored(JSON.convertValue(n, Map.class)) : null;
        if (decl == null) {
            throw new GenUiException(422, "RCH-2180", "the declaration is not a code panel in its stored form (declaration-1.schema.json, codePanel)");
        }
        String name = BundleStore.name(script);
        if (!name.equals(decl.get("bundle"))) {
            throw new GenUiException(422, "RCH-2181", "the declaration names " + decl.get("bundle") + "; this script is " + name);
        }
        if (unchecked) {
            bundles.put(script, CodePanels.hash(decl), BundleStore.HARNESS, who.user());
            record(who.user(), "genui.code.harness-bundle", null, "bundle=" + name + " declaration=" + CodePanels.hash(decl) + " checker=" + BundleStore.HARNESS + " code=ok");
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("ok", true);
            out.put("bundle", name);
            out.put("problems", List.of());
            return out;
        }
        CodeCheck.Result r = checker.check(script, decl);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", r.ok() && name.equals(r.hash()));
        out.put("bundle", name);
        out.put("problems", r.problems().stream().map(p -> Map.of("code", p.code(), "line", p.line(), "column", p.column(), "message", p.message())).toList());
        if (r.ok() && name.equals(r.hash())) {
            bundles.put(script, CodePanels.hash(decl), checker.version(), who.user(), r.facts());
            out.put("facts", r.facts());
        }
        record(who.user(), "genui.code.bundle", null, "bundle=" + name + " declaration=" + CodePanels.hash(decl) + " checker=" + checker.version() + " code="
                + (Boolean.TRUE.equals(out.get("ok")) ? "ok" : r.problems().stream().map(CodeCheck.Problem::code).distinct().toList()));
        return out;
    }

    // ---- helpers -----------------------------------------------------------------------------------------------------------------

    private CodePanels.Found found(Principal who, ObjectNode o) {
        return panels.find(who, o.get("app").textValue(), o.get("version").textValue(), o.get("page").textValue(), o.get("panel").textValue())
                .orElseThrow(() -> new Refusal(200, "BR-404", "unknown application, version, page or code panel"));
    }

    private void rate(Principal who, CodePanels.Found f, String kind, int perMinute) {
        long now = clock.getAsLong();
        String key = kind + "\u0000" + who.user() + "\u0000" + f.version().app() + "\u0000" + f.ver() + "\u0000" + f.id();
        Deque<Long> q = rates.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && q.peekFirst() <= now - 60_000) {
                q.pollFirst();
            }
            if (q.size() >= perMinute) {
                throw new Refusal(429, "BR-429", "too many " + kind + "s from this panel: at most " + perMinute + " a minute");
            }
            q.addLast(now);
        }
        if (rates.size() > 10_000) {
            rates.entrySet().removeIf(e -> {
                synchronized (e.getValue()) {
                    return e.getValue().isEmpty() || e.getValue().peekLast() <= now - 60_000;
                }
            });
        }
    }

    private static String openKey(Principal who, CodePanels.Found f) {
        return who.user() + "\u0000" + f.version().app() + "\u0000" + f.ver() + "\u0000" + f.id();
    }

    /** Whether the person holds an open confirmation for the panel now. */
    private boolean holds(String open, long now) {
        synchronized (confirms) {
            sweep(now);
            String held = openConfirm.get(open);
            return held != null && confirms.containsKey(held);
        }
    }

    private void sweep(long now) {
        confirms.entrySet().removeIf(e -> e.getValue().expiresMs() <= now);
        openConfirm.entrySet().removeIf(e -> !confirms.containsKey(e.getValue()));
    }

    private static boolean exactKeys(ObjectNode o, Set<String> keys) {
        if (o.size() != keys.size()) {
            return false;
        }
        for (String k : keys) {
            if (!o.has(k)) {
                return false;
            }
        }
        return true;
    }

    private static boolean names(ObjectNode o) {
        return text(o, "app", APP) && text(o, "version", VER) && text(o, "page", APP) && text(o, "panel", PANEL);
    }

    private static boolean midOk(ObjectNode o) {
        return text(o, "mid", MID);
    }

    private static boolean text(ObjectNode o, String k, Pattern p) {
        return o.get(k) instanceof JsonNode n && n.isTextual() && p.matcher(n.textValue()).matches();
    }

    private static String detail(CodePanels.Found f, String mid) {
        return "version=" + f.ver() + " page=" + f.page() + " panel=" + f.id() + " bundle=" + f.bundle() + (mid == null ? "" : " mid=" + mid);
    }

    private void record(String user, String action, String app, String detail) {
        audit.accept(new AccessLog.Event(Instant.ofEpochMilli(clock.getAsLong()), user == null ? "-" : user, action, KIND, app == null ? "-" : app,
                detail.length() > 400 ? detail.substring(0, 400) : detail, null));
    }

    static String cut(String s, int n) {
        return s == null ? "" : s.length() <= n ? s : s.substring(0, n);
    }
}
