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
 */
package com.ash.drishtiplatform.framework.server.sources;

import com.ash.drishtiplatform.api.engine.Health;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.api.lifecycle.HealthView;
import com.ash.drishtiplatform.framework.common.sources.SourceRoot;
import com.ash.drishtiplatform.framework.common.sources.SourceRoots;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin, Source roots (docs/admin/ADMIN_GUIDE.md, "Source roots"): the unmanaged lakes ({@code managed: false}) users may declare external
 * tables under. {@code GET /api/v1/admin/sources/roots} every root with its resolved folder, health, permission and the names (never the
 * values) of its secrets, and the files that were refused with the words; {@code POST} the same path adds one (administrators only);
 * {@code GET /api/v1/sources/roots} the roots the caller holds the permission for, with name and description only (no folder).
 * The roots are read from the lake folder at every call, so an edit shows at once; the server writes a root's file only on an
 * administrator's explicit POST.
 */
@RestController
public class SourceRootsController {

    private static final Logger LOG = LoggerFactory.getLogger(SourceRootsController.class);

    private final Entitlements entitlements;
    private final Supplier<Path> lakeDir;
    private final Supplier<Function<String, String>> environment;
    private final Supplier<SourceRoots.Reserved> reserved;
    private Supplier<Boolean> uploadsOn = () -> false;

    @org.springframework.beans.factory.annotation.Autowired
    SourceRootsController(Entitlements entitlements, com.ash.drishtiplatform.framework.server.security.RoleCatalog roles,
            org.springframework.core.env.Environment springEnv) {
        this(entitlements, SourceRootsController::runtimeDir, SourceRootsController::runtimeEnv, null);
        this.uploadsOn = () -> springEnv.getProperty("drishti.sources.uploads-enabled", Boolean.class, true);
        registerPermissions(roles);
    }

    /** The roots are the choices of the permission family {@code sources:declare:<root>}: a role can hold it only for a root that is configured now. */
    void registerPermissions(com.ash.drishtiplatform.framework.server.security.RoleCatalog roles) {
        if (roles != null) {
            roles.registerFamily(SourceRoot.PERMISSION_PREFIX, () -> SourceRoots.read(dir(), env(), reserved.get()).all().keySet());
        }
    }

    /** For tests: the lake folder and the settings the roots are read with; the folders the server keeps for itself are the data folder and the lake folder. */
    SourceRootsController(Entitlements entitlements, Supplier<Path> lakeDir, Supplier<Function<String, String>> environment) {
        this(entitlements, lakeDir, environment, null);
    }

    /** As above, with the reserved folders given (null: the data folder, the lake folder and the identity database's folder, from the settings). */
    SourceRootsController(Entitlements entitlements, Supplier<Path> lakeDir, Supplier<Function<String, String>> environment,
            Supplier<SourceRoots.Reserved> reserved) {
        this.entitlements = entitlements;
        this.lakeDir = lakeDir;
        this.environment = environment;
        this.reserved = reserved != null ? reserved : this::defaultReserved;
    }

    /** The data folder (everything Drishti creates, the content store among it), the lake folder, and the folder of a file-based identity database. */
    private SourceRoots.Reserved defaultReserved() {
        Function<String, String> env = env();
        String data = env.apply("drishti.data.dir");
        return SourceRoots.Reserved.standard(Path.of(data != null && !data.isBlank() ? data : com.ash.drishtiplatform.api.pluginkit.Roots.data()), dir(),
                env.apply("drishti.identity.database-url"));
    }

    private SourceRoots.Access access(Principal p) {
        return SourceRoots.access(entitlements.isAdmin(p), s -> entitlements.holds(p, s));
    }

    private Path dir() {
        return lakeDir.get();
    }

    private Function<String, String> env() {
        return environment.get();
    }

    private static Path runtimeDir() {
        return com.ash.drishtiplatform.lake.config.Lakes.dir(com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime());
    }

    private static Function<String, String> runtimeEnv() {
        Map<String, String> settings = com.ash.drishtiplatform.lake.config.Lakes.environment(com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime());
        return k -> settings.getOrDefault(k, System.getenv(k));
    }

    @GetMapping("/api/v1/admin/sources/roots")
    public Map<String, Object> list(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return view(SourceRoots.read(dir(), env(), reserved.get()), env());
    }

    @GetMapping("/api/v1/sources/roots")
    public Map<String, Object> mine(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (SourceRoot r : SourceRoots.read(dir(), env(), reserved.get()).usableBy(access(p))) {
            out.add(Map.of("name", r.name(), "description", r.description()));
        }
        if (p != null && p.user() != null && !p.user().isBlank() && uploadsOn.get()) {
            out.add(Map.of("name", "personal", "description", "Your own upload space (files you upload; only you can see them)", "upload", true));
        }
        return Map.of("roots", out);
    }

    /** Body: {@code name}, {@code root} (the absolute folder), optional {@code description} and {@code storage} (credentials as references). */
    @PostMapping("/api/v1/admin/sources/roots")
    public Map<String, Object> add(@RequestBody Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        Map<String, String> storage = new LinkedHashMap<>();
        if (body.get("storage") instanceof Map<?, ?> m) {
            m.forEach((k, v) -> storage.put(String.valueOf(k), String.valueOf(v)));
        }
        SourceRoot r = SourceRoots.add(access(p), dir(), str(body.get("name")), str(body.get("root")), str(body.get("description")), storage, env(), reserved.get());
        LOG.info("source root {} added by {}: {}", r.name(), p.user(), r.folder());
        return row(r, env());
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }

    static Map<String, Object> view(SourceRoots roots, Function<String, String> env) {
        List<Map<String, Object>> rows = new ArrayList<>();
        roots.all().values().forEach(r -> rows.add(row(r, env)));
        return Map.of("roots", rows, "refused", roots.refused());
    }

    static Map<String, Object> row(SourceRoot r, Function<String, String> env) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", r.name());
        m.put("folder", r.folder().toString());
        m.put("description", r.description());
        m.put("permission", r.permission());
        m.put("secrets", r.secrets().keySet());
        m.put("file", r.file().toString());
        m.put("health", HealthView.of(r.health(env, Instant.now())));
        return m;
    }

    /** At start: each root's resolved folder and health in the log (the start log lists every resolved path; no secret). */
    @EventListener(ApplicationReadyEvent.class)
    void logRoots() {
        try {
            SourceRoots roots = SourceRoots.read(dir(), env(), reserved.get());
            roots.all().values().forEach(r -> {
                Health h = r.health(env(), Instant.now());
                LOG.info("source root {}: {} ({}{})", r.name(), r.folder(), h.state(), h.reasons().isEmpty() ? "" : ": " + String.join("; ", h.reasons()));
            });
            roots.refused().forEach((n, why) -> LOG.warn("source root {} refused: {}", n, why));
        } catch (RuntimeException e) {
            LOG.warn("the source roots could not be read: {}", e.getMessage());
        }
    }
}
