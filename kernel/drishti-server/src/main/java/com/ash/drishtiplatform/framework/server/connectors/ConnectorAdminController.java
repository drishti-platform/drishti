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
package com.ash.drishtiplatform.framework.server.connectors;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin &rarr; Connectors: the site's connectors (the operator's files {@code config/connectors/<name>.yaml}, read only, and the Admin overrides in the database). Administrators only;
 * a personal API token needs the {@code packs:admin} scope. Every change is audited (setting names, never values). The version
 * of a connector is its {@code ETag}: send it back as {@code If-Match} to change or delete an existing file, so two people
 * editing the same connector cannot overwrite each other.
 *
 * <p>Bodies: {@code PUT /{name}} takes {@code {"text": "<the YAML>"}} or the form's fields ({@code plugin}, {@code enabled},
 * {@code kinds}, {@code description}, {@code settings}).
 */
@RestController
@RequestMapping("/api/v1/admin/connectors")
public class ConnectorAdminController {

    private final ConnectorManager connectors;
    private final Entitlements entitlements;
    private final AuditLog audit;

    /** The switch ledger, where a connector's switch is recorded (i9b lane C): only an Admin controller writes it (guard mk-g10). */
    private com.ash.drishtiplatform.framework.identity.SwitchLedger ledger;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void switchLedger(com.ash.drishtiplatform.framework.identity.SwitchLedger l) {
        this.ledger = l;
    }

    /** Records a connector's switch for the whole cluster. */
    private void record(String connector, boolean on, String reason, String actor) {
        if (ledger == null) {
            throw new IllegalStateException("the switch ledger is not available on this server: connectors cannot be switched here");
        }
        ledger.set(java.util.List.of(new com.ash.drishtiplatform.framework.identity.SwitchLedger.Change(com.ash.drishtiplatform.framework.identity.SwitchLedger.CONNECTOR, connector, on)),
                reason, actor);
    }

    /** The override store, where an Admin edit of a connector is kept (the operator's files are never written): only an Admin controller writes it. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void overrideStore(com.ash.drishtiplatform.framework.identity.OverrideStore store) {
        connectors.overrideWriter((name, document, removed, reason, actor) ->
                store.set(com.ash.drishtiplatform.framework.identity.OverrideStore.CONNECTOR, name, document, removed, reason, actor));
    }

    public ConnectorAdminController(ConnectorManager connectors, Entitlements entitlements, AuditLog audit) {
        this.connectors = connectors;
        this.entitlements = entitlements;
        this.audit = audit;
    }

    /** Every connector: origin ({@code file}, {@code pack}, {@code application}), plugin, kinds, state, health and problems. */
    @GetMapping
    public Map<String, Object> list(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("connectors", connectors.list());
        out.put("directory", connectors.files().dir().toString());
        out.put("watch", connectors.watchState());
        out.put("misnamed", connectors.misnamed());
        out.put("fileProblems", connectors.fileProblems());
        out.put("knownKinds", connectors.knownKinds());
        return out;
    }

    /** The plugins and the settings each reads (name, type, required, default, description, secret, group), for the form. */
    @GetMapping("/plugins")
    public Map<String, Object> plugins(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return Map.of("plugins", connectors.plugins());
    }

    @GetMapping("/{name}")
    public ResponseEntity<Map<String, Object>> get(@PathVariable String name, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        Map<String, Object> d = connectors.detail(name);
        return withEtag(d);
    }

    /** What a pack suggests for a connector name, to pre-fill New connector. 404 when no pack does. */
    @GetMapping("/{name}/suggestion")
    public Map<String, Object> suggestion(@PathVariable String name, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return connectors.suggestion(name).orElseThrow(() -> new DrishtiException(ErrorCode.CONNECTOR_NOT_FOUND, "no loaded pack suggests a connector '" + name + "'"));
    }

    /** Creates or changes the file. An existing file needs {@code If-Match}. */
    @PutMapping("/{name}")
    public ResponseEntity<Map<String, Object>> put(@PathVariable String name, @RequestBody Map<String, Object> body,
            @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestParam(defaultValue = "false") boolean confirm,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        String text = connectors.textOf(name, body, p.user());
        connectors.editor(name, p.user());                                   // the requester of any approval its requires: needs (four eyes)
        ConnectorManager.Change c = connectors.save(name, text, unquote(ifMatch), confirm, p.user(), "");
        audit.record(p.user(), "connector-saved", name, c.changed().isEmpty() ? "no change" : "settings " + c.changed());
        return withEtag(withWarnings(c));
    }

    @DeleteMapping("/{name}")
    public Map<String, Object> delete(@PathVariable String name, @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @RequestParam(defaultValue = "false") boolean confirm, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        ConnectorManager.Change c = connectors.delete(name, unquote(ifMatch), confirm, p.user(), "", this::record);
        audit.record(p.user(), "connector-deleted", name, "Admin override withdrawn, switched off and hidden; no file was touched");
        return c.detail();
    }

    /** Withdraws the Admin override: the pack's template and the operator's file decide again. */
    @PostMapping("/{name}/reset")
    public ResponseEntity<Map<String, Object>> reset(@PathVariable String name, @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        ConnectorManager.Change c = connectors.reset(name, unquote(ifMatch), p.user());
        audit.record(p.user(), "connector-reset", name, ("Admin override withdrawn; the template and the site file count again; settings " + c.changed()));
        return withEtag(withWarnings(c));
    }

    /**
     * {@code {"enabled": false, "reason": "..."}}: switches it on or off for the whole cluster, an entry of the switch ledger; the file is
     * never written.
     */
    @PostMapping("/{name}/enabled")
    public ResponseEntity<Map<String, Object>> enabled(@PathVariable String name, @RequestBody Map<String, Object> body,
            @RequestParam(defaultValue = "false") boolean confirm, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        if (!(body.get("enabled") instanceof Boolean on)) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "send {\"enabled\": true} or {\"enabled\": false}");
        }
        String reason = body.get("reason") instanceof String r ? r.strip() : "";
        ConnectorManager.Change c = connectors.setEnabled(name, on, reason, p.user(), confirm, this::record);
        audit.record(p.user(), on ? "connector-enabled" : "connector-disabled", name, "switch ledger" + (reason.isEmpty() ? "" : ": " + reason));
        return withEtag(withWarnings(c));
    }

    /** The YAML text of the form's fields (the form and the YAML tab edit the same draft): nothing is saved. */
    @PostMapping("/{name}/render")
    public Map<String, Object> render(@PathVariable String name, @RequestBody Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return Map.of("text", connectors.textOf(name, body, p.user()));
    }

    /** The form's fields of a YAML text, flattened to dotted setting names, with its findings; nothing is saved. */
    @PostMapping("/{name}/parse")
    public Map<String, Object> parse(@PathVariable String name, @RequestBody Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return connectors.parseDraft(name, String.valueOf(body.getOrDefault("text", "")));
    }

    /** Checks a draft without saving: errors and warnings per field. */
    @PostMapping("/{name}/validate")
    public Map<String, Object> validate(@PathVariable String name, @RequestBody Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        List<ConnectorManager.Problem> ps = connectors.validateText(name, connectors.textOf(name, body, p.user()));
        return Map.of("ok", ps.stream().noneMatch(x -> "error".equals(x.level())), "problems", ps);
    }

    /**
     * Tries the connector: a throwaway instance is started on the draft's settings (or the saved ones when no body is sent),
     * asked what it holds, and closed. Changes nothing that runs; failures come back in words, TLS ones included.
     */
    @PostMapping("/{name}/test")
    public Map<String, Object> test(@PathVariable String name, @RequestBody(required = false) Map<String, Object> body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        String text;
        List<String> asked = body != null && body.get("kinds") instanceof List<?> l ? l.stream().map(String::valueOf).toList() : List.of();
        if (body == null || body.isEmpty()) {
            text = connectors.siteText(name);
            if (text == null) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "send the draft to test: connector '" + name + "' has no file or Admin override");
            }
        } else {
            text = connectors.textOf(name, body, p.user());
        }
        Map<String, Object> out = connectors.test(name, text, asked);   // the kinds the designer means to bind it to: what it holds of them
        audit.record(p.user(), "connector-tested", name, Boolean.TRUE.equals(out.get("ok")) ? "reachable" : "problem");
        return out;
    }

    /** The first records of a kind from a draft's source, for the connector designer's Preview: {@code {text|settings.., kind, date?, limit?}}; nothing is saved. */
    @PostMapping("/{name}/preview")
    public Map<String, Object> preview(@PathVariable String name, @RequestBody Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        String kind = String.valueOf(body.getOrDefault("kind", "")).trim();
        if (kind.isEmpty()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "say which kind to preview");
        }
        int limit = body.get("limit") instanceof Number n ? n.intValue() : 20;
        String date = body.get("date") == null ? null : String.valueOf(body.get("date"));
        Map<String, Object> out = connectors.preview(name, connectors.textOf(name, body, p.user()), kind, date, limit);
        audit.record(p.user(), "connector-previewed", name, kind);
        return out;
    }

    @GetMapping("/{name}/history/{id}")
    public Map<String, Object> revision(@PathVariable String name, @PathVariable String id, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return Map.of("name", name, "id", id, "text", connectors.revisionText(name, id));
    }

    @PostMapping("/{name}/restore/{id}")
    public ResponseEntity<Map<String, Object>> restore(@PathVariable String name, @PathVariable String id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestParam(defaultValue = "false") boolean confirm,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        ConnectorManager.Change c = connectors.restore(name, id, unquote(ifMatch), confirm, p.user());
        audit.record(p.user(), "connector-restored", name, "version " + id + "; settings " + c.changed());
        return withEtag(withWarnings(c));
    }

    private static Map<String, Object> withWarnings(ConnectorManager.Change c) {
        Map<String, Object> out = new LinkedHashMap<>(c.detail());
        out.put("changed", c.changed());
        out.put("warnings", c.warnings());
        return out;
    }

    private static ResponseEntity<Map<String, Object>> withEtag(Map<String, Object> body) {
        Object etag = body.get("etag");
        ResponseEntity.BodyBuilder b = ResponseEntity.ok();
        if (etag != null) {
            b.eTag("\"" + etag + "\"");
        }
        return b.body(body);
    }

    private static String unquote(String etag) {
        if (etag == null) {
            return null;
        }
        String t = etag.trim();
        if (t.startsWith("W/")) {
            t = t.substring(2);
        }
        return t.length() >= 2 && t.startsWith("\"") && t.endsWith("\"") ? t.substring(1, t.length() - 1) : t;
    }
}
