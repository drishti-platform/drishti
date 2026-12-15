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

import org.springframework.core.env.Environment;

/**
 * Where the pack folders and the pack runtime files are, from the environment: the packs folder
 * ({@code drishti.packs.dir}, default {@code <config>/packs}) and the files under the data umbrella
 * ({@code drishti.data.dir}, default {@code <home>/data}), each absolute (com.ash.drishtiplatform.api.pluginkit.Roots) that each have their own setting. One place, so every reader agrees.
 */
public final class PackPaths {

    /**
     * The packs enabled when {@code drishti.packs.enabled} is not set and no distribution names them: the kernel's packs and the packs of
     * every module (every shipped pack is on by default; {@link com.ash.drishtiplatform.framework.packs.distribution.Distributions#defaultPacks}).
     */
    public static String defaultEnabled(Environment env) {
        return String.join(",", com.ash.drishtiplatform.framework.packs.distribution.Distributions.defaultPacks(env));
    }

    private PackPaths() {
    }

    /** The value of {@code drishti.packs.enabled} that means "the edition's packs, else the default list" (application.yaml's default). */
    public static final String DEFAULT_WORD = "default";

    /**
     * The packs enabled in the configuration: {@code drishti.packs.enabled}; when unset or {@value #DEFAULT_WORD}, the distribution's
     * ({@code drishti.edition}), else {@link #defaultEnabled}. The word may stand in a list, {@code default,us-equities,gleif}: the default
     * packs and those named (the demo profile, config/profiles/demo.ini). Set to empty it is empty, as it always was (no packs).
     */
    public static String enabled(Environment env) {
        String v = env.getProperty("drishti.packs.enabled", DEFAULT_WORD);
        java.util.List<String> items = java.util.Arrays.stream(v.split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList();
        if (!items.contains(DEFAULT_WORD)) {
            return v;
        }
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        for (String item : items) {
            if (DEFAULT_WORD.equals(item)) {
                java.util.Arrays.stream(defaults(env).split(",")).map(String::strip).filter(s -> !s.isEmpty()).forEach(out::add);
            } else {
                out.add(item);
            }
        }
        return String.join(",", out);
    }

    /** What the word {@value #DEFAULT_WORD} stands for: the distribution's packs, none for a distribution of no packs, else the default packs. */
    private static String defaults(Environment env) {
        if (Boolean.parseBoolean(env.getProperty(com.ash.drishtiplatform.framework.packs.edition.Editions.SPEC + ".packs.none", "false"))) {
            return "";                                         // a distribution of no packs: none, not the default list
        }
        java.util.List<String> edition = com.ash.drishtiplatform.framework.packs.edition.Editions.of(env).packs();
        return edition.isEmpty() ? defaultEnabled(env) : String.join(",", edition);
    }

    /** The data umbrella ({@code drishti.data.dir}). */
    public static String dataDir(Environment env) {
        String d = env.getProperty("drishti.data.dir", com.ash.drishtiplatform.api.pluginkit.Roots.data());
        return d.endsWith("/") || d.endsWith("\\") ? d.substring(0, d.length() - 1) : d;
    }

    /** The packs folder: {@code drishti.packs.dir}, else config/packs of the home. */
    public static String packsDir(Environment env) {
        return env.getProperty("drishti.packs.dir", com.ash.drishtiplatform.api.pluginkit.Roots.config("packs"));
    }

    /**
     * Further pack folders, comma-separated ({@code drishti.packs.extra-dirs}): a test's or a tool's own folder of packs. The packs of
     * modules are never here: the resolution finds them ({@link #resolution}).
     */
    public static String extraDirs(Environment env) {
        return env.getProperty("drishti.packs.extra-dirs", "");
    }

    /** The registries whose changes rebuild the resolution (one listener each). */
    private static final java.util.Map<Object, Boolean> WATCHED = new java.util.WeakHashMap<>();

    /**
     * The settings of the resolution of a server (docs/architecture/KERNEL_AND_MODULES.md section 18.2): the site's packs
     * ({@code drishti.packs.site-dir}, former name {@code drishti.packs.dir}), the deployed ones, the kernel's, and the modules: the module
     * boot's result the launch put in the environment ({@code ModuleHomes}), else, until i7a's I8, the old store and folders.
     */
    public static com.ash.drishtiplatform.framework.common.resolution.ResolutionSettings settings(Environment env) {
        return com.ash.drishtiplatform.framework.common.resolution.ResolutionSettings.of(k -> Modules.property(env, k));
    }

    /**
     * Resolves every pack, connector template and inbox rule again from the access registry's "what is on" (section 18.1) and makes it
     * the process's current resolution: a change tells every listener once ({@code resolution.changed}).
     */
    public static com.ash.drishtiplatform.framework.common.resolution.ConfigResolution resolve(Environment env) {
        com.ash.drishtiplatform.framework.registry.EmbeddedAccessRegistry access = Modules.of(env);
        com.ash.drishtiplatform.framework.common.resolution.ConfigResolution r = com.ash.drishtiplatform.framework.common.resolution.ConfigResolution.build(settings(env), access::moduleOn);
        java.util.concurrent.atomic.AtomicReference<com.ash.drishtiplatform.framework.common.resolution.ConfigResolution> held = holder(env);
        com.ash.drishtiplatform.framework.common.resolution.ConfigResolution before = held == null ? null : held.getAndSet(r);
        // the process-wide one (the lake readers of a server process, which have no environment) follows the first server's settings only:
        // another Spring context of other settings in the same JVM (a test) keeps its resolution to itself and never replaces it
        com.ash.drishtiplatform.framework.common.resolution.ConfigResolution process = com.ash.drishtiplatform.framework.common.resolution.ConfigResolution.current();
        if (process == null || process.settings().equals(r.settings()) || (before != null && process == before)) {
            com.ash.drishtiplatform.framework.common.resolution.ConfigResolution.install(r);
        }
        synchronized (WATCHED) {
            if (WATCHED.put(access, Boolean.TRUE) == null) {
                // a module switched on or off at run time: one rebuild, one resolution.changed for packs, connectors, bindings and inbox rules
                java.lang.ref.WeakReference<Environment> ref = new java.lang.ref.WeakReference<>(env);
                access.onChange(() -> {
                    Environment e = ref.get();
                    if (e != null) {
                        resolve(e);
                    }
                });
            }
        }
        return r;
    }

    /**
     * This environment's (one Spring context's) current resolution, resolved now when it has none yet or the module snapshot moved. Never
     * another context's: a test JVM holds many servers of different settings at once. One flight: the requests that find it stale at once
     * wait for one resolution and take it (a swap is followed by one resolution here, and the registry's listener resolves once more).
     */
    public static com.ash.drishtiplatform.framework.common.resolution.ConfigResolution resolution(Environment env) {
        java.util.concurrent.atomic.AtomicReference<com.ash.drishtiplatform.framework.common.resolution.ConfigResolution> held = holder(env);
        com.ash.drishtiplatform.framework.common.resolution.ConfigResolution r = held == null ? null : held.get();
        if (r != null && (!live(env) || current(r))) {
            return r;
        }
        if (held == null) {
            return resolve(env);
        }
        synchronized (held) {                                    // one flight per context
            r = held.get();
            return r != null && (!live(env) || current(r)) ? r : resolve(env);
        }
    }

    /** Whether the environment reads the module snapshot live (a server's: the launch roots put the source there). */
    private static boolean live(Environment env) {
        return env instanceof org.springframework.core.env.ConfigurableEnvironment c && c.getPropertySources().contains(LiveModuleProperties.NAME);
    }

    /**
     * The last resolution found current and the snapshot version it was checked at (one comparison while nothing changes). The memo is a static and the
     * resolution reaches the access registry and so its context: it is held weakly, or a closed context stays reachable through it.
     */
    private record Checked(java.lang.ref.WeakReference<com.ash.drishtiplatform.framework.common.resolution.ConfigResolution> resolution, long version) {
    }

    private static volatile Checked checked;

    /**
     * Whether a resolution was built over the module snapshot of now (a versioned reader, i9f MM05b): the homes it resolved the modules'
     * packs from are the snapshot's. A swap makes it stale, so the next read resolves again, before the registry's listener has run.
     */
    private static boolean current(com.ash.drishtiplatform.framework.common.resolution.ConfigResolution r) {
        com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.Snapshot s = com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.snapshot().orElse(null);
        if (s == null) {
            return true;                                         // no module snapshot in this process (a test of the packs alone)
        }
        Checked c = checked;
        if (c != null && c.resolution().get() == r && c.version() == s.version()) {
            return true;
        }
        com.ash.drishtiplatform.framework.common.resolution.ModuleHomes built = r.settings().homes();
        boolean same = (built == null ? com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.none() : built).equals(s.homes());
        if (same) {
            checked = new Checked(new java.lang.ref.WeakReference<>(r), s.version());
        }
        return same;
    }

    /** The site and kernel folders of every module resource kind, from this environment as it is now (a source added after the start counts). */
    public static java.util.Map<String, com.ash.drishtiplatform.framework.common.resolution.ModuleResources.Dirs> resourceDirs(Environment env) {
        return com.ash.drishtiplatform.framework.common.resolution.ModuleResources.dirs(k -> Modules.property(env, k));
    }

    /**
     * The files of a module resource kind (lenses, homes, feeds, tables, bi, reports, lakes, engines, acceptance), read now through the one resolution:
     * the site's folder and the kernel's of this environment, the folders of the modules of this context's resolution that are on
     * ({@link com.ash.drishtiplatform.framework.common.resolution.ModuleResources}). A file added or removed since the start is seen.
     */
    public static java.util.List<com.ash.drishtiplatform.framework.common.resolution.ModuleResources.Located> scan(Environment env, String kind) {
        com.ash.drishtiplatform.framework.common.resolution.ConfigResolution r = resolution(env);
        return com.ash.drishtiplatform.framework.common.resolution.ModuleResources.resolve(resourceDirs(env), r.packs().modules(), r.active(), java.util.Set.of(kind)).all(kind);
    }

    /**
     * The folders of a module resource kind inside the modules that are on (lenses, homes, feeds, tables, bi, reports, lakes, engines, acceptance): where a
     * watcher listens for a file added, changed or removed there. Only folders that exist now.
     */
    public static java.util.List<java.nio.file.Path> moduleDirs(Environment env, String kind) {
        com.ash.drishtiplatform.framework.common.resolution.ConfigResolution r = resolution(env);
        String sub = com.ash.drishtiplatform.framework.common.resolution.ModuleResources.kind(kind).orElseThrow().module();
        return r.packs().modules().values().stream().filter(m -> r.active().test(m.id())).map(m -> m.home().resolve(sub))
                .filter(java.nio.file.Files::isDirectory).sorted().toList();
    }

    /** This environment's context closes: its resolution leaves the process-wide slot (see {@link com.ash.drishtiplatform.framework.common.resolution.ConfigResolution#release}). */
    public static void releaseProcessResolution(Environment env) {
        java.util.concurrent.atomic.AtomicReference<com.ash.drishtiplatform.framework.common.resolution.ConfigResolution> held = holder(env);
        com.ash.drishtiplatform.framework.common.resolution.ConfigResolution.release(held == null ? null : held.get());
        if (held != null) {
            held.set(null);          // the environment (held by statics: named resources, the lake runtime, Rachana's kinds) no longer reaches the registry and the context
        }
    }

    private static final String HOLDER = "drishti.config-resolution";

    /** The resolution's slot inside the environment itself (a property source that answers no property), so it lives and dies with it. */
    @SuppressWarnings("unchecked")
    private static java.util.concurrent.atomic.AtomicReference<com.ash.drishtiplatform.framework.common.resolution.ConfigResolution> holder(Environment env) {
        if (!(env instanceof org.springframework.core.env.ConfigurableEnvironment c)) {
            return null;
        }
        synchronized (c) {
            org.springframework.core.env.PropertySource<?> ps = c.getPropertySources().get(HOLDER);
            if (ps != null && ps.getSource() instanceof java.util.concurrent.atomic.AtomicReference<?> ref) {
                return (java.util.concurrent.atomic.AtomicReference<com.ash.drishtiplatform.framework.common.resolution.ConfigResolution>) ref;
            }
            java.util.concurrent.atomic.AtomicReference<com.ash.drishtiplatform.framework.common.resolution.ConfigResolution> ref = new java.util.concurrent.atomic.AtomicReference<>();
            c.getPropertySources().addLast(new org.springframework.core.env.PropertySource<Object>(HOLDER, ref) {
                @Override
                public Object getProperty(String name) {
                    return null;
                }
            });
            return ref;
        }
    }

    /** The packs an administrator deployed ({@code drishti.packs.installed-dir}): part of the site layer. */
    public static String installedDir(Environment env) {
        return env.getProperty("drishti.packs.installed-dir", dataDir(env) + "/packs/installed");
    }

    public static String overlay(Environment env) {
        return env.getProperty("drishti.packs.overlay", dataDir(env) + "/packs/added.yaml");
    }

    public static String samplesFile(Environment env) {
        return env.getProperty("drishti.packs.samples-file", dataDir(env) + "/packs/samples-mode");
    }

    public static String historyFile(Environment env) {
        return env.getProperty("drishti.packs.deploy.history-file", dataDir(env) + "/packs/deploy-history.jsonl");
    }
}
