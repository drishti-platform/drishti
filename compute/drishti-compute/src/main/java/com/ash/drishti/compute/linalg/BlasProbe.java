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
package com.ash.drishti.compute.linalg;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * The child process that proves the bundled OpenBLAS before the server binds it (MK-7; HIGH_PERFORMANCE_NATIVE.md): it loads the library with
 * the server's settings, runs {@link GuardedBlas#selfTest()} (inside the binding) and one 200 x 200 product against {@link JavaBlas} to 1e-12,
 * and prints {@code OK <version>}. A fault of the library ends this process, not the server. Exit codes: 0 passed, 2 the library did not
 * load or fail its self-test (the words are printed), 3 a wrong answer.
 *
 * <p>Arguments: {@code <cache-dir> <max-call-bytes> <max-native-bytes>}. {@link #key} is what a recorded verdict is for.
 */
public final class BlasProbe {

    private BlasProbe() {}

    public static void main(String[] args) {
        try {
            Blas.Settings st = new Blas.Settings(Blas.Mode.AUTO, Path.of(args[0]), Long.parseLong(args[1]), Long.parseLong(args[2]));
            Blas.Binding b = Blas.select(st);
            if (b.guard() == null) {
                System.out.println("FAILED " + b.status().reason());
                System.exit(2);
            }
            String wrong = product(b.la());
            if (wrong != null) {
                System.out.println("WRONG " + wrong);
                System.exit(3);
            }
            System.out.println("OK " + b.status().version());
            System.exit(0);
        } catch (RuntimeException | LinkageError e) {
            System.out.println("FAILED " + e);
            System.exit(2);
        }
    }

    /** One 200 x 200 product on {@code la} against Java to a relative 1e-12; null when equal, else the words. */
    static String product(LinearAlgebra la) {
        int n = 200;
        Random r = new Random(7);
        double[] a = new double[n * n];
        double[] b = new double[n * n];
        for (int i = 0; i < a.length; i++) {
            a[i] = r.nextGaussian();
            b[i] = r.nextGaussian();
        }
        double[] x = new double[n * n];
        double[] y = new double[n * n];
        la.dgemm(false, false, n, n, n, 1.0, a, 0, n, b, 0, n, 0.0, x, 0, n);
        JavaBlas.INSTANCE.dgemm(false, false, n, n, n, 1.0, a, 0, n, b, 0, n, 0.0, y, 0, n);
        for (int i = 0; i < x.length; i++) {
            double scale = Math.max(1.0, Math.abs(y[i]));
            if (Math.abs(x[i] - y[i]) > 1e-12 * scale) {
                return "the 200 x 200 product differs from Java at element " + i + " (" + x[i] + " against " + y[i] + ")";
            }
        }
        return null;
    }

    /**
     * What a recorded verdict is for: the bundled library's version and the fingerprint of its jar (name, size, time), the CPU's model line,
     * the JVM's {@code java.vm.version} and the threads per call. A change of any is a new key: the library is checked again.
     */
    public static String key(Blas.Settings st) {
        String text = String.join("|", String.valueOf(NativeBlas.bundledVersion()), jarFingerprint(), cpu(),
                System.getProperty("java.vm.version", ""), "threads=1", "call=" + st.maxCallBytes());
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))).substring(0, 32);
        } catch (java.security.NoSuchAlgorithmException e) {
            return Integer.toHexString(text.hashCode());
        }
    }

    private static String jarFingerprint() {
        try {
            var src = org.bytedeco.openblas.global.openblas_nolapack.class.getProtectionDomain().getCodeSource();
            if (src != null && "file".equals(src.getLocation().getProtocol())) {
                Path p = Path.of(src.getLocation().toURI());
                return p.getFileName() + ":" + Files.size(p) + ":" + Files.getLastModifiedTime(p).toMillis();
            }
            return String.valueOf(src == null ? "" : src.getLocation());
        } catch (IOException | java.net.URISyntaxException | RuntimeException e) {
            return "?";
        }
    }

    /** The CPU's model line ({@code /proc/cpuinfo} on Linux, {@code PROCESSOR_IDENTIFIER} on Windows), else the architecture. */
    static String cpu() {
        try {
            Path info = Path.of("/proc/cpuinfo");
            if (Files.isReadable(info)) {
                try (var lines = Files.lines(info, StandardCharsets.ISO_8859_1)) {
                    var model = lines.filter(l -> l.toLowerCase(Locale.ROOT).startsWith("model name")).findFirst();
                    if (model.isPresent()) {
                        return model.get().replaceFirst("^[^:]*:\\s*", "");
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            // falls through to the architecture
        }
        String id = System.getenv("PROCESSOR_IDENTIFIER");
        return id != null ? id : System.getProperty("os.arch", "") + " x" + Runtime.getRuntime().availableProcessors();
    }

    /** True where a native build is bundled (64-bit Linux or Windows on x86-64): elsewhere nothing is tried, so nothing is probed. */
    public static boolean supported() {
        return NativeBlas.unsupported(System.getProperty("os.name", ""), System.getProperty("os.arch", ""), System.getProperty("sun.arch.data.model")) == null;
    }

    /** The classes the child needs, for a class path assembled by hand (the executable JAR's case). */
    public static List<Class<?>> needed() {
        return List.of(Blas.class, org.bytedeco.javacpp.Loader.class, org.bytedeco.openblas.global.openblas_nolapack.class);
    }
}
