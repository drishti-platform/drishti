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
package com.ash.drishtiplatform.framework.server.genui.sandbox;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * The windows of a code panel's reads over one staged table (gate GB, bridge condition 1). A panel asks for a window of at most 500 rows up to
 * 120 times a minute; the table is staged once and each window is cut from it, never staged again per window:
 *
 * <ul>
 *   <li>A staged table is kept, briefly, under the data service's own version of the read ({@code TablesService.version}: the table, the
 *       business date, the source's data version and the person with their roles and attributes), so two people never share an entry and a
 *       new version of the data is a new entry. A read whose version cannot be known is staged every time (as the pivot does).</li>
 *   <li>A table larger than {@code maxRows} is refused in words ({@code BR-413}), never cut short.</li>
 * </ul>
 *
 * Bounded: at most {@code entries} staged tables, each for at most {@code ttlMs}; the oldest goes first.
 */
public final class SandboxReads {

    /** One staged table: its columns and rows as the person may see them. */
    public record Staged(List<String> columns, List<List<Object>> rows) {}

    /** The data service: the version of a read (null when it cannot be known without reading) and the read itself. */
    public interface Source<W> {
        String version(W who, String table);

        Staged read(W who, String table);
    }

    private record Entry(Staged staged, long at) {}

    private final int entries;
    private final long ttlMs;
    private final long maxRows;
    private final LongSupplier clock;
    private final LinkedHashMap<String, Entry> kept = new LinkedHashMap<>(16, 0.75f, true);

    public SandboxReads(int entries, long ttlMs, long maxRows, LongSupplier clock) {
        this.entries = Math.max(0, entries);
        this.ttlMs = Math.max(0, ttlMs);
        this.maxRows = Math.max(1, maxRows);
        this.clock = clock;
    }

    /** One window of the table, read as {@code who}; the total is the table's row count. */
    public <W> SandboxData.Rows window(Source<W> source, W who, String table, int start, int size) {
        Staged s = staged(source, who, table);
        List<Map<String, Object>> rows = new ArrayList<>();
        long end = Math.min(s.rows().size(), (long) start + size);
        for (int i = start; i < end; i++) {
            List<Object> row = s.rows().get(i);
            Map<String, Object> m = new LinkedHashMap<>();
            for (int c = 0; c < s.columns().size() && c < row.size(); c++) {
                m.put(s.columns().get(c), row.get(c));
            }
            rows.add(m);
        }
        return new SandboxData.Rows(rows, s.rows().size());
    }

    /** How many staged tables are kept now (for the tests). */
    public synchronized int kept() {
        return kept.size();
    }

    private <W> Staged staged(Source<W> source, W who, String table) {
        String version = source.version(who, table);
        long now = clock.getAsLong();
        if (version != null && entries > 0) {
            synchronized (this) {
                Entry e = kept.get(version);
                if (e != null && now - e.at() <= ttlMs) {
                    return e.staged();
                }
                kept.remove(version);
            }
        }
        Staged s = source.read(who, table);
        if (s.rows().size() > maxRows) {
            throw new SandboxData.Refused("BR-413", "the table has more than " + maxRows + " rows (drishti.genui.code.bridge.max-rows): a code panel reads a smaller table");
        }
        if (version != null && entries > 0) {
            synchronized (this) {
                kept.put(version, new Entry(s, now));
                kept.values().removeIf(x -> now - x.at() > ttlMs);
                while (kept.size() > entries) {
                    kept.remove(kept.keySet().iterator().next());
                }
            }
        }
        return s;
    }
}
