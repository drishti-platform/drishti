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
package com.ash.drishtiplatform.framework.server.api;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.rachana.SutraProblem;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Raw entities (F9), the source plugins and the loaded Sutras. */
@RestController
@RequestMapping("/api/v1")
public class CatalogController {

    private final SourceRouter router;
    private final SourceRegistry sources;
    private final SutraRegistry sutras;
    private final com.ash.drishtiplatform.framework.rachana.about.AboutCatalog about;
    private final Entitlements entitlements;
    private final java.util.Optional<org.springframework.boot.info.BuildProperties> build;
    private final com.ash.drishtiplatform.framework.server.security.SecurityProperties security;
    private final com.ash.drishtiplatform.framework.packs.PackRegistry packRegistry;
    private final com.ash.drishtiplatform.framework.server.security.PackAccess packAccess;
    private final com.ash.drishtiplatform.framework.common.Branding branding;

    private com.ash.drishtiplatform.framework.server.edition.EditionCommands edition = com.ash.drishtiplatform.framework.server.edition.EditionCommands.NONE;

    /** The edition's command allow-list (LENSES.md › The design); none: every command shown. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setEdition(com.ash.drishtiplatform.framework.server.edition.EditionCommands edition) {
        this.edition = edition;
    }

    public CatalogController(SourceRouter router, SourceRegistry sources, SutraRegistry sutras, Entitlements entitlements,
            org.springframework.beans.factory.ObjectProvider<org.springframework.boot.info.BuildProperties> build,
            com.ash.drishtiplatform.framework.server.security.SecurityProperties security, com.ash.drishtiplatform.framework.packs.PackRegistry packRegistry,
            com.ash.drishtiplatform.framework.server.security.PackAccess packAccess, com.ash.drishtiplatform.framework.common.Branding branding,
            com.ash.drishtiplatform.framework.rachana.about.AboutCatalog about, RecordReads reads) {
        this.reads = reads;
        this.about = about;
        this.branding = branding;
        this.packAccess = packAccess;
        this.packRegistry = packRegistry;
        this.entitlements = entitlements;
        this.build = java.util.Optional.ofNullable(build.getIfAvailable());
        this.security = security;
        this.router = router;
        this.sources = sources;
        this.sutras = sutras;
    }

    private final RecordReads reads;

    @GetMapping("/entities/{kind}/{id}/raw")
    public ApiDtos.RawEntity raw(@PathVariable String kind, @PathVariable String id, AsOf asOf,
            @RequestAttribute(Principal.ATTRIBUTE) Principal principal) {
        return reads.raw(kind, id, asOf, principal);
    }

    /** Version, build and what is loaded: the About page. */
    @GetMapping("/about")
    public Map<String, Object> about() {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("product", branding.product());
        m.put("tagline", branding.tagline());
        m.put("owner", branding.owner());
        m.put("version", build.map(b -> b.getVersion()).orElse("dev"));
        m.put("built", build.map(b -> String.valueOf(b.getTime())).orElse(""));
        m.put("java", System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")");
        m.put("uptimeSeconds", java.lang.management.ManagementFactory.getRuntimeMXBean().getUptime() / 1000);
        m.put("sutras", sutras.all().stream().map(s -> s.name() + " v" + s.version()).sorted().toList());
        m.put("sources", sources().sources());
        m.put("securityEnabled", security.enabled());
        m.put("packs", packs(null));
        m.put("copyright", branding.copyright());
        m.put("notice", branding.notice());
        m.put("edition", edition.edition().about());       // the instance's edition, or the caller's lens       // {name, title, packs, allowOnly}, or null: the full Drishti (LENSES.md)
        com.ash.drishtiplatform.framework.server.engines.EngineCluster c = engines;
        m.put("engines", c == null ? null : c.about());    // the compute engines: here and in the cluster (ADMIN_GUIDE.md section 5.2)
        return m;
    }

    private com.ash.drishtiplatform.framework.server.engines.EngineCluster engines;

    /** The compute engines' view (absent in a test that builds the controller alone). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void engines(com.ash.drishtiplatform.framework.server.engines.EngineCluster cluster) {
        this.engines = cluster;
    }

    /** The enabled domain packs (not switched off in Admin → Packs), with what the console needs from each. */
    @GetMapping("/packs")
    public List<Map<String, Object>> packs(@RequestAttribute(value = Principal.ATTRIBUTE, required = false) Principal who) {
        List<String> assigned = who == null ? packAccess.installed() : packAccess.assigned(who.user());
        List<String> active = who == null ? packAccess.installed() : packAccess.active(who.user());
        return packRegistry.packs().stream().filter(p -> packAccess.isEnabled(p.name())).filter(p -> !packAccess.hidden(p.name()))
                .filter(p -> packAccess.sampleVisible(who == null ? null : who.user(), p.name()))
                .filter(p -> who == null || entitlements.mayPack(who, p.name())).map(p -> {
            Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("name", p.name());
            m.put("version", p.version());
            m.put("title", p.title());
            m.put("description", p.description());
            m.put("console", withoutInactive(p.manifest().getOrDefault("console", Map.of())));
            m.put("sample", p.sample());
            // where the pack was found, in words (KERNEL_AND_MODULES.md section 18); its folder is never sent: the console asks the pack's
            // console answer (THIN_CONSOLE_DESIGN.md 3.4), and folders are administrators' knowledge (GET /api/v1/admin/... of Admin -> Packs)
            com.ash.drishtiplatform.framework.common.resolution.ConfigResolution res = packRegistry.resolution();
            com.ash.drishtiplatform.framework.common.resolution.PackResolver.Located at = res == null ? null : res.packs().packs().get(p.name());
            m.put("origin", at == null ? "" : at.origin());
            m.put("kinds", p.kinds().stream().filter(k -> !packAccess.commandOff(k) && edition.kindShown(k)).toList());   // a command turned off: its kind is not named
            Map<String, Object> links = links(p.manifest());
            links.values().removeIf(l -> l instanceof Map<?, ?> r && packAccess.commandOff(String.valueOf(r.get("kind"))));
            m.put("links", links);                 // graph.fields: which fields name which kinds (the designer's linked records)
            m.put("python", packRegistry.python(p.name()));        // Calc: enabled, and starter snippets (USER_GUIDE.md)
            m.put("assigned", assigned.contains(p.name()));
            m.put("active", active.contains(p.name()));
            return m;
        }).toList();
    }

    /** The pack's console settings without the example commands whose command an administrator turned off (Admin → Functions). */
    private Object withoutInactive(Object console) {
        if (!(console instanceof Map<?, ?> c) || !(c.get("examples") instanceof List<?> examples) || packAccess.commands() == null && !edition.edition().active()) {
            return console;
        }
        Map<Object, Object> out = new java.util.LinkedHashMap<>(c);
        out.put("examples", examples.stream().filter(e -> {
            Object cmd = e instanceof List<?> l && !l.isEmpty() ? l.get(0) : e;
            String head = String.valueOf(cmd).trim().split("\\s+", 2)[0];
            return (packAccess.commands() == null || packAccess.commands().commandOn(head)) && edition.codeShown(head);
        }).toList());
        return out;
    }

    /**
     * A pack's {@code graph.fields} as {@code {FIELD: {kind, label[, scope]}}}: the fields that name another entity; {@code scope: pack}
     * when the field links from the pack's own kinds only.
     */
    public static Map<String, Object> links(Map<String, Object> manifest) {
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        if (manifest.get("graph") instanceof Map<?, ?> g && g.get("fields") instanceof Map<?, ?> f) {
            f.forEach((k, v) -> {
                if (v instanceof Map<?, ?> r && r.get("kind") != null) {
                    Map<String, Object> ref = new java.util.LinkedHashMap<>();
                    ref.put("kind", String.valueOf(r.get("kind")));
                    ref.put("label", String.valueOf(r.get("label") == null ? k : r.get("label")));
                    if ("pack".equals(r.get("scope"))) {
                        ref.put("scope", "pack");
                    }
                    out.put(String.valueOf(k), ref);
                }
            });
        }
        return out;
    }

    /** The caller's active packs; {@code PUT} chooses among the packs assigned to them. */
    @GetMapping("/me/packs")
    public Map<String, Object> myPacks(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return Map.of("assigned", packAccess.assigned(p.user()), "active", packAccess.active(p.user()));
    }

    @org.springframework.web.bind.annotation.PutMapping("/me/packs")
    public Map<String, Object> choosePacks(@org.springframework.web.bind.annotation.RequestBody Map<String, List<String>> body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        packAccess.choose(p.user(), body.get("active"));
        return myPacks(p);
    }

    @GetMapping("/sources")
    public ApiDtos.SourcesResponse sources() {
        List<ApiDtos.SourceInfo> out = new ArrayList<>();
        for (SourcePlugin p : sources.plugins()) {
            var m = p.manifest();
            out.add(new ApiDtos.SourceInfo(m.name(), m.version(), m.kinds(), m.capabilities().live(), m.capabilities().search(),
                    m.capabilities().reverseLookup(), com.ash.drishtiplatform.api.lifecycle.HealthView.line(sources.health(m.name()))));   // the board's verdict, bounded
        }
        return new ApiDtos.SourcesResponse(out, sources.failures());
    }

    @GetMapping("/sutras")
    public List<ApiDtos.SutraInfo> sutras(@RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        return sutras.all().stream().filter(s -> com.ash.drishtiplatform.framework.server.rachana.SutraSeen.seen(sutras, entitlements, who, s)).map(s -> new ApiDtos.SutraInfo(s.name(), s.version(),
                sutras.versions(s.name()), s.domain(), s.match().kind(), s.match().where(), s.match().priority())).toList();
    }

    @GetMapping("/sutras/{name}/{version}")
    public Sutra sutra(@PathVariable String name, @PathVariable int version, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        return sutras.get(name, version).filter(s -> com.ash.drishtiplatform.framework.server.rachana.SutraSeen.seen(sutras, entitlements, who, s))
                .orElseThrow(() -> new com.ash.drishtiplatform.api.error.DrishtiException(com.ash.drishtiplatform.api.error.ErrorCode.SUTRA_NOT_FOUND, name + "@" + version));
    }

    /** The load problems of the Sutra folders and the packs' about files, leaving out those of a pack whose module is not the caller's. */
    @GetMapping("/sutras/problems")
    public Map<String, List<SutraProblem>> problems(@RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        Map<String, List<SutraProblem>> out = new java.util.LinkedHashMap<>();
        sutras.problems().forEach((file, ps) -> {
            if (sutras.packOf(java.nio.file.Path.of(file)).map(p -> entitlements.mayPack(who, p)).orElse(true)) {
                out.put(sutras.relative(file), sutras.relative(ps));      // SEC-11: no server paths
            }
        });
        about.problems().forEach((file, ps) -> {                       // packs' about files (DRS-2040 to 2044), named pack/file
            int slash = file.indexOf('/');
            if (slash <= 0 || entitlements.mayPack(who, file.substring(0, slash))) {
                out.put(file, ps);
            }
        });
        return out;
    }
}
