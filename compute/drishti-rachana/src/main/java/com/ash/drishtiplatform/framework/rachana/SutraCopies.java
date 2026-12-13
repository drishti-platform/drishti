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
package com.ash.drishtiplatform.framework.rachana;

import com.ash.drishtiplatform.rachana.model.Column;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.PanelKind;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rachana.model.Wiring;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The one way the host copies a Sutra it has changed in part (a layout filled and labelled, a panel taken out as under construction, the title read
 * alone): every other member travels, including what the compile keeps for itself under {@code $} keys and {@code data}: its level, declarations,
 * state, page arguments, page, overlays and libraries. A copy that names only the listed members leaves a level 1.4 Sutra without them.
 *
 * <p>Passing {@code s.extensions()} on is not enough: Core's map lists only the profiles' keys (it reads as empty for a Sutra that has none), and a
 * constructor handed an empty-looking map starts again from none, so the compiled keys are read one by one here and put in a plain map.
 */
public final class SutraCopies {

    /** The keys the compile keeps for itself, which Core's extensions map reads but does not list. */
    private static final String[] COMPILED = {Sutra.LIBRARIES, Sutra.DECLARATIONS, Sutra.LEVEL, Sutra.STATE, Sutra.ARGS, Sutra.PAGE, Sutra.SUBMIT, Sutra.OVERLAYS,
            Sutra.ADVISORIES, Sutra.PLACES, com.ash.drishtiplatform.rachana.model.DataEntry.KEY};

    private SutraCopies() {}

    /** The extensions of {@code s} for a copy: the profiles' keys and every compiled key it holds. */
    public static Map<String, Object> extensions(Sutra s) {
        Map<String, Object> out = new LinkedHashMap<>(s.extensions());
        for (String k : COMPILED) {
            Object v = s.extension(k);
            if (v != null) {
                out.put(k, v);
            }
        }
        return out;
    }

    /** {@code c} under another label and everything else as written (sub, route, bar, heat, icon, grid words included). */
    public static Column relabelled(Column c, String label) {
        return new Column(label, c.bind(), c.fmt(), c.tone(), c.total(), c.link(), c.sub(), c.route(), c.bar(), c.heat(), c.icon(), c.gw());
    }

    /** {@code c} without its total and everything else as written. */
    public static Column withoutTotal(Column c) {
        return new Column(c.label(), c.bind(), c.fmt(), c.tone(), false, c.link(), c.sub(), c.route(), c.bar(), c.heat(), c.icon(), c.gw());
    }

    /** {@code p} with its columns replaced and everything else as written (source line included). */
    public static Panel withColumns(Panel p, List<Column> columns) {
        return withColumns(p, columns, p.body(), p.parts());
    }

    /** {@code p} with its columns, body and parts replaced and everything else as written (key, options, wiring and source line included). */
    public static Panel withColumns(Panel p, List<Column> columns, Panel body, List<Panel> parts) {
        return new Panel(p.id(), p.kind(), p.title(), p.key(), p.code(), p.area(), p.infer(), columns, body, p.options(), p.location(), parts, p.wiring(), p.srcLine());
    }

    /** {@code p} with its options replaced and everything else as written (source line included). */
    public static Panel withOptions(Panel p, Map<String, Object> options) {
        return new Panel(p.id(), p.kind(), p.title(), p.key(), p.code(), p.area(), p.infer(), p.columns(), p.body(), options, p.location(), p.parts(), p.wiring(), p.srcLine());
    }

    /** {@code p} under another key and everything else as written (source line included). */
    public static Panel withKey(Panel p, String key) {
        return new Panel(p.id(), p.kind(), p.title(), key, p.code(), p.area(), p.infer(), p.columns(), p.body(), p.options(), p.location(), p.parts(), p.wiring(), p.srcLine());
    }

    /** {@code p} shown as a key-value panel of {@code columns} with {@code options}: no body, parts or wiring; its identity, place and source line as written. */
    public static Panel asKeyValue(Panel p, List<Column> columns, Map<String, Object> options) {
        return new Panel(p.id(), PanelKind.KV, p.title(), p.key(), p.code(), p.area(), false, columns, null, options, p.location(), List.of(), Wiring.NONE, p.srcLine());
    }
}
