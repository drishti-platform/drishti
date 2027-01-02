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
import com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted;
import com.ash.drishtiplatform.framework.server.genui.sandbox.BundleStore;
import com.ash.drishtiplatform.framework.server.genui.sandbox.CodeCheck;
import com.ash.drishtiplatform.framework.server.security.ViewAudit;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The console screens' reads of an application (docs/guides/API_REFERENCE.md, GenUI applications):
 *
 * <ul>
 *   <li>{@code GET /api/v1/genui/apps/{app}/pages/{page}/view[?version=]}: the compiled view of one page for the caller, compiled as a page of
 *       its application and drawn as the caller (their row rules, masks and links), as every Drishti screen. Without {@code version}: the
 *       site's approved version (a module's promoted one only when the site has none); with it, a version the caller may see (a draft its
 *       author's alone, a proposal its author's and the approvers'). A page whose {@code requires} the caller lacks is unknown.</li>
 *   <li>{@code GET /api/v1/genui/apps/{app}/versions/{version}/code}: each code panel of the version, its bundle's script and the report of
 *       the installed {@code check_code} against the stored form the compile wrote; for the version's author and the approvers only.</li>
 * </ul>
 *
 * Every answer is decided from the stored version and the session's rights now; anything the caller may not see answers {@code 404}, as an
 * unknown one. Each read is one access-log event of kind {@code genui-app} with names and hashes only, never a value or a script.
 */
@RestController
@RequestMapping("/api/v1/genui/apps")
@ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
public class GenUiAppPagesController {

    private final GenUiApps apps;
    private final GenUiAudit audit;
    private final GenUiPromoted promoted;
    private final GenUiAppCompiler compiler;
    private final GenUiBoardView views;
    private final BundleStore bundles;
    private final ObjectProvider<CodeCheck> checker;
    private ViewAudit viewAudit = ViewAudit.off();

    public GenUiAppPagesController(GenUiApps apps, GenUiAudit audit, GenUiPromoted promoted, GenUiAppCompiler compiler, GenUiBoardView views, BundleStore bundles,
            ObjectProvider<CodeCheck> checker) {
        this.apps = apps;
        this.audit = audit;
        this.promoted = promoted;
        this.compiler = compiler;
        this.views = views;
        this.bundles = bundles;
        this.checker = checker;
    }

    /** The view audit; off unless the server has one. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void viewAudit(ViewAudit viewAudit) {
        this.viewAudit = viewAudit == null ? ViewAudit.off() : viewAudit;
    }

    /** The compiled view of one page for the caller (see the class comment). */
    @GetMapping("/{app}/pages/{page}/view")
    public ViewModel view(@PathVariable String app, @PathVariable String page, @RequestParam(name = "version", required = false) String version,
            @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        if (!GenUiApps.plausible(app, null) || page == null || !page.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,63}")) {
            throw GenUiException.notFound("page");
        }
        Opened o = open(who, app, version);
        GenUiAppFolder.Page p = o.capability().pages().stream().filter(x -> x.id().equals(page)).findFirst().orElse(null);
        if (p == null || p.requires() != null && !apps.holds(who, p.requires())) {
            throw GenUiException.notFound("page");
        }
        List<GenUiAppFolder.Problem> layers = apps.checker().layerProblemsOfPage(o.files(), p.file());
        if (!layers.isEmpty()) {                                // a layer switched off since the approval stops the page
            audit.app(who, "genui.app.view", app, "version=" + o.version() + " page=" + page + " verdict=RGK-214", false);
            throw new GenUiException(422, "RGK-214", layers.get(0).message() + " (" + layers.get(0).file() + ")");
        }
        Sutra sutra = compiler.page(who, o.files(), p.file());                // as the reader may use it: a module they may not use does not compile for them
        if (sutra == null) {
            audit.app(who, "genui.app.view", app, "version=" + o.version() + " page=" + page + " verdict=RGK-172", false);
            throw new GenUiException(422, "RGK-172", "the page does not compile as a page of its application on this server");
        }
        ViewModel model = views.viewOf(who, app + "/" + page, sutra);
        audit.app(who, "genui.app.view", app, "version=" + o.version() + " source=" + o.source() + " page=" + page + " tables="
                + String.join(",", o.capability().tables()), false);
        if (!viewAudit.kinds().isEmpty()) {                     // no audited kind on this server: not even the catalogue is asked
            List<String> tables = List.copyOf(o.capability().tables());
            String query = "application " + app + " page " + page + " version " + o.version() + ": " + (model.panels() == null ? 0 : model.panels().size())
                    + " fragments over tables " + String.join(",", tables);
            String through = "application " + app + " (" + ViewAudit.through(who) + ")";
            for (String kind : views.kinds(who, tables)) {
                viewAudit.viewed(who, new ViewAudit.View("genui", kind, app + "/" + page, query, null, null, through));
            }
        }
        return model;
    }

    /**
     * Each code panel of a version, its script and the installed check's report; the author and the approvers only (anyone else: 404), so the
     * stored forms compile with the instance now and its answer names no compile problem (only RGK-172 or the code check's own report).
     */
    @GetMapping("/{app}/versions/{version}/code")
    public Map<String, Object> code(@PathVariable String app, @PathVariable String version, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        GenUiApps.Version v = apps.get(who, app, version).orElseThrow(() -> GenUiException.notFound("version"));
        if (!GenUiApps.samePerson(v.author(), who.user()) && !apps.mayDecide(who)) {
            throw GenUiException.notFound("version");              // a reader of the approved version is not a reviewer of its code
        }
        Map<String, String> files = apps.files(v);
        CodeCheck check = checker.getIfAvailable(() -> CodeCheck.NONE);
        List<Map<String, Object>> panels = new ArrayList<>();
        List<String> codes = new ArrayList<>();
        for (GenUiAppFolder.Page p : v.capability().pages()) {
            if (p.requires() != null && !apps.holds(who, p.requires())) {
                continue;                                          // a page the caller may not read, as everywhere
            }
            List<GenUiAppFolder.CodePanel> here = v.capability().code().stream().filter(c -> c.file().equals(p.file())).toList();
            if (here.isEmpty()) {
                continue;
            }
            Map<String, Map<String, Object>> stored = compiler.declarations(files, p.file());
            for (GenUiAppFolder.CodePanel c : here) {
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("file", p.file());
                one.put("panel", c.panel());
                Map<String, Object> decl = stored == null ? null : stored.get(c.panel());
                Optional<BundleStore.Stored> script = decl != null && decl.get("bundle") instanceof String b ? bundles.get(b) : Optional.empty();
                one.put("script", script.map(BundleStore.Stored::text).orElse(null));
                Map<String, Object> report = new LinkedHashMap<>();
                if (decl == null) {
                    report.put("ok", false);
                    report.put("problems", List.of(problem("RGK-172", 0, 0, "the page does not compile as a page of its application: no stored form to check against")));
                } else if (script.isEmpty()) {
                    report.put("ok", false);
                    report.put("problems", List.of(problem("BR-404", 0, 0, "no bundle " + decl.get("bundle") + " is stored on this server")));
                } else {
                    CodeCheck.Result r = check.check(script.get().text(), decl);
                    boolean ok = r.ok() && script.get().name().equals(r.hash());
                    report.put("ok", ok);
                    report.put("problems", r.problems().stream().map(x -> problem(x.code(), x.line(), x.column(), x.message())).toList());
                }
                report.put("checker", check.version());
                one.put("report", report);
                panels.add(one);
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> ps = (List<Map<String, Object>>) report.get("problems");
                codes.add(c.panel() + "=" + (Boolean.TRUE.equals(report.get("ok")) ? "ok" : ps.stream().map(x -> String.valueOf(x.get("code"))).distinct().toList()));
            }
        }
        audit.app(who, "genui.app.code", app, "version=" + v.hash() + " state=" + v.state() + " panels=" + panels.size() + " " + String.join(" ", codes), false);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("app", app);
        out.put("version", v.hash());
        out.put("panels", panels);
        return out;
    }

    private static Map<String, Object> problem(String code, int line, int column, String message) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", code);
        m.put("line", line);
        m.put("column", column);
        m.put("message", message);
        return m;
    }

    /** What a view is drawn from: the files, the capability, the version and where it came from. */
    private record Opened(Map<String, String> files, GenUiAppFolder.Capability capability, String version, String source) {}

    private Opened open(Principal who, String app, String version) {
        if (version != null && !version.isBlank()) {
            // as the store offers it: an approved one to whom may open it, a draft to its author, a proposal or a retired one to its author and the approvers
            GenUiApps.Version v = apps.get(who, app, version.strip()).orElseThrow(() -> GenUiException.notFound("version"));
            return new Opened(apps.filesFor(who, v), v.capability(), v.hash(), v.state());
        }
        Optional<GenUiApps.Version> stored = apps.approved(who, app);
        if (stored.isPresent()) {
            return new Opened(apps.filesFor(who, stored.get()), stored.get().capability(), stored.get().hash(), GenUiApps.APPROVED);
        }
        if (apps.approvedHash(app) != null) {                   // the site has an approved version the caller may not open: never a module's instead
            throw GenUiException.notFound("application");
        }
        GenUiPromoted.App a = promoted.open(who, app).orElseThrow(() -> GenUiException.notFound("application"));
        return new Opened(a.files(), a.capability(), a.version(), "module " + a.module());
    }

    @ExceptionHandler(GenUiException.class)
    ResponseEntity<Map<String, Object>> refused(GenUiException e) {
        return ResponseEntity.status(e.status()).body(GenUiController.error(e.code(), e.getMessage()));
    }
}
