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

/**
 * What the caller may see of one source file of a frame run, decided by the caller before any lease is made (the frame engine's worker runs as the
 * system viewer {@code frames}, so the worker's own view checks do not apply to it).
 *
 * @param masked true when the file's physical columns include one the caller has masked or hidden: the file is then refused as a map (hand over
 *               a copy of the visible columns instead)
 * @param rows   the caller's row-rule subset of the file as ascending row numbers, or null for every row; the file goes as a subset (the worker reads
 *               the index, never the whole table)
 */
public record SourceView(boolean masked, int[] rows) {

    /** Everything visible: the file is the caller's own, or nothing is masked and no row rule applies. */
    public static final SourceView OPEN = new SourceView(false, null);

    public SourceView {
        rows = rows == null ? null : rows.clone();
    }

    @Override
    public int[] rows() {
        return rows == null ? null : rows.clone();
    }
}
