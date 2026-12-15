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
import com.ash.drishtiplatform.lake.spi.Column;
import com.ash.drishtiplatform.lake.spi.ColumnType;
import com.ash.drishtiplatform.lake.spi.Columns;
import java.lang.reflect.Proxy;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A {@link TableSnapshot} for one date that answers the five reads {@link LakeFrames} makes (columns, id column, promoted paths, dates, and
 * {@code columns(date, asks)}); any other read is an error. It records the arrays it handed over.
 */
final class FakeSnapshot {

    final AtomicReference<ColumnBlock> handed = new AtomicReference<>();
    final TableSnapshot snapshot;

    FakeSnapshot(LocalDate date, Map<String, ColumnType> types, String[] ids, Map<String, double[]> numbers, Map<String, String[]> texts) {
        Columns cols = Columns.of(types.entrySet().stream().map(e -> new Column(e.getKey(), e.getValue())).toList());
        Map<String, String> promoted = new LinkedHashMap<>();
        types.keySet().stream().filter(c -> !c.equals("ID")).forEach(c -> promoted.put(c.replace("__", "."), c));
        this.snapshot = (TableSnapshot) Proxy.newProxyInstance(TableSnapshot.class.getClassLoader(), new Class<?>[] {TableSnapshot.class}, (p, m, a) -> {
            switch (m.getName()) {
                case "columns":
                    if (a == null) {
                        return cols;
                    }
                    @SuppressWarnings("unchecked") List<ColumnAsk> asks = (List<ColumnAsk>) a[1];
                    Map<String, double[]> n = new LinkedHashMap<>();
                    Map<String, String[]> t = new LinkedHashMap<>();
                    for (ColumnAsk k : asks) {
                        if (k.numeric()) {
                            n.put(k.path(), numbers.get(k.column()));
                        } else {
                            t.put(k.path(), texts.get(k.column()));
                        }
                    }
                    ColumnBlock b = new ColumnBlock(ids, n, t);
                    handed.set(b);
                    return b;
                case "idColumn":
                    return "ID";
                case "promoted":
                    return promoted;
                case "dates":
                    return new TreeSet<>(List.of(date));
                default:
                    throw new UnsupportedOperationException(m.getName());
            }
        });
    }
}
