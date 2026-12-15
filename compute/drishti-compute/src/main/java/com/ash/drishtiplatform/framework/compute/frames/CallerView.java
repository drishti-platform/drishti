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
package com.ash.drishtiplatform.framework.compute.frames;

import com.ash.drishtiplatform.api.engine.MappedInput;
import com.ash.drishtiplatform.api.engine.Visibility;
import com.ash.drishtiplatform.math.core.MathException;
import java.nio.IntBuffer;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * What one caller may see of the source FILES of one frame run, decided from the caller's {@link Visibility} before any lease is made (the frame
 * engine's worker runs as the system viewer, so the worker's own view checks do not apply to it):
 * <ul>
 * <li>a file whose physical columns include one the caller has masked is {@link SourceView#masked() masked}: a map of it is refused;</li>
 * <li>when the caller's rows are cut by a row rule, a mapped source must come as the caller's row subset (an ascending index, {@code MappedInput.select});
 * it goes to the worker as that index, never as the whole file;</li>
 * <li>a file this service wrote itself (a copy of what the caller already read) is open.</li>
 * </ul>
 * One instance serves one run and is dropped with it.
 */
final class CallerView {

    private final boolean rowRule;
    private final Set<String> masked;
    private final Map<Path, SourceView> views = new HashMap<>();

    CallerView(Visibility v) {
        this.rowRule = v != null && !v.rows().isEmpty();
        this.masked = v == null ? Set.of() : v.masked();
    }

    /**
     * Records the view of the mapped source {@code name} (file {@code in}, whose physical columns are {@code columns}) and answers its row subset (null
     * when every row is visible).
     */
    int[] admit(String name, MappedInput in, Iterable<String> columns) {
        boolean hit = false;
        for (String c : columns) {
            hit |= masked.contains(c);
        }
        int[] rows = null;
        if (rowRule) {
            rows = subset(name, in);
        }
        views.put(in.file(), new SourceView(hit, rows));
        return rows;
    }

    private static int[] subset(String name, MappedInput in) {
        if (in.index() != null) {
            IntBuffer ix = in.index().duplicate();
            int[] rows = new int[ix.remaining()];
            ix.get(rows);
            return rows;
        }
        if (in.from() >= 0) {
            long n = in.to() - in.from();
            if (n > Integer.MAX_VALUE - 8) {
                throw new MathException("the row range of the source '" + name + "' is too long to be an index");
            }
            int[] rows = new int[(int) n];
            for (int i = 0; i < rows.length; i++) {
                rows[i] = (int) (in.from() + i);
            }
            return rows;
        }
        throw new MathException("the caller's rows are cut by a row rule, so the source '" + name + "' must be given as the caller's row subset"
                + " (an ascending index: MappedInput.select), not as the whole file");
    }

    /** Whether the file's columns include one the caller has masked. */
    boolean masked(Path file) {
        SourceView v = views.get(file);
        return v != null && v.masked();
    }

    /** The view of a file: the recorded one for a mapped source, open for anything else (the service's own copies). */
    Function<Path, SourceView> views() {
        return p -> views.getOrDefault(p, SourceView.OPEN);
    }
}
