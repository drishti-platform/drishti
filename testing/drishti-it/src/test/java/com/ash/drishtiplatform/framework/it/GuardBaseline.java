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

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.TreeSet;

/**
 * The shrinking baseline of an architecture guard (docs/architecture/MICROKERNEL.md, section "Guards"): the guard finds today's violations, the
 * baseline file {@code guards/<id>.baseline} lists them, and the guard passes when the two are equal. A violation not in the baseline is
 * a NEW violation (fix it, never add it); a baseline line no longer found is stale (delete it: the list only shrinks).
 * {@link GuardBaselinesNeverGrowTest} holds each list's size to the ceiling recorded in {@code guards/ceilings.txt}.
 *
 * <p>Record a baseline (once, on purpose, in review): run the guard with {@code -Dguards.record=true}.
 */
final class GuardBaseline {

    static final String RESOURCE_DIR = "guards";
    static final boolean RECORD = System.getProperty("guards.record") != null;

    private GuardBaseline() {}

    /** Entries of a baseline file: the lines that are not comments or blank. */
    static List<String> entries(String id) {
        List<String> out = new ArrayList<>();
        for (String line : lines(id)) {
            if (!line.isBlank() && !line.startsWith("#")) {
                out.add(line.strip());
            }
        }
        return out;
    }

    /** All lines of a baseline file; fails when the file does not exist. */
    static List<String> lines(String id) {
        String name = "/" + RESOURCE_DIR + "/" + id + ".baseline";
        if (RECORD) {          // recording: the source tree is the truth (the classpath copy is from before the record)
            Path source = RepositoryFiles.root().resolve("testing/drishti-it/src/test/resources").resolve(RESOURCE_DIR).resolve(id + ".baseline");
            if (Files.exists(source)) {
                try {
                    return List.of(Files.readString(source).split("\n"));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        }
        try (InputStream in = GuardBaseline.class.getResourceAsStream(name)) {
            assertThat(in).as("baseline file " + name + " (record it with -Dguards.record=true)").isNotNull();
            return List.of(new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The new violations (found, not in the baseline) and the stale lines (in the baseline, not found). */
    record Diff(List<String> added, List<String> stale) {}

    static Diff diff(Collection<String> found, Collection<String> baseline) {
        TreeSet<String> added = new TreeSet<>(found);
        added.removeAll(baseline);
        TreeSet<String> stale = new TreeSet<>(baseline);
        stale.removeAll(found);
        return new Diff(List.copyOf(added), List.copyOf(stale));
    }

    /** Checks (or, with {@code -Dguards.record=true}, writes) the baseline of one guard. */
    static void check(String id, String reason, Collection<String> found) {
        if (RECORD) {
            write(id, reason, found);
            return;
        }
        List<String> head = lines(id);
        assertThat(head.stream().anyMatch(l -> l.startsWith("# reason: ") && l.length() > 12))
                .as(id + ".baseline must carry its one-line reason (# reason: ...)").isTrue();
        Diff d = diff(found, entries(id));
        assertThat(d.added()).as(id + ": NEW violation(s) of: " + reason + " (fix them; the baseline never takes new lines)").isEmpty();
        assertThat(d.stale()).as(id + ": baseline line(s) no longer violated: delete them from guards/" + id + ".baseline (it only shrinks), "
                + "and lower the ceiling in guards/ceilings.txt").isEmpty();
    }

    private static void write(String id, String reason, Collection<String> found) {
        Path file = RepositoryFiles.root().resolve("testing/drishti-it/src/test/resources").resolve(RESOURCE_DIR).resolve(id + ".baseline");
        List<String> out = new ArrayList<>();
        out.add("# Project Drishti · Any data. Any domain. One grammar.");
        out.add("# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Proprietary and confidential.");
        out.add("# reason: " + reason);
        out.add("# Today's violations of the guard " + id + " (docs/architecture/MICROKERNEL.md, section \"Guards\"). The list only shrinks: a NEW violation is fixed, never added here.");
        out.addAll(new TreeSet<>(found));
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
