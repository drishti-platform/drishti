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
 */
package com.ash.drishtiplatform.framework.common.sources;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;

/**
 * The one guard between a path a user typed and a source root's folder (docs/admin/ADMIN_GUIDE.md, "Source roots"; plans/i10-external-models.md
 * section 3). A user's path is always read <em>under</em> a root: {@code ..}, an absolute path, a drive or a scheme ({@code file:},
 * {@code s3:}), a home shortcut ({@code ~}), a backslash, a control character and a look-alike of any of these (full-width dots, trailing dots
 * or blanks) are refused in words; what is left is resolved with symbolic links followed, and the real path must still be under the
 * root's real path. The test is by path components, never by text prefix ({@code /data/lake-evil} is not under {@code /data/lake}).
 * A path that does not exist yet is judged by its deepest existing folder, so a link planted above it cannot lead out either.
 */
public final class PathGuard {

    private PathGuard() {
    }

    /** The real path of {@code relative} under {@code root}, or a refusal in words (the text is never echoed whole into a log: the caller names the root only). */
    public static Path resolve(String rootName, Path root, String relative) {
        String rel = relative == null ? "" : relative;
        String refused = lexical(rel);
        if (refused != null) {
            throw refusal(rootName, refused);
        }
        Path realRoot;
        try {
            realRoot = root.toRealPath();
        } catch (IOException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the source root '" + rootName + "' is not reachable: its folder cannot be opened");
        }
        Path candidate = realRoot;
        for (String seg : Normalizer.normalize(rel, Normalizer.Form.NFKC).split("/")) {
            if (!seg.isEmpty() && !seg.equals(".")) {
                candidate = candidate.resolve(seg);
            }
        }
        Path real = real(candidate);
        if (!real.startsWith(realRoot)) {
            throw refusal(rootName, "that path leads out of the root (through a link or a look-alike of '..'), and a root's files are read only under the root");
        }
        return real;
    }

    /** The text rules alone: null when the path is acceptable as text, else the words of the refusal. */
    static String lexical(String rel) {
        if (rel.indexOf('\0') >= 0 || rel.chars().anyMatch(c -> c < 0x20 || c == 0x7f)) {
            return "a path may not hold control characters";
        }
        String n = Normalizer.normalize(rel, Normalizer.Form.NFKC);
        if (n.indexOf('\\') >= 0 || n.contains("%2e") || n.contains("%2E") || n.contains("%2f") || n.contains("%2F") || n.contains("%5c") || n.contains("%5C")) {
            return "a path uses '/' only, written as it is (no backslash and no percent-coded dots or slashes)";
        }
        if (n.startsWith("/") || n.startsWith("~") || n.matches("(?s)^[A-Za-z]:.*") || n.matches("(?s)^[A-Za-z][A-Za-z0-9+.-]*://.*")
                || n.matches("(?s)^(?i)(file|s3|gs|abfs|http|https):.*")) {
            return "an absolute path, a drive, a home shortcut or a scheme is not allowed: give the path under the root (trading/trades)";
        }
        for (String seg : n.split("/")) {
            String bare = seg.replaceAll("[ .]+$", "");            // 'dots and blanks at the end' are dropped by some file systems
            if (seg.equals("..") || (bare.isEmpty() && !seg.isEmpty() && !seg.equals("."))) {
                return "'..' is not allowed: a path stays under its root";
            }
        }
        return null;
    }

    private static Path real(Path candidate) {
        Path existing = candidate;
        Path tail = null;
        while (existing != null && !Files.exists(existing, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            Path name = existing.getFileName();
            tail = tail == null ? name : name.resolve(tail);
            existing = existing.getParent();
        }
        if (existing == null) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "that path cannot be resolved");
        }
        try {
            Path r = existing.toRealPath();            // follows every link on the way; a dangling link throws and is refused below
            return tail == null ? r : r.resolve(tail).normalize();
        } catch (IOException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "that path cannot be resolved (a broken link?)");
        }
    }

    private static DrishtiException refusal(String root, String why) {
        return new DrishtiException(ErrorCode.BAD_REQUEST, "source root '" + root + "': " + why);
    }
}
