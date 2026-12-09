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
package com.ash.drishtiplatform.framework.inference;

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.framework.rachana.LiveCompiler;
import com.ash.drishtiplatform.rachana.el.EvalContext;
import com.ash.drishtiplatform.rachana.format.Formats;
import com.ash.drishtiplatform.rachana.model.Column;
import com.ash.drishtiplatform.rachana.model.Match;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.PanelKind;
import com.ash.drishtiplatform.rachana.model.StripItem;
import com.ash.drishtiplatform.rachana.model.Sutra;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Sutra ⊕ inference. With a Sutra, the Sutra wins: inference only fills panels that ask for it
 * ({@code infer: true}) or that leave their columns unstated. Without one, the whole layout is inferred.
 */
public final class LayoutMerger {

    private final InferenceEngine engine;
    private final LiveCompiler el;
    private final Formats formats;

    /** The page sections packs contribute to a kind ({@link SutraRegistry#sectionsFor}); none until the server wires them. */
    private volatile java.util.function.Function<String, List<Sutra>> sections = k -> List.of();

    public LayoutMerger(InferenceEngine engine, LiveCompiler el, Formats formats) {
        this.engine = engine;
        this.el = el;
        this.formats = formats;
    }

    /** Wires the sections source: the registry's {@code sectionsFor} (only packs that are on contribute). */
    public LayoutMerger sections(java.util.function.Function<String, List<Sutra>> source) {
        this.sections = source == null ? k -> List.of() : source;
        return this;
    }

    /** The ids of the sections of {@code kind} now offered: part of a layout's cache key, so a pack switch or a changed section rebuilds it. */
    public List<String> sectionIds(String kind) {
        return sections.apply(kind).stream().map(Sutra::id).toList();
    }

    /**
     * The section panels of a kind, each shown only where its section's {@code match.where} holds: the condition is joined to the panel's own
     * {@code when} (a panel option read per record), so the layout stays the same for every record of one shape.
     */
    private List<Panel> sectionPanels(String kind) {
        List<Panel> out = new ArrayList<>();
        for (Sutra sec : sections.apply(kind)) {
            String where = sec.match().where();
            for (Panel p : sec.panels()) {
                String own = p.option(Panel.WHEN).orElse(null);
                String when = where == null || where.isBlank() ? own : own == null ? where : "(" + where + ") && (" + own + ")";
                if (when == null || when.equals(own)) {
                    out.add(p);
                    continue;
                }
                Map<String, Object> options = new LinkedHashMap<>(p.options());
                options.put(Panel.WHEN, when);
                out.add(new Panel(p.id(), p.kind(), p.title(), p.key(), p.code(), p.area(), p.infer(), p.columns(), p.body(), options, p.location(), p.parts(), p.wiring()));
            }
        }
        return out;
    }

    public EffectiveLayout merge(Optional<Sutra> sutra, DataNode doc, String kind) {
        if (sutra.isEmpty()) {
            InferredLayout inf = engine.infer(doc, kind);
            List<Panel> all = new ArrayList<>(inf.panels());
            all.addAll(sectionPanels(kind));
            Sutra s = new Sutra("inferred-" + kind, 0, "inferred", new Match(kind, null, 0), inf.title(), inf.strip(), all,
                    Map.of("F9", "raw"), Rules.INFERRED);
            return new EffectiveLayout(s, "inference only", true, inf.explanations());
        }
        Sutra s = sutra.get();
        Map<String, String> why = new LinkedHashMap<>();
        List<Panel> panels = new ArrayList<>();
        for (Panel p : s.panels()) {
            panels.add(labelled(fill(p, doc, why)));
        }
        for (Panel p : sectionPanels(kind)) {                          // what the packs that are on add to this kind's page
            panels.add(labelled(fill(p, doc, why)));
        }
        List<StripItem> strip = s.strip().stream().map(i -> i.label() != null ? i
                : new StripItem(labelOf(i.bind()), i.bind(), i.fmt(), i.tone(), i.emphasis(), i.location())).toList();
        boolean inferred = !why.isEmpty() || panels.stream().anyMatch(p -> p.kind() == PanelKind.LINKS);
        Sutra effective = new Sutra(s.name(), s.version(), s.domain(), s.match(), s.title(), strip, panels, s.keys(), s.location(), s.description(), s.controls(), s.layout(), s.phone(), com.ash.drishtiplatform.framework.rachana.SutraCopies.extensions(s));     // its level, declarations, state, args, page and overlays travel
        return new EffectiveLayout(effective, "Sutra " + s.name() + " v" + s.version() + (inferred ? " + inference" : ""), inferred, why);
    }

    @SuppressWarnings("ReferenceEquality")   // unchanged parts are the same objects: reuse the panel as it is
    private Panel fill(Panel p, DataNode doc, Map<String, String> why) {
        Panel body = p.body() == null ? null : fillBody(p, doc, why);
        List<Column> cols = p.columns();
        boolean wants = p.infer() || cols.isEmpty();
        if (cols.isEmpty() && wants && p.option("rows").isPresent()) {
            DataNode rows = rows(p.option("rows").get(), doc);
            if (p.kind() == PanelKind.TABLE || p.kind() == PanelKind.LADDER) {
                cols = engine.columns().forRows(rows);
            } else if (p.kind() == PanelKind.KV) {
                cols = engine.columns().forObject(rows, "@.");
            }
            if (!cols.isEmpty()) {
                why.put(p.id(), "ColumnInference: " + cols.size() + " fields from " + p.option("rows").get());
            }
        }
        List<Panel> parts = p.parts().stream().map(x -> fill(x, doc, why)).toList();
        if (cols == p.columns() && body == p.body() && parts.equals(p.parts())) {
            return p;
        }
        return new Panel(p.id(), p.kind(), p.title(), p.key(), p.code(), p.area(), p.infer(), cols, body, p.options(), p.location(), parts, p.wiring());
    }

    private Panel fillBody(Panel tabs, DataNode doc, Map<String, String> why) {
        Panel b = tabs.body();
        if (!b.columns().isEmpty() || tabs.option("each").isEmpty()) {
            return b;
        }
        DataNode first = rows(tabs.option("each").get(), doc).get(0);
        List<Column> cols = engine.columns().forObject(first, "@.");
        why.put(tabs.id(), "ColumnInference: " + cols.size() + " fields per element");
        return new Panel(b.id(), b.kind(), b.title(), b.key(), b.code(), b.area(), b.infer(), cols, b.body(), b.options(), b.location());
    }

    private static final java.util.regex.Pattern FIELD = java.util.regex.Pattern.compile("[$@](?:\\.[A-Za-z_][A-Za-z0-9_]*|\\[[^\\]]*\\])*");

    /**
     * A label nobody wrote: the name of the field the expression reads (its last path segment), in words, with the
     * packs' vocabulary: {@code $.regulatory.uti} reads as {@code UTI}, {@code @.payDate} as {@code Pay date}.
     */
    static String labelOf(String bind) {
        var m = FIELD.matcher(bind == null ? "" : bind);
        if (m.find()) {
            String path = m.group();
            String[] parts = path.replaceAll("\\[[^\\]]*\\]", "").split("\\.");
            String last = parts[parts.length - 1];
            if (!last.isEmpty() && !last.equals("$") && !last.equals("@")) {
                return Semantics.humanize(last);
            }
        }
        return bind == null ? "" : bind;
    }

    private static Panel labelled(Panel p) {
        boolean missing = p.columns().stream().anyMatch(c -> c.label() == null)
                || p.body() != null && p.body().columns().stream().anyMatch(c -> c.label() == null)
                || !p.parts().isEmpty();
        if (!missing) {
            return p;
        }
        Panel body = p.body() == null ? null : labelled(p.body());
        List<Column> cols = p.columns().stream().map(c -> c.label() != null ? c
                : new Column(labelOf(c.bind()), c.bind(), c.fmt(), c.tone(), c.total(), c.link())).toList();
        return new Panel(p.id(), p.kind(), p.title(), p.key(), p.code(), p.area(), p.infer(), cols, body, p.options(), p.location(),
                p.parts().stream().map(LayoutMerger::labelled).toList(), p.wiring());
    }

    private DataNode rows(String expr, DataNode doc) {
        Object v = el.compile(expr).eval(EvalContext.of(doc, formats));
        return v instanceof DataNode n ? n : DataNode.missing();
    }
}
