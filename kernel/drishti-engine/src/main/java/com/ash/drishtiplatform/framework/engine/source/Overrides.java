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
package com.ash.drishtiplatform.framework.engine.source;

import com.ash.drishtiplatform.api.ColumnSet;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * What write-back lays over a kind on a date, as sparse cells (ADMIN_GUIDE.md › The design and its reasons, section 5.2): entity id →
 * field path → value, for a read that does not go document by document (columns, a scan, vectors, a bulk view, the pivot's lake files).
 * The router patches the cells it hands out; a route that hands out files carries these beside them and its one consumer patches by key
 * after the scan. Paths are written as columns are, without {@code $.} ({@code NOTIONAL}, {@code LEG.RATE}); a path into a page's row
 * ({@code TRADES[TRADE_ID=MX-1].NOTIONAL}) never names a column: it is laid over documents, and it {@link #touches} every column under its
 * root, so a file route that reads one is not taken (no cell of a columnar read is patched by it).
 *
 * @param values entity id → path → the value laid over the source's (the newest overlay valid on the date, then the owned value)
 * @param changes the ids of the changes whose values are in {@code values} (what a capture records it computed on)
 * @param revision the kind's write-back revision ({@link DocumentLayer#revision}); empty when nothing was ever written to the kind
 */
public record Overrides(Map<String, Map<String, Object>> values, SortedSet<String> changes, String revision) {

    /** Nothing laid over the kind. */
    public static final Overrides NONE = new Overrides(Map.of(), new TreeSet<>(), "");

    public Overrides {
        values = values == null ? Map.of() : values;
        changes = changes == null ? new TreeSet<>() : changes;
        revision = revision == null ? "" : revision;
    }

    /** A path as columns name it: {@code $.NOTIONAL} and {@code NOTIONAL} are the same field. */
    public static String plain(String path) {
        return path != null && path.startsWith("$.") ? path.substring(2) : path;
    }

    public boolean isEmpty() {
        return values.isEmpty();
    }

    /** True when the entity has a value laid over one of its fields. */
    public boolean has(String id) {
        return values.containsKey(id);
    }

    /** The entity's laid-over values by path (empty when none). */
    public Map<String, Object> of(String id) {
        Map<String, Object> m = values.get(id);
        return m == null ? Map.of() : m;
    }

    /** Every path some entity has a value laid over. */
    public Set<String> paths() {
        Set<String> out = new LinkedHashSet<>();
        values.values().forEach(m -> out.addAll(m.keySet()));
        return out;
    }

    /**
     * True when a value is laid over one of these paths (a file route must then be patched, or not taken). A path into a page's row
     * ({@code TRADES[TRADE_ID=MX-1].NOTIONAL}) names no column, so it touches every column under its root ({@code TRADES},
     * {@code TRADES.NOTIONAL}, ...): a file route that reads one of those is not taken, as the file holds the row as the source wrote it.
     */
    public boolean touches(Collection<String> paths) {
        if (values.isEmpty()) {
            return false;
        }
        if (paths == null) {
            return true;
        }
        Set<String> laid = paths();
        for (String p : paths) {
            for (String l : laid) {
                if (under(l, p)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * True when the laid-over path {@code laid} bears on the asked path {@code asked}: the same field, or {@code laid} is a path into a
     * page's row ({@code TRADES[TRADE_ID=MX-1].NOTIONAL}) and {@code asked} is its root or a column under it.
     */
    public static boolean under(String laid, String asked) {
        String l = plain(laid);
        String a = plain(asked);
        if (l == null || a == null) {
            return false;
        }
        if (l.equals(a)) {
            return true;
        }
        int b = l.indexOf('[');
        if (b <= 0) {
            return false;
        }
        String root = l.substring(0, b);
        return a.equals(root) || a.startsWith(root + ".") || a.startsWith(root + "[");
    }

    /** True when {@code laid} bears on one of the asked paths ({@link #under}); null asks every path. */
    public static boolean wanted(String laid, Collection<String> asked) {
        if (asked == null) {
            return true;
        }
        for (String a : asked) {
            if (under(laid, a)) {
                return true;
            }
        }
        return false;
    }

    /** Only the paths asked (null: all), and only the entities left with a value on one of them (a row path stays with its root, {@link #under}). */
    public Overrides only(Collection<String> paths) {
        if (paths == null || values.isEmpty()) {
            return this;
        }
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        values.forEach((id, m) -> {
            Map<String, Object> kept = new LinkedHashMap<>();
            m.forEach((p, v) -> {
                if (wanted(p, paths)) {
                    kept.put(p, v);
                }
            });
            if (!kept.isEmpty()) {
                out.put(id, kept);
            }
        });
        return new Overrides(out, changes, revision);
    }

    /**
     * The set with the laid-over values in its cells. The source's arrays are never written (a connector may keep them cached): a column
     * that holds a laid-over value is copied once, so the cost is one copy per corrected column plus one look-up per corrected entity. A
     * number laid over a number column stays a number; a value whose type differs from its column makes the column mixed.
     */
    public ColumnSet patch(ColumnSet set) {
        if (set == null || values.isEmpty()) {
            return set;
        }
        Map<String, double[]> numbers = null;
        Map<String, String[]> texts = null;
        Map<String, Object[]> mixed = null;
        for (int i = 0; i < set.ids().length; i++) {
            Map<String, Object> m = values.get(set.ids()[i]);
            if (m == null) {
                continue;
            }
            for (Map.Entry<String, Object> e : m.entrySet()) {
                String path = e.getKey();
                if (!set.has(path)) {
                    continue;
                }
                if (numbers == null) {
                    numbers = new LinkedHashMap<>(set.numbers());
                    texts = new LinkedHashMap<>(set.texts());
                    mixed = new LinkedHashMap<>(set.mixed());
                }
                Object v = e.getValue();
                if (numbers.containsKey(path) && (v == null || v instanceof Number)) {
                    double[] col = numbers.get(path);
                    if (col == set.numbers().get(path)) {
                        col = col.clone();
                        numbers.put(path, col);
                    }
                    col[i] = v == null ? Double.NaN : ((Number) v).doubleValue();
                } else if (texts.containsKey(path) && !(v instanceof Number)) {
                    String[] col = texts.get(path);
                    if (col == set.texts().get(path)) {
                        col = col.clone();
                        texts.put(path, col);
                    }
                    col[i] = text(v);
                } else {
                    Object[] col = mixed.get(path);
                    if (col == null || col == set.mixed().get(path)) {
                        Object[] was = col;
                        col = new Object[set.size()];
                        for (int j = 0; j < col.length; j++) {
                            col[j] = was != null ? was[j] : set.value(path, j);
                        }
                        numbers.remove(path);
                        texts.remove(path);
                        mixed.put(path, col);
                    }
                    col[i] = v == null ? null : v instanceof Number n ? (Object) n.doubleValue() : text(v);
                }
            }
        }
        if (numbers == null) {
            return set;
        }
        return new ColumnSet(set.ids(), numbers, texts, set.businessDate(), set.incomplete(), mixed);
    }

    /**
     * One row's text columns with the laid-over values ({@code texts} as a source hands them to a vector sink); the same array, untouched,
     * when the entity has none on these names. A copy is returned otherwise, as the source reuses its array for the next row.
     */
    public String[] patchTexts(String id, List<String> names, String[] texts) {
        Map<String, Object> m = values.get(id);
        if (m == null || texts == null) {
            return texts;
        }
        String[] out = null;
        for (int k = 0; k < names.size() && k < texts.length; k++) {
            String p = plain(names.get(k));
            if (m.containsKey(p)) {
                if (out == null) {
                    out = texts.clone();
                }
                out[k] = text(m.get(p));
            }
        }
        return out == null ? texts : out;
    }

    /** A value as a text column holds it (a number without a trailing {@code .0} when whole). */
    public static String text(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Double d && d == Math.rint(d) && !Double.isInfinite(d) && Math.abs(d) < 1e15) {
            return Long.toString(d.longValue());
        }
        return String.valueOf(v);
    }

    /** What a capture records about the corrections it computed on: the revision and the change ids (empty map when none). */
    public Map<String, Object> provenance() {
        if (changes.isEmpty() && revision.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("revision", revision);
        m.put("changes", List.copyOf(changes));
        m.put("entities", values.size());
        return m;
    }
}
