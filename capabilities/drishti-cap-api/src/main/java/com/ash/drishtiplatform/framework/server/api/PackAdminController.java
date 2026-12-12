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

import com.ash.drishtiplatform.framework.identity.PackStateStore;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.yaml.snakeyaml.Yaml;

/**
 * Admin → Packs: every pack on disk, whether the server loaded it, and whether it is switched on. A loaded pack is
 * switched off or on for everyone at once (its kinds, mnemonics and views disappear or return at the next request).
 * A pack on disk that is not loaded can be <b>loaded</b>: it is checked together with the loaded packs, recorded in the
 * pack overlay ({@code drishti.packs.added}), and put to use at once, with no restart ({@link com.ash.drishtiplatform.framework.server.lifecycle.PackReloader}).
 * A pack loaded that way can be <b>unloaded</b> the same way, unless another loaded pack extends it. Sample packs are marked, and
 * "Hide samples from business users" saves who sees them. Every change is audited.
 */
@RestController
@RequestMapping("/api/v1/admin/packs")
public class PackAdminController {

    /** {"enabled": true|false}. */
    public record Switch(Boolean enabled) {}

    private final PackRegistry registry;
    private final PackAccess access;
    private final PackStateStore states;
    private final Entitlements entitlements;
    private final Path dir;
    private final Environment env;
    private final com.ash.drishtiplatform.framework.server.lifecycle.PackOverlay overlay;
    private final com.ash.drishtiplatform.framework.identity.AuditLog audit;
    private final com.ash.drishtiplatform.framework.server.lifecycle.PackReloader reloader;
    private final com.ash.drishtiplatform.framework.packs.SamplePolicy policy;

    private final com.ash.drishtiplatform.framework.server.lifecycle.RetryService retry;
    private final com.ash.drishtiplatform.framework.rachana.SutraRegistry sutras;
    private final com.ash.drishtiplatform.framework.server.design.HistoryDefinitions history;
    /** Each pack's lifecycle here (docs/architecture/LIFECYCLE.md): its state shown, Suspend and Resume offered. */
    private final org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.packs.PackLifecycles> lifecycles;

    public PackAdminController(PackRegistry registry, PackAccess access, PackStateStore states, Entitlements entitlements, Environment env,
            com.ash.drishtiplatform.framework.identity.AuditLog audit, com.ash.drishtiplatform.framework.server.lifecycle.PackReloader reloader, com.ash.drishtiplatform.framework.packs.SamplePolicy policy,
            com.ash.drishtiplatform.framework.server.lifecycle.RetryService retry, com.ash.drishtiplatform.framework.rachana.SutraRegistry sutras, com.ash.drishtiplatform.framework.server.design.HistoryDefinitions history,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.packs.PackLifecycles> lifecycles) {
        this.lifecycles = lifecycles;
        this.history = history;
        this.retry = retry;
        this.sutras = sutras;
        this.reloader = reloader;
        this.policy = policy;
        this.registry = registry;
        this.access = access;
        this.states = states;
        this.entitlements = entitlements;
        this.env = env;
        this.audit = audit;
        this.dir = Path.of(com.ash.drishtiplatform.framework.packs.PackPaths.packsDir(env));
        this.overlay = new com.ash.drishtiplatform.framework.server.lifecycle.PackOverlay(Path.of(com.ash.drishtiplatform.framework.packs.PackPaths.overlay(env)));
    }

    private Map<String, Object> outcome(String name, com.ash.drishtiplatform.framework.server.lifecycle.PackReloader.Result r) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", name);
        out.put("added", overlay.added());
        out.put("restarting", false);
        out.put("loaded", r.loaded());
        out.put("reloaded", r.reloaded());
        out.put("unloaded", r.unloaded());
        out.put("problems", r.problems());
        out.put("restartFor", r.restartFor());
        out.put("note", "Applied now; no restart." + (r.restartFor().isEmpty() ? ""
                : " Needs a restart to take effect: " + String.join(", ", r.restartFor()) + "."));
        return out;
    }

    /** Loads a pack that is on disk but not loaded: checked with the loaded packs, then in use at once (no restart). */
    @org.springframework.web.bind.annotation.PostMapping("/{name}/load")
    public Map<String, Object> load(@PathVariable String name, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return outcome(name, reloader.load(name, p.user()));
    }

    /** Unloads a pack an administrator loaded (packs named in the site configuration stay); refused while another loaded pack extends it. */
    @org.springframework.web.bind.annotation.PostMapping("/{name}/unload")
    public Map<String, Object> unload(@PathVariable String name, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return outcome(name, reloader.unload(name, p.user()));
    }

    /**
     * After a loaded pack's files changed (a deploy, a registry upgrade or rollback): the same check as at start, then the
     * pack is swapped in without a restart; {@code undo} puts the files back if the check fails.
     */
    public Map<String, Object> reload(String action, String name, Principal p, Runnable undo) {
        return outcome(name, reloader.refresh(name, p.user(), action, undo));
    }

    /** Who sees sample packs, and which packs are samples. */
    @GetMapping("/samples")
    public Map<String, Object> samples(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return samplesState();
    }

    private Map<String, Object> samplesState() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("mode", policy.mode());
        out.put("configured", policy.configured());
        out.put("overridden", policy.overridden());
        out.put("modes", com.ash.drishtiplatform.framework.packs.SamplePolicy.MODES);
        List<String> names = new ArrayList<>();
        for (Map<String, Object> m : onDisk()) {
            if (Boolean.TRUE.equals(m.get("sample"))) {
                names.add((String) m.get("name"));
            }
        }
        out.put("samples", names);
        return out;
    }

    /** {"mode": "visible" | "developers" | "hidden" | "default"}: "default" removes the saved setting, so drishti.packs.samples decides. */
    public record Samples(String mode) {}

    /** "Hide samples from business users": saves the mode (overriding the property), applies it now, and audits it. */
    @PutMapping("/samples")
    public Map<String, Object> setSamples(@RequestBody Samples s, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        String mode = s.mode() == null ? "" : s.mode().strip().toLowerCase(java.util.Locale.ROOT);
        String was = policy.mode();
        if ("default".equals(mode)) {
            policy.clear();
        } else if (com.ash.drishtiplatform.framework.packs.SamplePolicy.MODES.contains(mode)) {
            policy.set(mode);
        } else {
            throw new com.ash.drishtiplatform.api.error.DrishtiException(com.ash.drishtiplatform.api.error.ErrorCode.BAD_REQUEST,
                    "mode is one of " + com.ash.drishtiplatform.framework.packs.SamplePolicy.MODES + " or default, not '" + s.mode() + "'");
        }
        audit.record(p.user(), "pack-samples", policy.mode(), "sample packs: " + was + " -> " + policy.mode() + (policy.overridden() ? " (saved)" : " (from configuration)"));
        com.ash.drishtiplatform.framework.server.lifecycle.PackReloader.Result r = reloader.reconcile(p.user(), "sample packs now " + policy.mode(), Set.of());
        Map<String, Object> out = samplesState();
        out.put("loaded", r.loaded());
        out.put("unloaded", r.unloaded());
        return out;
    }

    @GetMapping
    public List<Map<String, Object>> all(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        List<Map<String, Object>> out = new ArrayList<>();
        Set<String> loaded = registry.packs().stream().map(Pack::name).collect(Collectors.toSet());
        Map<String, Map<String, Object>> retrying = retry.packs();
        for (Pack pack : registry.packs()) {
            Map<String, Object> m = row(pack.name(), pack.title(), pack.description(), pack.version());
            m.put("retry", retrying.get(pack.name()));
            m.put("loaded", true);
            m.put("added", overlay.added().contains(pack.name()));
            m.put("sample", pack.sample());
            String bad = registry.problems().get(pack.name());
            String historyProblem = history.problem(pack);                 // a bad history: block (QA2-06): the pack runs, its kinds keep the default history
            m.put("problem", bad == null ? historyProblem : historyProblem == null ? bad : bad + "; " + historyProblem);
            m.put("historyProblems", history.errors(pack));
            m.put("enabled", access.isEnabled(pack.name()));
            com.ash.drishtiplatform.framework.packs.PackLifecycles lc = lifecycles.getIfAvailable();
            if (lc != null) {
                m.put("lifecycle", lc.state(pack.name()).name());
                lc.machine(pack.name()).ifPresent(x -> m.put("lifecycleBy", x.by()));
            }
            m.put("extends", pack.parents());
            m.put("requiredBy", access.requiredBy(pack.name()));
            m.put("kinds", pack.kinds());
            m.put("connectors", pack.connectorRefs());                 // the connectors it names, and those its routes use
            m.put("sutraProblems", PackSutraProblems.of(sutras, pack.dir()));
            m.put("mnemonics", List.copyOf(map(pack.manifest().get("mnemonics")).keySet()));
            states.find(pack.name()).ifPresent(s -> {
                m.put("updatedAt", s.updatedAt());
                m.put("updatedBy", s.updatedBy());
            });
            // the pack's own file says when it last changed (a deploy); shown when newer than the last switch, or when it was never switched
            changedOnDisk(pack.dir()).filter(t -> !(m.get("updatedAt") instanceof java.time.Instant at) || t.isAfter(at)).ifPresent(t -> {
                m.put("updatedAt", t);
                m.put("updatedBy", "files on disk");
            });
            out.add(m);
        }
        for (Map<String, Object> m : onDisk()) {
            if (!loaded.contains((String) m.get("name"))) {
                m.put("loaded", false);
                m.put("enabled", false);
                m.put("problem", registry.problems().get((String) m.get("name")));
                m.put("retry", retrying.get((String) m.get("name")));
                out.add(m);
            }
        }
        return out;
    }

    @PutMapping("/{name}")
    public Map<String, Object> change(@PathVariable String name, @RequestBody Switch s, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        access.setEnabled(name, !Boolean.FALSE.equals(s.enabled()), p.user());
        return Map.of("name", name, "enabled", access.isEnabled(name), "enabledPacks", access.enabled());
    }

    /**
     * Packs on disk, as the resolution finds them (KERNEL_AND_MODULES.md section 18.8): each with its origin (site, module, kernel) and
     * folder; a pack of a module that is off with that module; every problem of the resolution (a clash, a name twice) as its own row.
     */
    private List<Map<String, Object>> onDisk() {
        com.ash.drishtiplatform.framework.common.resolution.ConfigResolution r = com.ash.drishtiplatform.framework.packs.PackPaths.resolve(env);
        List<Map<String, Object>> out = new ArrayList<>();
        r.packs().packs().forEach((name, at) -> onDisk(at.dir()).forEach(m -> {
            m.put("origin", at.origin());
            m.put("folder", at.dir().toString());
            out.add(m);
        }));
        r.packs().off().forEach((name, module) -> {
            Map<String, Object> m = row(name, name, "belongs to module " + module + ", which is off (DRS-1043)", "");
            m.put("origin", "module:" + module);
            m.put("state", "MODULE_OFF");
            out.add(m);
        });
        return out;
    }

    private List<Map<String, Object>> onDisk(Path packDir) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (!Files.isRegularFile(packDir.resolve("pack.yaml"))) {
            return out;
        }
        try (Stream<Path> s = Stream.of(packDir)) {
            s.forEach(d -> {
                try (InputStream in = Files.newInputStream(d.resolve("pack.yaml"))) {
                    Map<String, Object> y = map(new Yaml().load(in));
                    String name = String.valueOf(y.getOrDefault("pack", d.getFileName().toString()));
                    Map<String, Object> r = row(name, String.valueOf(y.getOrDefault("title", name)), String.valueOf(y.getOrDefault("description", "")),
                            String.valueOf(y.getOrDefault("version", "")));
                    r.put("sample", Boolean.TRUE.equals(y.get("sample")));
                    out.add(r);
                } catch (IOException | RuntimeException e) {
                    String why = e instanceof org.yaml.snakeyaml.error.MarkedYAMLException my && my.getProblemMark() != null
                            ? "syntax error at line " + (my.getProblemMark().getLine() + 1) + ", column " + (my.getProblemMark().getColumn() + 1) + ": " + my.getProblem()
                            : String.valueOf(e.getMessage()).lines().findFirst().orElse("");
                    out.add(row(d.getFileName().toString(), d.getFileName().toString(), d.getFileName() + "/pack.yaml cannot be read: " + why, ""));
                }
            });
        } catch (RuntimeException e) {
            return out;
        }
        return out;
    }

    private static java.util.Optional<java.time.Instant> changedOnDisk(Path packDir) {
        try {
            return java.util.Optional.of(Files.getLastModifiedTime(packDir.resolve("pack.yaml")).toInstant().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        } catch (IOException | RuntimeException e) {
            return java.util.Optional.empty();
        }
    }

    private static Map<String, Object> row(String name, String title, String description, String version) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("title", title);
        m.put("description", description);
        m.put("version", version);
        return m;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }
}
