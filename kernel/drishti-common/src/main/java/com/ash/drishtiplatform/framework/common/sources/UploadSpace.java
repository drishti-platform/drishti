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
package com.ash.drishtiplatform.framework.common.sources;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.tools.codec.Hashes;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BiPredicate;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The upload space: one folder of files per person under {@code <data>/personal/<person>/files/}, the special source root {@code personal}
 * (docs/admin/ADMIN_GUIDE.md, "Upload space"). It is the ONE way a file reaches a person's own tables: streamed to disk (never held in
 * memory), refused in words past {@code max-file} or the person's {@code max-user} quota, named by a guarded single name, its type sniffed
 * from the first bytes, and read back only by its owner through {@link SourceRoots} and {@link PathGuard} like any other root.
 * Retention: a file no table uses for {@code unusedDays} gets a notice (a date of deletion {@code graceDays} later, in words in
 * {@link Upload#notice()}); a file used since the notice keeps living; otherwise {@link #sweep} deletes it after the grace. Metadata sits
 * beside the files ({@code meta/<name>.properties}), so every node that shares the data folder sees the same state.
 */
public final class UploadSpace {

    /** The root's name, the reserved one. */
    public static final String ROOT = SourceRoots.RESERVED_NAME;

    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{N} ._()\\-]{0,118}\\.(csv|tsv|json|jsonl|ndjson|parquet)(\\.gz)?", Pattern.CASE_INSENSITIVE);
    private static final int SNIFF = 8192;

    /** The limits in bytes and days; 0 is no limit (days: retention off). */
    public record Limits(long maxFileBytes, long maxUserBytes, int unusedDays, int graceDays) {
        public static final Limits NONE = new Limits(0, 0, 0, 0);
    }

    /**
     * One uploaded file as its owner sees it.
     *
     * @param deleteOn the day the file will be deleted if it stays unused, or null when it has no notice
     * @param notice   the words to the owner when it has a notice, else empty
     */
    public record Upload(String name, long bytes, Instant uploaded, Instant used, Instant deleteOn, String notice) {}

    /** What a sweep did, as {@code person/name}. */
    public record Sweep(List<String> marked, List<String> deleted, List<String> kept) {}

    private final Path base;
    private final Limits limits;
    private final Clock clock;
    private final ConcurrentHashMap<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    public UploadSpace(Path base, Limits limits, Clock clock) {
        this.base = base.toAbsolutePath().normalize();
        this.limits = limits;
        this.clock = clock;
    }

    public Limits limits() {
        return limits;
    }

    /** The folder every person's space sits in. */
    public Path base() {
        return base;
    }

    /**
     * Drishti's own folder of BI files an administrator uploads in Admin (the artifact files, {@code bi/} and {@code tables/}; never the
     * operator's folders): {@code drishti.admin.bi-uploads-dir}, else {@code <data>/admin/bi-uploads}. It is named here, with the people's upload
     * space, so every folder Drishti keeps for uploads has one home.
     */
    public static String adminDir(String dataDir, String configured) {
        return configured != null && !configured.isBlank() ? configured : dataDir + "/admin/bi-uploads";
    }

    // ---- where -----------------------------------------------------------------------------------------------------------

    /** A folder name for a person: the user name made safe plus a hash of it, so two names never share a folder. */
    static String id(String user) {
        if (user == null || user.isBlank()) {
            throw new DrishtiException(ErrorCode.UNAUTHENTICATED, "sign in to use your upload space");
        }
        String safe = user.replaceAll("[^A-Za-z0-9_-]", "_");
        if (safe.length() > 40) {
            safe = safe.substring(0, 40);
        }
        byte[] h = Hashes.of(Hashes.SHA_256, user);
        return safe + "-" + HexFormat.of().formatHex(h, 0, 4);
    }

    private Path home(String user) {
        return base.resolve(id(user));
    }

    /** The folder of the person's files (not created). */
    public Path folder(String user) {
        return home(user).resolve("files");
    }

    /** The folder of the person's files, created. */
    public Path folderCreated(String user) {
        Path f = folder(user);
        try {
            Files.createDirectories(f);
            Files.createDirectories(home(user).resolve("meta"));
            Path owner = home(user).resolve("owner.txt");
            if (!Files.exists(owner)) {
                Files.writeString(owner, user, StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "your upload space cannot be opened: " + e.getClass().getSimpleName());
        }
        return f;
    }

    /** The name rule: one plain name, a table file (Parquet, CSV, TSV, JSON, JSON Lines, each optionally .gz), no path, no look-alike of one. */
    public static String checkName(String name) {
        if (name == null || name.isBlank()) {
            throw bad("the file has no name");
        }
        String lexical = PathGuard.lexical(name);
        if (lexical != null) {
            throw bad("the file name '" + show(name) + "': " + lexical);
        }
        if (name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || !Normalizer.normalize(name, Normalizer.Form.NFKC).equals(name)) {
            throw bad("the file name '" + show(name) + "' is a plain name: no folder, no '/' and no look-alike characters");
        }
        if (name.startsWith(".") || name.startsWith("_") || !NAME.matcher(name).matches()) {
            throw bad("the file name '" + show(name) + "' must be letters, digits, spaces and . _ ( ) - (up to 120), starting with a letter or digit, and end in "
                    + ".parquet, .csv, .tsv, .json, .jsonl or .ndjson (each optionally .gz)");
        }
        return name;
    }

    private static String show(String s) {
        String t = s.replaceAll("[\\p{Cntrl}]", "?");
        return t.length() > 60 ? t.substring(0, 60) + "..." : t;
    }

    // ---- store, list, delete ---------------------------------------------------------------------------------------------

    /**
     * Streams {@code in} into the person's space as {@code name}. The stream is read once and never held: it goes to a hidden part file, is
     * counted as it goes, and is refused (and the part removed) past the file limit or when it would take the person over the quota; the first
     * bytes are checked against the name's type; the part is then moved into place. A name already in the space is refused (delete it first).
     */
    public Upload store(String user, String name, InputStream in) {
        checkName(name);
        Path dir = folderCreated(user);
        Path part = dir.resolve(".part-" + UUID.randomUUID());
        long n = 0;
        try {
            long room = limits.maxUserBytes() > 0 ? limits.maxUserBytes() - used(user) : Long.MAX_VALUE;
            n = stream(in, part, (b, len) -> sniff(name, b, len), null, total -> {
                if (limits.maxFileBytes() > 0 && total > limits.maxFileBytes()) {
                    throw new DrishtiException(ErrorCode.PAYLOAD_TOO_LARGE, "'" + show(name) + "' is larger than the limit of " + mb(limits.maxFileBytes())
                            + " MB for one file; split it or load only the columns and rows you need");
                }
                if (total > room) {
                    throw tooMuch(user, name);
                }
            });
            if (n == 0) {
                throw bad("'" + show(name) + "' is empty");
            }
            ReentrantLock lock = lockOf(user);
            lock.lock();
            try {
                if (limits.maxUserBytes() > 0 && used(user) + n > limits.maxUserBytes()) {
                    throw tooMuch(user, name);
                }
                Path target = dir.resolve(name);
                if (Files.exists(target, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                    throw new DrishtiException(ErrorCode.PROPOSAL_CONFLICT, "'" + show(name) + "' is in your upload space already: delete it first, or give the file another name");
                }
                Files.move(part, target, StandardCopyOption.ATOMIC_MOVE);
                Instant now = clock.instant();
                writeMeta(user, name, now, now, null);
            } finally {
                lock.unlock();
            }
        } catch (IOException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the upload could not be written: " + e.getClass().getSimpleName());
        } finally {
            try {
                Files.deleteIfExists(part);
            } catch (IOException ignored) {
                // a leftover part file is removed by the next sweep
            }
        }
        return get(user, name);
    }

    /** What the first bytes of a stream are checked with (they are refused by throwing). */
    @FunctionalInterface
    public interface FirstBytes {
        void check(byte[] bytes, int length);
    }

    /** The running total of a stream, checked after each read (refused by throwing): the size is checked while reading, never after. */
    @FunctionalInterface
    public interface Total {
        void check(long bytes);
    }

    /**
     * THE one way Drishti writes uploaded bytes (the personal space and the contract uploads alike, KG-2 fix 7): {@code in} is read once in
     * 64 KB pieces into {@code part} (created new; never held whole in memory), the first piece handed to {@code first} (the content sniff),
     * every piece to {@code digest} when given, and the running total to {@code total} before the piece is written. Answers the bytes written;
     * a refusal leaves {@code part} for the caller to delete.
     */
    public static long stream(InputStream in, Path part, FirstBytes first, java.security.MessageDigest digest, Total total) throws IOException {
        long n = 0;
        try (OutputStream out = Files.newOutputStream(part, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            byte[] buf = new byte[64 * 1024];
            int r;
            boolean firstPiece = true;
            while ((r = in.readNBytes(buf, 0, buf.length)) > 0) {
                if (firstPiece) {
                    first.check(buf, r);
                    firstPiece = false;
                }
                n += r;
                total.check(n);
                if (digest != null) {
                    digest.update(buf, 0, r);
                }
                out.write(buf, 0, r);
            }
        }
        return n;
    }

    private DrishtiException tooMuch(String user, String name) {
        return new DrishtiException(ErrorCode.PAYLOAD_TOO_LARGE, "'" + show(name) + "' does not fit in your upload space: it holds " + mb(used(user)) + " MB of "
                + mb(limits.maxUserBytes()) + " MB. Delete files you no longer use, or ask an administrator to raise drishti.sources.max-user-mb");
    }

    private static long mb(long bytes) {
        return bytes / 1_048_576L;
    }

    /** The type of a file from its first bytes, not its extension. */
    static void sniff(String name, byte[] b, int n) {
        String low = name.toLowerCase(Locale.ROOT);
        boolean gz = low.endsWith(".gz");
        if (gz) {
            if (n < 2 || (b[0] & 0xff) != 0x1f || (b[1] & 0xff) != 0x8b) {
                throw bad("'" + show(name) + "' says it is gzip, but its content is not");
            }
            return;
        }
        if (low.endsWith(".parquet")) {
            if (n < 4 || b[0] != 'P' || b[1] != 'A' || b[2] != 'R' || b[3] != '1') {
                throw bad("'" + show(name) + "' says it is Parquet, but its content is not");
            }
            return;
        }
        if (n >= 2 && ((b[0] == 'M' && b[1] == 'Z') || (b[0] == 'P' && b[1] == 'K') || (n >= 4 && b[0] == 0x7f && b[1] == 'E' && b[2] == 'L' && b[3] == 'F'))) {
            throw bad("'" + show(name) + "' says it is text, but its content is a program or an archive");
        }
        for (int i = 0; i < Math.min(n, SNIFF); i++) {
            if (b[i] == 0) {
                throw bad("'" + show(name) + "' says it is text, but its content is binary");
            }
        }
    }

    /** The files of a person, by name. */
    public List<Upload> list(String user) {
        Path dir = folder(user);
        List<Upload> out = new ArrayList<>();
        if (Files.isDirectory(dir)) {
            try (Stream<Path> s = Files.list(dir)) {
                s.filter(p -> Files.isRegularFile(p, java.nio.file.LinkOption.NOFOLLOW_LINKS) && !p.getFileName().toString().startsWith("."))
                        .sorted().forEach(p -> out.add(describe(user, p)));
            } catch (IOException e) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "your upload space cannot be listed");
            }
        }
        out.sort(Comparator.comparing(Upload::name));
        return out;
    }

    /** One file of the person, or a refusal in words. */
    public Upload get(String user, String name) {
        checkName(name);
        Path p = folder(user).resolve(name);
        if (!Files.isRegularFile(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no file '" + show(name) + "' in your upload space");
        }
        return describe(user, p);
    }

    /** Bytes the person's space holds. */
    public long used(String user) {
        long sum = 0;
        for (Upload u : list(user)) {
            sum += u.bytes();
        }
        return sum;
    }

    /** Removes a file and its metadata. Only the owner's space is ever reached: the user is part of the path. */
    public void delete(String user, String name) {
        checkName(name);
        ReentrantLock lock = lockOf(user);
        lock.lock();
        try {
            Path p = folder(user).resolve(name);
            if (!Files.isRegularFile(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no file '" + show(name) + "' in your upload space");
            }
            try {
                Files.delete(p);
                Files.deleteIfExists(meta(user, name));
            } catch (IOException e) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + show(name) + "' could not be deleted: " + e.getClass().getSimpleName());
            }
        } finally {
            lock.unlock();
        }
    }

    /** One lock for each person: file work under it blocks, so it is a lock and never a synchronized block (virtual threads). */
    private ReentrantLock lockOf(String user) {
        return locks.computeIfAbsent(id(user), k -> new ReentrantLock());
    }

    // ---- retention -------------------------------------------------------------------------------------------------------

    /**
     * One retention pass (run daily and on demand). {@code inUse(person, name)} says a table uses the file: it is then used today, and any
     * notice goes. An unused file whose last use (or upload) is {@code unusedDays} old gets a notice; a file with a notice and {@code graceDays}
     * passed, and no use since, is deleted. With {@code unusedDays} 0 nothing is marked or deleted (stray part files are still removed).
     */
    public Sweep sweep(BiPredicate<String, String> inUse) {
        List<String> marked = new ArrayList<>();
        List<String> deleted = new ArrayList<>();
        List<String> kept = new ArrayList<>();
        Instant now = clock.instant();
        if (!Files.isDirectory(base)) {
            return new Sweep(marked, deleted, kept);
        }
        List<Path> homes;
        try (Stream<Path> s = Files.list(base)) {
            homes = s.filter(Files::isDirectory).sorted().toList();
        } catch (IOException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the upload space cannot be listed");
        }
        for (Path h : homes) {
            String user = owner(h);
            if (user == null) {
                continue;
            }
            removeParts(h.resolve("files"), now);
            if (limits.unusedDays() <= 0) {
                continue;
            }
            for (Upload u : list(user)) {
                String key = user + "/" + u.name();
                Instant reference = u.used().isAfter(u.uploaded()) ? u.used() : u.uploaded();
                if (inUse.test(user, u.name())) {
                    if (u.deleteOn() != null || reference.isBefore(now.minus(Duration.ofHours(12)))) {
                        writeMeta(user, u.name(), u.uploaded(), now, null);
                    }
                    kept.add(key);
                } else if (u.deleteOn() == null) {
                    if (!reference.plus(Duration.ofDays(limits.unusedDays())).isAfter(now)) {
                        writeMeta(user, u.name(), u.uploaded(), u.used(), now);
                        marked.add(key);
                    } else {
                        kept.add(key);
                    }
                } else if (!u.deleteOn().isAfter(now)) {
                    delete(user, u.name());
                    deleted.add(key);
                } else {
                    kept.add(key);
                }
            }
        }
        return new Sweep(marked, deleted, kept);
    }

    private static void removeParts(Path files, Instant now) {
        if (!Files.isDirectory(files)) {
            return;
        }
        try (Stream<Path> s = Files.list(files)) {
            for (Path p : (Iterable<Path>) s.filter(x -> x.getFileName().toString().startsWith(".part-"))::iterator) {
                if (Files.getLastModifiedTime(p).toInstant().isBefore(now.minus(Duration.ofDays(1)))) {
                    Files.deleteIfExists(p);
                }
            }
        } catch (IOException ignored) {
            // looked at again next pass
        }
    }

    private static String owner(Path home) {
        try {
            Path f = home.resolve("owner.txt");
            return Files.isRegularFile(f) ? Files.readString(f, StandardCharsets.UTF_8).trim() : null;
        } catch (IOException e) {
            return null;
        }
    }

    // ---- metadata --------------------------------------------------------------------------------------------------------

    private Path meta(String user, String name) {
        return home(user).resolve("meta").resolve(name + ".properties");
    }

    private void writeMeta(String user, String name, Instant uploaded, Instant used, Instant notice) {
        Properties p = new Properties();
        p.setProperty("uploaded", uploaded.toString());
        p.setProperty("used", used.toString());
        if (notice != null) {
            p.setProperty("deleteOn", notice.plus(Duration.ofDays(Math.max(0, limits.graceDays()))).toString());
            p.setProperty("noticeAt", notice.toString());
        }
        try {
            Files.createDirectories(home(user).resolve("meta"));
            Path tmp = home(user).resolve("meta").resolve(".tmp-" + UUID.randomUUID());
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                p.store(w, null);
            }
            Files.move(tmp, meta(user, name), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the upload's record could not be written: " + e.getClass().getSimpleName());
        }
    }

    private Upload describe(String user, Path file) {
        String name = file.getFileName().toString();
        long bytes;
        Instant modified;
        try {
            bytes = Files.size(file);
            modified = Files.getLastModifiedTime(file).toInstant();
        } catch (IOException e) {
            bytes = 0;
            modified = clock.instant();
        }
        Properties p = new Properties();
        Path m = meta(user, name);
        if (Files.isRegularFile(m)) {
            try (Reader r = Files.newBufferedReader(m, StandardCharsets.UTF_8)) {
                p.load(r);
            } catch (IOException | IllegalArgumentException e) {
                // a lost record: the file's own time stands in
            }
        }
        Instant uploaded = parse(p.getProperty("uploaded"), modified);
        Instant used = parse(p.getProperty("used"), uploaded);
        Instant deleteOn = p.getProperty("deleteOn") == null ? null : parse(p.getProperty("deleteOn"), null);
        String notice = deleteOn == null ? "" : "Not used for " + limits.unusedDays() + " days: this file will be deleted on "
                + deleteOn.atOffset(ZoneOffset.UTC).toLocalDate() + " unless a table uses it. Declare a table on it to keep it, or delete it yourself now.";
        return new Upload(name, bytes, uploaded, used, deleteOn, notice);
    }

    private static Instant parse(String s, Instant fallback) {
        try {
            return s == null ? fallback : Instant.parse(s);
        } catch (java.time.format.DateTimeParseException e) {
            return fallback;
        }
    }

    private static DrishtiException bad(String words) {
        return new DrishtiException(ErrorCode.BAD_REQUEST, words);
    }
}
