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

import com.ash.drishti.server.ExpectedModules;

import com.ash.lake.tck.TestRoots;
import com.ash.tools.codec.Hashes;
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
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * A real server started the way an install starts it (G14): the exec jar of this reactor, the modules as the {@code .dmod} packages beside it,
 * the site's {@code config/} linked in, a Delta lake of the committed test data, its own data folder. Nothing of the kernel's or of a module's
 * class path is shared with the test: the answers come over HTTP, as a client reads them.
 *
 * <p>Two kinds (docs/architecture/TEST_HARNESS.md section 3.32): the lane's server of a {@link Profile} ({@link #shared}), one per profile for
 * every test JVM of the lane, over the ONE shared lake the browser lanes read, started and reaped by {@code tools/lane_servers.py ensure}; and
 * a class's own ({@link #start}), only for a class listed with its reason in {@code own-test-servers.txt}, stopped by the process this class
 * started, never by a name.
 */
final class PackagedServer implements AutoCloseable {

    static final Path REPO = Path.of(TestRoots.repo()).toAbsolutePath().normalize();
    static final ObjectMapper JSON = new ObjectMapper();

    private final Path work;
    /** The process this class started (an own server); null for a lane server, which this JVM only attached to. */
    private final Process process;
    private final ProcessHandle handle;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    final String base;
    /** The committed test data's dates and the shared lake's (a lane server), or null (an own server over a lake of the committed dates). */
    private final SharedDates dates;
    /** The {@code Authorization} header of every request (a server with sign-in on: the speed check's tokens); null: none. */
    private volatile String authorization;
    private volatile boolean riskAnswers = true;

    /** The own-server slot this server holds ({@link #ownSlot}), let go when it stops; null for a lane server. */
    private volatile AutoCloseable slot;

    private PackagedServer(Path work, Process process, int port, SharedDates dates) {
        this.work = work;
        this.process = process;
        this.handle = process.toHandle();
        this.base = "http://127.0.0.1:" + port;
        this.dates = dates;
    }

    private PackagedServer(Path work, ProcessHandle handle, String base, SharedDates dates) {
        this.work = work;
        this.process = null;
        this.handle = handle;
        this.base = base;
        this.dates = dates;
    }

    /** The server's process id (the speed check reads its resident memory). */
    long pid() {
        return handle.pid();
    }

    /** The server's own folder: its log, its official results, the folder its answers name (a pair class writes it {@code <server>}). */
    Path work() {
        return work;
    }

    /** True for a lane server ({@link #shared}): other test JVMs ask it too, so a test changes nothing server-wide on it. */
    boolean isShared() {
        return process == null;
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
            while (handle.isAlive() && pressure == null) {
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
        if (!handle.isAlive()) {
            return "not read: the server ended";
        }
        Path jcmd = Path.of(System.getProperty("java.home"), "bin", "jcmd");
        try {
            String text = "";
            for (String cmd : List.of("GC.run", "GC.heap_info")) {
                Process p = new ProcessBuilder(jcmd.toString(), Long.toString(handle.pid()), cmd).redirectErrorStream(true).start();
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
        if (!handle.isAlive()) {
            return "not taken: the server ended";
        }
        Path jcmd = Path.of(System.getProperty("java.home"), "bin", "jcmd");
        try {
            Process p = new ProcessBuilder(jcmd.toString(), Long.toString(handle.pid()), "GC.class_histogram").redirectErrorStream(true).start();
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

    // ------------------------------------------------------------------------------------------------ lakes (TEST_HARNESS 3.32)

    /** The committed test data's last business date: the golden's dates (2026-09-28 to 2026-09-30) end on it. */
    static final String DATA_AS_OF = "2026-09-30";
    /**
     * The ONE shared lake's last date and options: every dataset of the test data moved to end on this date, exactly as
     * {@code tools/lane_profile.py} names it ({@code AS_OF}, {@code EXTRA}, var_stack's {@code SHARED_AS_OF} / {@code SHARED_EXTRA}; OwnTestServersTest holds them equal),
     * so the Java and the browser lanes read one lake.
     */
    static final String SHARED_AS_OF = "2026-11-06";
    static final List<String> SHARED_EXTRA = List.of("--exposure", "committed");

    private static final Map<String, Path> LAKES = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The registry of the servers ({@code tools/lane_servers.py}): {@code DRISHTI_SERVERS_DIR} (the drill's, every lane), else
     * {@code DRISHTI_LANE_DIR} (a lane's), else {@code <g14>/lane} (Maven, the IDE).
     */
    static Path laneDir() {
        for (String v : List.of("DRISHTI_SERVERS_DIR", "DRISHTI_LANE_DIR")) {
            String given = System.getenv().getOrDefault(v, "").trim();
            if (!given.isEmpty()) {
                return Path.of(given).toAbsolutePath().normalize();
            }
        }
        return Path.of(System.getProperty("drishti.g14.dir")).resolve("lane").toAbsolutePath().normalize();
    }

    /**
     * The ONE shared lake (its cache folder: {@code delta/}, {@code connectors/}), read only: every server's lake but the speed checks'.
     * Asked of {@code var_stack.shared_cache_folder()}, the browser lanes' one way to it (built once per hash, at the drill's gate).
     */
    static Path sharedLake() throws IOException, InterruptedException {
        Path lake = cachedLake("", SHARED_AS_OF, SHARED_EXTRA).toAbsolutePath().normalize();
        SHARED = lake;
        return lake;
    }

    /** The shared lake's folder once asked ({@link #sharedLake}): an own server started over it speaks the committed dates too. */
    private static volatile Path SHARED;

    /** The lake of {@code only} on the committed dates, its cache folder: only the speed checks' own lakes ({@link #buildLake}) start from one. */
    static Path lake(String only) throws IOException, InterruptedException {
        return cachedLake(only, "data", List.of());
    }

    /**
     * A lake of the lake cache ({@code tools/drillkit/lake_cache.py}: {@code $DRISHTI_LAKE_CACHE}, else {@code <repo>/data/tmp/lake-cache}),
     * keyed by the hash of the test data, its generators and the loader: built once by the one loader under the cache's lock, kept across
     * runs and {@code mvn clean}, shared with the browser lanes. The loader is the server jar in {@code <repo>/lib}: when none is there the
     * reactor's is put there for the build (under a lock: its lake jars are part of the hash) and taken away after.
     */
    static Path cachedLake(String only, String asOf, List<String> extra) throws IOException, InterruptedException {
        String key = only + "|" + asOf + "|" + extra;
        Path known = LAKES.get(key);
        if (known != null) {
            return known;
        }
        Path lane = Files.createDirectories(laneDir());
        Path lib = Files.createDirectories(REPO.resolve("lib"));
        Path folder;
        try (java.nio.channels.FileChannel ch = java.nio.channels.FileChannel.open(lane.resolve("lake-lib.lock"), java.nio.file.StandardOpenOption.CREATE,
                java.nio.file.StandardOpenOption.WRITE); java.nio.channels.FileLock lock = ch.lock()) {
            Path placed = lib.resolve(execJar().getFileName());
            boolean put = false;
            try (Stream<Path> jars = Files.list(lib)) {
                if (jars.noneMatch(j -> j.getFileName().toString().startsWith("drishti-server-") && j.toString().endsWith("-exec.jar"))) {
                    Files.copy(execJar(), placed);
                    put = true;
                }
            }
            try {
                folder = lookUp(lane, only, asOf, extra);
            } finally {
                if (put) {
                    Files.deleteIfExists(placed);
                }
            }
        }
        LAKES.put(key, folder);
        return folder;
    }

    private static Path lookUp(Path lane, String only, String asOf, List<String> extra) throws IOException, InterruptedException {
        boolean shared = only.isEmpty() && asOf.equals(SHARED_AS_OF) && extra.equals(SHARED_EXTRA);
        List<String> cmd = new ArrayList<>(shared
                ? List.of(lakePython(), "-c", "import sys; sys.path[:0] = sys.argv[1:3]; import var_stack; print(var_stack.shared_cache_folder())",
                        REPO.resolve("drishti-console/tests").toString(), REPO.resolve("tools").toString())
                : List.of(lakePython(), "-c", "import sys; sys.path.insert(0, sys.argv[1]); import lake_cache; "
                        + "print(lake_cache.demo_lake(sys.argv[2], sys.argv[3], tuple(sys.argv[4:])))", REPO.resolve("tools/drillkit").toString(), only, asOf));
        if (!shared) {
            cmd.addAll(extra);
        }
        Path log = lane.resolve("lake-" + Hashes.sha256Hex(only + "|" + asOf + "|" + extra).substring(0, 12) + ".log");
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(REPO.toFile()).redirectError(log.toFile());
        // the lake build boots the modules (the resolver): into the lane's own scratch folders, never the checkout's data/ or the home folder
        isolate(pb.environment(), lane.resolve("lake-home"), Set.of("DRISHTI_PYTHON", "DRISHTI_JAVA_HOME", "DRISHTI_RESOLVED_CACHE", "DRISHTI_LAKE_CACHE",
                "DRISHTI_LAKE_BUILD_THREADS",
                "DRISHTI_LAKE_HASH", "DRISHTI_LAKE_NO_BUILD"));   // the build's CPU budget (a drill's, a lane's) holds for a build this JVM asks for too
        pb.environment().put("DRISHTI_DATA_DIR", lane.resolve("lake-data").toString());
        pb.environment().put("DRISHTI_TMP_DIR", lane.resolve("lake-tmp").toString());
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).strip();
        if (!p.waitFor(60, java.util.concurrent.TimeUnit.MINUTES)) {
            p.destroyForcibly().waitFor();
            throw new IllegalStateException("the lake of '" + only + "' (" + asOf + ") was not built in 60 minutes: " + log);
        }
        String[] lines = out.split("\n");
        Path folder = p.exitValue() == 0 && lines.length > 0 ? Path.of(lines[lines.length - 1].strip()) : null;
        if (folder == null || !Files.isDirectory(folder.resolve("delta"))) {
            throw new IllegalStateException("the lake of '" + only + "' (" + asOf + ") failed (" + p.exitValue() + "): " + out + "\n" + tail(log));
        }
        return folder;
    }

    /**
     * A class's own writable copy of the {@link #sharedLake() shared lake} in {@code folder}, for a class that writes into its lake (the speed
     * checks load more into theirs); a copy already there is kept (a stamp file says it is whole). Every other class reads the cached lake.
     */
    static void buildLake(Path folder) throws IOException, InterruptedException {
        if (Files.exists(folder.resolve("BUILT"))) {
            return;
        }
        Path master = sharedLake();                        // the ONE shared lake (never a second build): copied, parquet hard-linked
        Files.createDirectories(folder.toAbsolutePath().getParent());
        try (java.nio.channels.FileChannel ch = java.nio.channels.FileChannel.open(folder.resolveSibling(folder.getFileName() + ".build.lock"),
                java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE); java.nio.channels.FileLock lock = ch.lock()) {
            if (!Files.exists(folder.resolve("BUILT"))) {
                copyLake(master, folder);
            }
        }
    }

    /**
     * A class's own copy of a cached lake: the parquet files hard-linked (Delta never changes a parquet file in place), every other file copied,
     * the build's scratch ({@code data/tmp}, {@code data/cache}) left out, and the connector files' (and the build record's) absolute lake
     * path turned to the copy's; stamped BUILT last.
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

    // ------------------------------------------------------------------------------------------------ lane servers (TEST_HARNESS 3.32)

    /**
     * A lane server's configuration: a name and the settings beside the common ones (the shared lake, demo off, offline, the lake's
     * business today, system baskets, the whole scenario window, the SIMM parameters of the test data, its official-result roots in its
     * own folder, the role Homes every side by side reads). The Java profiles of the drill's servers (I9B_DRILL_DESIGN, S1 and S2):
     * {@link #ENGINE} (sign-in off, the release default routes: every risk route and the VaR consumers on the engine) and {@link #IN_TREE}
     * (all four routes in-tree); a pair class asks both and compares (engine against in-tree), never a server of its own. The registry keys a
     * server by the profile, the exec jar's digest and the lake's hash ({@code lane_servers.profile_key}).
     */
    record Profile(String name, Map<String, String> env) {

        static final Profile ENGINE = new Profile("engine", Map.of());
        static final Profile IN_TREE = new Profile("in-tree", routes("in-tree", "in-tree", "in-tree", "in-tree"));

        /**
         * This profile on the tier {@code -Dsbs.tier} names (the side-by-side classes' switch: the VaR and exposure tiers, with the heap tier's
         * memory settings of RiskSideBySideTest), or this profile itself when none is named.
         */
        Profile onTier() {
            String tier = System.getProperty("sbs.tier", "");
            if (tier.isBlank()) {
                return this;
            }
            Map<String, String> m = new java.util.TreeMap<>(env);
            m.put("DRISHTI_VAR_TIER", tier);
            m.put("DRISHTI_EXPOSURE_TIER", tier);
            if (tier.equals("heap")) {      // the heap tier's books are float64: the in-tree side keeps the leaf nodes' position vectors too
                m.put("DRISHTI_VAR_MEMORY_MB", "900");
                m.put("DRISHTI_VAR_OPEN_HEAP_MB", "700");
            }
            return new Profile(name + "-" + tier, m);
        }
    }

    /** The role Homes every lane server opens to any caller (the VaR Homes of HomesSideBySideTest, the credit officer's of the exposure pair). */
    static final List<String> HOMES = List.of("risk-manager", "risk-officer", "quant", "trader", "credit-officer");

    /** The lane servers this JVM attached to, by key: every class and test of the JVM asks the same one. */
    private static final Map<String, PackagedServer> LANE = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The lane's server of {@code profile} over the ONE shared lake ({@link #sharedLake}): started by the first test JVM of the lane that asks
     * ({@code tools/lane_servers.py ensure}: under the lane's lock, its health asked until it answers), attached to by every other, and
     * reaped by the lane's watchdog once no attached process lives (this JVM, the Maven run that forked it, the drill's lane holder): a
     * killed fork leaves no orphan, and a second Maven run asking while it runs attaches to it. Its official results go to its own folder;
     * the lake is never written. The handle speaks the committed test data's dates ({@link SharedDates}). {@link #close} lets nothing go: the
     * server is the lane's.
     */
    static PackagedServer shared(Profile profile) throws IOException, InterruptedException {
        Path lake = sharedLake();
        Map<String, Object> spec = spec(profile, lake);
        String json = JSON.writeValueAsString(spec);
        String key = profile.name() + "-" + Hashes.sha256Hex(json).substring(0, 10);    // this JVM's handle and its command file
        PackagedServer known = LANE.get(key);
        if (known != null && known.handle.isAlive()) {
            return known;
        }
        Path lane = Files.createDirectories(laneDir());
        Path cmdFile = lane.resolve(key + ".cmd.json");
        Path tmp = Files.createTempFile(lane, key, ".tmp");
        Files.writeString(tmp, json);
        Files.move(tmp, cmdFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        List<String> cmd = new ArrayList<>(List.of(lakePython(), REPO.resolve("tools/lane_servers.py").toString(), "ensure", "--dir", lane.toString(),
                "--key", profile.name(), "--cmd-file", cmdFile.toString()));      // the registry's key: the profile, the jar's digest, the lake's hash
        for (long pid : attachers()) {
            cmd.addAll(List.of("--attach-pid", Long.toString(pid)));
        }
        Path err = lane.resolve(key + ".ensure-" + ProcessHandle.current().pid() + ".log");
        Process p = new ProcessBuilder(cmd).directory(REPO.toFile()).redirectError(err.toFile()).start();
        String out = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).strip();
        if (!p.waitFor(20, java.util.concurrent.TimeUnit.MINUTES)) {
            p.destroyForcibly().waitFor();
            throw new IllegalStateException("the lane server " + key + " was not ready in 20 minutes: " + tail(err));
        }
        if (p.exitValue() != 0 || out.isEmpty()) {
            throw new IllegalStateException("the lane server " + key + " did not start (" + p.exitValue() + "): " + tail(err));
        }
        Files.deleteIfExists(err);
        String[] lines = out.split("\n");
        JsonNode state = JSON.readTree(lines[lines.length - 1]);
        long pid = state.path("pids").path(0).asLong();
        ProcessHandle handle = ProcessHandle.of(pid).orElseThrow(() -> new IllegalStateException("the lane server " + key + " (pid " + pid + ") is gone"));
        Path work = Path.of(state.path("work").asText());
        PackagedServer server = new PackagedServer(work, handle, state.path("url").asText(), new SharedDates());
        com.ash.drishti.testkit.LiveFailures.registerLog(work.resolve("server.log"));   // a failing test's live block carries its tail
        server.watchHeap();                                             // i9a heap A0: the evidence at the first squeeze line
        System.out.println("lane server " + state.path("key").asText(key) + ": " + server.base + " (pid " + pid + ", started by " + state.path("started_by").asLong()
                + (state.path("started_by").asLong() == p.pid() ? ", this JVM's ask" : "") + "), work " + work);
        ExpectedModules.check(work);                                    // a refused module of the install fails the run, with its reason
        LANE.put(key, server);
        return server;
    }

    /**
     * The processes a lane server is attached to for this JVM: the JVM itself and the Maven run that forked it (a surefire fork's parent, or
     * its parent's: the server outlives one fork, so the next class of the run attaches instead of starting again, never the run). An IDE
     * run attaches the JVM only.
     */
    static List<Long> attachers() {
        List<Long> out = new ArrayList<>(List.of(ProcessHandle.current().pid()));
        Optional<ProcessHandle> up = ProcessHandle.current().parent();
        for (int i = 0; i < 3 && up.isPresent(); i++) {
            ProcessHandle h = up.get();
            String line = h.info().commandLine().orElse("") + " " + String.join(" ", h.info().arguments().orElse(new String[0]));
            if (line.contains("org.codehaus.plexus.classworlds") || line.contains("maven-wrapper") || line.contains("MavenWrapperMain")) {
                out.add(h.pid());
                break;
            }
            up = h.parent();
        }
        return out;
    }

    /**
     * The command file of a lane server ({@code tools/lane_servers.py ensure}): the exec jar, the whole environment, what its work folder
     * holds ({@code {work}} and {@code {port}} filled by the lane), its health. The same for every JVM of a build, so its hash is the key.
     */
    static Map<String, Object> spec(Profile profile, Path lake) throws IOException {
        List<List<String>> links = new ArrayList<>();
        List<List<String>> copies = new ArrayList<>();
        try (Stream<Path> s = Files.list(REPO.resolve("config"))) {
            for (Path c : s.sorted().toList()) {
                String n = c.getFileName().toString();
                if (!n.equals("connectors") && !n.equals("net")) {
                    copies.add(List.of("config/" + n, c.toString()));                // each committed part copied (never linked into a part's build copy that the drill removes); the site's own parts never
                }
            }
        }
        try (Stream<Path> s = Files.list(lake.resolve("connectors"))) {
            for (Path c : s.sorted().toList()) {
                copies.add(List.of("config/connectors/" + c.getFileName(), c.toString()));
            }
        }
        try (Stream<Path> s = Files.list(packages())) {
            for (Path p : s.sorted().toList()) {
                copies.add(List.of("modules/" + p.getFileName(), p.toString()));       // the install's packages, as built
            }
        }
        Path engines = Path.of(SideBySide.riskJars());                            // Drishti Risk's engines, as an install has them in lib/engines
        if (Files.isDirectory(engines)) {
            try (Stream<Path> s = Files.list(engines)) {
                for (Path j : s.filter(x -> x.getFileName().toString().endsWith(".jar")).sorted().toList()) {
                    copies.add(List.of("lib/engines/" + j.getFileName(), j.toAbsolutePath().toString()));   // copied: the server never reads a part's build copy
                }
            }
        }
        // the in-tree SIMM's parameter folder: the same TOY file the lake's simm-parameters row holds (data/testdata/counterparty-risk/simm-parameters)
        copies.add(List.of("simm-parameters/simm-toy.yaml", REPO.resolve("modules/banking/java/banking-compute/src/test/resources/simm/simm-toy.yaml").toString()));
        Map<String, String> env = new java.util.TreeMap<>(System.getenv());
        isolate(env, Path.of("{work}", "home"), Set.of());
        env.put("HOME", "{work}/home");
        env.put("USERPROFILE", "{work}/home");
        env.put("DRISHTI_PORT", "{port}");
        env.put("DRISHTI_DELTA_ROOT", lake.resolve("delta").toString());
        env.put("DRISHTI_DEMO_ENABLED", "false");
        env.put("DRISHTI_OFFLINE", "true");
        env.put("DRISHTI_VAR_SYSTEM_BASKETS_SEED", "true");
        env.put("DRISHTI_BUSINESS_TODAY", SHARED_AS_OF);                           // the lake's last date
        env.put("DRISHTI_VAR_SCENARIO_WINDOW", "all");                             // the whole scenario set (509 in the test data)
        env.put("DRISHTI_VAR_HOT_DIR", "{work}/var-hot");
        env.put("DRISHTI_VAR_OFFICIAL_ROOT", "{work}/var-official");               // the official results in the server's own folder: the lake is read only
        env.put("LAKE_VAR_OFFICIAL_ROOT", "{work}/var-official");
        env.put("DRISHTI_CCR_EXPOSURE_OFFICIAL_ROOT", "{work}/ccr-official");
        env.put("LAKE_CCR_OFFICIAL_ROOT", "{work}/ccr-official");
        env.put("DRISHTI_MARKET_RISK_REQUEST_SECONDS", "300");
        env.put("DRISHTI_SIMM_PARAMETERS", "{work}/simm-parameters");
        // the role Homes the pair classes read (HomesSideBySideTest, ExposureHomesSideBySide): a caller of any role opens them (homes.roles is
        // the site's map of role to Homes, read at the start; it changes which Homes a person is offered, never a figure)
        env.put("DRISHTI_HOMES_ROLES_*", String.join(",", HOMES));
        if (!System.getProperty("sbs.blas", "").isBlank()) {
            env.put("DRISHTI_NATIVE_BLAS_MODE", System.getProperty("sbs.blas"));
        }
        env.putAll(profile.env());
        Map<String, Object> spec = new java.util.LinkedHashMap<>();
        spec.put("argv", List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx" + System.getProperty("sbs.shared.xmx", "1536m"),
                "-Djava.io.tmpdir={work}/jvm-tmp", "-Ddrishti.home={work}", "-Ddrishti.data.dir={work}/data", "-Ddrishti.modules.home={work}/modules",
                "-jar", execJar().toString()));
        spec.put("env", env);
        spec.put("dirs", List.of("jvm-tmp", "home", "config/connectors", "modules", "simm-parameters"));
        spec.put("links", links);
        spec.put("copies", copies);
        spec.put("log", "server.log");
        spec.put("health", List.of("/actuator/health/readiness", "/api/v1/risk/var/status"));
        // the official VaR records of the three golden dates are the profile's server-wide state, made once by the start before any test
        // asks (a capture is idempotent, so a test's own capture of these dates changes nothing): the engine reads var-history once per
        // session, so its first read must find all three; ready once the published records' reader (var-results, refresh 10 s) serves each
        List<String> setup = new ArrayList<>();
        List<String> ready = new ArrayList<>();
        for (String d : SharedDates.GOLDEN_DATES) {
            String day = SharedDates.TO_LAKE.get(d);
            setup.add("/api/v1/risk/var/official?asOf=" + day);
            ready.add("/api/v1/views/var-official/MGMT~BANK%40" + day + "%23v1?asOf=" + day);
        }
        spec.put("setup", setup);
        spec.put("ready", ready);
        spec.put("ready_seconds", 600);
        return spec;
    }

    /**
     * The dates of a lane server's handle: the tests ask for the committed test data's dates (the golden's 2026-09-28 to 2026-09-30); the
     * shared lake holds the same data moved by whole business days to end on {@link #SHARED_AS_OF}. A request's dates are moved to the lake's,
     * an answer's back, so the tests and their recorded files stay in the data's dates. Only these three dates are moved, and the fiscal
     * quarter that holds them (FY2026Q4, August to October with the default fiscal year-end 10-31, is FY2027Q1 on the lake: a period asked
     * by name must hold the moved dates). A date right after a percent escape ({@code %40} in a record id {@code <node>@<date>#v<n>}) is
     * moved too: the escape's last character is a digit, not the date's.
     */
    static final class SharedDates {

        /** The golden's dates, oldest first: the official records every lane server holds ({@link #spec}). */
        static final List<String> GOLDEN_DATES = List.of("2026-09-28", "2026-09-29", DATA_AS_OF);
        static final Map<String, String> TO_LAKE = Map.of("2026-09-28", "2026-11-04", "2026-09-29", "2026-11-05", DATA_AS_OF, SHARED_AS_OF,
                "FY2026Q4", "FY2027Q1");
        static final Map<String, String> TO_DATA = Map.of("2026-11-04", "2026-09-28", "2026-11-05", "2026-09-29", SHARED_AS_OF, DATA_AS_OF,
                "FY2027Q1", "FY2026Q4");
        private static final java.util.regex.Pattern DATE = java.util.regex.Pattern.compile(
                "(?:(?<=%[0-9A-Fa-f]{2})|(?<![0-9]))(?:2026-(?:09-2[89]|09-30|11-0[456])|FY2026Q4|FY2027Q1)(?![0-9])");

        String toLake(String s) {
            return move(s, TO_LAKE);
        }

        String toData(String s) {
            return move(s, TO_DATA);
        }

        private static String move(String s, Map<String, String> m) {
            return s == null ? null : DATE.matcher(s).replaceAll(r -> m.getOrDefault(r.group(), r.group()));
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
        return start(work, lake, today, overrides, authorization, riskAnswers, false);
    }

    /**
     * A lean start (the small-heap fault cases): the distribution {@link #LEAN} (config/distributions: the kernel and no module, every optional
     * feature off), none of the install's {@code .dmod} packages, no Risk engine JARs; what the test put in {@code modules} and {@code lib/engines}
     * itself is all there is.
     */
    static PackagedServer startLean(Path work, Path lake, String today, Map<String, String> overrides) throws IOException, InterruptedException {
        return start(work, lake, today, overrides, null, false, true);
    }

    /** The distribution of a lean start: written into the server's own {@code config/distributions} (beside links to the committed ones). */
    static final String LEAN = "lean";

    private static void leanDistribution(Path config) throws IOException {
        Path dir = Files.createDirectories(config.resolve("distributions"));
        try (Stream<Path> s = Files.list(REPO.resolve("config/distributions"))) {
            for (Path c : s.toList()) {
                Files.createSymbolicLink(dir.resolve(c.getFileName()), c);
            }
        }
        StringBuilder y = new StringBuilder("format: 1\ndistribution: drishti.lean\nversion: 1.0.0\nkernel: \">=2.9.11 <2.10\"\n"
                + "brand: { product: Drishti Lean, owner: test }\nmodules: []\nkernel-packs: []\nfeatures:\n");
        for (String f : List.of("bi", "calc", "layouts", "pivot", "reports", "collaboration", "var", "exposure", "frtb-sa", "simm", "governance", "ai", "mcp",
                "embed", "python", "data")) {
            y.append("  ").append(f).append(": off\n");
        }
        y.append("demo: { ships: false, enabled: false }\n");
        Files.writeString(dir.resolve("drishti." + LEAN + ".yaml"), y.toString());
    }

    private static PackagedServer start(Path work, Path lake, String today, Map<String, String> overrides, String authorization, boolean riskAnswers,
                                        boolean lean) throws IOException, InterruptedException {
        SharedDates dates = lake.toAbsolutePath().normalize().equals(SHARED) ? new SharedDates() : null;   // the shared lake: its dates
        Files.createDirectories(work);
        Path config = Files.createDirectories(work.resolve("config"));
        try (Stream<Path> s = Files.list(REPO.resolve("config"))) {
            for (Path c : s.toList()) {
                String n = c.getFileName().toString();
                if (!n.equals("connectors") && !n.equals("net") && !(lean && n.equals("distributions")) && !Files.exists(config.resolve(n), java.nio.file.LinkOption.NOFOLLOW_LINKS)) {   // a part the test made itself stays
                    Files.createSymbolicLink(config.resolve(n), c);                // each committed part linked; the site's own parts never
                }
            }
        }
        if (lean) {
            leanDistribution(config);
        }
        Path connectors = Files.createDirectories(config.resolve("connectors"));
        try (Stream<Path> s = Files.list(lake.resolve("connectors"))) {
            for (Path c : s.toList()) {
                Files.copy(c, connectors.resolve(c.getFileName()), StandardCopyOption.REPLACE_EXISTING);
            }
        }
        Path modules = Files.createDirectories(work.resolve("modules"));
        try (Stream<Path> s = lean ? Stream.<Path>empty() : Files.list(packages())) {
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
        if (lean) {
            env.put("DRISHTI_DISTRIBUTION", LEAN);
        }
        env.put("DRISHTI_DELTA_ROOT", lake.resolve("delta").toString());
        env.put("DRISHTI_DEMO_ENABLED", "false");
        env.put("DRISHTI_OFFLINE", "true");
        env.put("DRISHTI_VAR_SYSTEM_BASKETS_SEED", "true");
        env.put("DRISHTI_BUSINESS_TODAY", dates == null ? today : dates.toLake(today));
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
        AutoCloseable slot = ownSlot();                                 // one of the registry's three own-server slots, held until it stops
        PackagedServer server;
        try {
            server = new PackagedServer(work, pb.start(), port, dates);
        } catch (IOException | RuntimeException e) {
            closeQuietly(slot);
            throw e;
        }
        server.slot = slot;
        com.ash.drishti.testkit.LiveFailures.registerLog(work.resolve("server.log"));   // a failing test's live block carries its tail
        server.authorization = authorization;
        server.riskAnswers = riskAnswers;
        server.watchHeap();                                             // i9a heap A0: the evidence at the first squeeze line
        try {
            server.awaitReady(Duration.ofMinutes(Long.getLong("sbs.ready.minutes", 10L)));   // a test of a start that may hang says a shorter bound
        } catch (RuntimeException | InterruptedException e) {
            server.writeEvidence(server.evidence("the server did not become ready: " + e.getMessage()));
            server.close();
            throw e;
        }
        if (!lean) {
            try {
                ExpectedModules.check(work);                            // a refused module of the install fails the run, with its reason
            } catch (RuntimeException e) {
                server.close();
                throw e;
            }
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
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + (dates == null ? pathAndQuery : dates.toLake(pathAndQuery))));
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
            throw new IllegalStateException(r.statusCode() + " for " + pathAndQuery + ": " + text(r).substring(0, Math.min(300, text(r).length())));
        }
        return JSON.readTree(text(r));
    }

    /** One answer as JSON (as the server's own caller); an answer that is not 200 is an error naming the request. */
    JsonNode get(String pathAndQuery) throws IOException, InterruptedException {
        return get(pathAndQuery, authorization);
    }

    /** One POST of a JSON body; an answer that is not 200 is an error naming the request. */
    JsonNode post(String pathAndQuery, String json) throws IOException, InterruptedException {
        HttpResponse<String> r = http.send(request(pathAndQuery).timeout(Duration.ofMinutes(5))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body(json))).build(), HttpResponse.BodyHandlers.ofString());
        for (int i = 0; i < 600 && r.statusCode() == 503 && r.body().contains("DRS-1024"); i++) {   // an engine preparing the date: after Retry-After
            Thread.sleep(1_000L * r.headers().firstValue("Retry-After").map(Long::parseLong).orElse(2L));
            r = http.send(request(pathAndQuery).timeout(Duration.ofMinutes(5))
                    .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body(json))).build(), HttpResponse.BodyHandlers.ofString());
        }
        if (r.statusCode() != 200) {
            throw new IllegalStateException(r.statusCode() + " for POST " + pathAndQuery + ": " + text(r).substring(0, Math.min(300, text(r).length())));
        }
        return JSON.readTree(text(r));
    }

    /** One POST of a JSON body that creates something; an answer that is not 201 is an error naming the request. */
    JsonNode created(String pathAndQuery, String json) throws IOException, InterruptedException {
        HttpResponse<String> r = http.send(request(pathAndQuery).timeout(Duration.ofMinutes(5))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body(json))).build(), HttpResponse.BodyHandlers.ofString());
        for (int i = 0; i < 600 && r.statusCode() == 503 && r.body().contains("DRS-1024"); i++) {   // an engine preparing the date: after Retry-After
            Thread.sleep(1_000L * r.headers().firstValue("Retry-After").map(Long::parseLong).orElse(2L));
            r = http.send(request(pathAndQuery).timeout(Duration.ofMinutes(5))
                    .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body(json))).build(), HttpResponse.BodyHandlers.ofString());
        }
        if (r.statusCode() != 201) {
            throw new IllegalStateException(r.statusCode() + " for POST " + pathAndQuery + ": " + text(r).substring(0, Math.min(300, text(r).length())));
        }
        return JSON.readTree(text(r));
    }

    /** Any request: the status and the body as JSON (an empty object when the body is not JSON). */
    Answer send(String method, String pathAndQuery) throws IOException, InterruptedException {
        HttpResponse<String> r = http.send(request(pathAndQuery).timeout(Duration.ofMinutes(5))
                .method(method, HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
        JsonNode body;
        try {
            body = JSON.readTree(text(r).isBlank() ? "{}" : text(r));
        } catch (IOException e) {
            body = JSON.createObjectNode();
        }
        return new Answer(r.statusCode(), body, text(r));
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
        HttpResponse<String> r = http.send(b.method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body(json))).build(),
                HttpResponse.BodyHandlers.ofString());
        JsonNode body;
        try {
            body = JSON.readTree(text(r).isBlank() ? "{}" : text(r));
        } catch (IOException e) {
            body = JSON.createObjectNode();
        }
        return new Answer(r.statusCode(), body, text(r));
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

    /** A request's body in the lake's dates (a lane server), as given otherwise. */
    private String body(String json) {
        return dates == null ? json : dates.toLake(json);
    }

    /** An answer's text in the committed data's dates (a lane server), as given otherwise. */
    private String text(HttpResponse<String> r) {
        return dates == null ? r.body() : dates.toData(r.body());
    }

    /** A status, the body as JSON and as text. */
    record Answer(int status, JsonNode json, String text) {}

    @Override
    public void close() {
        if (process == null) {
            return;                                            // a lane server: the lane's, reaped by its watchdog once no attached process lives
        }
        process.destroy();                                     // this process only, by its handle
        try {
            if (!process.waitFor(60, java.util.concurrent.TimeUnit.SECONDS)) {
                process.destroyForcibly().waitFor();
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        } finally {
            closeQuietly(slot);
            slot = null;
        }
    }

    /** How many own servers the registry runs at once beside the profiles' (I9B_DRILL_DESIGN: three own slots, slot("own", 3), as Python counts them). */
    static final int OWN_SLOTS = 3;

    /**
     * One of the registry's {@value #OWN_SLOTS} own-server slots ({@code lane_servers.slot("own", 3)}: a record lock on
     * {@code <registry>/slots/own-<i>.lock}, the lock Python's {@code lockf} takes, so pytest workers and Java forks count together),
     * waited for while every one is held; closing it lets it go.
     */
    static AutoCloseable ownSlot() throws IOException, InterruptedException {
        Path slots = Files.createDirectories(laneDir().resolve("slots"));
        while (true) {
            for (int i = 0; i < OWN_SLOTS; i++) {
                java.nio.channels.FileChannel ch = java.nio.channels.FileChannel.open(slots.resolve("own-" + i + ".lock"),
                        java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE);
                java.nio.channels.FileLock lock;
                try {
                    lock = ch.tryLock();
                } catch (java.nio.channels.OverlappingFileLockException held) {   // this JVM holds it already
                    lock = null;
                }
                if (lock == null) {
                    ch.close();
                    continue;
                }
                java.nio.channels.FileLock l = lock;
                return () -> {
                    l.release();
                    ch.close();
                };
            }
            Thread.sleep(1000);                                    // every slot is held: polling until one is let go
        }
    }

    private static void closeQuietly(AutoCloseable c) {
        if (c != null) {
            try {
                c.close();
            } catch (Exception e) {
                System.out.println("own-server slot not let go: " + e);
            }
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
