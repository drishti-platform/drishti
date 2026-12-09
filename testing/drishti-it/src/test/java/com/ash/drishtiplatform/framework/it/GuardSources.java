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
package com.ash.drishtiplatform.framework.it;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The shipped Java sources the architecture guards scan (never tests, never {@code testing/}: test support is not shipped), with
 * comments blanked (string literals kept), and the counting of pattern hits as baseline lines ({@code file : kind xN}).
 */
final class GuardSources {

    /** One source file: its path from the repository root and its code with comments blanked, line numbers unchanged. */
    record Source(String rel, String code) {}

    private GuardSources() {}

    /** Every {@code src/main/java} file of the repository whose path passes the filter. */
    static List<Source> main(Predicate<String> rel) {
        Path root = RepositoryFiles.root();
        List<Source> out = new ArrayList<>();
        for (Path p : RepositoryFiles.withSuffixes(Set.of(".java"))) {
            String r = root.relativize(p).toString().replace('\\', '/');
            if (r.contains("/src/main/java/") && !r.startsWith("testing/") && rel.test(r)) {
                out.add(new Source(r, blankComments(read(p))));
            }
        }
        return out;
    }

    /** Every file of the repository with the suffix whose path passes the filter, as plain text. */
    static List<Source> text(String suffix, Predicate<String> rel) {
        Path root = RepositoryFiles.root();
        List<Source> out = new ArrayList<>();
        for (Path p : RepositoryFiles.withSuffixes(Set.of(suffix))) {
            String r = root.relativize(p).toString().replace('\\', '/');
            if (rel.test(r)) {
                out.add(new Source(r, read(p)));
            }
        }
        return out;
    }

    static String read(Path p) {
        try {
            return Files.readString(p);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Blanks comments (line, block, Javadoc) and keeps string and character literals, so a pattern never matches prose. Line breaks
     * are kept, so a hit's line number is the file's.
     */
    static String blankComments(String s) {
        StringBuilder o = new StringBuilder(s.length());
        int i = 0;
        int n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            char d = i + 1 < n ? s.charAt(i + 1) : '\0';
            if (c == '/' && d == '/') {
                while (i < n && s.charAt(i) != '\n') {
                    i++;
                }
            } else if (c == '/' && d == '*') {
                i += 2;
                while (i < n && !(s.charAt(i) == '*' && i + 1 < n && s.charAt(i + 1) == '/')) {
                    o.append(s.charAt(i) == '\n' ? '\n' : ' ');
                    i++;
                }
                i += 2;
            } else if (c == '"' || c == '\'') {
                o.append(c);
                i++;
                while (i < n && s.charAt(i) != c && s.charAt(i) != '\n') {
                    if (s.charAt(i) == '\\' && i + 1 < n) {
                        o.append(s.charAt(i++));
                    }
                    o.append(s.charAt(i++));
                }
                if (i < n && s.charAt(i) == c) {
                    o.append(c);
                    i++;
                }
            } else {
                o.append(c);
                i++;
            }
        }
        return o.toString();
    }

    /**
     * Baseline lines for the patterns found in the sources: {@code path : kind xN} for each source and kind with N hits. A source whose
     * path the {@code allowed} test accepts is where the rule says the thing belongs, and yields nothing.
     */
    static Set<String> hits(List<Source> sources, Map<String, Pattern> kinds, Predicate<String> allowed) {
        Set<String> out = new TreeSet<>();
        for (Source s : sources) {
            if (allowed.test(s.rel())) {
                continue;
            }
            Map<String, Integer> counts = new TreeMap<>();
            for (Map.Entry<String, Pattern> k : kinds.entrySet()) {
                Matcher m = k.getValue().matcher(s.code());
                while (m.find()) {
                    counts.merge(k.getKey(), 1, Integer::sum);
                }
            }
            counts.forEach((kind, n) -> out.add(s.rel() + " : " + kind + " x" + n));
        }
        return out;
    }

    /** The file name of a path. */
    static String name(String rel) {
        return rel.substring(rel.lastIndexOf('/') + 1);
    }
}
