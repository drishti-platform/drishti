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
package com.ash.drishtiplatform.framework.server.model.mq;

import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.model.dataset.Node;
import com.ash.drishtiplatform.framework.server.model.expr.Expressions;
import com.ash.drishtiplatform.framework.server.model.layer.ModelDef;
import com.ash.drishtiplatform.framework.server.model.layer.ResolvedDataset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Object-level security (docs/architecture/ARCHITECTURE.md §28 section 5.1, "hidden-for"): for a reader, a column hidden by its dataset or the model, a measure the
 * model hides, and every measure that reads a hidden column <em>do not exist</em>: absent from {@code describe}, unknown to DEL and Drishti SQL, and a model
 * query naming one is refused {@code DRS-9163} "not available to your role" (never with its definition, its columns or who may see it). Hidden measures are
 * kept as {@code measure:<name>}.
 */
public final class ObjectSecurity {

    public static final String MEASURE = "measure:";

    private ObjectSecurity() {}

    /** The fields ({@code alias.column}) and measures ({@code measure:<name>}) hidden from a reader holding {@code roles}. */
    public static Set<String> hidden(ModelView v, Set<String> roles) {
        Set<String> out = new LinkedHashSet<>();
        v.datasets().forEach((alias, r) -> datasetHidden(alias, r, roles, out));
        for (ModelDef.HiddenFor h : v.def().semantics().hiddenFor()) {
            if (h.roles().stream().anyMatch(roles::contains)) {
                out.addAll(h.fields());
                h.measures().forEach(m -> out.add(MEASURE + m));
            }
        }
        if (out.isEmpty()) {
            return out;
        }
        Dataset flat = v.flat();
        for (String m : flat.measures().keySet()) {                            // a measure that reads a hidden column is hidden too
            if (reads(flat, m, out, new LinkedHashSet<>())) {
                out.add(MEASURE + m);
            }
        }
        return out;
    }

    private static void datasetHidden(String alias, ResolvedDataset r, Set<String> roles, Set<String> out) {
        if (r != null && r.def().security().hiddenRoles().stream().anyMatch(roles::contains)) {
            r.def().security().hiddenColumns().forEach(c -> out.add(alias + "." + c));
        }
    }

    private static boolean reads(Dataset flat, String measure, Set<String> hidden, Set<String> seen) {
        Dataset.Measure m = flat.measures().get(measure);
        if (m == null || !seen.add(measure)) {
            return false;
        }
        if (hidden.contains(MEASURE + measure)) {
            return true;
        }
        if (m.expr() == null) {
            return m.inputs().stream().anyMatch(hidden::contains);
        }
        try {
            return Node.anyMatch(Expressions.node(m.expr()), x -> x instanceof Node.Ref r && r.parts().size() >= 2 && hidden.contains(r.parts().get(0) + "." + r.parts().get(1))
                    || x instanceof Node.MeasureRef mr && reads(flat, mr.name(), hidden, seen));
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * The measures a model hides for some roles whose columns those roles still see ({@code DRS-9132}, a warning): with the columns visible, a default measure
     * ({@code sum of notional}) or a query's {@code define} works out the same number, so hiding the measure alone does not keep it from them. The warning
     * names the columns to hide too (the designer offers it as one click).
     */
    public static List<com.ash.drishtiplatform.framework.server.model.dataset.DatasetParser.Problem> reachable(ModelDef m, Map<String, ResolvedDataset> resolved) {
        List<com.ash.drishtiplatform.framework.server.model.dataset.DatasetParser.Problem> out = new ArrayList<>();
        List<ModelDef.HiddenFor> all = m.semantics().hiddenFor();
        for (int i = 0; i < all.size(); i++) {
            ModelDef.HiddenFor h = all.get(i);
            Set<String> hiddenToo = new LinkedHashSet<>(h.fields());
            resolved.forEach((alias, r) -> datasetHidden(alias, r, Set.copyOf(h.roles()), hiddenToo));
            for (String name : h.measures()) {
                Set<String> cols = new LinkedHashSet<>();
                columnsOf(m, name, cols, new LinkedHashSet<>());
                List<String> open = cols.stream().filter(c -> !hiddenToo.contains(c)).toList();
                if (!open.isEmpty()) {
                    out.add(new com.ash.drishtiplatform.framework.server.model.dataset.DatasetParser.Problem("warning", "DRS-9132", "security.hidden-for" + (all.size() > 1 ? "[" + i + "]" : "") + ".measures",
                            "hidden measure '" + name + "' still reachable through " + open + ": the roles " + h.roles() + " still see those columns, so a default measure or "
                                    + "a define over them works out the same number; hide the columns too (fields: " + open + ")"));
                }
            }
        }
        return out;
    }

    /** The columns ({@code alias.column}) a model measure reads, through the measures it names. */
    private static void columnsOf(ModelDef m, String measure, Set<String> into, Set<String> seen) {
        ModelDef.Meas x = m.measures().get(measure);
        if (x == null || !seen.add(measure)) {
            return;
        }
        x.inputs().stream().filter(c -> c.contains(".")).forEach(into::add);
        if (x.expr() == null) {
            return;
        }
        try {
            Node.walk(Expressions.node(x.expr()), n -> {
                if (n instanceof Node.Ref r && r.parts().size() >= 2) {
                    into.add(r.parts().get(0) + "." + r.parts().get(1));
                } else if (n instanceof Node.MeasureRef mr) {
                    columnsOf(m, mr.name(), into, seen);
                }
            });
        } catch (RuntimeException e) {
            // Check reports the expression
        }
    }

    /** Refuses a query that names a field or measure hidden from the reader, as if it did not exist ({@code DRS-9152}). */
    public static void check(ModelView v, ModelQuery q, Set<String> hidden) {
        if (hidden.isEmpty()) {
            return;
        }
        Map<String, String> ids = v.ids();
        List<MqException.Problem> out = new ArrayList<>();
        for (int i = 0; i < q.fields().size(); i++) {
            field(ids.getOrDefault(q.fields().get(i), q.fields().get(i)), "select.fields[" + i + "]", hidden, out);
        }
        for (int i = 0; i < q.measures().size(); i++) {
            measure(ids.getOrDefault(q.measures().get(i), q.measures().get(i)), "select.measures[" + i + "]", hidden, out);
        }
        for (int i = 0; i < q.where().size(); i++) {
            ModelQuery.Where w = q.where().get(i);
            field(ids.getOrDefault(w.field(), w.field()), "where[" + i + "].field", hidden, out);
            if (w.by() != null) {
                measure(ids.getOrDefault(w.by(), w.by()), "where[" + i + "].by", hidden, out);
            }
        }
        for (int i = 0; i < q.having().size(); i++) {
            measure(ids.getOrDefault(q.having().get(i).measure(), q.having().get(i).measure()), "having[" + i + "].measure", hidden, out);
        }
        for (int i = 0; i < q.sort().size(); i++) {
            String by = ids.getOrDefault(q.sort().get(i).by(), q.sort().get(i).by());
            if (by.contains(".")) {
                field(by, "sort[" + i + "].by", hidden, out);
            } else {
                measure(by, "sort[" + i + "].by", hidden, out);
            }
        }
        q.define().forEach((name, expr) -> {
            try {
                Node.walk(Expressions.node(Expressions.withMeasureNames(expr, ids)), x -> {
                    if (x instanceof Node.Ref r && r.parts().size() >= 2) {
                        field(r.parts().get(0) + "." + r.parts().get(1), "define." + name, hidden, out);
                    } else if (x instanceof Node.MeasureRef mr) {
                        measure(mr.name(), "define." + name, hidden, out);
                    }
                });
            } catch (RuntimeException e) {
                // the validator reports the expression
            }
        });
        if (!out.isEmpty()) {
            throw new MqException(out);
        }
    }

    private static void field(String f, String path, Set<String> hidden, List<MqException.Problem> out) {
        String[] p = f.split("\\.");
        if (p.length >= 2 && hidden.contains(p[0] + "." + p[1])) {
            out.add(MqException.Problem.of("DRS-9163", path, "the field '" + f + "' is not available to your role"));
        }
    }

    private static void measure(String m, String path, Set<String> hidden, List<MqException.Problem> out) {
        if (hidden.contains(MEASURE + m)) {
            out.add(MqException.Problem.of("DRS-9163", path, "the measure '" + m + "' is not available to your role"));
        }
    }
}
