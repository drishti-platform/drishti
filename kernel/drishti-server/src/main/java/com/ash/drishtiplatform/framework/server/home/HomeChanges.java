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
package com.ash.drishtiplatform.framework.server.home;

import com.ash.drishtiplatform.api.kernel.api.home.HomeFigures;
import com.ash.drishtiplatform.api.kernel.api.home.HomeData;
import com.ash.drishtiplatform.api.kernel.api.home.HomeDefinition;
import com.ash.drishtiplatform.api.kernel.api.home.HomeTable;
import com.ash.drishtiplatform.api.kernel.api.home.MeasureSource;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * "Changed since the cut-off" while no {@code changes} engine is hosted (ROLE_HOME_SUTRAS.md 4; TODO(R2) the hosted engine replaces this): each
 * followed measure of each subject as the person sees it now and on the previous business day, kept when the move passes the measure's
 * thresholds (or the subject is new or gone), and WHY = the largest moves of the subjects one level beneath it (a desk's books), each the
 * engine's own figure ({@link MeasureSource#beneath}). Nothing is attributed or estimated here: the drivers are the children's own moves, said
 * as such, not a decomposition.
 */
final class HomeChanges {

    /** Most rows the panel gets (largest relative moves first). */
    static final int MOST = 12;

    /** Children named in a WHY. */
    static final int WHY_PARTS = 3;

    private HomeChanges() {}

    static List<Map<String, Object>> moves(HomeTable.Context c, Map<String, MeasureSource> sources, String since) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (HomeDefinition.Follow f : c.home().measures().follow()) {
            MeasureSource s = HomeSources.find(sources, f.engine());
            if (s == null || !s.on()) {
                continue;
            }
            Map<String, Double> now = byName(s.values(c.person(), f.measure(), f.subjects(), c.today()));
            Map<String, Double> then = byName(s.values(c.person(), f.measure(), f.subjects(), c.previous()));
            if (now.isEmpty() || then.isEmpty()) {
                continue;                                       // a day the engine holds nothing for is not a day of moves: no "new" for every subject
            }
            Set<String> subjects = new LinkedHashSet<>(now.keySet());
            subjects.addAll(then.keySet());
            for (String subject : subjects) {
                Double a = then.get(subject), b = now.get(subject);
                String kind;
                double change;
                if (a != null && b != null) {
                    change = b - a;
                    if (change == 0 || Math.abs(change) < f.minAbs() || a != 0 && Math.abs(change / a) < f.minRel()) {
                        continue;
                    }
                    kind = "move";
                } else {
                    kind = a == null ? "new" : "removed";
                    change = (b == null ? 0 : b) - (a == null ? 0 : a);
                }
                String why = "move".equals(kind) ? why(c, s, f, subject) : kind.equals("new") ? "new since the cut-off" : "gone since the cut-off";
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("SUBJECT", subject);
                m.put("SUBJECT_KIND", f.subjects());
                m.put("MEASURE", f.measure());
                m.put("KIND", kind);
                m.put("THEN", a);
                m.put("NOW", b);
                m.put("CHANGE", change);
                m.put("CHANGE_PCT", a == null || a == 0 ? null : change / Math.abs(a));
                m.put("THEN_TEXT", HomeFigures.text(a, f.fmt()));
                m.put("NOW_TEXT", HomeFigures.text(b, f.fmt()));
                m.put("CHANGE_CELL", HomeFigures.toned(change, f.fmt()));
                m.put("WHY", why);
                m.put("SINCE", since);
                m.put("COMMAND", f.open().replace("{subject}", subject));
                out.add(m);
            }
        }
        out.sort(Comparator.comparingDouble((Map<String, Object> m) -> -rank(m)));
        return out.size() > MOST ? new ArrayList<>(out.subList(0, MOST)) : out;
    }

    /** A move's weight for the order: its relative size (a new or gone subject first). */
    private static double rank(Map<String, Object> m) {
        return m.get("CHANGE_PCT") instanceof Double p ? Math.abs(p) : Double.MAX_VALUE / 2;
    }

    /** The largest moves of the subjects beneath, in the measure's format ("B-101 +2.1m · B-204 −0.4m"); "" when the engine names none. */
    static String why(HomeTable.Context c, MeasureSource s, HomeDefinition.Follow f, String subject) {
        Map<String, Double> now = byName(s.beneath(c.person(), f.measure(), f.subjects(), subject, c.today()));
        Map<String, Double> then = byName(s.beneath(c.person(), f.measure(), f.subjects(), subject, c.previous()));
        List<Map.Entry<String, Double>> moves = new ArrayList<>();
        Set<String> keys = new LinkedHashSet<>(now.keySet());
        keys.addAll(then.keySet());
        for (String k : keys) {
            double d = now.getOrDefault(k, 0.0) - then.getOrDefault(k, 0.0);
            if (d != 0) {
                moves.add(Map.entry(k, d));
            }
        }
        moves.sort(Comparator.comparingDouble((Map.Entry<String, Double> e) -> -Math.abs(e.getValue())));
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, Double> e : moves.subList(0, Math.min(WHY_PARTS, moves.size()))) {
            parts.add(e.getKey() + " " + HomeFigures.delta(e.getValue(), f.fmt()));
        }
        return String.join(" · ", parts);
    }

    private static Map<String, Double> byName(List<HomeData.MeasureValue> values) {
        Map<String, Double> out = new LinkedHashMap<>();
        values.forEach(v -> out.put(v.subject(), v.value()));
        return out;
    }
}
