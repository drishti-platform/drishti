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
package com.ash.drishtiplatform.framework.server.genui;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The application routes (docs/guides/GENUI_GUIDE.md, applications): check a folder, store it as a draft, read versions and the approved
 * application, compare two versions, and the lifecycle (propose, approve, reject, withdraw, retire). Every answer is text, names and hashes:
 * never a row and never a compiled view. Checking and storing a draft are open to an agent's token with {@code genui:use}; proposing and every
 * decision are a person's (token-never). A version the caller may not see answers {@code 404}, as an unknown one. Needs
 * {@code drishti.genui.enabled}; the AI layer is not needed (an approved application is served with AI off).
 */
@RestController
@RequestMapping("/api/v1/genui/apps")
@ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
public class GenUiAppController {

    private final GenUiApps apps;
    private final GenUiAudit audit;
    private final com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted promoted;

    public GenUiAppController(GenUiApps apps, GenUiAudit audit, com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted promoted) {
        this.apps = apps;
        this.audit = audit;
        this.promoted = promoted;
    }

    /** The check of a folder as the caller: {@code {ok, problems, compiled, capability, version?, lock?}}. Stores nothing. */
    @PostMapping("/check")
    public Map<String, Object> check(@RequestBody(required = false) Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        GenUiAppCheck.Result r = apps.checker().check(who, files(body), provenance(body));
        audit.app(who, "genui.app.check", r.folder() == null ? null : r.folder().capability().name(), verdict(r), false);
        return r.toMap();
    }

    /** Stores the folder as the caller's draft ({@code base}: the version it was made from); {@code 422} with the problems when it does not pass. */
    @PostMapping
    public ResponseEntity<Map<String, Object>> store(@RequestBody(required = false) Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        GenUiAppCheck.Result r = apps.checker().check(who, files(body), provenance(body));
        if (!r.ok()) {
            audit.app(who, "genui.app.refuse", r.folder() == null ? null : r.folder().capability().name(), verdict(r), false);
            Map<String, Object> out = new LinkedHashMap<>(GenUiController.error(r.problems().isEmpty() ? "RGK-171" : r.problems().get(0).code(),
                    "the application does not pass the server's check"));
            out.putAll(r.toMap());
            return ResponseEntity.status(422).body(out);
        }
        String base = body.get("base") instanceof String b && !b.isBlank() ? b.strip() : null;
        String note = body.get("note") instanceof String n ? GenUiAsk.cut(GenUiAsk.flat(n), 400) : "";
        GenUiApps.Version v = apps.store(who, r, base, note);
        try {
            audit.app(who, "genui.app.store", v.app(), detail(v), true);
        } catch (RuntimeException e) {
            apps.deleteDraft(who, v.app(), v.hash());
            throw new GenUiException(500, "DRS-500", "the version could not be recorded in the audit log, so it was not stored; try again later");
        }
        return ResponseEntity.ok(answer(who, v, false));
    }

    /** The applications in which the caller sees a version, each with those versions (no text). */
    @GetMapping
    public Map<String, Object> list(@RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        Map<String, List<GenUiApps.Version>> all = apps.list(who);
        List<Map<String, Object>> items = new ArrayList<>();
        all.forEach((name, versions) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("app", name);
            m.put("approved", versions.stream().filter(v -> v.state().equals(GenUiApps.APPROVED)).map(GenUiApps.Version::hash).findFirst().orElse(null));
            m.put("versions", versions.stream().map(v -> Map.of("version", v.hash(), "state", v.state(), "author", v.author())).toList());
            items.add(m);
        });
        for (com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted.App a : promoted.now().apps().values()) {
            if (!all.containsKey(a.name()) && apps.approvedHash(a.name()) == null && promoted.mayOpen(who, a)) {   // only where the site approved none
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("app", a.name());
                m.put("approved", a.version());
                m.put("source", "module " + a.module());
                m.put("versions", List.of(Map.of("version", a.version(), "state", GenUiApps.APPROVED, "author", String.valueOf(a.review().get("author")))));
                items.add(m);
            }
        }
        audit.app(who, "genui.app.list", null, "apps=" + items.size(), false);
        return Map.of("apps", items, "count", items.size());
    }

    /**
     * The approved application as the reader may open it: its files (a page whose {@code requires} the reader lacks is left out), its lock and
     * its capability. This is what a host runs, with AI on or off. The site's own approved version comes first; when there is none, the promoted
     * application of that name an installed module ships ({@code source: module <id>}).
     */
    @GetMapping("/{app}")
    public Map<String, Object> approved(@PathVariable String app, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        java.util.Optional<GenUiApps.Version> stored = apps.approved(who, app);
        if (stored.isEmpty()) {                                  // the site's own approved version first; else the one a module ships
            if (apps.approvedHash(app) != null) {                // the site has one the caller may not open: never a module's in its place (GB promote 4)
                throw GenUiException.notFound("application");
            }
            com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted.App a = promoted.open(who, app)
                    .orElseThrow(() -> GenUiException.notFound("application"));
            audit.app(who, "genui.app.read", a.name(), "version=" + a.version() + " source=module " + a.module(), false);
            Map<String, Object> out = a.toMap();
            out.put("lock", a.lock());
            out.put("files", promoted.filesFor(who, a));
            return out;
        }
        GenUiApps.Version v = stored.get();
        audit.app(who, "genui.app.read", v.app(), detail(v), false);
        return answer(who, v, true);
    }

    /** The versions of an application the caller may see, newest first. */
    @GetMapping("/{app}/versions")
    public Map<String, Object> versions(@PathVariable String app, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        List<GenUiApps.Version> vs = apps.versions(who, app);
        if (vs.isEmpty()) {
            throw GenUiException.notFound("application");
        }
        return Map.of("app", app, "versions", vs.stream().map(v -> answer(who, v, false)).toList());
    }

    /** One version with its files and lock, when the caller may see it. */
    @GetMapping("/{app}/versions/{version}")
    public Map<String, Object> version(@PathVariable String app, @PathVariable String version, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        GenUiApps.Version v = apps.get(who, app, version).orElseThrow(() -> GenUiException.notFound("version"));
        audit.app(who, "genui.app.read", v.app(), detail(v), false);
        return answer(who, v, true);
    }

    /**
     * The capability diff between two versions the caller may see, as data for the review screen ({@code from} absent: against the approved
     * version, or against nothing for a first version). Pages, tables read, actions, layers and kinds, each added and removed; the files with a
     * line diff of each changed one; {@code widens} when the newer asks for more.
     */
    @GetMapping("/{app}/diff")
    public Map<String, Object> diff(@PathVariable String app, @RequestParam(name = "to") String to, @RequestParam(name = "from", required = false) String from,
            @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        GenUiApps.Version after = apps.get(who, app, to).orElseThrow(() -> GenUiException.notFound("version"));
        String fromHash = from != null && !from.isBlank() ? from : after.base();
        GenUiApps.Version before = fromHash == null ? null : apps.get(who, app, fromHash).orElseThrow(() -> GenUiException.notFound("version"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("app", app);
        out.put("from", before == null ? null : before.hash());
        out.put("to", after.hash());
        out.putAll(GenUiAppFolder.diff(before == null ? null : apps.filesFor(who, before), before == null ? null : before.capability(), apps.filesFor(who, after),
                after.capability()));
        return out;
    }

    /** The author proposes their draft (token-never: a person shares). */
    @PostMapping("/{app}/versions/{version}/propose")
    public Map<String, Object> propose(@PathVariable String app, @PathVariable String version, @RequestBody(required = false) Map<String, Object> body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        GenUiApps.Version v = apps.propose(who, app, version, words(body, "note"));
        audit.app(who, "genui.app.propose", app, detail(v), true);
        return answer(who, v, false);
    }

    /** A second person approves (token-never; four eyes; refused on a stale base). */
    @PostMapping("/{app}/versions/{version}/approve")
    public Map<String, Object> approve(@PathVariable String app, @PathVariable String version, @RequestBody(required = false) Map<String, Object> body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        GenUiApps.Version v = apps.approve(who, app, version, words(body, "comment"));
        audit.app(who, "genui.app.approve", app, detail(v), true);
        return answer(who, v, false);
    }

    @PostMapping("/{app}/versions/{version}/reject")
    public Map<String, Object> reject(@PathVariable String app, @PathVariable String version, @RequestBody(required = false) Map<String, Object> body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        GenUiApps.Version v = apps.reject(who, app, version, words(body, "comment"));
        audit.app(who, "genui.app.reject", app, detail(v), true);
        return answer(who, v, false);
    }

    @PostMapping("/{app}/versions/{version}/withdraw")
    public Map<String, Object> withdraw(@PathVariable String app, @PathVariable String version, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        GenUiApps.Version v = apps.withdraw(who, app, version);
        audit.app(who, "genui.app.withdraw", app, detail(v), true);
        return answer(who, v, false);
    }

    @PostMapping("/{app}/retire")
    public Map<String, Object> retire(@PathVariable String app, @RequestBody(required = false) Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        if (!GenUiApps.plausible(app, null)) {
            throw GenUiException.notFound("approved application");
        }
        GenUiApps.Version v = apps.retire(who, app, words(body, "comment"));
        audit.app(who, "genui.app.retire", app, detail(v), true);
        return answer(who, v, false);
    }

    /** The author deletes their own draft. */
    @DeleteMapping("/{app}/versions/{version}")
    public Map<String, Object> delete(@PathVariable String app, @PathVariable String version, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        if (!apps.deleteDraft(who, app, version)) {
            throw GenUiException.notFound("draft");
        }
        audit.app(who, "genui.app.delete", app, "version=" + version, true);
        return Map.of("app", app, "version", version, "deleted", true);
    }

    // ---- helpers -------------------------------------------------------------------------------------------------------------

    private Map<String, Object> answer(Principal who, GenUiApps.Version v, boolean withFiles) {
        Map<String, Object> out = v.toMap();
        if (withFiles) {
            out.put("files", apps.filesFor(who, v));
            out.put("lock", apps.lock(v));
        }
        return out;
    }

    /** The folder sent: {@code files: {path: text}}, text values only. */
    static Map<String, String> files(Map<String, Object> body) {
        if (body == null || !(body.get("files") instanceof Map<?, ?> m)) {
            throw GenUiException.bad("files is required: {path: text} of the application's folder");
        }
        Map<String, String> out = new TreeMap<>();
        for (Map.Entry<?, ?> e : m.entrySet()) {
            if (!(e.getValue() instanceof String s)) {
                throw GenUiException.bad("each file is text: " + e.getKey());
            }
            out.put(String.valueOf(e.getKey()), s);
        }
        return out;
    }

    /** What made the folder, as the sender says (model, card hash, tool pack version, question): words only, one line each, at most 400 characters. */
    static Map<String, String> provenance(Map<String, Object> body) {
        Map<String, String> out = new TreeMap<>();
        if (body != null && body.get("provenance") instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) {
                String k = String.valueOf(e.getKey());
                if (out.size() < 8 && k.matches("[a-z][a-z0-9_-]{0,31}") && e.getValue() instanceof String s) {
                    out.put(k, GenUiAsk.cut(GenUiAsk.flat(s), 400));
                }
            }
        }
        return out;
    }

    private static String words(Map<String, Object> body, String key) {
        return body != null && body.get(key) instanceof String s ? GenUiAsk.cut(GenUiAsk.flat(s), 2000) : null;
    }

    private static String verdict(GenUiAppCheck.Result r) {
        String head = r.folder() == null ? "" : "tables=" + String.join(",", r.folder().capability().tables()) + " actions=" + String.join(",", r.folder().capability().actions())
                + " layers=" + String.join(",", r.folder().capability().layers()) + " ";
        return head + "verdict=" + (r.ok() ? "ok version=" + r.hash() : String.join(",", r.problems().stream().map(GenUiAppFolder.Problem::code).distinct().toList()));
    }

    private static String detail(GenUiApps.Version v) {
        return "version=" + v.hash() + " state=" + v.state() + " tables=" + String.join(",", v.capability().tables()) + " actions="
                + String.join(",", v.capability().actions()) + " layers=" + String.join(",", v.capability().layers());
    }

    @ExceptionHandler(GenUiException.class)
    ResponseEntity<Map<String, Object>> refused(GenUiException e) {
        return ResponseEntity.status(e.status()).body(GenUiController.error(e.code(), e.getMessage()));
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, Object>> unreadable(Exception e) {
        return ResponseEntity.status(400).body(GenUiController.error("DRS-400", "the request is not readable: a JSON object body"));
    }
}
