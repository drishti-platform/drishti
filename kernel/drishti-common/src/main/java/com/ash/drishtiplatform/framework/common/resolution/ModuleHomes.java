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
package com.ash.drishtiplatform.framework.common.resolution;

import com.ash.drishtiplatform.tools.codec.Hashes;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

/**
 * The boot result as a plain value (KERNEL_AND_MODULES.md section 4.2): for each module the boot accepted, its id, version, the one folder
 * every reader takes its files from, its content hash and its origin. The module boot ({@code ModuleBoot}, in drishti-module-runtime)
 * fills it and publishes it once per process; the readers of this module and of the modules above it (the resolver, the registry, the lake
 * and compute layers, the packs) ask {@link #current()} and never list a modules folder or a cache themselves.
 *
 * <p><b>Content hash.</b> The SHA-256 of the module's hash list ({@code META-INF/DMOD.MF}: one {@code <sha-256>  <path>} line per entry,
 * sorted, no time). Two packages of the same files have the same content hash whatever their zip bytes, file times or build machine; the
 * hash of the {@code .dmod} file itself only names its cache folder and is not kept here. A source folder read under the development switch
 * (or in source mode, a checkout's module folders) has no hash list and no content hash: {@code null}, shown as {@code development}.
 *
 * <p><b>The live snapshot</b> (i9f MM05b, KERNEL_AND_MODULES.md sections 4.2 and 18.1). The value is immutable. The process holds ONE
 * {@link Snapshot}: these homes, the module runtime's parts of the same moment (the boot result, the module set) and a version that starts at
 * 1 and only grows, in one reference of the one {@link Holder} ({@link #HOLDER}). The start publishes the first snapshot through the holder's one
 * {@link Holder.Writer} (handed out once, to the module runtime's {@code ModuleSnapshots}); after it, only that writer replaces it, whole,
 * through {@link Holder.Writer#swap} under the holder's one lock. A reader takes {@link #snapshot()} (or {@link #current()}) once per call or request and uses that one value to its end; a reader that
 * keeps derived state keys it by {@link Snapshot#version()}. Listeners ({@link #listen}, kernel code only) hear each change after it, on the one
 * thread {@code module-snapshot}, in version order, never during the start.
 */
public final class ModuleHomes {

    /** The system property that carries a module's folder to a child process: {@code drishti.module.dir.<id>}. */
    public static final String DIR_PROPERTY = "drishti.module.dir.";

    /**
     * The setting that carries the whole value ({@link #toProperty()}) to every reader with a property lookup: the server's environment
     * (the launch puts it first), a child process ({@code -D}), a command line that booted. Absent: no package was booted, and the readers
     * have no module.
     */
    public static final String PROPERTY = "drishti.module.homes";

    /** {@code none} as the modules folder's setting: no module folder (a kernel-only server; the unit tests). */
    public static final String NONE = "none";

    /** The word {@link Home#identity()} and {@link #fingerprint()} use for a module without a content hash. */
    public static final String NO_CONTENT_HASH = "development";

    /** Where a module came from. */
    public enum Origin {
        /** A {@code .dmod} whose id and hash list are in {@code first-party.yaml}. */
        FIRST_PARTY("first-party"),
        /** Any other {@code .dmod}. */
        THIRD_PARTY("third-party"),
        /** A source folder read under the development switch or in source mode: no package, no hash list, not verified. */
        DEVELOPMENT("development (unverified)");

        private final String word;

        Origin(String word) {
            this.word = word;
        }

        /** The word Health and {@code module list} show. */
        public String word() {
            return word;
        }
    }

    /**
     * One module's home.
     *
     * @param id          the module's id
     * @param version     its version
     * @param dir         the folder every reader uses: the cache folder of its package, or its source folder (development)
     * @param contentHash the SHA-256 of its {@code META-INF/DMOD.MF}, lower-case hex; null for a development folder
     * @param origin      first-party, third-party or development
     */
    public record Home(String id, String version, Path dir, String contentHash, Origin origin) {

        /** Refuses a home without its id, version, folder or origin, and a content hash that is not 64 lower-case hex digits. */
        public Home {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(version, "version");
            Objects.requireNonNull(dir, "dir");
            Objects.requireNonNull(origin, "origin");
            if (contentHash != null && !contentHash.matches("[0-9a-f]{64}")) {
                throw new IllegalArgumentException(id + ": the content hash must be a SHA-256 in lower-case hex, not " + contentHash);
            }
            if (contentHash == null && origin != Origin.DEVELOPMENT) {
                throw new IllegalArgumentException(id + ": a packaged module (" + origin.word() + ") has a content hash");
            }
        }

        /** {@code <id> <version> <content hash>} ({@link #NO_CONTENT_HASH} without one): what two nodes compare. */
        public String identity() {
            return id + " " + version + " " + (contentHash == null ? NO_CONTENT_HASH : contentHash);
        }

        /** The first 16 hex digits of the content hash (for display), or null. */
        public String contentHash16() {
            return contentHash == null ? null : contentHash.substring(0, 16);
        }
    }

    /** The process's one holder of the module snapshot. */
    public static final Holder HOLDER = new Holder();

    private final Map<String, Home> homes;

    private ModuleHomes(Map<String, Home> homes) {
        this.homes = Collections.unmodifiableMap(homes);
    }

    /** The homes of these modules, keyed and ordered by id; refuses two homes of one id. */
    public static ModuleHomes of(Collection<Home> homes) {
        Map<String, Home> out = new TreeMap<>();
        for (Home h : homes) {
            if (out.putIfAbsent(h.id(), h) != null) {
                throw new IllegalArgumentException(h.id() + ": two homes (" + out.get(h.id()).dir() + ", " + h.dir() + ")");
            }
        }
        return new ModuleHomes(out);
    }

    /** No module. */
    public static ModuleHomes none() {
        return new ModuleHomes(new TreeMap<>());
    }

    /** The homes of this process's snapshot now (one volatile read); empty before the boot ran. Take it once per call. */
    public static Optional<ModuleHomes> current() {
        return HOLDER.snapshot().map(Snapshot::homes);
    }

    /** This process's snapshot now: the homes, the runtime's parts and the version, as one value; empty before the boot ran. */
    public static Optional<Snapshot> snapshot() {
        return HOLDER.snapshot();
    }

    /** The version of this process's snapshot now; 0 before the boot ran. */
    public static long version() {
        return HOLDER.version();
    }

    /**
     * Registers a listener of the changes after the start ({@link Holder#listen}); close the answer to stop listening. Kernel code only: a
     * caller whose class a module's class loader defined is refused.
     */
    public static AutoCloseable listen(String name, Listener listener) {
        return HOLDER.listen(name, listener);
    }

    /** id → home, ordered by id, unmodifiable. */
    public Map<String, Home> homes() {
        return homes;
    }

    /** The home of a module, if it booted. */
    public Optional<Home> home(String id) {
        return Optional.ofNullable(homes.get(id));
    }

    /** The folder of a module, if it booted. */
    public Optional<Path> dir(String id) {
        return home(id).map(Home::dir);
    }

    /**
     * The SHA-256 (lower-case hex) of the {@link Home#identity()} lines, one per module in id order, each ending in a newline: equal on two
     * processes exactly when they booted the same modules at the same versions with the same content.
     */
    public String fingerprint() {
        StringBuilder b = new StringBuilder();
        homes.values().forEach(h -> b.append(h.identity()).append('\n'));
        return Hashes.sha256Hex(b.toString());
    }

    /**
     * The value as one setting ({@link #PROPERTY}): one entry per module in id order, separated by {@code ,}; each entry
     * {@code <id>:<version>:<content hash or development>:<origin>:<folder>} with the folder URL-encoded (UTF-8), so no character of a path
     * can break it. {@link #fromProperty} reads it back to an equal value.
     */
    public String toProperty() {
        StringBuilder b = new StringBuilder();
        for (Home h : homes.values()) {
            if (!b.isEmpty()) {
                b.append(',');
            }
            b.append(h.id()).append(':').append(h.version()).append(':').append(h.contentHash() == null ? NO_CONTENT_HASH : h.contentHash())
                    .append(':').append(h.origin().name()).append(':')
                    .append(java.net.URLEncoder.encode(h.dir().toAbsolutePath().normalize().toString(), StandardCharsets.UTF_8));
        }
        return b.toString();
    }

    /** The value {@link #toProperty()} wrote; an empty text is no module. A malformed entry throws, naming it. */
    public static ModuleHomes fromProperty(String text) {
        List<Home> out = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return none();
        }
        for (String entry : text.strip().split(",")) {
            String[] f = entry.split(":", 5);
            if (f.length != 5) {
                throw new IllegalArgumentException(PROPERTY + ": '" + entry + "' is not <id>:<version>:<hash>:<origin>:<folder>");
            }
            out.add(new Home(f[0], f[1], Path.of(java.net.URLDecoder.decode(f[4], StandardCharsets.UTF_8)),
                    NO_CONTENT_HASH.equals(f[2]) ? null : f[2], Origin.valueOf(f[3])));
        }
        return of(out);
    }

    /**
     * The modules every reader with a property lookup takes: the published value ({@link #PROPERTY}: the module boot ran on packages),
     * else none.
     */
    public static ModuleHomes resolve(java.util.function.Function<String, String> property) {
        return of(property).orElseGet(ModuleHomes::none);
    }

    /** The value a property lookup carries ({@link #PROPERTY}), if any: what the launch or the parent process published. */
    public static Optional<ModuleHomes> of(java.util.function.Function<String, String> property) {
        String v = property.apply(PROPERTY);
        return v == null ? Optional.empty() : Optional.of(fromProperty(v));
    }

    /**
     * The module source folders of a folder ({@code <folder>/<name>/} holding a {@code module.yaml}), sorted, absolute: the one listing of
     * source folders, for source mode ({@link #source}, {@code ModuleBoot.source}) and the development switch.
     */
    public static List<Path> folders(Path folder) {
        if (folder == null || !java.nio.file.Files.isDirectory(folder)) {
            return List.of();
        }
        try (java.util.stream.Stream<Path> s = java.nio.file.Files.list(folder)) {
            return s.filter(p -> java.nio.file.Files.isRegularFile(p.resolve(MANIFEST))).map(p -> p.toAbsolutePath().normalize()).sorted().toList();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(folder + " cannot be listed: " + e.getMessage(), e);
        }
    }

    /** A module's manifest file. */
    public static final String MANIFEST = "module.yaml";

    /** The folder of a checkout that holds its module source folders. */
    public static final String SOURCE_MODULES = "modules";

    /**
     * Source mode (KERNEL_AND_MODULES.md section 4.2.1, the i7a decision on {@code --root}): every module folder of a checkout,
     * {@code <checkout>/modules/<name>/}, read where it lies: origin development, no content hash, nothing unpacked. What the command-line
     * tools and the tests of the shipped files mean ({@code resolve --json --root}); its id and version are its {@code module.yaml}'s
     * (the id lower case; the folder's name without one; {@code 0.0.0} without a version). Two folders of one id: the first is kept.
     */
    public static ModuleHomes source(Path checkout) {
        Map<String, Home> out = new TreeMap<>();
        for (Path dir : folders(checkout.toAbsolutePath().normalize().resolve(SOURCE_MODULES))) {
            Home h = development(dir);
            out.putIfAbsent(h.id(), h);
        }
        return new ModuleHomes(out);
    }

    /** A source folder's home (origin development): the id and version of its {@code module.yaml}. */
    public static Home development(Path dir) {
        Map<?, ?> m;
        try {
            Object v = YAML.readValue(java.nio.file.Files.readAllBytes(dir.resolve(MANIFEST)), Object.class);
            m = v instanceof Map<?, ?> x ? x : Map.of();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(dir.resolve(MANIFEST) + " cannot be read: " + e.getMessage(), e);
        }
        Object id = m.get("id");
        String name = id == null || String.valueOf(id).isBlank() ? String.valueOf(dir.getFileName()) : String.valueOf(id);
        Object version = m.get("version");
        return new Home(name.strip().toLowerCase(java.util.Locale.ROOT), version == null ? "0.0.0" : String.valueOf(version).strip(),
                dir.toAbsolutePath().normalize(), null, Origin.DEVELOPMENT);
    }

    private static final com.fasterxml.jackson.databind.ObjectMapper YAML =
            new com.fasterxml.jackson.databind.ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory());

    /** {@code drishti.module.dir.<id>} → the module's absolute folder, in id order: what a child process is given. */
    public Map<String, String> dirProperties() {
        Map<String, String> out = new LinkedHashMap<>();
        homes.values().forEach(h -> out.put(DIR_PROPERTY + h.id(), h.dir().toAbsolutePath().normalize().toString()));
        return out;
    }

    /** Two values are equal when they hold the same modules (ids, versions, folders, content hashes and origins). */
    @Override
    public boolean equals(Object o) {
        return o instanceof ModuleHomes other && homes.equals(other.homes);
    }

    /** A hash of the same modules {@link #equals} compares. */
    @Override
    public int hashCode() {
        return homes.hashCode();
    }

    /** The modules, one id and version after the other, for a log line. */
    @Override
    public String toString() {
        return "ModuleHomes" + homes.keySet();
    }

    // ---- the live snapshot (i9f MM05b) -------------------------------------------------------------------------------------------------

    /**
     * The installed modules of this process at one moment, as ONE value: the homes, the module runtime's parts of the same moment (its boot
     * result, its module set: types this module does not know, reached by {@link #part}) and the version. Immutable; replaced whole.
     */
    public static final class Snapshot {

        private final ModuleHomes homes;
        private final long version;
        private final Map<Class<?>, Object> parts;
        private final Map<String, String> properties;

        /** A snapshot of these homes and parts (one per type; nulls are left out) at this version. */
        public Snapshot(ModuleHomes homes, long version, Object... parts) {
            this.homes = Objects.requireNonNull(homes, "homes");
            this.version = version;
            Map<Class<?>, Object> p = new LinkedHashMap<>();
            for (Object part : parts == null ? new Object[0] : parts) {
                if (part != null && p.put(part.getClass(), part) != null) {
                    throw new IllegalArgumentException("two parts of one type in a module snapshot: " + part.getClass().getName());
                }
            }
            this.parts = Collections.unmodifiableMap(p);
            Map<String, String> props = new LinkedHashMap<>(homes.dirProperties());
            props.put(PROPERTY, homes.toProperty());
            this.properties = Collections.unmodifiableMap(props);
        }

        /** The homes of the installed modules. */
        public ModuleHomes homes() {
            return homes;
        }

        /** The version: 1 for the first start of the process, one more for each publish or swap; never goes back. */
        public long version() {
            return version;
        }

        /** The runtime's part of this type (its boot result, its module set), if the writer gave one. */
        public <T> Optional<T> part(Class<T> type) {
            return Optional.ofNullable(type.cast(parts.get(type)));
        }

        /** Every part, in the order given (a writer builds the next snapshot from them). */
        public java.util.Collection<Object> parts() {
            return parts.values();
        }

        /**
         * The settings this snapshot carries ({@link #PROPERTY} and {@code drishti.module.dir.<id>}), for the live property source and the
         * system properties of child processes; unmodifiable.
         */
        public Map<String, String> properties() {
            return properties;
        }

        /** The snapshot's version and the ids of its modules, for a log line. */
        @Override
        public String toString() {
            return "ModuleHomes.Snapshot v" + version + " " + homes.homes().keySet();
        }
    }

    /** Hears a change of the module snapshot, after it (never during the start). */
    @FunctionalInterface
    public interface Listener {

        /**
         * The snapshot was replaced: {@code before} by {@code after}. Called on the thread {@code module-snapshot}, in version order; may read,
         * never publish or swap. {@code after} is null only when a test's restore emptied the holder.
         */
        void onModulesChanged(Snapshot before, Snapshot after);
    }

    /** A swap that lost: the holder had moved past the version the writer started from. */
    public static final class SwapRefused extends IllegalStateException {

        private final long expected;
        private final long lostTo;

        SwapRefused(long expected, long lostTo, String why) {
            super(why);
            this.expected = expected;
            this.lostTo = lostTo;
        }

        /** The version the writer built its next snapshot over. */
        public long expected() {
            return expected;
        }

        /** The version the holder had (the one this swap lost to). */
        public long lostTo() {
            return lostTo;
        }
    }

    /**
     * A change that was made (a swap, a publish, a test's restore).
     *
     * @param before   the snapshot replaced (null: the holder was empty)
     * @param after    the snapshot now held (null: a test's restore emptied the holder)
     * @param notified completes when every listener has heard this change, with the names of the listeners that failed on it (empty: all
     *                 heard it); complete at once when nobody is told (the first publish)
     */
    public record Swapped(Snapshot before, Snapshot after, java.util.concurrent.CompletableFuture<List<String>> notified) {
    }

    /**
     * The one holder (one per process: {@link #HOLDER}; a test makes its own). One reference holds the snapshot; one lock serialises the
     * writers; the version only grows, whatever is published or restored. Reading is open to every caller; writing goes through the one
     * {@link Writer}, handed out once ({@link #writer()}: the module runtime takes the process's at its first use, before any module is
     * loaded); listening is the kernel's only. A change is built outside the lock; under it the version is compared, the reference set and
     * the notification queued, so the listeners hear the changes in version order; they run after the lock, on the one thread
     * {@code module-snapshot} (made when a change needs it, gone after a minute idle: nothing runs while nothing changes), in registration
     * order, each guarded: a listener that fails (a runtime exception or a linkage error) is logged and named in {@link Swapped#notified}, the
     * others still hear; an error of the JVM ends the notification and completes {@link Swapped#notified} exceptionally.
     */
    public static final class Holder {

        private static final System.Logger LOG = System.getLogger(Holder.class.getName());
        private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);

        /** The name of the listeners' thread. */
        public static final String THREAD = "module-snapshot";

        private final java.util.concurrent.atomic.AtomicReference<Snapshot> current = new java.util.concurrent.atomic.AtomicReference<>();
        private final Object writerLock = new Object();
        private long highest;                                           // the highest version ever held; under writerLock
        private final java.util.concurrent.atomic.AtomicBoolean handedOut = new java.util.concurrent.atomic.AtomicBoolean();
        private final java.util.concurrent.CopyOnWriteArrayList<Named> listeners = new java.util.concurrent.CopyOnWriteArrayList<>();
        private final ThreadLocal<Boolean> notifying = ThreadLocal.withInitial(() -> false);
        private final java.util.concurrent.ThreadPoolExecutor notifier;

        private record Named(String name, Listener listener) {
        }

        /** A holder with no snapshot. */
        public Holder() {
            notifier = new java.util.concurrent.ThreadPoolExecutor(0, 1, 60, java.util.concurrent.TimeUnit.SECONDS,
                    new java.util.concurrent.LinkedBlockingQueue<>(), r -> {
                        Thread t = new Thread(r, THREAD);
                        t.setDaemon(true);
                        return t;
                    });
        }

        /** The snapshot now (one volatile read); empty before the first publish. */
        public Optional<Snapshot> snapshot() {
            return Optional.ofNullable(current.get());
        }

        /** The version now; 0 before the first publish (and after a test's restore emptied the holder). */
        public long version() {
            Snapshot s = current.get();
            return s == null ? 0 : s.version();
        }

        /** True while the calling thread holds the writer's lock (a test's check that no listener runs under it). */
        public boolean writing() {
            return Thread.holdsLock(writerLock);
        }

        /**
         * The holder's one writer, handed out once: the second call is refused. The process's ({@link #HOLDER}) goes to the module runtime's
         * {@code ModuleSnapshots} at its first use, before any module class loader exists.
         */
        public Writer writer() {
            if (!handedOut.compareAndSet(false, true)) {
                throw new IllegalStateException("the writer of this module snapshot holder was handed out already (to the module runtime): "
                        + "change the module set through the kernel's module set service");
            }
            return new Writer();
        }

        /** The one writer of a holder ({@link Holder#writer()}). */
        public final class Writer {

            private Writer() {
            }

            /** The holder written. */
            public Holder holder() {
                return Holder.this;
            }

            /**
             * A publish: a snapshot of these homes and parts at the next version. The first one (the start) tells nobody; one over a snapshot
             * already held (a second start in one JVM, a test) tells the listeners like a swap.
             */
            public Swapped publish(ModuleHomes homes, Object... parts) {
                refuseModuleCode();                                      // fix U6: a module's code never publishes, swaps or restores
                refuseFromListener();
                Snapshot next;
                Snapshot before;
                java.util.concurrent.CompletableFuture<List<String>> told;
                synchronized (writerLock) {
                    before = current.get();
                    next = new Snapshot(homes, highest + 1, parts);
                    set(next);
                    told = before == null ? java.util.concurrent.CompletableFuture.completedFuture(List.of()) : queue(before, next);
                }
                return new Swapped(before, next, told);
            }

            /**
             * Replaces the snapshot whole when the holder is still at {@code expectedVersion}: the next one (these homes and parts, version
             * {@code expectedVersion + 1}) is built before the lock is taken; under it the version is compared, the reference set and the
             * listeners' notification queued (so they hear the swaps in version order); they run after it. Throws {@link SwapRefused} with
             * the version it lost to when another writer was first (nothing is merged), and when called from a listener.
             */
            public Swapped swap(long expectedVersion, ModuleHomes homes, Object... parts) {
                refuseModuleCode();
                refuseFromListener();
                Snapshot next = new Snapshot(homes, expectedVersion + 1, parts);
                Snapshot before;
                java.util.concurrent.CompletableFuture<List<String>> told;
                synchronized (writerLock) {
                    before = current.get();
                    long now = before == null ? 0 : before.version();
                    if (now != expectedVersion || before == null) {
                        throw new SwapRefused(expectedVersion, now, "the module snapshot moved: this swap was built over version " + expectedVersion
                                + " and the holder is at " + now + "; read the snapshot again and rebuild the change");
                    }
                    set(next);
                    told = queue(before, next);
                }
                return new Swapped(before, next, told);
            }

            /**
             * A test's restore: the holder holds {@code saved}'s homes and parts again (at a new version: versions never go back), or, for
             * null, nothing; the listeners hear it, so every cached reader follows. Never a production path.
             */
            public Swapped restore(Snapshot saved) {
                refuseModuleCode();
                if (saved != null) {
                    return publish(saved.homes(), saved.parts().toArray());
                }
                refuseFromListener();
                Snapshot before;
                java.util.concurrent.CompletableFuture<List<String>> told;
                synchronized (writerLock) {
                    before = current.getAndSet(null);
                    told = before == null ? java.util.concurrent.CompletableFuture.completedFuture(List.of()) : queue(before, null);
                }
                return new Swapped(before, null, told);
            }
        }

        /**
         * Runs the named listeners again over the snapshot held now (i9f MM06 fix D4: a reader that failed or was late at a swap follows
         * without another change), on the notification thread after any change queued before; {@code told} names those that failed again.
         * A name no listener has is ignored.
         */
        public java.util.concurrent.CompletableFuture<List<String>> retell(java.util.Collection<String> names) {
            refuseModuleCode();
            refuseFromListener();
            java.util.Set<String> wanted = new java.util.HashSet<>(names);
            java.util.concurrent.CompletableFuture<List<String>> told = new java.util.concurrent.CompletableFuture<>();
            synchronized (writerLock) {   // pinning-ok: notifier.execute only queues (unbounded queue, never blocks)
                Snapshot now = current.get();
                notifier.execute(() -> tell(now, now, told, n -> wanted.contains(n.name())));
            }
            return told;
        }

        private void set(Snapshot next) {                                // under writerLock
            current.set(next);
            highest = next.version();
        }

        private java.util.concurrent.CompletableFuture<List<String>> queue(Snapshot before, Snapshot after) {   // under writerLock
            java.util.concurrent.CompletableFuture<List<String>> told = new java.util.concurrent.CompletableFuture<>();
            notifier.execute(() -> tell(before, after, told, n -> true));    // the queue is unbounded: never blocks; one thread, FIFO
            return told;
        }

        private void refuseFromListener() {
            if (notifying.get()) {
                long now = version();
                throw new SwapRefused(now, now, "a module snapshot listener may read the snapshot, never publish or swap it");
            }
        }

        /**
         * Tells every listener of one change. A listener's {@link RuntimeException} or {@link LinkageError} (a class of a module unloaded
         * under it, MM06) is its own: logged, named in {@code told}, and the next listener still hears. Any other error (the JVM's own:
         * out of memory, a stack overflow) is not caught (MK-G11: errors are caught only by the module call guard): it ends this
         * notification and {@code told} completes exceptionally with it, never as a success.
         */
        private void tell(Snapshot before, Snapshot after, java.util.concurrent.CompletableFuture<List<String>> told,
                java.util.function.Predicate<Named> which) {
            List<String> failed = new ArrayList<>();
            notifying.set(true);
            boolean done = false;
            try {
                for (Named n : listeners) {
                    if (!which.test(n)) {
                        continue;
                    }
                    try {
                        n.listener().onModulesChanged(before, after);
                    } catch (RuntimeException | LinkageError e) {            // a listener's fault is its own: logged, named, the others still hear
                        failed.add(n.name());
                        LOG.log(System.Logger.Level.WARNING, "module snapshot listener " + n.name() + " failed on v"
                                + (after == null ? "(emptied)" : after.version()) + ": " + e, e);
                    }
                }
                done = true;
            } finally {
                notifying.set(false);
                if (done) {
                    told.complete(List.copyOf(failed));
                } else {
                    told.completeExceptionally(new IllegalStateException("the module snapshot listeners stopped on v"
                            + (after == null ? "(emptied)" : after.version()) + " by an error of the JVM; failed before it: " + failed));
                }
            }
        }

        /**
         * Registers a listener, heard after each later change in version order, then registration order; close the answer to remove it.
         * Kernel code only: a caller whose class a module's class loader defined is refused (module code never runs on {@code module-snapshot}).
         */
        public AutoCloseable listen(String name, Listener listener) {
            refuseModuleCaller();
            Named n = new Named(Objects.requireNonNull(name, "name"), Objects.requireNonNull(listener, "listener"));
            listeners.add(n);
            return () -> listeners.remove(n);
        }

        /** The names of the listeners, in order (Health, a test). */
        public List<String> listeners() {
            return listeners.stream().map(Named::name).toList();
        }

        private static void refuseModuleCaller() {
            Class<?> caller = WALKER.walk(s -> s.map(StackWalker.StackFrame::getDeclaringClass)
                    .filter(c -> c.getNestHost() != ModuleHomes.class).findFirst()).orElse(null);
            if (caller != null && !kernelSide(caller.getClassLoader())) {
                throw new IllegalStateException("only the kernel listens to or changes the module snapshot, not " + caller.getName() + " (class loader "
                        + caller.getClassLoader() + "): a module hears module changes through the kernel API's events");
            }
        }

        /**
         * A change of the snapshot (publish, swap, restore, retell) is refused when any frame of the calling thread is a module's class (fix
         * U6): a module may reach the kernel's writer through a kernel class (the runtime's {@code ModuleSnapshots}), so the first caller
         * alone is not enough.
         */
        private static void refuseModuleCode() {
            Class<?> from = WALKER.walk(s -> s.map(StackWalker.StackFrame::getDeclaringClass).filter(c -> !kernelSide(c.getClassLoader()))
                    .findFirst()).orElse(null);
            if (from != null) {
                throw new IllegalStateException("only the kernel listens to or changes the module snapshot, not " + from.getName() + " (class loader "
                        + from.getClassLoader() + "): a module changes the module set through Admin, never by itself");
            }
        }

        /** True for the kernel's class loader and its ancestors (a module's loader is never one of them). */
        static boolean kernelSide(ClassLoader loader) {
            if (loader == null) {
                return true;
            }
            for (ClassLoader k = ModuleHomes.class.getClassLoader(); k != null; k = k.getParent()) {
                if (k == loader) {
                    return true;
                }
            }
            return false;
        }
    }
}
