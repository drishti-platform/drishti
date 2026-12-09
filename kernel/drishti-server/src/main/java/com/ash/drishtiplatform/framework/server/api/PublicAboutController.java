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

import com.ash.drishtiplatform.framework.common.Branding;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import com.ash.drishtiplatform.framework.server.security.oidc.OidcProperties;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * What a console's server picker may show before anyone signs in (ADR-016): the product's name, version, notice and how
 * to sign in, and the stamps a console follows (THIN_CONSOLE_DESIGN.md 3.1: short digests, no path, no secret, nothing of a person).
 * Nothing about the data, packs, users or connectors: an exclusive server stays exclusive.
 */
@RestController
public class PublicAboutController {

    private final Branding branding;
    private final Optional<BuildProperties> build;
    private final SecurityProperties security;
    private final ObjectProvider<OidcProperties> oidc;
    /** The committed profile this server was started with (config/profiles/demo.ini says {@code demo}); empty without one. */
    private final String profile;

    private final com.ash.drishtiplatform.framework.server.edition.EditionContext edition;
    private final ObjectProvider<com.ash.drishtiplatform.framework.server.engines.EngineCluster> cluster;
    private final ObjectProvider<com.ash.drishtiplatform.framework.server.modules.ModuleConfiguration.Started> modules;
    private final ObjectProvider<com.ash.drishtiplatform.framework.server.modules.ModuleNode> node;
    private final ObjectProvider<com.ash.drishtiplatform.framework.server.console.ConsoleAnswers> answers;

    public PublicAboutController(Branding branding, ObjectProvider<BuildProperties> build, SecurityProperties security,
            ObjectProvider<OidcProperties> oidc, com.ash.drishtiplatform.framework.server.edition.EditionContext edition,
            ObjectProvider<com.ash.drishtiplatform.framework.server.engines.EngineCluster> cluster,
            ObjectProvider<com.ash.drishtiplatform.framework.server.modules.ModuleConfiguration.Started> modules,
            ObjectProvider<com.ash.drishtiplatform.framework.server.modules.ModuleNode> node,
            ObjectProvider<com.ash.drishtiplatform.framework.server.console.ConsoleAnswers> answers, org.springframework.core.env.Environment env) {
        this.profile = env.getProperty("drishti.profile", "").strip();
        this.node = node;
        this.answers = answers;
        this.edition = edition;
        this.cluster = cluster;
        this.modules = modules;
        this.branding = branding;
        this.build = Optional.ofNullable(build.getIfAvailable());
        this.security = security;
        this.oidc = oidc;
    }

    @GetMapping("/public/about")
    public Map<String, Object> about(@org.springframework.web.bind.annotation.RequestAttribute(
            value = com.ash.drishtiplatform.api.kernel.api.security.Principal.ATTRIBUTE, required = false) com.ash.drishtiplatform.api.kernel.api.security.Principal who) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("product", branding.product());
        m.put("version", build.map(BuildProperties::getVersion).orElse("dev"));
        m.put("notice", branding.notice());
        m.put("tagline", branding.tagline());
        m.put("api", ApiVersion.CURRENT);                       // the published API's version (GET /api/v1/version has the range)
        m.put("apiMinSupported", ApiVersion.MIN_SUPPORTED);
        if (!profile.isEmpty()) {
            m.put("profile", profile);                          // doctor --acceptance signs in as the development administrator only on "demo"
        }
        m.put("edition", edition.instance().about());       // the console learns the edition here (LENSES.md › The design)
        m.put("lenses", edition.lensNames());               // the editions a person may open as a lens (none with an edition)
        com.ash.drishtiplatform.framework.server.engines.EngineCluster c = cluster.getIfAvailable();   // what the console shows or hides (ADMIN_GUIDE.md 5.2)
        m.put("engines", c == null ? null : c.about());
        // the modules loaded at this start (KERNEL_AND_MODULES.md): the console serves no page, route or asset of a module not listed, for anyone.
        // Told to the console's service identity and to a signed-in session only: nobody who merely reaches the port learns what is installed
        if (who != null) {
            com.ash.drishtiplatform.framework.server.modules.ModuleConfiguration.Started started = modules.getIfAvailable();
            m.put("modules", started == null ? null : started.loaded().entrySet().stream().filter(Map.Entry::getValue).map(Map.Entry::getKey).sorted().toList());
            // the module registry's fingerprint: when it changes, a console reads /public/modules/manifests again (its distribution's modules)
            com.ash.drishtiplatform.framework.server.modules.ModuleNode n = node.getIfAvailable();
            m.put("manifests", n == null ? null : n.fingerprint());
        }
        // the console's signal (THIN_CONSOLE_DESIGN.md 3.1): a short digest per answer it keeps; a changed one is asked again before the next page
        com.ash.drishtiplatform.framework.server.console.ConsoleAnswers a = answers.getIfAvailable();
        m.put("stamps", a == null ? null : a.stamps());
        OidcProperties o = oidc.getIfAvailable();
        m.put("signIn", Map.of("required", security.enabled(), "password", true, "singleSignOn", o != null && Boolean.TRUE.equals(o.enabled())));
        return m;
    }
}
