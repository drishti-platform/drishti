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

import com.ash.drishtiplatform.framework.common.resolution.ModuleHomes;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import org.springframework.core.env.EnumerablePropertySource;

/**
 * The live property source of the module snapshot (i9f MM05b, KERNEL_AND_MODULES.md section 4.2): {@code drishti.module.homes},
 * {@code drishti.module.dir.<id>} and the lake files of the modules ({@code lake.lakes.files}) are answered from the holder's snapshot at
 * the moment of the read, never from a copy made at the start. Placed right after the launch roots (where the start's copies sat), so every
 * reader with a property lookup (the resolution, the registry, the distributions, a {@code ${drishti.module.dir.<id>}} placeholder) sees
 * a swap at its next read.
 *
 * <p>The lake files are derived (the module resources of kind {@code lakes}): computed once per snapshot version and kept with it (a
 * versioned reader), so a read is one volatile read and one comparison while nothing changes.
 *
 * <p>The system properties of child processes ({@code drishti.module.homes}, {@code drishti.module.dir.<id>}) are written by
 * {@link #mirror}: at the start, and by the listener after each swap, set and cleared (a removed module's folder goes).
 */
public final class LiveModuleProperties extends EnumerablePropertySource<ModuleHomes.Holder> {

    /** The source's name (it starts with the launch roots' name, so the anchoring of paths leaves its keys alone). */
    public static final String NAME = LaunchRoots.SOURCE + "-modules";

    private final Function<String, String> settings;
    private final String givenLakeFiles;
    private final boolean lakeFiles;
    private volatile Derived derived;
    private final ThreadLocal<Boolean> deriving = ThreadLocal.withInitial(() -> false);

    /** The values of one snapshot version. */
    private record Derived(long version, Map<String, String> values) {
    }

    /**
     * A live source over the holder.
     *
     * @param holder         the holder read at every lookup
     * @param settings       the other settings (never this source's keys), for the lake files' resolution
     * @param givenLakeFiles the lake files the settings themselves name (kept after the modules'), or null
     * @param lakeFiles      false on a server with no module folder: no lake files are derived while the snapshot holds no module
     */
    public LiveModuleProperties(ModuleHomes.Holder holder, Function<String, String> settings, String givenLakeFiles, boolean lakeFiles) {
        super(NAME, holder);
        this.settings = settings;
        this.givenLakeFiles = givenLakeFiles;
        this.lakeFiles = lakeFiles;
    }

    /** The values of the snapshot now: its properties and, when any, the lake files; recomputed only when the version moved. */
    Map<String, String> values() {
        ModuleHomes.Snapshot s = getSource().snapshot().orElse(null);
        if (s == null) {
            return Map.of();
        }
        Derived d = derived;
        if (d != null && d.version() == s.version()) {
            return d.values();
        }
        if (deriving.get()) {                                   // a lookup made while the lake files are derived: the snapshot's own keys
            return s.properties();
        }
        deriving.set(true);
        try {
            Map<String, String> out = new LinkedHashMap<>(s.properties());
            if (lakeFiles || !s.homes().homes().isEmpty()) {     // a server started with no module folder derives them once a module is in
                String files = LaunchRoots.lakeFiles(k -> out.containsKey(k) ? out.get(k) : LaunchRoots.LAKE_FILES.equals(k) ? givenLakeFiles : settings.apply(k));
                if (!files.isEmpty()) {
                    out.put(LaunchRoots.LAKE_FILES, files);
                }
            }
            Derived next = new Derived(s.version(), java.util.Collections.unmodifiableMap(out));
            derived = next;                                      // one value per version: a racing reader computes the same
            return next.values();
        } finally {
            deriving.set(false);
        }
    }

    @Override
    public Object getProperty(String name) {
        if (!name.startsWith("drishti.module.") && !name.equals(LaunchRoots.LAKE_FILES)) {
            return null;                                         // most lookups: no work at all
        }
        return values().get(name);
    }

    @Override
    public boolean containsProperty(String name) {
        return getProperty(name) != null;
    }

    @Override
    public String[] getPropertyNames() {
        return values().keySet().toArray(String[]::new);
    }

    private static final java.util.concurrent.atomic.AtomicBoolean LISTENING = new java.util.concurrent.atomic.AtomicBoolean();

    /**
     * The process's one listener that keeps the system properties of child processes equal to the snapshot after each swap (registered by
     * the first start of the process, never removed: the process has one holder).
     */
    static void listenOnce() {
        if (LISTENING.compareAndSet(false, true)) {
            ModuleHomes.listen("child-process-settings", LiveModuleProperties::mirror);
        }
    }

    /**
     * Makes the system properties of child processes equal to the snapshot: the keys of {@code after} set, the keys of {@code before} that
     * {@code after} does not hold cleared. {@code before} null: the start (a key a parent process set and the snapshot does not hold is kept).
     */
    public static void mirror(ModuleHomes.Snapshot before, ModuleHomes.Snapshot after) {
        Map<String, String> now = after == null ? Map.of() : after.properties();
        if (before != null) {
            Set<String> gone = new TreeSet<>(before.properties().keySet());
            gone.removeAll(now.keySet());
            gone.forEach(System::clearProperty);
        }
        now.forEach(System::setProperty);
    }
}
