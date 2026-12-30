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
package com.ash.drishtiplatform.framework.server.genui;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.preview.ReadContract;
import com.ash.drishtiplatform.api.kernel.preview.ReadProvider;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The window of a published read over rows a provider has built (KV-D1 D1-8): equality filters, free-text search on the read's {@code search:}
 * columns, sort on declared columns (empty cells last), then the window. The one place every service-backed read uses.
 */
public final class ReadWindow {

    private ReadWindow() {}

    /** Filters, search, sort and the window over rows already built, on declared columns. */
    public static ReadProvider.Page window(List<Map<String, Object>> all, ReadContract read, ReadProvider.Query q, Set<String> unsortable, String version) {
        for (ReadProvider.Sort s : q.sort()) {
            if (unsortable.contains(s.column())) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "the read " + read.name() + " cannot sort by " + s.column());
            }
        }
        for (String f : q.filters().keySet()) {
            if (unsortable.contains(f)) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "the read " + read.name() + " cannot filter on " + f);
            }
        }
        String needle = q.search().toLowerCase(Locale.ROOT);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> r : all) {
            if (!needle.isEmpty() && read.search().stream().noneMatch(c -> r.get(c) != null && String.valueOf(r.get(c)).toLowerCase(Locale.ROOT).contains(needle))) {
                continue;
            }
            if (q.filters().entrySet().stream().allMatch(f -> matches(r.get(f.getKey()), f.getValue()))) {
                rows.add(r);
            }
        }
        Comparator<Map<String, Object>> order = null;
        for (ReadProvider.Sort s : q.sort()) {
            Comparator<Map<String, Object>> c = (a, b) -> compare(sortKey(a.get(s.column())), sortKey(b.get(s.column())));
            c = s.descending() ? c.reversed() : c;
            order = order == null ? c : order.thenComparing(c);
        }
        if (order == null) {
            order = Comparator.comparing(r -> String.valueOf(r.get(read.key())));
        }
        rows.sort(order);
        int from = Math.min(q.start(), rows.size());
        int to = Math.min(rows.size(), from + q.size());
        return new ReadProvider.Page(new ArrayList<>(rows.subList(from, to)), rows.size(), version);
    }

    /** Equality: a list cell matches when it holds the value; a list filter means "any of". */
    public static boolean matches(Object cell, Object filter) {
        if (filter instanceof List<?> any) {
            return any.stream().anyMatch(f -> matches(cell, f));
        }
        if (cell instanceof Collection<?> c) {
            return c.stream().anyMatch(x -> String.valueOf(x).equals(String.valueOf(filter)));
        }
        if (cell instanceof Number n && filter instanceof BigDecimal b) {
            return new BigDecimal(n.toString()).compareTo(b) == 0;
        }
        return cell != null && String.valueOf(cell).equals(String.valueOf(filter));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static int compare(Comparable x, Comparable y) {
        if (x == null || y == null) {
            return x == y ? 0 : x == null ? 1 : -1;                  // empty cells last
        }
        try {
            return x.compareTo(y);
        } catch (ClassCastException e) {
            return String.valueOf(x).compareTo(String.valueOf(y));
        }
    }

    @SuppressWarnings({"rawtypes"})
    private static Comparable sortKey(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Collection<?> c) {
            return String.join(",", c.stream().map(String::valueOf).sorted().toList());
        }
        if (v instanceof Number n) {
            return new BigDecimal(n.toString());
        }
        return v instanceof Comparable cmp ? cmp : String.valueOf(v);
    }
}
