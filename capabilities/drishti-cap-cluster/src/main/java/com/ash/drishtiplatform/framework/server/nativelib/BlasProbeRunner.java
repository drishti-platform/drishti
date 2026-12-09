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
package com.ash.drishtiplatform.framework.server.nativelib;

import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.WorkerSpec;
import com.ash.drishtiplatform.api.engine.host.process.JobResult;
import com.ash.drishtiplatform.api.engine.host.process.JobSpec;
import com.ash.drishtiplatform.api.engine.host.process.Supervisor;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * MK-7: proves the bundled OpenBLAS in a short-lived child {@code java} before the server binds it, so a fault of the library ends the child
 * and never the server. The child runs through the node's one {@link Supervisor} ({@code Supervisor.job}); this class decides, records and
 * serialises:
 *
 * <ol>
 *   <li>the verdict file {@code <native-cache>/probe-verdict.json}: the {@code key} it is for ({@code BlasProbe.key}: the library's version
 *       and jar, the CPU's model line, the JVM, the threads), {@code ok}, the words when not;
 *   <li>a file lock on {@code <native-cache>/probe.lock}: nodes of one machine probe one at a time, and the one that waited reads the verdict
 *       the first wrote instead of probing again;
 *   <li>the child's class path: the server's own when it is a build's or an IDE's (more than one entry, or one plain JAR); the jars of
 *       the executable JAR copied out once into {@code <native-cache>/probe-lib} when it is the one executable JAR.
 * </ol>
 *
 * Nothing here throws to the server: a problem is words in the verdict.
 */
public final class BlasProbeRunner {

    private static final Logger LOG = LoggerFactory.getLogger(BlasProbeRunner.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final java.util.concurrent.ConcurrentHashMap<String, Object> FOLDERS = new java.util.concurrent.ConcurrentHashMap<>();

    /** The child's main class. */
    public static final String ENTRY = "com.ash.drishtiplatform.framework.compute.linalg.BlasProbe";

    /** What the cache holds for a key. */
    public enum Fit { OK, FAILED, NONE }

    /** A recorded verdict. */
    public record Verdict(String key, boolean ok, String words) {}

    private final Supervisor supervisor;
    private final Path cacheDir;
    private final String entry;
    private final Duration timeout;
    private final List<String> args;
    private final AtomicInteger launched = new AtomicInteger();

    /**
     * @param supervisor the node's one supervisor
     * @param cacheDir {@code drishti.native.cache-dir}, where the verdict, the lock, the child's log and its copied jars live
     * @param entry the child's main class ({@link #ENTRY}; a test gives its own)
     * @param timeout the longest the child may run (60 s); then the supervisor ends it
     * @param args the child's arguments ({@code BlasProbe}: cache dir, max call bytes, max native bytes)
     */
    public BlasProbeRunner(Supervisor supervisor, Path cacheDir, String entry, Duration timeout, List<String> args) {
        this.supervisor = supervisor;
        this.cacheDir = cacheDir.toAbsolutePath().normalize();
        this.entry = entry;
        this.timeout = timeout;
        this.args = List.copyOf(args);
    }

    /** What the runner drives: the process's BLAS binding ({@code Blas}), as a seam so the order of the steps is testable. */
    public interface Linkage {
        /** Serve Java now and say why (the status's reason). */
        void java(String reason);

        /** Bind the native library in this process (it passed its check in the child); null when bound, else why not. */
        String nativeNow();
    }

    /**
     * The start's decision (MK-7): a fitting ok verdict binds native at once, as before; a fitting failure serves Java with its words; with
     * no verdict Java serves ("the native library is being checked") and the child is started on {@code drishti-blas-probe}, native binding
     * only after the child survived. {@code after} runs when the probe ended (the log, meters and digest follow the status).
     *
     * @return what the cache said
     */
    public Fit bind(String key, Linkage link, Runnable after) {
        Verdict v = recorded(key);
        if (v != null && v.ok()) {
            String refused = link.nativeNow();
            if (refused != null) {
                link.java(refused);
            }
            return Fit.OK;
        }
        if (v != null) {
            link.java(v.words());
            return Fit.FAILED;
        }
        link.java("the native library is being checked");
        probeAsync(key, words -> {
            String refused = words == null ? link.nativeNow() : words;
            if (refused != null) {
                link.java(refused);
            }
            after.run();
        });
        return Fit.NONE;
    }

    private Path verdictFile() {
        return cacheDir.resolve("probe-verdict.json");
    }

    /** Children started by this runner (a start that binds from the cache starts none). */
    public int launched() {
        return launched.get();
    }

    /** The verdict recorded for {@code key}, or null (none, another key, an unreadable file). */
    public Verdict recorded(String key) {
        try {
            Path f = verdictFile();
            if (!Files.isRegularFile(f)) {
                return null;
            }
            Map<?, ?> m = JSON.readValue(f.toFile(), Map.class);
            if (!key.equals(m.get("key"))) {
                return null;
            }
            return new Verdict(key, Boolean.TRUE.equals(m.get("ok")), m.get("words") == null ? null : String.valueOf(m.get("words")));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** What the cache says for {@code key}: a fitting ok (bind native at once), a fitting failure (stay on Java with its words), or none. */
    public Fit fit(String key) {
        Verdict v = recorded(key);
        return v == null ? Fit.NONE : v.ok() ? Fit.OK : Fit.FAILED;
    }

    private void record(String key, boolean ok, String words) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("key", key);
        m.put("ok", ok);
        m.put("words", words);
        m.put("at", Instant.now().toString());
        try {
            Files.createDirectories(cacheDir);
            Path tmp = com.ash.drishtiplatform.framework.common.TempFiles.createFile(cacheDir, "probe-verdict", ".tmp");
            JSON.writeValue(tmp.toFile(), m);
            Files.move(tmp, verdictFile(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            LOG.warn("BLAS probe: the verdict could not be written ({}); the next start probes again", e.toString());
        }
    }

    /**
     * Probes on the one virtual thread {@code drishti-blas-probe}: {@code done} gets null when the child passed, else the words (never
     * thrown). The thread ends with the probe.
     */
    public Thread probeAsync(String key, Consumer<String> done) {
        return Thread.ofVirtual().name("drishti-blas-probe").start(() -> {
            String words;
            try {
                words = probe(key);
            } catch (RuntimeException e) {
                words = "the check of the bundled OpenBLAS could not run: " + e;
            }
            done.accept(words);
        });
    }

    /**
     * Probes now, on the caller's thread: under the machine's lock, the verdict of another node first, then the child. Records the
     * verdict. Returns null when the library passed, else the words.
     */
    public String probe(String key) {
        try {
            Files.createDirectories(cacheDir);
        } catch (IOException e) {
            return "the native cache " + cacheDir + " cannot be created: " + e.getMessage();
        }
        // a file lock excludes other processes; contexts of one JVM (a test, a second node in one process) queue on the folder's own monitor
        synchronized (FOLDERS.computeIfAbsent(cacheDir.toString(), k -> new Object())) {
            return probeLocked(key);
        }
    }

    private String probeLocked(String key) {
        try (FileChannel ch = FileChannel.open(cacheDir.resolve("probe.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                FileLock lock = ch.lock()) {
            Verdict v = recorded(key);                                    // another node probed while this one waited
            if (v != null) {
                return v.ok() ? null : v.words();
            }
            String words = run();
            record(key, words == null, words);
            return words;
        } catch (IOException e) {
            return "the check of the bundled OpenBLAS could not take its lock: " + e.getMessage();
        }
    }

    private String run() {
        List<Path> path;
        try {
            path = classPath();
        } catch (IOException e) {
            return "the check of the bundled OpenBLAS could not prepare its class path: " + e.getMessage();
        }
        Path log = cacheDir.resolve("blas-probe.log");
        launched.incrementAndGet();
        JobResult r;
        try {
            r = supervisor.job(new JobSpec("blas-probe", WorkerSpec.Kind.JAVA, entry, args, cacheDir, path, log, timeout, "blas-probe"));
        } catch (EngineException e) {
            return "the check of the bundled OpenBLAS could not start: " + e.getMessage();
        }
        String tail = r.tail() == null ? "" : r.tail().strip();
        if (r.timedOut()) {
            return "the bundled OpenBLAS did not pass its check in a child process (no answer in " + timeout.toSeconds() + " s); Java maths in use";
        }
        if (r.exitCode() == 0 && tail.lines().anyMatch(l -> l.startsWith("OK"))) {
            return null;
        }
        String last = tail.lines().reduce((a, b) -> b).orElse("");
        return "the bundled OpenBLAS did not pass its check in a child process (exit " + r.exitCode() + (last.isBlank() ? "" : ": " + last)
                + "); Java maths in use";
    }

    /** The child's class path (see the class comment). */
    List<Path> classPath() throws IOException {
        String[] cp = System.getProperty("java.class.path", "").split(java.io.File.pathSeparator);
        List<Path> own = new ArrayList<>();
        for (String s : cp) {
            if (!s.isBlank()) {
                own.add(Path.of(s).toAbsolutePath());
            }
        }
        if (own.size() != 1 || !Files.isRegularFile(own.get(0))) {
            return own;                                                   // a build's or an IDE's path (or a folder): the entry is on it
        }
        try (JarFile jar = new JarFile(own.get(0).toFile())) {
            if (jar.getManifest() == null || jar.getManifest().getMainAttributes().getValue("Spring-Boot-Version") == null) {
                return own;                                               // a plain or manifest-only JAR: Java reads its Class-Path
            }
            Path lib = cacheDir.resolve("probe-lib");
            Files.createDirectories(lib);
            List<Path> out = new ArrayList<>();
            for (var it = jar.entries().asIterator(); it.hasNext();) {
                JarEntry e = it.next();
                String n = e.getName();
                if (!n.startsWith("BOOT-INF/lib/") || !n.endsWith(".jar")) {
                    continue;
                }
                String base = n.substring(n.lastIndexOf('/') + 1);
                if (!(base.startsWith("drishti-compute-") || base.startsWith("drishti-api-") || base.startsWith("javacpp-")
                        || base.startsWith("openblas-") || base.startsWith("slf4j-api-"))) {
                    continue;
                }
                Path to = lib.resolve(Long.toHexString(e.getSize() * 31 + e.getCrc()) + "-" + base);
                if (!Files.isRegularFile(to) || Files.size(to) != e.getSize()) {
                    Path tmp = com.ash.drishtiplatform.framework.common.TempFiles.createFile(lib, "copy", ".tmp");
                    try (var in = jar.getInputStream(e)) {
                        Files.copy(in, tmp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    }
                    Files.move(tmp, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                out.add(to);
            }
            if (out.isEmpty()) {
                throw new IOException("the executable JAR holds none of the maths libraries in BOOT-INF/lib");
            }
            return out;
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }
}
