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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * {@code describe_data}: the tables the caller may use, as the caller sees them (design 3.1, 3.3). A table the caller may not read is not
 * here, so it answers as an unknown one; a masked column is named and flagged, never shown a value; a figure of a risk table is flagged
 * {@code additive: false} unless its contract says sums of it mean something (D7). The contract's words go out by default; with
 * {@code words} false (D14 (b), for strict sites) only names and types do, besides the flags that protect. No value, no sample row.
 */
public final class GenUiTables {

    public static final int DEFAULT_LIMIT = 20;
    public static final int MAX_LIMIT = 50;

    private final GenUiData data;
    private final boolean words;

    public GenUiTables(GenUiData data, boolean words) {
        this.data = data;
        this.words = words;
    }

    /** {@code {tables[...], more}}: the caller's tables whose words match {@code query} (every word of it, anywhere), in this domain, at most {@code limit}. */
    public Map<String, Object> list(Principal who, String query, String domain, Integer limit) {
        int max = limit == null ? DEFAULT_LIMIT : limit;
        if (max < 1 || max > MAX_LIMIT) {
            throw GenUiException.bad("limit is a whole number from 1 to " + MAX_LIMIT);
        }
        if (query != null && query.length() > 400) {
            throw GenUiException.bad("query is at most 400 characters");
        }
        Set<String> wanted = tokens(query);
        List<GenUiData.Table> mine = new ArrayList<>();
        Map<GenUiData.Table, Integer> score = new LinkedHashMap<>();
        for (GenUiData.Table t : data.tables(who)) {
            if (domain != null && !domain.isBlank() && (t.domain() == null || !t.domain().equalsIgnoreCase(domain.strip()))) {
                continue;
            }
            int s = score(t, wanted);
            if (s >= 0) {
                mine.add(t);
                score.put(t, s);
            }
        }
        if (!wanted.isEmpty()) {
            mine.sort(Comparator.comparingInt((GenUiData.Table t) -> -score.get(t)).thenComparing(GenUiData.Table::name));
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (GenUiData.Table t : mine.subList(0, Math.min(max, mine.size()))) {
            out.add(json(t));
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("tables", out);
        r.put("more", mine.size() > max);
        return r;
    }

    /** One table by name with its whole column list: {@code {tables:[it], more:false}}, or empty when the caller has no such table (unknown and unseen alike). */
    public Optional<Map<String, Object>> one(Principal who, String name) {
        return data.tables(who).stream().filter(t -> t.name().equals(name)).findFirst().map(t -> {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("tables", List.of(json(t)));
            r.put("more", false);
            return r;
        });
    }

    /** Words found in a table's name, title, words and columns: how many of the wanted ones, or -1 when one is missing. */
    private int score(GenUiData.Table t, Set<String> wanted) {
        if (wanted.isEmpty()) {
            return 0;
        }
        StringBuilder text = new StringBuilder(" ").append(t.name()).append(' ');
        if (words) {
            text.append(t.title()).append(' ').append(t.words() == null ? "" : t.words()).append(' ');
        }
        for (GenUiData.Col c : t.columns()) {
            text.append(c.name()).append(' ');
            if (words && c.words() != null) {
                text.append(c.words()).append(' ');
            }
        }
        Set<String> have = tokens(text.toString().replace('_', ' '));
        int hits = 0;
        for (String w : wanted) {
            if (have.stream().anyMatch(h -> h.startsWith(w) || w.startsWith(h) && h.length() > 2)) {
                hits++;
            } else {
                return -1;
            }
        }
        return hits;
    }

    private static Set<String> tokens(String s) {
        Set<String> out = new TreeSet<>();
        if (s != null) {
            for (String w : s.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
                if (w.length() > 1) {
                    out.add(w);
                }
            }
        }
        return out;
    }

    private Map<String, Object> json(GenUiData.Table t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", t.name());
        if (words) {
            m.put("title", t.title());
            if (t.words() != null) {
                m.put("in-words", t.words());
            }
            if (t.grain() != null) {
                m.put("grain", t.grain());
            }
        }
        m.put("live", t.live());
        if (t.feed() != null) {                                  // a live table whose source has a feed: its state, never an event or a row
            Map<String, Object> fm = new LinkedHashMap<>();
            fm.put("state", t.feed().state());
            if (t.feed().since() != null) {
                fm.put("since", t.feed().since());
            }
            m.put("feed", fm);
        }
        m.put("dated", t.dated());
        List<Map<String, Object>> cols = new ArrayList<>();
        for (GenUiData.Col c : t.columns()) {
            Map<String, Object> cm = new LinkedHashMap<>();
            cm.put("name", c.name());
            cm.put("type", c.type());
            if (words && c.unit() != null) {
                cm.put("unit", c.unit());
            }
            if (c.masked()) {
                cm.put("masked", true);
            }
            if (c.figure() && (t.risk() || c.additive() != null)) {
                cm.put("additive", t.nonAdditive(c) ? false : Boolean.TRUE.equals(c.additive()));
            }
            if (words && c.words() != null && !c.masked()) {
                cm.put("in-words", c.words());
            }
            if (c.ref() != null && !c.masked()) {
                Map<String, Object> ref = new LinkedHashMap<>();
                ref.put("kind", c.ref().kind());
                if (c.ref().id() != null) {
                    ref.put("id", c.ref().id());
                }
                cm.put("ref", ref);
            }
            cols.add(cm);
        }
        m.put("columns", cols);
        m.put("source", Map.of("table", t.name()));
        return m;
    }
}
