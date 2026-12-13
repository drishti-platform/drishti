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
package com.ash.drishtiplatform.framework.compute.linalg;

import com.ash.drishtiplatform.math.spi.ArrayBlas;
import com.ash.drishtiplatform.math.spi.DrishtiMath;
import com.ash.drishtiplatform.math.spi.JavaArrayBlas;
import com.ash.drishtiplatform.math.spi.NativeInfo;
import com.ash.drishtiplatform.math.spi.OpenBlasProvider;
import com.ash.drishtiplatform.api.engine.Health;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * The framework's host side of the BLAS seam: the process's one {@link ArrayBlas}, from {@code drishti.native.blas.mode}, and everything the
 * server says about it (status, banner, Admin switch, cluster agreement, trip listeners, health). The kernels, the guards, the self-test and the
 * circuit breaker are drishti-math's ({@code com.ash.drishtiplatform.math.spi}); this class holds none of them, and names no native library.
 *
 * <ul>
 *   <li>{@code auto} (the default): the bundled OpenBLAS when it loads and passes its check; else Java, <b>loudly</b>: the status is
 *       {@code DEGRADED} with the reason, the server logs a warning banner, raises an alert and shows a notice to administrators;
 *   <li>{@code java}: Java only, chosen: nothing native is loaded and nothing warns.
 * </ul>
 *
 * <p>Nothing about BLAS ever stops the server: an unknown mode is read as {@code auto} and said in the status; a platform with no bundled build
 * is not even tried. Results do not depend on the choice beyond the parity bound (relative 1e-12; the Java kernels are the reference loop orders,
 * bit for bit what they were before the seam moved to drishti-math). The library is not touched until it is allowed: {@code java} mode, an
 * administrator's switch and the child process that proves the library first all keep drishti-math's native provider unasked.
 *
 * <p>The server binds at start ({@link #bind}); anything that asks first ({@link #get}, a tool, a test) binds from the system properties
 * {@code drishti.native.blas.mode} and {@code drishti.native.cache-dir} (or {@code DRISHTI_NATIVE_BLAS_MODE}, {@code DRISHTI_NATIVE_CACHE_DIR};
 * else {@code <drishti.data.dir>/native-cache}).
 */
public final class Blas {

    /** {@code drishti.native.blas.mode}. */
    public enum Mode {
        AUTO, JAVA;

        /** {@code java}, else {@code auto} (blank, {@code auto}, or a word it does not know: see {@link #known}). */
        public static Mode of(String s) {
            return s != null && s.trim().equalsIgnoreCase("java") ? JAVA : AUTO;
        }

        /** True for blank, {@code auto} and {@code java}; anything else is read as {@code auto} and said in the status. */
        public static boolean known(String s) {
            return s == null || s.isBlank() || s.trim().equalsIgnoreCase("auto") || s.trim().equalsIgnoreCase("java");
        }

        public String text() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * What was chosen and why.
     *
     * @param mode the mode asked
     * @param implementation {@code openblas} or {@code java}
     * @param library the native library loaded (in the JavaCPP cache), or null
     * @param version the bundled OpenBLAS's version, or null
     * @param threads OpenBLAS's threads per call (1), or 0 on Java
     * @param reason why Java serves (chosen, or what failed in {@code auto}), or null
     */
    public record Status(Mode mode, String implementation, String library, String version, int threads, String reason) {

        public boolean isNative() {
            return "openblas".equals(implementation);
        }

        /** {@code auto} fell back to Java: warn, alert, notice, health {@code DEGRADED}. {@code java} chosen is not degraded. */
        public boolean degraded() {
            return mode == Mode.AUTO && !isNative();
        }

        /** {@code UP} or {@code DEGRADED}, the one health shape's words (never down: the Java path gives the same results, slower). */
        public String health() {
            return degraded() ? "DEGRADED" : "UP";
        }

        /** {@code native (bundled OpenBLAS 0.3.26)} or {@code java (reason)}: the status line, the log and the health row. */
        public String summary() {
            return isNative() ? "native (bundled OpenBLAS" + (version == null ? "" : " " + version) + ")" : "java (" + reason + ")";
        }

        /** The start-up log line and {@code drishti.py server health}'s BLAS line. */
        public String line() {
            return "BLAS: mode " + mode.text() + ", " + summary() + (isNative() ? ", " + threads + " thread per call" : "");
        }

        /**
         * The warning banner of an {@code auto} fallback (logged at WARN, one line each): what failed, why, what it means, how to fix it,
         * how to silence it. Empty when not degraded.
         */
        public List<String> banner() {
            if (!degraded()) {
                return List.of();
            }
            return List.of(
                    "************************************************************************************************",
                    "NATIVE BLAS NOT LOADED: drishti.native.blas.mode is auto and the bundled OpenBLAS could not be used.",
                    "Reason: " + reason,
                    "Running on the pure-Java path: results identical (within 1e-12), slower for many-scope VaR/ES, exposure and FRTB.",
                    "Fix: a 64-bit Java on Linux or Windows x86-64; the native cache writable (drishti.native.cache-dir, default",
                    "     <data>/native-cache); the openblas jars in the server's lib folder. See docs/guides/OPERATIONS_GUIDE.md section 2.1.",
                    "Silence: set drishti.native.blas.mode: java (Java chosen: no warning).",
                    "************************************************************************************************");
        }

        /** For Admin -> Health and {@code GET /api/v1/admin/health} ({@code native.blas}). */
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("status", health());
            m.put("mode", mode.text());
            m.put("implementation", implementation);
            m.put("native", isNative());
            m.put("library", library);
            m.put("version", version);
            m.put("threads", threads);
            m.put("reason", reason);
            m.put("summary", summary());
            m.put("line", line());
            return m;
        }
    }


    /**
     * The settings of a binding.
     *
     * @param mode {@code drishti.native.blas.mode}
     * @param cacheDir where the bundled library is unpacked ({@code drishti.native.cache-dir}, under the data folder)
     * @param maxCallBytes the most operand bytes one native call may take, larger calls run on Java ({@code drishti.native.blas.max-call-mb})
     * @param maxNativeBytes JavaCPP's off-heap bound ({@code drishti.native.max-bytes-mb}; 0: its default)
     */
    public record Settings(Mode mode, Path cacheDir, long maxCallBytes, long maxNativeBytes) {

        /** From the system properties and the environment, with the defaults (a tool, a test, anything before the server binds). */
        public static Settings fromSystem() {
            Mode mode = Mode.of(setting("drishti.native.blas.mode", "DRISHTI_NATIVE_BLAS_MODE"));
            // the unpacking folder is named only where a native library may be unpacked: Java mode needs no folder (and no launch root)
            return new Settings(mode, mode == Mode.JAVA ? null : defaultCacheDir(),
                    mb(setting("drishti.native.blas.max-call-mb", "DRISHTI_NATIVE_BLAS_MAX_CALL_MB"), 256),
                    mb(setting("drishti.native.max-bytes-mb", "DRISHTI_NATIVE_MAX_BYTES_MB"), 1024));
        }

        private static long mb(String v, long dflt) {
            try {
                return (v == null || v.isBlank() ? dflt : Long.parseLong(v.trim())) << 20;
            } catch (NumberFormatException e) {
                return dflt << 20;
            }
        }
    }

    /** What was bound: the implementation, the status at binding, and the guard (null on Java). */

    private static volatile Settings settings;
    private static volatile String adminJava;
    private static volatile String javaReason;
    private static volatile String clusterJava;
    private static volatile boolean live;
    private static boolean forwarding;
    private static final List<Consumer<String>> TRIP_LISTENERS = new CopyOnWriteArrayList<>();

    private Blas() {}

    // ---- the binding -------------------------------------------------------------------------------------------------------------

    /** True while Java is held by choice or by a reason (java mode, an administrator, a failed or pending check): drishti-math's providers stay unasked. */
    private static boolean forcedJava() {
        Settings st = settings;
        return adminJava != null || javaReason != null || st != null && st.mode() == Mode.JAVA;
    }

    /** The kernels: Java while held on Java, else drishti-math's switchable seam (it follows the guards, the breaker and a live switch). */
    private static ArrayBlas kernels() {
        if (forcedJava()) {
            return JavaArrayBlas.INSTANCE;
        }
        return math();
    }

    private static synchronized ArrayBlas math() {
        goLive();
        return DrishtiMath.arrayBlas();
    }

    /** Asks drishti-math (which loads its native provider, once per JVM) and forwards the provider's trips to the listeners. */
    private static synchronized void goLive() {
        live = true;
        if (!forwarding) {
            for (var p : DrishtiMath.providers()) {
                if (p instanceof OpenBlasProvider o) {
                    o.onTrip(reason -> TRIP_LISTENERS.forEach(l -> l.accept(reason)));
                    forwarding = true;
                }
            }
        }
    }

    /**
     * What the host names before drishti-math is asked (its providers read them once, when they load): the unpack folder, JavaCPP's off-heap bounds and
     * the array kernels' size bound ({@code drishti.math.native.array-max-call-mb}), each only where not already set.
     */
    static void prepare(Settings st) {
        try {
            if (st.cacheDir() != null && System.getProperty("org.bytedeco.javacpp.cachedir") == null) {
                Files.createDirectories(st.cacheDir());
                System.setProperty("org.bytedeco.javacpp.cachedir", st.cacheDir().toAbsolutePath().toString());
            }
        } catch (java.io.IOException | RuntimeException e) {
            // the provider says in words that the folder is not named, and Java serves
        }
        if (st.maxNativeBytes() > 0 && System.getProperty("org.bytedeco.javacpp.maxBytes") == null) {
            System.setProperty("org.bytedeco.javacpp.maxBytes", Long.toString(st.maxNativeBytes()));
        }
        if (System.getProperty("org.bytedeco.javacpp.maxPhysicalBytes") == null) {
            System.setProperty("org.bytedeco.javacpp.maxPhysicalBytes", "0");
        }
        if (st.maxCallBytes() > 0 && System.getProperty("drishti.math.native.array-max-call-mb") == null) {
            System.setProperty("drishti.math.native.array-max-call-mb", Long.toString(Math.max(1, st.maxCallBytes() >> 20)));
        }
    }

    private static synchronized void ensureBound() {
        if (settings == null) {
            bind(Settings.fromSystem());
        }
    }

    /** The cluster's kernels for many-scope sums: Java while a member runs Java (see {@link #clusterOnJava}), else {@link #get}. */
    public static ArrayBlas forClusterSums() {
        return clusterJava != null ? JavaArrayBlas.INSTANCE : get();
    }

    /** The cluster agrees on Java for the sums (a member runs Java: every member sums the same way), or back to native with null. */
    public static void clusterOnJava(String reason) {
        clusterJava = reason;
    }

    /** Why the cluster sums on Java, or null. */
    public static String clusterJava() {
        return clusterJava;
    }

    /** The process's kernels (binds from the system properties first when nothing has bound). The reference follows the live switch. */
    public static ArrayBlas get() {
        ensureBound();
        return kernels();
    }

    /** An administrator switches OpenBLAS off for the run (Admin -> Engines): Java serves at once, drishti-math's mode follows. */
    public static synchronized void switchToJava(String reason) {
        adminJava = reason == null || reason.isBlank() ? "switched off" : reason;
        if (live) {
            DrishtiMath.setMode(DrishtiMath.Mode.JAVA);
        }
    }

    /**
     * An administrator switches OpenBLAS back on: drishti-math runs its self-test against Java again and serves only if it passes.
     *
     * @return null when native serves again, else the words (the Java path stays)
     */
    public static synchronized String switchToNative() {
        Settings st = settings != null ? settings : Settings.fromSystem();
        if (st.mode() == Mode.JAVA) {
            return "drishti.native.blas.mode is java in the configuration: set it to auto (and restart) to use OpenBLAS";
        }
        if (settings == null) {
            settings = st;
        }
        prepare(st);
        goLive();
        DrishtiMath.setMode(DrishtiMath.Mode.AUTO);
        NativeInfo n = openblas();
        if (n == null || !n.serving()) {
            DrishtiMath.setMode(DrishtiMath.Mode.JAVA);
            return "OpenBLAS cannot be used here (" + (n == null ? "no native provider is installed" : n.reason()) + "); the pure-Java path stays";
        }
        adminJava = null;
        javaReason = null;
        return null;
    }

    /** The administrator's reason while switched off, or null. */
    public static String adminJava() {
        return adminJava;
    }

    private static NativeInfo openblas() {
        for (NativeInfo n : DrishtiMath.natives()) {
            if ("openblas".equals(n.name())) {
                return n;
            }
        }
        return null;
    }

    /** What serves now, in words (a tripped breaker, an administrator's switch and a pending check turn a native binding into Java). */
    public static Status status() {
        ensureBound();
        Settings st = settings;
        String a = adminJava;
        if (a != null) {
            return new Status(Mode.JAVA, "java", null, OpenBlasProvider.bundledVersion(), 0, "chosen by admin: " + a);
        }
        if (st.mode() == Mode.JAVA) {
            return new Status(Mode.JAVA, "java", null, null, 0, "drishti.native.blas.mode is java");
        }
        if (javaReason != null) {
            return new Status(st.mode(), "java", null, null, 0, javaReason);
        }
        goLive();
        NativeInfo n = openblas();
        if (n != null && n.serving()) {
            return new Status(st.mode(), "openblas", n.library(), n.version(), 1, null);
        }
        String why = n == null ? "no native provider is installed" : n.reason();
        return new Status(st.mode(), "java", null, n == null ? null : n.version(), 0, why == null || why.isBlank() ? "OpenBLAS is not serving" : why);
    }

    /**
     * Binds once at start (the server's settings); a second call with the other mode says so and changes nothing.
     * {@code auto} names the library's unpack folder and bounds, then asks drishti-math (which loads its provider and runs its self-test).
     */
    public static synchronized Status bind(Settings st) {
        if (settings != null) {
            Status s = status();
            if (s.mode() == st.mode()) {
                return s;
            }
            return new Status(s.mode(), s.implementation(), s.library(), s.version(), s.threads(),
                    "already bound in mode " + s.mode().text() + " before " + st.mode().text() + " was asked; restart to change it");
        }
        settings = st;
        if (st.mode() == Mode.AUTO && adminJava == null) {
            prepare(st);
            goLive();
        }
        return status();
    }

    /**
     * Holds Java for a reason without loading the library (the child process that proves it failed, or has not answered yet). A later
     * {@link #switchToNative()} lifts it.
     */
    public static synchronized Status javaBecause(Settings st, String reason) {
        if (live && javaReason == null && adminJava == null && openblas() != null && openblas().serving()) {
            return status();
        }
        settings = st;
        javaReason = reason;
        if (live) {
            DrishtiMath.setMode(DrishtiMath.Mode.JAVA);
        }
        return status();
    }

    /** Told once per trip of the breaker, with the reason; the returned handle removes the listener. */
    public static Runnable onTrip(Consumer<String> listener) {
        TRIP_LISTENERS.add(listener);
        return () -> TRIP_LISTENERS.remove(listener);
    }

    /**
     * The interval of the periodic self-test against Java. drishti-math owns the canary and reads its interval in whole hours when its provider
     * loads, so this names it (at least one hour; a zero or negative interval switches it off) and must be called before the first bind; later
     * calls change nothing.
     */
    public static synchronized void scheduleCanary(Duration interval) {
        if (live || System.getProperty("drishti.math.native.canary-hours") != null) {
            return;
        }
        System.setProperty("drishti.math.native.canary-hours", canaryHours(interval));
    }

    /** The interval in whole hours, rounded up, at least 1; {@code 0} (no canary) for a missing, zero or negative interval. */
    static String canaryHours(Duration interval) {
        return Long.toString(interval == null || interval.isZero() || interval.isNegative() ? 0 : Math.max(1, (interval.toMinutes() + 59) / 60));
    }

    /** {@code drishti.native.cache-dir}, else {@code <drishti.data.dir>/native-cache} (never a hidden folder in the home). */
    public static Path defaultCacheDir() {
        String c = setting("drishti.native.cache-dir", "DRISHTI_NATIVE_CACHE_DIR");
        if (c != null && !c.isBlank()) {
            return com.ash.drishtiplatform.api.pluginkit.Roots.anchored(c.strip());     // a relative value: under the install folder
        }
        return Path.of(com.ash.drishtiplatform.api.pluginkit.Roots.data("native-cache"));
    }

    private static String setting(String property, String env) {
        String p = System.getProperty(property);
        return p != null ? p : System.getenv(env);
    }

    /** The bundled OpenBLAS's kernels for a test, or null where it cannot load (the test then skips its native half). */
    public static ArrayBlas nativeOrNull() {
        prepare(Settings.fromSystem());
        goLive();
        DrishtiMath.setMode(DrishtiMath.Mode.AUTO);
        ArrayBlas a = DrishtiMath.arrayBlas();
        return a.isNative() ? a : null;
    }

    /** Forgets the binding, the switches and the cluster's choice (a test binds again from nothing); drishti-math's mode goes back to auto. */
    static synchronized void resetForTest() {
        settings = null;
        adminJava = null;
        javaReason = null;
        clusterJava = null;
        if (live) {
            DrishtiMath.setMode(DrishtiMath.Mode.AUTO);
        }
    }

    // ---- the health adapter ------------------------------------------------------------------------------------------------------

    /**
     * The BLAS binding in the engine API's health shape (the one shape the server reports): {@code UP} on OpenBLAS and when Java is chosen,
     * {@code DEGRADED} with the reason when {@code auto} fell back to Java. Never {@code DOWN}: the Java path gives the same results, slower.
     */
    public static Health health(Instant at) {
        Status s = status();
        return s.degraded() ? Health.degraded(at, "linear algebra: Java path serves, OpenBLAS not bound" + (s.reason() == null || s.reason().isBlank() ? "" : " (" + s.reason() + ")"))
                : Health.up(at);
    }
}
