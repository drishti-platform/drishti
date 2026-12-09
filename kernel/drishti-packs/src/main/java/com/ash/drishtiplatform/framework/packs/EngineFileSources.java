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
package com.ash.drishtiplatform.framework.packs;

import com.ash.drishtiplatform.framework.common.resolution.ConfigResolution;
import com.ash.drishtiplatform.framework.common.resolution.ModuleResources;
import com.ash.drishtiplatform.framework.common.resolution.PackResolver;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;

/**
 * The engine files of the modules that are on, as property sources (KERNEL_AND_MODULES.md 18.3, i9e phase 0 R4): the kernel's
 * {@code application.yaml} names only the kernel's own engines; each module engine ({@code compute.engines} of an on module's
 * the module's manifest) gets its two layers here, from the one resolution, at the place an import of {@code application.yaml} has (above it,
 * below {@code application.local.yaml} and every other setting):
 * <ol>
 *   <li>the module's default: its {@code engines/<id>.yaml} (the resolution's module layer; no copy rides in a jar);</li>
 *   <li>the site's {@code <site>/engines/<id>.yaml} (the resolution's site layer), above it: key over key.</li>
 * </ol>
 * The names are the ones Spring gives an imported file, so Admin, Engines names each key's layer as before. A file the environment already
 * holds is never added again. A module loaded later by its own class loader still adds the defaults its jars carry, below these (the module
 * host).
 */
public final class EngineFileSources {

    /** The name Spring gives the server's own application.yaml: the engine files sit just above it. */
    static final String APPLICATION = "class path resource [application.yaml]";

    private EngineFileSources() {
    }

    /** Adds the engine files of every module that is on; returns the names added, in the order added. */
    public static List<String> apply(ConfigurableEnvironment env, ConfigResolution r) {
        List<String> added = new ArrayList<>();
        String anchor = null;
        for (PropertySource<?> ps : env.getPropertySources()) {
            if (ps.getName().contains(APPLICATION)) {
                anchor = ps.getName();
                break;
            }
        }
        if (anchor == null) {
            return added;
        }
        for (PackResolver.Module m : new java.util.TreeMap<>(r.packs().modules()).values()) {
            if (!r.active().test(m.id())) {
                continue;
            }
            for (String id : engines(m)) {
                String file = id + ".yaml";
                List<ModuleResources.Located> layers = r.resources().layers("engines", file);
                ModuleResources.Located site = layers.stream().filter(l -> l.layer() == PackResolver.Layer.SITE).findFirst().orElse(null);
                ModuleResources.Located dflt = layers.stream().filter(l -> l.layer() == PackResolver.Layer.MODULE && m.id().equals(l.module()))
                        .findFirst().orElse(null);
                if (site != null) {
                    add(env, anchor, fileName(site.path()), new FileSystemResource(site.path()), added);
                }
                if (dflt != null) {
                    // named as the shipped copy of an engine always was (class path resource [engines/<id>.yaml]): Admin, Engines says "shipped copy"
                    add(env, anchor, "Config resource 'class path resource [engines/" + file + "]' via location 'optional:classpath:engines/" + file + "'",
                            new FileSystemResource(dflt.path()), added);
                }
            }
        }
        return added;
    }

    /** The engine ids a module's manifest declares ({@code compute.engines: [{id: ...}]}). */
    static List<String> engines(PackResolver.Module m) {
        return engines(m.home());
    }

    /** The engine ids the manifest in a module's folder declares ({@code compute.engines}); empty when it declares none or does not read. */
    public static List<String> engines(Path moduleHome) {
        Map<String, Object> manifest;
        try {
            manifest = com.ash.drishtiplatform.framework.common.resolution.ResolutionSettings.yaml(moduleHome.resolve(com.ash.drishtiplatform.framework.module.runtime.DmodManifest.FILE));
        } catch (RuntimeException e) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        if (manifest.get("compute") instanceof Map<?, ?> c && c.get("engines") instanceof List<?> l) {
            for (Object e : l) {
                Object id = e instanceof Map<?, ?> em ? em.get("id") : e;
                if (id != null && !String.valueOf(id).isBlank()) {
                    out.add(String.valueOf(id).strip());
                }
            }
        }
        return out;
    }

    private static String fileName(Path p) {
        String where = p.toAbsolutePath().normalize().toString();
        return "Config resource 'file [" + where + "]' via location 'optional:file:" + where + "'";
    }

    /** Adds one file just above application.yaml (so a file added after it sits below it), unless the environment holds it already. */
    private static void add(ConfigurableEnvironment env, String anchor, String name, Resource res, List<String> added) {
        String key = name.substring(name.indexOf('[') + 1, name.indexOf(']'));
        for (PropertySource<?> held : env.getPropertySources()) {
            if (held.getName().replace('\\', '/').contains("[" + key.replace('\\', '/') + "]")) {
                return;
            }
        }
        try {
            List<PropertySource<?>> docs = new YamlPropertySourceLoader().load(name, res);
            for (PropertySource<?> ps : docs) {
                env.getPropertySources().addBefore(anchor, ps);
                added.add(ps.getName());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(name + " does not read: " + e.getMessage(), e);
        }
    }
}
