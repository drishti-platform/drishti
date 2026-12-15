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

package com.ash.drishtiplatform.framework.lakehost;

import com.ash.drishtiplatform.lake.read.ColumnAsk;
import com.ash.drishtiplatform.lake.read.ColumnBlock;
import com.ash.drishtiplatform.lake.read.TableSnapshot;
import com.ash.drishtiplatform.lake.spi.ColumnType;
import com.ash.drishtiplatform.math.core.MathException;
import com.ash.drishtiplatform.math.core.Vec;
import com.ash.drishtiplatform.math.frame.Column;
import com.ash.drishtiplatform.math.frame.Frame;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The promoted columns of one date of a lake table as a {@link Frame}. Number columns are views over the arrays the reader handed over (no copy);
 * integers are converted exactly; text columns and the id column are strings. Lake nulls are NaN in a number column and null in a text column; in an
 * integer column a NaN is a null. {@code LakeFrames} knows no person: the caller applies the person's row rules through {@code visibleRows} and
 * never asks for a column the person may not read (the visibility-enforcing path for people is the Data Protocol's frame steps, which read each
 * source as the reader).
 */
public final class LakeFrames {

    private static final double EXACT = 9_007_199_254_740_992.0;       // 2^53: every integer up to here is a double

    private LakeFrames() {
    }

    /**
     * @param table       the table's name, as it appears in every refusal
     * @param snapshot    one version of the table
     * @param date        the business date to read
     * @param columns     column names: the id column or promoted columns of the table
     * @param visibleRows ascending row numbers the caller may see, or null for every row
     * @return the frame, its columns in the order asked
     */
    public static Frame of(String table, TableSnapshot snapshot, LocalDate date, List<String> columns, int[] visibleRows) {
        Map<String, ColumnType> types = snapshot.columns().types();
        Map<String, String> promoted = snapshot.promoted();
        String id = snapshot.idColumn();
        List<ColumnAsk> asks = new ArrayList<>();
        for (String c : columns) {
            if (c.equals(id)) {
                continue;
            }
            String path = null;
            for (Map.Entry<String, String> e : promoted.entrySet()) {
                if (e.getValue().equals(c)) {
                    path = e.getKey();
                }
            }
            if (path == null) {
                throw new MathException(c + " is not a promoted column of the table " + table + "; frames from the lake read promoted columns (the promoted columns are "
                        + String.join(", ", promoted.values()) + ")");
            }
            ColumnType t = types.get(c);
            if (t != ColumnType.DOUBLE && t != ColumnType.LONG && t != ColumnType.INT && t != ColumnType.STRING) {
                throw new MathException("frames from the lake take number and text columns in this release; " + c + " of the table " + table + " is " + t);
            }
            asks.add(new ColumnAsk(path, c, t != ColumnType.STRING));
        }
        if (!snapshot.dates().contains(date)) {
            throw new MathException("the table " + table + " has no rows on " + date);
        }
        ColumnBlock block;
        try {
            block = snapshot.columns(date, asks);
        } catch (IOException e) {
            throw new MathException("could not read the lake columns of the table " + table + ": " + e.getMessage());
        }
        Map<String, ColumnAsk> byColumn = new java.util.HashMap<>();
        asks.forEach(a -> byColumn.put(a.column(), a));
        List<Column> out = new ArrayList<>();
        for (String c : columns) {
            if (c.equals(id)) {
                out.add(Column.strings(c, block.ids()));
                continue;
            }
            ColumnAsk a = byColumn.get(c);
            ColumnType t = types.get(c);
            if (t == ColumnType.STRING) {
                out.add(text(c, block.texts().get(a.path())));
            } else if (t == ColumnType.DOUBLE) {
                out.add(Column.doubles(c, Vec.of(block.numbers().get(a.path()))));
            } else {
                out.add(integers(c, block.numbers().get(a.path())));
            }
        }
        Frame f = Frame.of(out);
        return visibleRows == null ? f : f.take(visibleRows);
    }

    private static Column text(String name, String[] v) {
        boolean[] keep = new boolean[v.length];
        boolean nulls = false;
        String[] safe = new String[v.length];
        for (int i = 0; i < v.length; i++) {
            keep[i] = v[i] != null;
            nulls |= v[i] == null;
            safe[i] = v[i] == null ? "" : v[i];
        }
        Column c = Column.strings(name, safe);
        return nulls ? c.withValidity(keep) : c;
    }

    private static Column integers(String name, double[] v) {
        long[] out = new long[v.length];
        boolean[] keep = new boolean[v.length];
        boolean nulls = false;
        for (int i = 0; i < v.length; i++) {
            double d = v[i];
            if (Double.isNaN(d)) {
                nulls = true;
                continue;
            }
            if (d != Math.rint(d) || Math.abs(d) >= EXACT) {
                throw new MathException("column " + name + " row " + i + " holds " + d + ", which is not an integer a double carries exactly (beyond 2^53); the lake hands integers as numbers");
            }
            out[i] = (long) d;
            keep[i] = true;
        }
        Column c = Column.longs(name, out);
        return nulls ? c.withValidity(keep) : c;
    }
}
