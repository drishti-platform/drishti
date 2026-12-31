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

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * The second area of the upload space: files sent to an upload contract. The bytes are written by
 * {@link UploadSpace#stream} (the one writer: size while reading, sniff), but kept apart from the person's own files: under
 * {@code <data>/personal/<person>/contract/}, named by the hash of their handle, the client's name kept only as cleaned text (never a path), not
 * listed by {@code /api/v1/uploads}, not nameable by a table, counted in their own quota (live bytes and live handles per person), and swept when
 * their contract's {@code keep} has passed.
 *
 * <p><b>The handle</b> is 192 random bits ({@code u-} and 32 URL-safe characters), the person's and its contract's, kept only as its SHA-256 in a
 * sidecar file beside the bytes and compared in constant time; it never reaches a log or the audit (the audit holds the content's SHA-256). Checks
 * and dry runs may read a handle any number of times; the first successful apply or job start consumes it. A handle named by a waiting approval or a
 * queued or running run is pinned against the sweep. The scan hook runs on the stored bytes before a handle exists; a scanner's error or timeout
 * refuses, and refused bytes are deleted at once.
 */
public final class ContractUploads {

    private static final SecureRandom RANDOM = new SecureRandom();

    /** A refusal with its code ({@code ACT-413}, {@code ACT-415}, {@code ACT-423}, {@code ACT-429}) and the words. */
    public static final class Refused extends RuntimeException {
        private final String code;

        public Refused(String code, String words) {
            super(words);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }

    /** What an upload contract asks of a file. */
    public record Spec(String contract, List<String> endings, long maxBytes, boolean scanRequired, Duration keep) {
        public Spec {
            endings = List.copyOf(endings);
        }
    }

    /** The quota of the area per person: live bytes and live handles (0: no limit). */
    public record Quota(long maxBytes, int maxHandles) {}

    /** The scan hook as this area calls it: the stored bytes and the media type found; answers null when clean, else the words. */
    @FunctionalInterface
    public interface Scanner {
        String scan(Path file, String mediaType, Duration limit) throws Exception;
    }

    /**
     * The check of a stored archive against what the loaders accept (their own caps and name guard), implemented where Drishti Lake is on the
     * class path and only delegating to it: this area defines no cap. {@link #NONE} until that check is installed.
     */
    public interface ArchiveCheck {
        /** Checks none: every archive passes this hook. */
        ArchiveCheck NONE = (file, name) -> null;

        /**
         * Null when the stored file passes; else why not, too large ({@code ACT-413}) or not acceptable ({@code ACT-415}). {@code file} is the
         * stored part under its own name; {@code name} is the person's cleaned file name, whose ending says what kind of archive it is. A
         * failure that is not a refusal (the check itself could not run) is thrown, and the upload fails as a server error.
         */
        Refusal check(Path file, String name) throws IOException;

        /** A refusal: too large (an archive past a cap) or not acceptable (an entry named as a path out of it), in the loaders' words. */
        record Refusal(boolean tooLarge, String words) {}
    }

    /**
     * A file the area keeps: what the server answers the host ({@link #page} is what the host hands the page: never the hash).
     *
     * @param handle    the handle (only in the answer to the upload itself; null when read back)
     * @param name      the client's name as cleaned text
     * @param bytes     its size
     * @param mediaType the media type found by content
     * @param sha256    the content's hash (the audit's; never a page's)
     * @param contract  the upload contract it was sent to
     * @param file      where the bytes are (for the handler; null in an answer)
     * @param expires   when it is swept unless pinned
     * @param consumed  when an action used it (null: not yet)
     */
    public record Kept(String handle, String name, long bytes, String mediaType, String sha256, String contract, Path file, Instant expires,
            Instant consumed) {

        /** The reply the host hands the page: handle, name, bytes, media type, checks; never the hash. */
        public java.util.Map<String, Object> page() {
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("handle", handle);
            m.put("name", name);
            m.put("bytes", bytes);
            m.put("mediaType", mediaType);
            m.put("checks", List.of());
            return m;
        }
    }

    private final UploadSpace space;
    private final Clock clock;
    private final Quota quota;
    private final ArchiveCheck archives;
    private final Scanner scanner;
    private final String scannerId;

    /**
     * @param space     the upload space (its base folder and the one writer)
     * @param quota     the area's quota per person
     * @param scanner   the site's scan hook, or null when none is installed
     * @param scannerId the scanner's name for the audit (null without one)
     */
    public ContractUploads(UploadSpace space, Clock clock, Quota quota, Scanner scanner, String scannerId) {
        this(space, clock, quota, scanner, scannerId, ArchiveCheck.NONE);
    }

    /**
     * @param archives the check of a stored archive against the loaders' own caps ({@link ArchiveCheck}); a file it refuses gets no handle
     */
    public ContractUploads(UploadSpace space, Clock clock, Quota quota, Scanner scanner, String scannerId, ArchiveCheck archives) {
        this.archives = archives == null ? ArchiveCheck.NONE : archives;
        this.space = space;
        this.clock = clock;
        this.quota = quota;
        this.scanner = scanner;
        this.scannerId = scannerId;
    }

    /** The scanner's name, or null when none is installed. */
    public String scannerId() {
        return scanner == null ? null : scannerId;
    }

    private Path area(String user) {
        return space.base().resolve(UploadSpace.id(user)).resolve("contract");
    }

    // ------------------------------------------------------------------------------------------------------------ store

    /**
     * Stores one file sent to {@code spec} by {@code user}: refused before a byte is read when a scan is required and no scanner is installed,
     * when the cleaned name has no accepted ending, or when the person's live handles are at the quota; then streamed (refused past the smaller of
     * the contract's and the site's size, or past the person's live bytes), sniffed by the ending's sniffer, hashed, checked by the archive hook
     * ({@link ArchiveCheck}), scanned, and only then given a
     * handle. Refused bytes are deleted at once.
     *
     * @param siteMaxBytes the site ceiling ({@code drishti.sources.max-file-mb}; 0: none)
     */
    public Kept store(String user, Spec spec, String clientName, InputStream in, long siteMaxBytes, Duration scanLimit) {
        if (spec.scanRequired() && scanner == null) {
            throw new Refused("ACT-415", "this upload needs a scan, and no scanner is installed on this server: an administrator installs one");
        }
        String name = clean(clientName);
        String ending = UploadSniffers.endingOf(name, spec.endings());
        if (ending == null) {
            throw new Refused("ACT-415", "this file type is not accepted: '" + name + "' does not end in " + String.join(", ", spec.endings()));
        }
        List<Kept> live = live(user);
        if (quota.maxHandles() > 0 && live.size() >= quota.maxHandles()) {
            throw new Refused("ACT-429", "you have " + live.size() + " files waiting to be used, the most this server keeps for one person: use or "
                    + "let them expire first");
        }
        long used = live.stream().mapToLong(Kept::bytes).sum();
        long room = quota.maxBytes() > 0 ? quota.maxBytes() - used : Long.MAX_VALUE;
        long most = siteMaxBytes > 0 ? Math.min(spec.maxBytes(), siteMaxBytes) : spec.maxBytes();
        Path dir = area(user);
        Path part = dir.resolve(".part-" + UUID.randomUUID());
        String[] media = new String[1];
        MessageDigest sha;
        try {
            sha = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        try {
            Files.createDirectories(dir);
            long n = UploadSpace.stream(in, part, (b, len) -> {
                try {
                    media[0] = UploadSniffers.sniff(ending, b, len);
                } catch (IllegalArgumentException e) {
                    throw new Refused("ACT-415", "this file type is not accepted: " + e.getMessage());
                }
            }, sha, total -> {
                if (total > most) {
                    throw new Refused("ACT-413", "the file is larger than " + size(most) + ", the most this upload takes");
                }
                if (total > room) {
                    throw new Refused("ACT-413", "the file does not fit: your files waiting to be used hold " + size(used) + " of " + size(quota.maxBytes()));
                }
            });
            if (n == 0) {
                throw new Refused("ACT-415", "the file is empty");
            }
            String hash = HexFormat.of().formatHex(sha.digest());
            ArchiveCheck.Refusal f = archives.check(part, name);
            if (f != null) {
                throw new Refused(f.tooLarge() ? "ACT-413" : "ACT-415", (f.tooLarge() ? "the file is refused: " : "this file is not accepted: ") + f.words());
            }
            if (scanner != null) {
                String why = scan(part, media[0], scanLimit);
                if (why != null) {
                    throw new Refused("ACT-415", "the scanner refused the file: " + why);
                }
            }
            String handle = "u-" + Base64.getUrlEncoder().withoutPadding().encodeToString(random(24));
            String key = key(handle);
            Path bytes = dir.resolve(key + ".bin");
            Files.move(part, bytes, StandardCopyOption.ATOMIC_MOVE);
            Instant expires = clock.instant().plus(spec.keep());
            Properties p = new Properties();
            p.setProperty("handle", key);
            p.setProperty("contract", spec.contract());
            p.setProperty("name", name);
            p.setProperty("bytes", Long.toString(n));
            p.setProperty("mediaType", media[0]);
            p.setProperty("sha256", hash);
            p.setProperty("created", clock.instant().toString());
            p.setProperty("expires", expires.toString());
            write(dir.resolve(key + ".properties"), p);
            return new Kept(handle, name, n, media[0], hash, spec.contract(), null, expires, null);
        } catch (IOException e) {
            throw new Refused("ACT-415", "the file could not be written: " + e.getClass().getSimpleName());
        } finally {
            try {
                Files.deleteIfExists(part);
            } catch (IOException ignored) {
                // removed by the next sweep
            }
        }
    }

    private String scan(Path file, String mediaType, Duration limit) {
        ExecutorService one = Executors.newVirtualThreadPerTaskExecutor();
        try {
            Future<String> f = one.submit(() -> scanner.scan(file, mediaType, limit));
            String why = f.get(limit.toMillis(), TimeUnit.MILLISECONDS);
            return why == null ? null : (why.isBlank() ? "no reason given" : why);
        } catch (TimeoutException e) {
            return "the scan did not finish within " + limit.toSeconds() + " s";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "the scan was interrupted";
        } catch (Exception e) {
            return "the scanner failed (" + e.getClass().getSimpleName() + ")";
        } finally {
            one.shutdownNow();
        }
    }

    /** The client's name as text: the last part of any path, no control or look-alike characters, at most 120 characters. */
    public static String clean(String clientName) {
        String s = clientName == null ? "" : clientName;
        int cut = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
        s = Normalizer.normalize(s.substring(cut + 1), Normalizer.Form.NFKC).replaceAll("[\\p{Cntrl}\\p{Cf}]", "").strip();
        while (s.startsWith(".")) {
            s = s.substring(1);
        }
        if (s.isEmpty()) {
            s = "file";
        }
        return s.length() > 120 ? s.substring(s.length() - 120) : s;
    }

    // ------------------------------------------------------------------------------------------------------------ use

    /**
     * The file a handle names, for {@code user} and one of the contracts {@code from}: refused ({@code ACT-423}, one set of words for every
     * case, so a guess learns nothing) when it is unknown, another person's, for another contract, expired or consumed.
     */
    public Kept resolve(String user, List<String> from, String handle) {
        Optional<Kept> k = read(user, handle);
        if (k.isEmpty() || !from.contains(k.get().contract()) || k.get().consumed() != null || !k.get().expires().isAfter(clock.instant())) {
            throw new Refused("ACT-423", "this file is not yours, not for this action, or no longer kept: send it again");
        }
        return k.get();
    }

    /** Marks a handle used (the first successful apply or job start): every later use is refused. The bytes stay until swept. */
    public void consume(String user, String handle) {
        update(user, handle, p -> p.setProperty("consumed", clock.instant().toString()));
    }

    /** Pins a handle against the sweep while {@code by} (a waiting request or a run) needs it. */
    public void pin(String user, String handle, String by) {
        update(user, handle, p -> p.setProperty("pinnedBy", by));
    }

    /** Unpins a handle. */
    public void unpin(String user, String handle) {
        update(user, handle, p -> p.remove("pinnedBy"));
    }

    private void update(String user, String handle, java.util.function.Consumer<Properties> change) {
        Path side = area(user).resolve(key(handle) + ".properties");
        Properties p = load(side);
        if (p == null || !constantEquals(p.getProperty("handle"), key(handle))) {
            throw new Refused("ACT-423", "this file is not yours, not for this action, or no longer kept: send it again");
        }
        change.accept(p);
        write(side, p);
    }

    private Optional<Kept> read(String user, String handle) {
        if (handle == null || !handle.matches("u-[A-Za-z0-9_-]{32,64}")) {
            return Optional.empty();
        }
        String key = key(handle);
        Path side = area(user).resolve(key + ".properties");
        Properties p = load(side);
        if (p == null || !constantEquals(p.getProperty("handle"), key)) {
            return Optional.empty();
        }
        return Optional.of(kept(side, p));
    }

    private static Kept kept(Path side, Properties p) {
        String key = p.getProperty("handle", "");
        return new Kept(null, p.getProperty("name", ""), Long.parseLong(p.getProperty("bytes", "0")), p.getProperty("mediaType", ""),
                p.getProperty("sha256", ""), p.getProperty("contract", ""), side.resolveSibling(key + ".bin"), instant(p.getProperty("expires")),
                instant(p.getProperty("consumed")));
    }

    /** A person's live files (not consumed, not expired). */
    public List<Kept> live(String user) {
        List<Kept> out = new ArrayList<>();
        Instant now = clock.instant();
        for (Properties p : sidecars(area(user))) {
            Kept k = kept(area(user).resolve(p.getProperty("handle", "") + ".properties"), p);
            if (k.consumed() == null && k.expires() != null && k.expires().isAfter(now)) {
                out.add(k);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------------------ sweep

    /**
     * Deletes every person's files whose time has passed (consumed or not), unless pinned by something {@code stillNeeds} says is still waiting
     * or running; stray part files older than a day go too. Answers how many files were deleted.
     */
    public int sweep(Predicate<String> stillNeeds) {
        int n = 0;
        Instant now = clock.instant();
        if (!Files.isDirectory(space.base())) {
            return 0;
        }
        try (Stream<Path> homes = Files.list(space.base())) {
            for (Path home : homes.filter(Files::isDirectory).toList()) {
                Path dir = home.resolve("contract");
                if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                for (Properties p : sidecars(dir)) {
                    Instant expires = instant(p.getProperty("expires"));
                    String pin = p.getProperty("pinnedBy");
                    if (expires != null && expires.isAfter(now)) {
                        continue;
                    }
                    if (pin != null && stillNeeds.test(pin)) {
                        continue;
                    }
                    String key = p.getProperty("handle", "");
                    Files.deleteIfExists(dir.resolve(key + ".bin"));
                    Files.deleteIfExists(dir.resolve(key + ".properties"));
                    n++;
                }
                try (Stream<Path> parts = Files.list(dir)) {
                    for (Path x : parts.filter(x -> x.getFileName().toString().startsWith(".part-")).toList()) {
                        if (Files.getLastModifiedTime(x).toInstant().isBefore(now.minus(Duration.ofDays(1)))) {
                            Files.deleteIfExists(x);
                        }
                    }
                }
            }
        } catch (IOException e) {
            // looked at again at the next sweep
        }
        return n;
    }

    private static List<Properties> sidecars(Path dir) {
        List<Properties> out = new ArrayList<>();
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) {
            return out;
        }
        try (Stream<Path> s = Files.list(dir)) {
            for (Path f : s.filter(x -> x.getFileName().toString().endsWith(".properties")).sorted().toList()) {
                Properties p = load(f);
                if (p != null) {
                    out.add(p);
                }
            }
        } catch (IOException e) {
            // an area that cannot be listed now holds nothing for this call
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------------------ helpers

    /** The handle's hash: the only form in which it is kept. */
    static String key(String handle) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(handle.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean constantEquals(String a, String b) {
        return a != null && b != null && MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII), b.getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] random(int n) {
        byte[] b = new byte[n];
        RANDOM.nextBytes(b);
        return b;
    }

    private static Properties load(Path f) {
        if (!Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS)) {
            return null;
        }
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
            p.load(r);
            return p;
        } catch (IOException | IllegalArgumentException e) {
            return null;
        }
    }

    private static void write(Path f, Properties p) {
        try {
            Path tmp = f.resolveSibling(".tmp-" + UUID.randomUUID());
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                p.store(w, null);
            }
            Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new Refused("ACT-415", "the upload's record could not be written: " + e.getClass().getSimpleName());
        }
    }

    private static Instant instant(String s) {
        try {
            return s == null ? null : Instant.parse(s);
        } catch (RuntimeException e) {
            return null;
        }
    }

    static String size(long bytes) {
        if (bytes >= 1_048_576L) {
            return (bytes / 1_048_576L) + " MB";
        }
        return bytes >= 1024 ? (bytes / 1024) + " KB" : bytes + " bytes";
    }
}
