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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.function.Function;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/**
 * What an uploaded archive may expand to (KG-2 fix 8, invariant 11): the upload door of a contract checks a {@code .zip} (and {@code .xlsx}, a zip)
 * or {@code .gz} file before a handle exists, so an archive over a cap changes nothing and reaches no handler. There is one set of caps on the
 * site, the loaders' own (Drishti Lake's {@code LakeOptions}, DATA_LAKE_GUIDE.md): {@value #MAX_MB} (the expanded MB in all),
 * {@value #MAX_RATIO} (the expanded size against the file's own), {@value #MAX_MEMBERS} (the entries) and {@value #MAX_MEMBER_MB} (one entry).
 * No setting of its own: the door reads the same names with the same defaults, so a site sets a cap once for the loaders and the door alike.
 *
 * <p>A zip is checked by its central directory (entry count, each entry's size and name, the declared total), without expanding it; an entry whose
 * name is a path out of the archive (absolute, {@code ..}, a drive) refuses the file, and a name is never used as a path. A gzip is expanded once,
 * counting, and stopped at the first byte over its cap. What a zip expands to beyond what it declares is held by the loader's own caps while it
 * reads (the one reader of rows).
 *
 * @param maxBytes       the most bytes an archive expands to in all
 * @param maxRatio       the most the expanded size may be against the file's own size (below {@link #FLOOR} bytes expanded, not asked)
 * @param maxMembers     the most entries of one archive
 * @param maxMemberBytes the most bytes one entry expands to
 */
public record ArchiveLimits(long maxBytes, double maxRatio, int maxMembers, long maxMemberBytes) {

    /** The settings, the names the loaders read. */
    public static final String MAX_MB = "lake.archive.max-mb";
    public static final String MAX_RATIO = "lake.archive.max-ratio";
    public static final String MAX_MEMBERS = "lake.archive.max-members";
    public static final String MAX_MEMBER_MB = "lake.archive.max-member-mb";
    /** The loaders' defaults. */
    public static final long DEFAULT_MAX_MB = 102_400;
    public static final double DEFAULT_MAX_RATIO = 200;
    public static final int DEFAULT_MAX_MEMBERS = 100_000;
    public static final long DEFAULT_MAX_MEMBER_MB = 20_480;
    /** Below this many bytes expanded the ratio is not asked (a small file compresses well). */
    public static final long FLOOR = 1L << 20;

    private static final long MB = 1L << 20;

    /** The caps as the site sets them ({@code settings} answers a setting's value, null when unset), else the loaders' defaults. */
    public static ArchiveLimits of(Function<String, String> settings) {
        return new ArchiveLimits(mb(settings.apply(MAX_MB), DEFAULT_MAX_MB), num(settings.apply(MAX_RATIO), DEFAULT_MAX_RATIO),
                (int) num(settings.apply(MAX_MEMBERS), DEFAULT_MAX_MEMBERS), mb(settings.apply(MAX_MEMBER_MB), DEFAULT_MAX_MEMBER_MB));
    }

    /** The loaders' defaults. */
    public static ArchiveLimits defaults() {
        return of(k -> null);
    }

    private static long mb(String v, long dflt) {
        return (long) (num(v, dflt) * MB);
    }

    private static double num(String v, double dflt) {
        if (v == null || v.isBlank()) {
            return dflt;
        }
        try {
            double d = Double.parseDouble(v.strip());
            return d > 0 ? d : dflt;
        } catch (NumberFormatException e) {
            return dflt;
        }
    }

    /** The most a file of {@code size} bytes may expand to: the total cap, or the ratio of its size, never under {@link #FLOOR}. */
    public long cap(long size) {
        double byRatio = Math.max(FLOOR, maxRatio * Math.max(1, size));
        return (long) Math.min(maxBytes, byRatio);
    }

    /** Whether files with this ending are archives this check reads. */
    public static boolean checks(String ending) {
        return ".zip".equals(ending) || ".xlsx".equals(ending) || ".gz".equals(ending);
    }

    /**
     * Why an archive is refused: {@code tooLarge} when it expands past a cap (the words name the cap and its setting), else it cannot be read or
     * names an entry as a path out of it.
     */
    public record Finding(boolean tooLarge, String words) {}

    /** Why the stored file of {@code ending} is refused; null when it is not (or the ending is no archive). */
    public Finding problem(Path file, String ending) throws IOException {
        if (".gz".equals(ending)) {
            return gzip(file);
        }
        if (".zip".equals(ending) || ".xlsx".equals(ending)) {
            return zip(file);
        }
        return null;
    }

    private Finding zip(Path file) throws IOException {
        long size = Files.size(file);
        long cap = cap(size);
        long total = 0;
        int n = 0;
        try (ZipFile z = new ZipFile(file.toFile())) {
            Enumeration<? extends ZipEntry> e = z.entries();
            while (e.hasMoreElements()) {
                ZipEntry en = e.nextElement();
                if (++n > maxMembers) {
                    return new Finding(true, "the archive has more than " + maxMembers + " entries (" + MAX_MEMBERS + ")");
                }
                if (!plainName(en.getName())) {
                    return new Finding(false, "an entry of the archive is named as a path out of it (absolute, .. or a drive): it is not read");
                }
                long s = en.getSize();
                if (s > maxMemberBytes) {
                    return new Finding(true, "an entry of the archive expands to more than " + (maxMemberBytes / MB) + " MB (" + MAX_MEMBER_MB + ")");
                }
                total += Math.max(0, s);
                if (total > cap) {
                    return over(cap, size);
                }
            }
        } catch (ZipException ex) {
            return new Finding(false, "the archive cannot be read as a zip");
        }
        return null;
    }

    private Finding gzip(Path file) throws IOException {
        long size = Files.size(file);
        long cap = cap(size);
        long total = 0;
        byte[] buf = new byte[1 << 16];
        try (InputStream in = new GZIPInputStream(Files.newInputStream(file), 1 << 16)) {
            int r;
            while ((r = in.read(buf)) > 0) {
                total += r;
                if (total > cap) {
                    return over(cap, size);
                }
            }
        } catch (ZipException | java.io.EOFException ex) {
            return new Finding(false, "the file cannot be read as gzip");
        }
        return null;
    }

    private Finding over(long cap, long size) {
        boolean byTotal = cap >= maxBytes;
        return new Finding(true, byTotal ? "the archive expands to more than " + (maxBytes / MB) + " MB (" + MAX_MB + ")"
                : "the archive expands to more than " + fmt(maxRatio) + " times its own size (" + MAX_RATIO + ")");
    }

    private static String fmt(double d) {
        return d == Math.rint(d) ? Long.toString((long) d) : Double.toString(d);
    }

    /** An entry name that stays inside the archive: relative, no {@code ..} part, no drive, no NUL. */
    static boolean plainName(String name) {
        if (name == null || name.isEmpty() || name.indexOf('\0') >= 0) {
            return false;
        }
        String n = name.replace('\\', '/');
        if (n.startsWith("/") || (n.length() > 1 && n.charAt(1) == ':')) {
            return false;
        }
        for (String part : n.split("/")) {
            if (part.equals("..")) {
                return false;
            }
        }
        return true;
    }
}
