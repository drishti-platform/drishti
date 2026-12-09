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
package com.ash.drishtiplatform.framework.packs.module;

import com.ash.drishtiplatform.framework.module.runtime.DmodManifest;
import com.ash.drishtiplatform.framework.packs.distribution.Distributions;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * A module's settings, described by its manifest ({@link ModuleSettingsSchema}) and read as {@code drishti.module.<id>.*}. The server key a
 * setting had before is retired: a site that still sets it stops the start, naming the new key ({@link RetiredNames}); nothing reads it.
 */
public final class ModuleSettingsEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    public static final String SOURCE = "drishti-module-settings";
    /** Where the notes and the module list are put for Health and Admin. */
    public static final String INFO = "drishti.module-settings-info";
    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 13;   // after the edition (+ 12), which is after the launch roots
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication app) {
        Map<String, ModuleSettingsSchema> schemas = refuseRetired(env);
        Map<String, Object> info = new LinkedHashMap<>();
        info.put(INFO + ".modules", String.join(",", schemas.keySet()));
        env.getPropertySources().addLast(new MapPropertySource(SOURCE + "-info", info));
    }

    /**
     * The module set changed (i9f MM06, a listener of the module snapshot): the list of modules with settings follows the snapshot (Health,
     * Admin); the settings of an added module are read through its manifest's schema at each read, a removed module's stored values stay for
     * a later add (module model 2.7). An added module's retired names are checked before it joins ({@link #retired}).
     */
    public static void follow(ConfigurableEnvironment env) {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put(INFO + ".modules", String.join(",", schemas(env).keySet()));
        MapPropertySource next = new MapPropertySource(SOURCE + "-info", info);
        if (env.getPropertySources().contains(next.getName())) {
            env.getPropertySources().replace(next.getName(), next);
        } else {
            env.getPropertySources().addLast(next);
        }
    }

    /**
     * Stops the start when a site sets a retired name of a module (its manifest's) or a retired module's switch. Run here, over the settings
     * known at this point, and again once the engine files are in the environment (PackEnvironmentPostProcessor, after EngineFileSources):
     * a site's {@code config/engines/<engine>.yaml} holding a retired key (an upgraded site with its edited engine file) is refused too.
     * Answers the modules' settings schemas.
     */
    public static Map<String, ModuleSettingsSchema> refuseRetired(ConfigurableEnvironment env) {
        Map<String, ModuleSettingsSchema> schemas = schemas(env);   // a manifest that cannot be read stops the start: its retired names would go unchecked
        List<Path> dirs = Distributions.homes(env).homes().values().stream().map(com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.Home::dir).toList();
        RetiredNames.Check check = RetiredNames.in(env, dirs);
        List<String> retired = new ArrayList<>();
        for (ModuleSettingsSchema s : schemas.values()) {
            retired.addAll(s.retiredLines(check::whereSet));
        }
        String modulesDir = env.getProperty("drishti.modules.dir");   // the site's module switch files (config/modules unless set)
        retired.addAll(RetiredModules.lines(com.ash.drishtiplatform.framework.common.support.Roots.anchored(modulesDir == null || modulesDir.isBlank() ? com.ash.drishtiplatform.framework.common.support.Roots.config("modules") : modulesDir.strip()),
                check::whereSet, retiredModules(env)));
        RetiredNames.refuse(retired);
        return schemas;
    }

    /**
     * The refusal lines of one module's retired setting names that a site sets (its manifest in {@code moduleDir}; none without one): the
     * check a module loaded after the start runs before it joins (the module host), as the start runs it for every module.
     */
    public static List<String> retired(ConfigurableEnvironment env, Path moduleDir) {
        Map<String, ModuleSettingsSchema> one = new LinkedHashMap<>();
        Path f = moduleDir == null ? null : moduleDir.resolve(DmodManifest.FILE);
        if (f == null || !Files.isRegularFile(f)) {
            return List.of();
        }
        try {
            add(one, YAML.readTree(java.nio.file.Files.readAllBytes(f)));
        } catch (IOException e) {
            throw new IllegalStateException("the module manifest " + f + " cannot be read: " + e.getMessage(), e);
        }
        RetiredNames.Check check = RetiredNames.in(env, List.of(moduleDir));
        List<String> out = new ArrayList<>();
        one.values().forEach(s -> out.addAll(s.retiredLines(check::whereSet)));
        return out;
    }

    /**
     * What the start refuses for one module that a hot add must refuse the same, before anything is written (i9f MM06 fix E2): the retired
     * setting names a site still sets ({@link #retired}), and the retired module ids its manifest declares that a site still switches. The
     * production-off settings are {@link #productionOff(Path)}'s, checked by the server's production profile. Empty: nothing refused.
     */
    public static List<String> refusalsOf(ConfigurableEnvironment env, Path moduleDir) {
        List<String> out = new ArrayList<>(retired(env, moduleDir));
        JsonNode m = manifest(moduleDir);
        if (m != null) {
            Map<String, String> declared = RetiredModules.declared(m);
            if (!declared.isEmpty()) {
                String modulesDir = env.getProperty("drishti.modules.dir");
                RetiredNames.Check check = RetiredNames.in(env, List.of(moduleDir));
                List<String> lines = RetiredModules.lines(com.ash.drishtiplatform.framework.common.support.Roots.anchored(modulesDir == null || modulesDir.isBlank()
                        ? com.ash.drishtiplatform.framework.common.support.Roots.config("modules") : modulesDir.strip()), check::whereSet, declared);
                lines.stream().filter(l -> declared.keySet().stream().anyMatch(l::contains)).forEach(out::add);
            }
        }
        return out;
    }

    /** One module's {@code settings.production-off} ({@code {key, why}} by key); empty without a manifest. */
    public static Map<String, String> productionOff(Path moduleDir) {
        Map<String, String> out = new LinkedHashMap<>();
        JsonNode m = manifest(moduleDir);
        if (m != null) {
            productionOff(m, out);
        }
        return out;
    }

    private static JsonNode manifest(Path moduleDir) {
        Path f = moduleDir == null ? null : moduleDir.resolve(DmodManifest.FILE);
        if (f == null || !Files.isRegularFile(f)) {
            return null;
        }
        try {
            return YAML.readTree(java.nio.file.Files.readAllBytes(f));
        } catch (IOException e) {
            throw new IllegalStateException("the module manifest " + f + " cannot be read: " + e.getMessage(), e);
        }
    }

    private static void productionOff(JsonNode m, Map<String, String> out) {
        for (JsonNode r : m.path("settings").path("production-off")) {
            String key = r.path("key").asText("").strip();
            if (!key.isEmpty()) {
                out.putIfAbsent(key, r.path("why").asText("").strip());
            }
        }
    }

    /** The settings schema of every module whose manifest declares one, by module id (the module boot's modules, then the packaged ones). */
    public static Map<String, ModuleSettingsSchema> schemas(org.springframework.core.env.Environment env) {
        Map<String, ModuleSettingsSchema> out = new LinkedHashMap<>();
        for (com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.Home h : Distributions.homes(env).homes().values()) {
            Path f = h.dir().resolve(DmodManifest.FILE);
            if (Files.isRegularFile(f)) {
                try {
                    add(out, YAML.readTree(java.nio.file.Files.readAllBytes(f)));
                } catch (IOException e) {
                    throw new IllegalStateException("the module manifest " + f + " cannot be read: " + e.getMessage(), e);
                }
            }
        }
        return out;
    }

    /** The retired module ids every installed module's manifest declares ({@link RetiredModules#declared}), by id. */
    static Map<String, String> retiredModules(org.springframework.core.env.Environment env) {
        Map<String, String> out = new LinkedHashMap<>();
        manifests(env).forEach(m -> RetiredModules.declared(m).forEach(out::putIfAbsent));
        return out;
    }

    /**
     * The settings every installed module's manifest refuses under the production profile ({@code settings.production-off}: each {@code {key, why}}),
     * by key: a module's demo-only switches, which the kernel does not know by name.
     */
    public static Map<String, String> productionOff(org.springframework.core.env.Environment env) {
        Map<String, String> out = new LinkedHashMap<>();
        for (JsonNode m : manifests(env)) {
            productionOff(m, out);
        }
        return out;
    }

    /** The manifest of every installed module (the module boot's homes), read. */
    static List<JsonNode> manifests(org.springframework.core.env.Environment env) {
        List<JsonNode> out = new ArrayList<>();
        for (com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.Home h : Distributions.homes(env).homes().values()) {
            Path f = h.dir().resolve(DmodManifest.FILE);
            if (Files.isRegularFile(f)) {
                try {
                    out.add(YAML.readTree(java.nio.file.Files.readAllBytes(f)));
                } catch (IOException e) {
                    throw new IllegalStateException("the module manifest " + f + " cannot be read: " + e.getMessage(), e);
                }
            }
        }
        return out;
    }

    private static void add(Map<String, ModuleSettingsSchema> out, JsonNode manifest) {
        String id = manifest.path("id").asText("");
        ModuleSettingsSchema s = id.isEmpty() ? null : ModuleSettingsSchema.of(id, manifest);
        if (s != null && !s.items().isEmpty()) {
            out.put(id, s);
        }
    }

    /** Where a site sets {@code key} (a property source's name, or {@code environment NAME}), or null: {@link RetiredNames#in}'s one rule. */
    static String siteSets(ConfigurableEnvironment env, String key) {
        return RetiredNames.in(env).whereSet(key);
    }
}
