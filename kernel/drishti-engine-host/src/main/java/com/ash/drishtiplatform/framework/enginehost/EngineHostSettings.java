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
package com.ash.drishtiplatform.framework.enginehost;

import com.ash.drishtiplatform.api.engine.EngineApi;
import com.ash.drishtiplatform.api.engine.host.BuildQueue;
import com.ash.drishtiplatform.api.engine.host.Provided;
import com.ash.drishtiplatform.api.engine.host.StartChecks;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.function.Function;

/**
 * The host's site settings (ENGINES_IN_DRISHTI.md): where the engine JARs are, the trust level, the licence file, where the engine
 * files are, the instances' work folders, how often health and stats are polled and data versions looked at. Every path is absolute (the
 * server anchors a relative value to {@code drishti.home}, the explicit-paths rule).
 *
 * @param libPaths     {@code drishti.engine-lib.path}: one engine folder or a comma-joined list of them, in order; default {@code <home>/lib/engines}
 * @param trust        {@code drishti.engine-lib.trust}: {@code folder} (default) or {@code pinned}
 * @param licenceFile  {@code drishti.engine-lib.licence}, default {@code <config>/licence.yaml}
 * @param enginesDir   the engine files' folder (the site's {@code engines} folder of the one resolution, default {@code <config>/engines})
 * @param workRoot     each instance's work folder is {@code <workRoot>/<id>} ({@code <data>/engines/work})
 * @param provided     what this server provides to engine JARs
 * @param kitMajor     the major of the kit whose certificates the host accepts
 * @param poll         how often health, stats and data versions are looked at
 * @param answersBytes {@code drishti.engine-lib.answers-mb} in bytes: the most the host's one answer cache (specification 13 rule 6) keeps ON THE HEAP (not set: {@link #automaticAnswers}; the mapped spill is the second tier), every
 *                     engine's answers and what the modules derive from them; within the memory budget's {@code engine.answers} pool; 0: off
 * @param answersSpillBytes {@code drishti.engine-lib.answers-spill-kb} in bytes (default 8 KB): a final answer weighing at least this is
 *                     written to a file under {@code <data>/engines/<id>/answers} and read in place from its mapping, off the heap; 0: never
 * @param answersMappedBytes {@code drishti.engine-lib.answers-mapped-mb} in bytes (not set: {@link #automaticMapped}): the most all engines' spilled answers
 *                     map together (disk and page cache, never heap), shared among the engines like the heap share
 * @param answersWords the two limits of the answers as used and where each comes from, for the start log and Admin, Caches
 * @param keptRoot     {@code drishti.engine-lib.kept-dir}: the engines' kept images, {@code <keptRoot>/<id>}; absent: {@code <DRISHTI_CACHE_ROOT or
 *                     <data>/cache>/engine-images}
 * @param keptMaxBytes {@code drishti.engine-lib.kept-max-gb} in bytes: the most every engine's kept images take on disk together (0: half the
 *                     disk holding {@code keptRoot})
 * @param builds       {@code drishti.engine-lib.builds.*}: the builds of kept images that run at once across the engines
 * @param leaseSeveralDates {@code drishti.engine-lib.lease-several-dates} (default false): an input read over several dates may be handed
 *                     to a worker engine as the hot file of each date, all or none; off, such an input is written for the engine as before
 */
public record EngineHostSettings(List<Path> libPaths, StartChecks.Trust trust, Path licenceFile, Path enginesDir, Path workRoot, Provided provided,
        String kitMajor, Duration poll, long answersBytes, long answersSpillBytes, long answersMappedBytes, String answersWords,
        Path keptRoot, long keptMaxBytes, BuildQueue.Settings builds, boolean leaseSeveralDates) {

    private static final String ANSWERS = "drishti.engine-lib.answers-mb";
    private static final String MAPPED = "drishti.engine-lib.answers-mapped-mb";
    /** The automatic heap tier: this part of the heap, under the {@code engine.answers} pool's part of it as shipped (0.35 x 20 of 100: 7 %). */
    private static final double ANSWERS_SHARE = 0.05;
    private static final long ANSWERS_FLOOR = 40L << 20;
    /** The automatic mapped tier: this many times the heap tier (an index of 50 MB on the heap reads 650 MB in place). */
    private static final int MAPPED_TIMES = 13;
    private static final long MAPPED_FLOOR = 1024L << 20;

    /** The heap tier of the engines' answers when the site sets none: the larger of 40 MB and 5 % of {@code heapBytes}, whole megabytes. */
    static long automaticAnswers(long heapBytes) {
        return Math.max(ANSWERS_FLOOR, (long) (heapBytes * ANSWERS_SHARE) >> 20 << 20);
    }

    /**
     * The mapped tier when the site sets none: 13 times the heap tier, at most a quarter of what the answers' disk has free (an answer's
     * file does not ask the disk guard), never under 1024 MB. A ceiling: files exist only for the answers kept.
     */
    static long automaticMapped(long answersBytes, long freeBytes) {
        return Math.max(MAPPED_FLOOR, Math.min(answersBytes * MAPPED_TIMES, freeBytes / 4 >> 20 << 20));
    }

    /** Both limits in words: the megabytes and why. */
    private static String words(boolean answersSet, long answers, long heapBytes, boolean mappedSet, long mapped, long freeBytes) {
        String heap = answersSet ? "set by " + ANSWERS : answers > ANSWERS_FLOOR ? "automatic: 5 % of the " + (heapBytes >> 20) + " MB heap" : "automatic: the least";
        String files = mappedSet ? "set by " + MAPPED : mapped == MAPPED_FLOOR ? "automatic: the least" : mapped == answers * MAPPED_TIMES
                ? "automatic: " + MAPPED_TIMES + " x the heap limit" : "automatic: a quarter of the " + (freeBytes >> 20) + " MB free on the data folder's disk at the start";
        return "at most " + (answers >> 20) + " MB on the heap (" + heap + ") and " + (mapped >> 20) + " MB in files read in place (" + files + ")";
    }

    /** What the disk of {@code dir} has free (its nearest folder that exists); 0 when it does not tell. */
    private static long free(Path dir) {
        Path at = dir.toAbsolutePath();
        while (at != null && !java.nio.file.Files.exists(at)) {
            at = at.getParent();
        }
        try {
            return at == null ? 0 : java.nio.file.Files.getFileStore(at).getUsableSpace();
        } catch (IOException e) {
            return 0;
        }
    }

    /** The engine folders as words: one path, or the paths joined with {@code , }. */
    public String libPathsText() {
        return String.join(", ", libPaths.stream().map(Path::toString).toList());
    }

    /** The platform library versions of this build (drishti-engine-host.properties, filled from the pins of the root pom). */
    public static Provided builtProvided() {
        Properties p = new Properties();
        try (InputStream in = EngineHostSettings.class.getResourceAsStream("/drishti-engine-host.properties")) {
            if (in != null) {
                p.load(in);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new Provided(EngineApi.VERSION, majorMinor(p.getProperty("tools")), majorMinor(p.getProperty("lake")), majorMinor(p.getProperty("rachana")), majorMinor(p.getProperty("math")));
    }

    /**
     * From settings ({@code key -> value or null}), each path anchored to {@code home}. {@code configDir} and {@code dataDir}: the named roots.
     */
    public static EngineHostSettings of(Function<String, String> settings, Path home, Path configDir, Path dataDir) {
        return of(settings, home, configDir, dataDir, com.ash.drishtiplatform.framework.common.support.KernelMemory.heapBytes(), free(dataDir));
    }

    /** As {@link #of(Function, Path, Path, Path)} on a heap of {@code heapBytes} and a data disk with {@code freeBytes} free: the automatic limits follow them. */
    public static EngineHostSettings of(Function<String, String> settings, Path home, Path configDir, Path dataDir, long heapBytes, long freeBytes) {
        String trust = value(settings, "drishti.engine-lib.trust", "folder").toLowerCase(Locale.ROOT);
        StartChecks.Trust t = switch (trust) {
            case "folder" -> StartChecks.Trust.FOLDER;
            case "pinned" -> StartChecks.Trust.PINNED;
            case "signed" -> throw new IllegalArgumentException("drishti.engine-lib.trust: signed is reserved for when .dmod signing is built; "
                    + "use folder or pinned");
            default -> throw new IllegalArgumentException("drishti.engine-lib.trust: folder or pinned, not " + trust);
        };
        boolean answersSet = !value(settings, ANSWERS, "").isEmpty();
        boolean mappedSet = !value(settings, MAPPED, "").isEmpty();
        long answers = answersSet ? number(settings, ANSWERS, 0) << 20 : automaticAnswers(heapBytes);
        long mapped = mappedSet ? number(settings, MAPPED, 0) << 20 : automaticMapped(answers, freeBytes);
        return new EngineHostSettings(anchoredList(home, value(settings, "drishti.engine-lib.path", "lib/engines")), t,
                anchored(home, value(settings, "drishti.engine-lib.licence", configDir.resolve("licence.yaml").toString())),
                com.ash.drishtiplatform.framework.common.resolution.ModuleResources.dirs(k -> com.ash.drishtiplatform.api.pluginkit.Roots.SITE.equals(k) || com.ash.drishtiplatform.api.pluginkit.Roots.CONFIG.equals(k)
                        ? configDir.toString() : settings.apply(k)).get("engines").site(),
                dataDir.resolve("engines").resolve("work").toAbsolutePath().normalize(), builtProvided(), "1",
                Duration.ofSeconds(Long.parseLong(value(settings, "drishti.engine-lib.poll-seconds", "10"))),
                answers,
                Long.parseLong(value(settings, "drishti.engine-lib.answers-spill-kb", "8")) << 10,
                mapped, words(answersSet, answers, heapBytes, mappedSet, mapped, freeBytes),
                anchored(home, value(settings, "drishti.engine-lib.kept-dir", keptDefault(settings, dataDir))),
                number(settings, "drishti.engine-lib.kept-max-gb", 0) << 30, builds(settings), flag(settings, "drishti.engine-lib.lease-several-dates"));
    }

    /** {@code <DRISHTI_CACHE_ROOT>/engine-images}, else {@code <data>/cache/engine-images}. */
    private static String keptDefault(Function<String, String> settings, Path dataDir) {
        String root = value(settings, "DRISHTI_CACHE_ROOT", dataDir.resolve("cache").toString());
        return Path.of(root).resolve("engine-images").toString();
    }

    private static BuildQueue.Settings builds(Function<String, String> settings) {
        String keys = "drishti.engine-lib.builds";
        return new BuildQueue.Settings((int) number(settings, keys + ".cores-per-build", 4), (int) number(settings, keys + ".max", 0),
                (int) number(settings, keys + ".force", 0), Duration.ofSeconds(number(settings, keys + ".hold-seconds", 30)), keys);
    }

    /** A switch: {@code true} or {@code false}, off when not set. */
    private static boolean flag(Function<String, String> settings, String key) {
        String v = value(settings, key, "false").toLowerCase(Locale.ROOT);
        if (!v.equals("true") && !v.equals("false")) {
            throw new IllegalArgumentException(key + " is " + v + ": true or false");
        }
        return v.equals("true");
    }

    private static long number(Function<String, String> settings, String key, long dflt) {
        String v = value(settings, key, String.valueOf(dflt));
        try {
            long n = Long.parseLong(v);
            if (n < 0 || key.endsWith("cores-per-build") && n < 1) {
                throw new IllegalArgumentException(key + " is " + v + ": a whole number" + (key.endsWith("cores-per-build") ? ", at least 1" : ", 0 or more"));
            }
            return n;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(key + " is " + v + ": a whole number");
        }
    }

    /** The Arrow version the build pins (the root pom's {@code arrow.version}), or null when the properties are not filled. */
    static String arrowPinned() {
        Properties p = new Properties();
        try (InputStream in = EngineHostSettings.class.getResourceAsStream("/drishti-engine-host.properties")) {
            if (in != null) {
                p.load(in);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String v = p.getProperty("arrow");
        return v == null || v.isBlank() || v.startsWith("@") || v.startsWith("${") ? null : v.strip();
    }

    private static String value(Function<String, String> settings, String key, String dflt) {
        String v = settings.apply(key);
        return v == null || v.isBlank() ? dflt : v.strip();
    }

    /** A comma-joined list of folders, each anchored on its own; blank entries are skipped. */
    private static List<Path> anchoredList(Path home, String v) {
        List<Path> out = new java.util.ArrayList<>();
        for (String part : v.split(",")) {
            if (!part.isBlank()) {
                out.add(anchored(home, part.strip()));
            }
        }
        if (out.isEmpty()) {
            throw new IllegalArgumentException("drishti.engine-lib.path names no folder: give one folder or a comma-joined list of folders");
        }
        return List.copyOf(out);
    }

    private static Path anchored(Path home, String v) {
        Path p = Path.of(v);
        return (p.isAbsolute() ? p : home.resolve(p)).toAbsolutePath().normalize();
    }

    /** {@code 1.1.0} to {@code 1.1}; null stays null (the library is not provided). */
    static String majorMinor(String v) {
        if (v == null || v.isBlank() || v.startsWith("${")) {
            return null;
        }
        String[] parts = v.split("-", 2)[0].split("\\.");
        return parts.length < 2 ? parts[0] + ".0" : parts[0] + "." + parts[1];
    }
}
