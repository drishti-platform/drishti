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
package com.ash.drishti.packs;

import com.ash.drishti.api.resolution.ModuleHomes;
import com.ash.drishti.api.resolution.ModuleOverrides;
import com.ash.drishti.kernel.api.ledger.StampedDocument;
import com.ash.drishti.module.runtime.KernelFacts;
import com.ash.drishti.module.runtime.ModuleBoot;
import com.ash.drishti.module.runtime.ModuleSet;
import com.ash.drishti.module.runtime.ModuleSnapshots;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * How a node builds its module snapshot (i9f MM06, KERNEL_AND_MODULES.md section 4.2): ONE function, {@link #build}, from the plan of the
 * start (the module folders in order, the added folder, the cache, the site's override folders, the distribution's base set) and the module
 * set documents of the moment. The start calls it with no document (the override store is not there yet) and publishes the result; every
 * later change (the start's one reconcile once the override store is up, a hot add, a hot remove) calls it with the documents and swaps the
 * result in. So a module added by a document is installed at a restart by exactly the code that installed it live.
 *
 * <p>The set decides, the folders offer (module model rule 1.4.1): the distribution file's {@code modules:} is the base set (an explicit
 * path: the file {@code drishti.distribution} names); {@code modules: all}, or no distribution named, is every offered package, as always.
 * A listed module brings the modules it requires. A package the set does not hold is <em>available</em>: unpacked, shown with the words that
 * add it, never loaded.
 */
public final class ModuleSetPlan {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    /**
     * What one node's start decided about its modules, kept for every later build.
     *
     * @param homes        the modules folders, in order (empty: none)
     * @param added        the added folder ({@code drishti.modules.added}), or null
     * @param data         the data folder (the cache is under it), or null for no module at all
     * @param sources      the module source folders instead of packages (source mode, the development switch)
     * @param overrideDirs the site's module override folders
     * @param viewRoot     where the override views go
     * @param base         the distribution's base set
     */
    public record Plan(List<Path> homes, Path added, Path data, boolean sources, List<Path> overrideDirs, Path viewRoot, Base base) {
        public Plan {
            homes = homes == null ? List.of() : List.copyOf(homes);
            overrideDirs = overrideDirs == null ? List.of() : List.copyOf(overrideDirs);
            base = base == null ? Base.ALL : base;
        }

        /** True when nothing can ever be booted: no folder at all and no data folder. */
        boolean none() {
            return data == null || homes.isEmpty() && added == null;
        }
    }

    /**
     * A distribution's base set.
     *
     * @param name     the distribution's file (for the words), or null for none named
     * @param modules  the ids its {@code modules:} lists, or null for every offered package ({@code modules: all}, or none named)
     * @param required the ids it marks {@code required: true}: always in the set, never removed
     */
    public record Base(String name, List<String> modules, List<String> required) {
        /** No distribution named: every offered package. */
        public static final Base ALL = new Base(null, null, List.of());

        public Base {
            modules = modules == null ? null : List.copyOf(modules);
            required = required == null ? List.of() : List.copyOf(required);
        }
    }

    /**
     * One build.
     *
     * @param boot      the boot result kept to the set (what the node loads)
     * @param homes     its homes with the site's overrides laid over (what every reader sees)
     * @param set       the module set
     * @param overrides what the overrides rule did (null when no module folder)
     * @param report    the words for the log
     */
    public record Next(ModuleBoot.Result boot, ModuleHomes homes, ModuleSet set, ModuleOverrides.Result overrides, String report) {
    }

    private static final Map<ConfigurableEnvironment, Plan> PLANS = new java.util.WeakHashMap<>();

    private ModuleSetPlan() {
    }

    /** The plan of the start of the server with this environment; null when the launch roots did not boot modules for it. */
    public static Plan plan(ConfigurableEnvironment env) {
        synchronized (PLANS) {
            return PLANS.get(env);
        }
    }

    static void remember(ConfigurableEnvironment env, Plan p) {
        synchronized (PLANS) {
            PLANS.put(env, p);
        }
    }

    /**
     * Builds the snapshot of this plan over these documents ({@code documents} empty or null: the start, no document read yet). Reads,
     * verifies and unpacks every offered package ({@link ModuleBoot#boot}; the cache makes an unchanged package a hash and a manifest read),
     * decides the set ({@link ModuleSnapshots#setOf}) and keeps the boot to it ({@link ModuleSnapshots#decide}). {@code sweep} only at the
     * server's start.
     */
    public static Next build(Plan p, Collection<? extends StampedDocument> documents, boolean sweep) {
        ModuleOverrides.activate(p.overrideDirs(), p.data());             // the same rule for every module of this process
        if (p.none() || p.homes().isEmpty() && !ModuleBoot.hasPackages(p.added())) {
            ModuleHomes none = ModuleHomes.none();
            return new Next(null, none, null, null, "Modules: none (" + ModuleBoot.HOME_SETTING + "=" + ModuleHomes.NONE + ")");
        }
        List<Path> sourceFolders = new ArrayList<>();
        if (p.sources()) {
            p.homes().forEach(h -> sourceFolders.addAll(ModuleHomes.folders(h)));
        }
        boolean docs = documents != null && !documents.isEmpty();
        ModuleBoot.Result booted = ModuleBoot.boot(p.homes(), p.added(), ModuleBoot.cacheRoot(p.data()), sweep && !p.sources(), KernelFacts.ofKernel(),
                sourceFolders, docs ? ModuleSnapshots.chosen(documents) : null);
        List<String> base = p.base().modules() == null ? null : withRequired(p.base().modules(), ModuleSnapshots.offered(booted));
        ModuleSet set = ModuleSnapshots.setOf(booted, base, p.base().required(), docs ? documents : null);
        ModuleBoot.Result r = ModuleSnapshots.decide(booted, set);
        List<ModuleHomes.Home> viewed = new ArrayList<>();
        r.homes().homes().values().forEach(h -> viewed.add(ModuleOverrides.view(h, p.viewRoot())));
        ModuleHomes homes = ModuleHomes.of(viewed);
        ModuleOverrides.Result o = ModuleOverrides.viewsReport(p.homes(), p.viewRoot(), homes.homes().keySet());
        String report = r.report() + (p.base().name() == null ? "" : "\n  module set: distribution " + p.base().name()
                + (p.base().modules() == null ? " (modules: all)" : " " + p.base().modules()))
                + set.problems().stream().map(x -> "\n  module set: " + x).reduce("", String::concat)
                + (p.overrideDirs().isEmpty() ? "" : "\n" + o.report());
        return new Next(r, homes, set, o, report);
    }

    /** The listed ids and, after each, every module it requires (from the packages offered), each once. */
    static List<String> withRequired(List<String> listed, List<ModuleSet.Offered> offered) {
        Map<String, List<String>> requires = new HashMap<>();
        offered.forEach(o -> requires.merge(o.id(), o.requires(), (a, b) -> a));
        Set<String> out = new LinkedHashSet<>();
        Deque<String> todo = new ArrayDeque<>(listed);
        while (!todo.isEmpty()) {
            String id = todo.removeFirst();
            if (out.add(id)) {
                todo.addAll(requires.getOrDefault(id, List.of()));
            }
        }
        return List.copyOf(out);
    }

    /**
     * The base set of a distribution file: {@code modules: all} (or no file named) is every offered package; a list is its ids (an entry
     * {@code enabled: false} is left out), with {@code required: true} entries fixed. A named file that is missing or does not read: every
     * offered package here, and the start stops later with the distribution's own words ({@code Distributions.of}).
     *
     * @param file the distribution file, or null when none is named
     */
    public static Base base(Path file) {
        if (file == null || !Files.isRegularFile(file)) {
            return Base.ALL;
        }
        JsonNode spec;
        try {
            spec = YAML.readTree(Files.readAllBytes(file));
        } catch (IOException | RuntimeException e) {
            return Base.ALL;
        }
        String name = file.toAbsolutePath().normalize().toString();
        JsonNode m = spec == null ? null : spec.path("modules");
        if (m == null || m.isMissingNode() || "all".equals(m.asText(""))) {
            return new Base(name, null, List.of());
        }
        List<String> ids = new ArrayList<>();
        List<String> required = new ArrayList<>();
        for (JsonNode e : m) {
            String id = (e.isObject() ? e.path("id") : e).asText("").strip();
            if (id.isEmpty() || e.isObject() && !e.path("enabled").asBoolean(true)) {
                continue;
            }
            ids.add(id);
            if (e.isObject() && e.path("required").asBoolean(false)) {
                required.add(id);
            }
        }
        return new Base(name, ids, required);
    }
}
