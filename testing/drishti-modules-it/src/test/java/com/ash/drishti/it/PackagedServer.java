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
package com.ash.drishti.it;

import com.ash.lake.tck.TestRoots;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * A real server started the way an install starts it (G14): the exec jar of this reactor, the modules as the {@code .dmod} packages beside it,
 * the site's {@code config/} linked in, a Delta lake of the committed test data, its own data folder. Nothing of the kernel's or of a module's
 * class path is shared with the test: the answers come over HTTP, as a client reads them. The server is the test's own, on a free port; it is
 * stopped by the process this class started, never by a name.
 */
final class PackagedServer implements AutoCloseable {

    static final Path REPO = Path.of(TestRoots.repo()).toAbsolutePath().normalize();
    static final ObjectMapper JSON = new ObjectMapper();

    private final Path work;
    private final Process process;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    final String base;
    /** The {@code Authorization} header of every request (a server with sign-in on: the speed check's tokens); null: none. */
    private volatile String authorization;
    private volatile boolean riskAnswers = true;

    private PackagedServer(Path work, Process process, int port) {
        this.work = work;
        this.process = process;
        this.base = "http://127.0.0.1:" + port;
    }

    /** The server's process id (the speed check reads its resident memory). */
    long pid() {
        return process.pid();
    }

    // ------------------------------------------------------------------------------------------------ heap evidence (i9a heap A0)

    /** The memory budget's warning in server.log when the heap after a collection passed its squeeze line (85% of -Xmx). */
    static final String SQUEEZE_LINE = "the heap after a collection passed";
    /** The class histogram's rows kept: the largest holders. */
    static final int HISTOGRAM_ROWS = 30;

    /** The evidence taken at the first squeeze line in server.log (null: none yet). */
    private volatile Map<String, Object> pressure;

    /** The evidence taken at the first squeeze line (the heap's 85% line) of this server, or null when the heap never passed it. */
    Map<String, Object> pressure() {
        return pressure;
    }

    /**
     * Watches server.log from the start: at the first squeeze line the heap's evidence ({@link #evidence}) is taken once, kept for the
     * speed JSON ({@link #pressure}) and written to {@code heap-evidence.json} in the work folder at once (a run that dies later keeps it).
     */
    private void watchHeap() {
        Path log = work.resolve("server.log");
        Thread.ofVirtual().name("packaged-server-heap-watch").start(() -> {
            long at = 0;
            String carry = "";
            while (process.isAlive() && pressure == null) {
                try (java.nio.channels.FileChannel ch = java.nio.channels.FileChannel.open(log, java.nio.file.StandardOpenOption.READ)) {
                    long size = ch.size();
                    if (size > at) {
                        java.nio.ByteBuffer buf = java.nio.ByteBuffer.allocate((int) Math.min(size - at, 8L << 20));
                        ch.read(buf, at);
                        at += buf.position();
                        String text = carry + new String(buf.array(), 0, buf.position(), java.nio.charset.StandardCharsets.UTF_8);
                        if (text.contains(SQUEEZE_LINE)) {
                            Map<String, Object> e = evidence("the first heap squeeze line (85% of -Xmx after a collection)");
                            pressure = e;
                            writeEvidence(e);
                            return;
                        }
                        carry = text.substring(Math.max(0, text.length() - SQUEEZE_LINE.length()));
                    }
                } catch (IOException e) {
                    // no log yet
                }
                try {
                    Thread.sleep(500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        });
    }

    /**
     * The heap's evidence now: why, when, the class histogram's top {@value #HISTOGRAM_ROWS} ({@code jcmd <pid> GC.class_histogram}: what
     * holds the heap, by class) and the Admin caches report ({@code /api/v1/admin/caches}: the budget, its pools and every cache). A part
     * that cannot be read says why in its place.
     */
    Map<String, Object> evidence(String why) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("why", why);
        m.put("at", java.time.Instant.now().toString());
        m.put("class_histogram_top" + HISTOGRAM_ROWS, histogram());
        try {
            HttpResponse<String> r = http.send(request("/api/v1/admin/caches").timeout(Duration.ofSeconds(30)).build(), HttpResponse.BodyHandlers.ofString());
            m.put("caches", r.statusCode() == 200 ? JSON.readTree(r.body()) : "status " + r.statusCode() + ": " + r.body().substring(0, Math.min(300, r.body().length())));
        } catch (IOException | RuntimeException e) {
            m.put("caches", "not read: " + e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            m.put("caches", "not read: interrupted");
        }
        return m;
    }

    /**
     * The heap in use after a full collection, in MB ({@code jcmd <pid> GC.run}, then {@code GC.heap_info}'s first {@code used}), or the
     * reason it was not read (i9a: the market-risk engine's two warm dates measured on the heap, never estimated).
     */
    Object heapAfterGcMb() {
        if (!process.isAlive()) {
            return "not read: the server ended";
        }
        Path jcmd = Path.of(System.getProperty("java.home"), "bin", "jcmd");
        try {
            String text = "";
            for (String cmd : List.of("GC.run", "GC.heap_info")) {
                Process p = new ProcessBuilder(jcmd.toString(), Long.toString(process.pid()), cmd).redirectErrorStream(true).start();
                text = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                if (!p.waitFor(120, java.util.concurrent.TimeUnit.SECONDS) || p.exitValue() != 0) {
                    p.destroyForcibly();
                    return "not read: " + cmd + ": " + text.substring(0, Math.min(300, text.length()));
                }
            }
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("used (\\d+)K").matcher(text);
            return m.find() ? Long.parseLong(m.group(1)) / 1024 : "not read: no used figure in " + text.substring(0, Math.min(300, text.length()));
        } catch (IOException | NumberFormatException e) {
            return "not read: " + e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "not read: interrupted";
        }
    }

    /** The class histogram's largest rows (instances, bytes, class), or the reason it was not taken. */
    private Object histogram() {
        if (!process.isAlive()) {
            return "not taken: the server ended";
        }
        Path jcmd = Path.of(System.getProperty("java.home"), "bin", "jcmd");
        try {
            Process p = new ProcessBuilder(jcmd.toString(), Long.toString(process.pid()), "GC.class_histogram").redirectErrorStream(true).start();
            String text = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            if (!p.waitFor(120, java.util.concurrent.TimeUnit.SECONDS) || p.exitValue() != 0) {
                p.destroyForcibly();
                return "not taken: " + text.substring(0, Math.min(300, text.length()));
            }
            List<Map<String, Object>> rows = new ArrayList<>();
            for (String line : text.lines().toList()) {
                String[] f = line.trim().split("\\s+");
                if (f.length >= 4 && f[0].endsWith(":") && rows.size() < HISTOGRAM_ROWS) {
                    Map<String, Object> r = new java.util.LinkedHashMap<>();
                    r.put("instances", Long.parseLong(f[1]));
                    r.put("bytes", Long.parseLong(f[2]));
                    r.put("class", f[3]);
                    rows.add(r);
                }
            }
            return rows;
        } catch (IOException | NumberFormatException e) {
            return "not taken: " + e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "not taken: interrupted";
        }
    }

    /** Writes evidence to {@code heap-evidence.json} in the work folder (a failure to write is printed, never thrown). */
    void writeEvidence(Map<String, Object> e) {
        try {
            Files.writeString(work.resolve("heap-evidence.json"), JSON.writeValueAsString(e) + "\n");
        } catch (IOException x) {
            System.out.println("heap evidence not written: " + x);
        }
    }

    /**
     * A speed check failed (i9a heap A0): its speed JSON holds the failure, the heap's evidence now and the first squeeze line's, when there
     * was one. Never throws: the test's own failure is what it reports.
     */
    void failed(Path speedJson, Map<String, Object> out, Throwable t) {
        try {
            Map<String, Object> m = new java.util.LinkedHashMap<>(out == null ? Map.of() : out);
            m.put("failed", String.valueOf(t));
            m.put("heap_at_failure", evidence("the speed check failed: " + t));
            m.put("heap_first_85", pressure);
            Files.writeString(speedJson, JSON.writeValueAsString(m) + "\n");
        } catch (IOException | RuntimeException x) {
            System.out.println("heap evidence of the failure not written: " + x);
        }
    }

    /** The exec jar of this reactor, as the pom names it. */
    static Path execJar() {
        String name = System.getProperty("drishti.exec.jar");
        if (name == null || !Files.isRegularFile(Path.of(name))) {
            throw new IllegalStateException("no exec jar at " + name + ": the server jar is built by drishti-app (./mvnw package -pl testing/drishti-modules-it -am)");
        }
        return Path.of(name).toAbsolutePath().normalize();
    }

    /** The packages of this reactor's build (packaging/dist), the folder the pom copied to target/modules-home. */
    static Path packages() {
        Path home = Path.of(System.getProperty("drishti.modules.home"));
        try (Stream<Path> s = Files.list(home)) {
            if (s.noneMatch(p -> p.getFileName().toString().endsWith(".dmod"))) {
                throw new IllegalStateException(home + " holds no .dmod package: packaging/dist builds them");
            }
        } catch (IOException e) {
            throw new IllegalStateException("no modules folder " + home, e);
        }
        return home.toAbsolutePath().normalize();
    }

    /**
     * The Python that builds the tests' lakes: the one Python Drishti runs its Python work with, {@code DRISHTI_PYTHON} (the environment the test
     * run inherits). It must import {@code drishti_lake} (installed there, or the pinned wheel in {@code lib/wheels}, tools/lake/lakewheel.py); when
     * it cannot, the test fails saying what to put where. No virtual environment is made or assumed.
     */
    static String lakePython() throws IOException, InterruptedException {
        String py = System.getenv().getOrDefault("DRISHTI_PYTHON", "").trim();
        if (py.isEmpty() || !Files.isRegularFile(Path.of(py))) {
            throw new IllegalStateException("the lake tests need a Python with drishti_lake: set DRISHTI_PYTHON to its path (now '" + py + "'); the pinned "
                    + "wheel goes in lib/wheels, see lib/lake-wheel.pin");
        }
        Process p = new ProcessBuilder(py, "-c", "import sys; sys.path.insert(0, sys.argv[1]); import lakewheel", REPO.resolve("tools/lake").toString())
                .redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes());
        if (p.waitFor() != 0) {
            throw new IllegalStateException("the lake tests need a Python with drishti_lake, and " + py + " has none: " + out.strip()
                    + "\nInstall drishti-console/requirements.txt into it, or put the pinned wheel in " + REPO.resolve("lib/wheels") + ", or set DRISHTI_PYTHON to a python that has it");
        }
        return py;
    }

    /**
     * Builds the lake of the committed test data (the dates the golden holds) by the one loader, the server's exec jar, into {@code lake},
     * with the connector files beside it; a lake already built there is kept (a stamp file says it is whole).
     */
    static void buildLake(Path folder, String only) throws IOException, InterruptedException {
        if (Files.exists(folder.resolve("BUILT"))) {
            return;
        }
        // the owner's rule (one built lake per lane): the lake of one --only set is built ONCE per run, in the shared cache
        // (<g14>/lake-cache/<hash of the set>), and every class gets its own copy of it, because a server writes into its lake (the official
        // exposure results). The copy links the data files (Delta never changes a parquet file in place) and copies every other file.
        Path master = sharedLake(only);
        locked(master, () -> buildLockedLake(master, only));
        if (!folder.toAbsolutePath().normalize().equals(master)) {
            locked(folder, () -> copyLake(master, folder));
        }
    }

    /** The folder of the shared lake of {@code only}: under {@code drishti.g14.dir}, named by the set's hash. */
    static Path sharedLake(String only) {
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest(only.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            String key = java.util.HexFormat.of().formatHex(h, 0, 8);
            return Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().normalize().resolve("lake-cache").resolve(key).resolve("lake");
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private interface LakeStep {
        void run() throws IOException, InterruptedException;
    }

    /** Runs {@code step} under the folder's lock unless the folder is stamped BUILT: test classes run in parallel JVMs; one builds, the others wait. */
    private static void locked(Path folder, LakeStep step) throws IOException, InterruptedException {
        if (Files.exists(folder.resolve("BUILT"))) {
            return;
        }
        Files.createDirectories(folder.toAbsolutePath().getParent());
        try (java.nio.channels.FileChannel ch = java.nio.channels.FileChannel.open(folder.resolveSibling(folder.getFileName() + ".build.lock"),
                java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE); java.nio.channels.FileLock lock = ch.lock()) {
            if (!Files.exists(folder.resolve("BUILT"))) {
                step.run();
            }
        }
    }

    /**
     * A class's own copy of a shared lake: the parquet files hard-linked, every other file copied, the build's scratch ({@code data/tmp},
     * {@code data/cache}) left out, and the connector files' (and the build record's) absolute lake path turned to the copy's; stamped BUILT last.
     */
    static void copyLake(Path master, Path folder) throws IOException {
        Path from = master.toAbsolutePath().normalize();
        Path to = folder.toAbsolutePath().normalize();
        if (Files.exists(to)) {
            try (Stream<Path> old = Files.walk(to)) {          // a copy cut off half way: start again
                for (Path p : old.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    Files.delete(p);
                }
            }
        }
        try (Stream<Path> s = Files.walk(from)) {
            for (Path p : s.toList()) {
                String rel = from.relativize(p).toString().replace('\\', '/');
                if (rel.equals("BUILT") || rel.equals("data/tmp") || rel.startsWith("data/tmp/") || rel.equals("data/cache") || rel.startsWith("data/cache/")) {
                    continue;
                }
                Path t = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) {
                    Files.createDirectories(t);
                } else if (rel.startsWith("connectors/") || rel.startsWith("delta/_drishti-lake/")) {
                    Files.writeString(t, Files.readString(p).replace(from.toString(), to.toString()));
                } else if (rel.endsWith(".parquet")) {
                    Files.createLink(t, p);
                } else {
                    Files.copy(p, t, StandardCopyOption.COPY_ATTRIBUTES);
                }
            }
        }
        Files.writeString(to.resolve("BUILT"), "copied from " + from + "\n");
    }

    private static void buildLockedLake(Path folder, String only) throws IOException, InterruptedException {
        Path stamp = folder.resolve("BUILT");
        Files.createDirectories(folder);
        List<String> cmd = new ArrayList<>(List.of(lakePython(), REPO.resolve("tools/drishti.py").toString(), "lake", "demo",
                "--lake", folder.resolve("delta").toString(), "--data-dir", folder.resolve("data").toString(), "--connectors-dir", folder.resolve("connectors").toString(),
                "--as-of", "data", "--only", only, "--jar", execJar().toString(), "--no-signal", "-q"));
        Path log = folder.resolve("lake.log");
        // the tools read where everything is from the server jar in <home>/lib: put the reactor's there when none is (and take it away after)
        Path lib = Files.createDirectories(REPO.resolve("lib"));
        Path placed = lib.resolve(execJar().getFileName());
        boolean put = false;
        try (Stream<Path> jars = Files.list(lib)) {
            if (jars.noneMatch(j -> j.getFileName().toString().startsWith("drishti-server-") && j.toString().endsWith("-exec.jar"))) {
                Files.copy(execJar(), placed);
                put = true;
            }
        }
        try {
            runLake(cmd, log);
        } finally {
            if (put) {
                Files.deleteIfExists(placed);
            }
        }
        Files.writeString(stamp, "built\n");
    }

    /**
     * What a process the test starts must not inherit from its caller (the owner's stack and shell): every {@code DRISHTI_*} and {@code LAKE_*}
     * but {@code keep}, and the home folder (so {@code ~/drishti-envs/dev.ini} and {@code ~/.cache} are not read or written). The Python's own
     * user site stays where it was ({@code PYTHONUSERBASE}), because the lake tools' Python may have its libraries there.
     */
    static void isolate(Map<String, String> env, Path home, Set<String> keep) {
        env.keySet().removeIf(k -> (k.startsWith("DRISHTI_") && !keep.contains(k)) || k.startsWith("LAKE_"));
        String real = env.getOrDefault("HOME", System.getProperty("user.home"));
        env.putIfAbsent("PYTHONUSERBASE", Path.of(real, ".local").toString());
        env.putIfAbsent("UV_CACHE_DIR", Path.of(real, ".cache", "uv").toString());
        try {
            Files.createDirectories(home);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        env.put("HOME", home.toString());
        env.put("USERPROFILE", home.toString());
    }

    private static void runLake(List<String> cmd, Path log) throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(REPO.toFile()).redirectErrorStream(true).redirectOutput(log.toFile());
        // the lake build boots the modules (the resolver): into the lake folder's own data and temp folders, never the checkout's data/
        Path data = log.getParent().resolve("data");
        isolate(pb.environment(), log.getParent().resolve("home"), Set.of("DRISHTI_PYTHON", "DRISHTI_JAVA_HOME", "DRISHTI_RESOLVED_CACHE", "DRISHTI_LAKE_CACHE"));
        pb.environment().put("DRISHTI_DATA_DIR", data.toString());
        pb.environment().put("DRISHTI_TMP_DIR", log.getParent().resolve("tmp").toString());
        Process p = pb.start();
        if (!p.waitFor(40, java.util.concurrent.TimeUnit.MINUTES)) {
            p.destroyForcibly().waitFor();
            throw new IllegalStateException("the lake build did not end in 40 minutes: " + log);
        }
        if (p.exitValue() != 0) {
            throw new IllegalStateException("the lake build failed (" + p.exitValue() + "): " + tail(log));
        }
    }

    /** Starts the server over {@code lake} (a folder buildLake made) in {@code work}; returns when its readiness is UP and its VaR engine answers. */
    static PackagedServer start(Path work, Path lake, String today) throws IOException, InterruptedException {
        return start(work, lake, today, Map.of());
    }

    /** As {@link #start(Path, Path, String)}, with the environment changed by {@code overrides} (an empty value removes the variable). */
    static PackagedServer start(Path work, Path lake, String today, Map<String, String> overrides) throws IOException, InterruptedException {
        return start(work, lake, today, overrides, null);
    }

    /** As {@link #start(Path, Path, String, Map)}, every request (readiness included) carrying {@code authorization} (null: none). */
    static PackagedServer start(Path work, Path lake, String today, Map<String, String> overrides, String authorization)
            throws IOException, InterruptedException {
        return start(work, lake, today, overrides, authorization, true);
    }

    /** As the five-argument start; {@code riskAnswers} false waits for readiness only (a server without the Risk engines: the VaR status route does not answer 200). */
    static PackagedServer start(Path work, Path lake, String today, Map<String, String> overrides, String authorization, boolean riskAnswers)
            throws IOException, InterruptedException {
        Files.createDirectories(work);
        Path config = Files.createDirectories(work.resolve("config"));
        try (Stream<Path> s = Files.list(REPO.resolve("config"))) {
            for (Path c : s.toList()) {
                String n = c.getFileName().toString();
                if (!n.equals("connectors") && !n.equals("net")) {
                    Files.createSymbolicLink(config.resolve(n), c);                // each committed part linked; the site's own parts never
                }
            }
        }
        Path connectors = Files.createDirectories(config.resolve("connectors"));
        try (Stream<Path> s = Files.list(lake.resolve("connectors"))) {
            for (Path c : s.toList()) {
                Files.copy(c, connectors.resolve(c.getFileName()), StandardCopyOption.REPLACE_EXISTING);
            }
        }
        Path modules = Files.createDirectories(work.resolve("modules"));
        try (Stream<Path> s = Files.list(packages())) {
            for (Path p : s.toList()) {
                Files.copy(p, modules.resolve(p.getFileName()), StandardCopyOption.REPLACE_EXISTING);   // the install's packages, as built
            }
        }
        if (riskAnswers) {          // the engines the build placed in <repo>/lib/engines, as an install has them (links; a JAR a test dropped there stays)
            Path built = REPO.resolve("lib").resolve("engines");
            if (Files.isDirectory(built)) {
                Path engines = Files.createDirectories(work.resolve("lib").resolve("engines"));
                try (Stream<Path> s = Files.list(built)) {
                    for (Path j : s.filter(x -> x.getFileName().toString().endsWith(".jar")).toList()) {
                        if (!Files.exists(engines.resolve(j.getFileName()))) {
                            Files.createSymbolicLink(engines.resolve(j.getFileName()), j.toAbsolutePath());
                        }
                    }
                }
            }
        }
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        Path jvmTmp = Files.createDirectories(work.resolve("jvm-tmp"));
        List<String> cmd = List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx" + System.getProperty("sbs.xmx", "1536m"), "-Djava.io.tmpdir=" + jvmTmp,
                "-Ddrishti.home=" + work, "-Ddrishti.data.dir=" + work.resolve("data"), "-Ddrishti.modules.home=" + modules, "-jar", execJar().toString());
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(work.toFile()).redirectErrorStream(true).redirectOutput(work.resolve("server.log").toFile());
        isolate(pb.environment(), work.resolve("home"), Set.of());
        Map<String, String> env = pb.environment();
        env.put("DRISHTI_PORT", Integer.toString(port));
        env.put("DRISHTI_DELTA_ROOT", lake.resolve("delta").toString());
        env.put("DRISHTI_DEMO_ENABLED", "false");
        env.put("DRISHTI_OFFLINE", "true");
        env.put("DRISHTI_VAR_SYSTEM_BASKETS_SEED", "true");
        env.put("DRISHTI_BUSINESS_TODAY", today);
        env.put("DRISHTI_VAR_SCENARIO_WINDOW", "all");                                  // the whole scenario set (509 in the test data), not the 250-day default
        env.put("DRISHTI_VAR_HOT_DIR", work.resolve("var-hot").toString());
        env.put("DRISHTI_VAR_OFFICIAL_ROOT", work.resolve("var-official").toString());
        env.put("LAKE_VAR_OFFICIAL_ROOT", work.resolve("var-official").toString());     // its reader (var-results: BI, the engine's var-history) reads where it publishes
        env.put("DRISHTI_CCR_EXPOSURE_OFFICIAL_ROOT", work.resolve("ccr-official").toString());
        env.put("LAKE_CCR_OFFICIAL_ROOT", work.resolve("ccr-official").toString());     // the exposure-results reader reads where the cpty table is published
        env.put("DRISHTI_MARKET_RISK_REQUEST_SECONDS", "300");           // the engine's deadline (30 s by default) is the load's, not the test's: a caller's override below wins
        if (!System.getProperty("sbs.blas", "").isBlank()) {            // -Dsbs.blas=java|auto: the linear algebra of both paths (one setting)
            env.put("DRISHTI_NATIVE_BLAS_MODE", System.getProperty("sbs.blas"));
        }
        overrides.forEach((k, v) -> {
            if (v == null || v.isEmpty()) {
                env.remove(k);
            } else {
                env.put(k, v);
            }
        });
        PackagedServer server = new PackagedServer(work, pb.start(), port);
        com.ash.drishti.testkit.LiveFailures.registerLog(work.resolve("server.log"));   // a failing test's live block carries its tail
        server.authorization = authorization;
        server.riskAnswers = riskAnswers;
        server.watchHeap();                                             // i9a heap A0: the evidence at the first squeeze line
        try {
            server.awaitReady(Duration.ofMinutes(10));
        } catch (RuntimeException | InterruptedException e) {
            server.writeEvidence(server.evidence("the server did not become ready: " + e.getMessage()));
            server.close();
            throw e;
        }
        return server;
    }

    private void awaitReady(Duration limit) throws InterruptedException {
        long deadline = System.nanoTime() + limit.toNanos();
        while (System.nanoTime() < deadline) {
            if (!process.isAlive()) {
                throw new IllegalStateException("the server ended (" + process.exitValue() + "): " + tail(work.resolve("server.log")));
            }
            try {
                if (status("/actuator/health/readiness") == 200 && (!riskAnswers || status("/api/v1/risk/var/status") == 200)) {
                    return;
                }
            } catch (IOException e) {
                // still starting
            }
            Thread.sleep(1000);
        }
        throw new IllegalStateException("the server was not ready in " + limit + ": " + tail(work.resolve("server.log")));
    }

    private int status(String path) throws IOException, InterruptedException {
        return http.send(request(path).timeout(Duration.ofSeconds(30)).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private HttpRequest.Builder request(String pathAndQuery) {
        return request(pathAndQuery, authorization);
    }

    private HttpRequest.Builder request(String pathAndQuery, String auth) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + pathAndQuery));
        return auth == null ? b : b.header("Authorization", auth);
    }

    /**
     * One answer as JSON asked as another person ({@code auth}: their bearer token); a date that cannot be opened just yet or an engine
     * preparing it is asked again as a page does; not 200 is an error naming the request.
     */
    JsonNode get(String pathAndQuery, String auth) throws IOException, InterruptedException {
        HttpResponse<String> r = http.send(request(pathAndQuery, auth).timeout(Duration.ofMinutes(5)).build(), HttpResponse.BodyHandlers.ofString());
        for (int i = 0; i < 6 && r.statusCode() == 503 && r.body().contains("DRS-9502"); i++) {   // a date that cannot be opened just yet: as asked, again
            Thread.sleep(15_000);
            r = http.send(request(pathAndQuery, auth).timeout(Duration.ofMinutes(5)).build(), HttpResponse.BodyHandlers.ofString());
        }
        for (int i = 0; i < 600 && r.statusCode() == 503 && r.body().contains("DRS-1024"); i++) {   // an engine preparing the date: as a page does, after Retry-After
            Thread.sleep(1_000L * r.headers().firstValue("Retry-After").map(Long::parseLong).orElse(2L));
            r = http.send(request(pathAndQuery, auth).timeout(Duration.ofMinutes(5)).build(), HttpResponse.BodyHandlers.ofString());
        }
        if (r.statusCode() != 200) {
            throw new IllegalStateException(r.statusCode() + " for " + pathAndQuery + ": " + r.body().substring(0, Math.min(300, r.body().length())));
        }
        return JSON.readTree(r.body());
    }

    /** One answer as JSON (as the server's own caller); an answer that is not 200 is an error naming the request. */
    JsonNode get(String pathAndQuery) throws IOException, InterruptedException {
        return get(pathAndQuery, authorization);
    }

    /** One POST of a JSON body; an answer that is not 200 is an error naming the request. */
    JsonNode post(String pathAndQuery, String json) throws IOException, InterruptedException {
        HttpResponse<String> r = http.send(request(pathAndQuery).timeout(Duration.ofMinutes(5))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString());
        for (int i = 0; i < 600 && r.statusCode() == 503 && r.body().contains("DRS-1024"); i++) {   // an engine preparing the date: after Retry-After
            Thread.sleep(1_000L * r.headers().firstValue("Retry-After").map(Long::parseLong).orElse(2L));
            r = http.send(request(pathAndQuery).timeout(Duration.ofMinutes(5))
                    .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString());
        }
        if (r.statusCode() != 200) {
            throw new IllegalStateException(r.statusCode() + " for POST " + pathAndQuery + ": " + r.body().substring(0, Math.min(300, r.body().length())));
        }
        return JSON.readTree(r.body());
    }

    /** One POST of a JSON body that creates something; an answer that is not 201 is an error naming the request. */
    JsonNode created(String pathAndQuery, String json) throws IOException, InterruptedException {
        HttpResponse<String> r = http.send(request(pathAndQuery).timeout(Duration.ofMinutes(5))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString());
        for (int i = 0; i < 600 && r.statusCode() == 503 && r.body().contains("DRS-1024"); i++) {   // an engine preparing the date: after Retry-After
            Thread.sleep(1_000L * r.headers().firstValue("Retry-After").map(Long::parseLong).orElse(2L));
            r = http.send(request(pathAndQuery).timeout(Duration.ofMinutes(5))
                    .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString());
        }
        if (r.statusCode() != 201) {
            throw new IllegalStateException(r.statusCode() + " for POST " + pathAndQuery + ": " + r.body().substring(0, Math.min(300, r.body().length())));
        }
        return JSON.readTree(r.body());
    }

    /** Any request: the status and the body as JSON (an empty object when the body is not JSON). */
    Answer send(String method, String pathAndQuery) throws IOException, InterruptedException {
        HttpResponse<String> r = http.send(request(pathAndQuery).timeout(Duration.ofMinutes(5))
                .method(method, HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
        JsonNode body;
        try {
            body = JSON.readTree(r.body().isBlank() ? "{}" : r.body());
        } catch (IOException e) {
            body = JSON.createObjectNode();
        }
        return new Answer(r.statusCode(), body, r.body());
    }

    /**
     * Any request, any status, as the answer reads (T13, i9a): the waits a page makes for a date being opened (DRS-9502) or an engine preparing
     * it (DRS-1024) are made here, then the answer of the last try is returned whatever its status (a refusal is an answer a shape test records).
     * {@code json} is the body of a POST; null sends none.
     */
    Answer exchange(String method, String pathAndQuery, String json) throws IOException, InterruptedException {
        Answer a = once(method, pathAndQuery, json);
        for (int i = 0; i < 6 && a.status() == 503 && a.text().contains("DRS-9502"); i++) {
            Thread.sleep(15_000);
            a = once(method, pathAndQuery, json);
        }
        for (int i = 0; i < 600 && a.status() == 503 && a.text().contains("DRS-1024"); i++) {
            Thread.sleep(2_000);
            a = once(method, pathAndQuery, json);
        }
        return a;
    }

    private Answer once(String method, String pathAndQuery, String json) throws IOException, InterruptedException {
        HttpRequest.Builder b = request(pathAndQuery).timeout(Duration.ofMinutes(5));
        if (json != null) {
            b.header("Content-Type", "application/json");
        }
        HttpResponse<String> r = http.send(b.method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json)).build(),
                HttpResponse.BodyHandlers.ofString());
        JsonNode body;
        try {
            body = JSON.readTree(r.body().isBlank() ? "{}" : r.body());
        } catch (IOException e) {
            body = JSON.createObjectNode();
        }
        return new Answer(r.statusCode(), body, r.body());
    }

    /**
     * The route switches of a server (T13, i9a): {@code engine} or {@code in-tree} for each family, as the settings the shipped
     * {@code config/engines/*.yaml} read ({@code null}: the shipped default stays). For {@link #start(Path, Path, String, Map)}'s overrides.
     */
    static Map<String, String> routes(String var, String consumers, String exposure, String simm) {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        if (var != null) {
            m.put("DRISHTI_VAR_ROUTE", var);
        }
        if (consumers != null) {
            m.put("DRISHTI_VAR_CONSUMERS_ROUTE", consumers);
        }
        if (exposure != null) {
            m.put("DRISHTI_EXPOSURE_ROUTE", exposure);
        }
        if (simm != null) {
            m.put("DRISHTI_SIMM_ROUTE", simm);
        }
        return m;
    }

    /** A status, the body as JSON and as text. */
    record Answer(int status, JsonNode json, String text) {}

    @Override
    public void close() {
        process.destroy();                                     // this process only, by its handle
        try {
            if (!process.waitFor(60, java.util.concurrent.TimeUnit.SECONDS)) {
                process.destroyForcibly().waitFor();
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        }
    }

    static String tail(Path log) {
        try {
            String s = Files.readString(log);
            return s.length() <= 20_000 ? s : s.substring(0, 6_000) + "\n...\n" + s.substring(s.length() - 6_000);   // the reason is often at the top, the summary at the end
        } catch (IOException e) {
            return "(no log " + log + ")";
        }
    }
}
