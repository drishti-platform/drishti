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
package com.ash.drishtiplatform.framework.server.bi.mq;

import com.ash.drishtiplatform.framework.server.bi.layer.DatasetDef;
import com.ash.drishtiplatform.framework.server.bi.layer.ImplicitModels;
import com.ash.drishtiplatform.framework.server.bi.layer.ResolvedDataset;
import com.ash.drishtiplatform.framework.server.bi.layer.Semver;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Which datasets of a model are staged (their rows are another question's answer: a connector query, a Python Transform, a model's answer, a SQL view or a
 * run snapshot) and the static check that a model does not read its own answer ({@code DRS-9109}). The staging itself, which asks the inner questions, is
 * the server's {@code DatasetSources}.
 */
public final class ModelSources {

    private static final Set<String> STAGED = Set.of(DatasetDef.Source.MODEL, DatasetDef.Source.CONNECTOR, DatasetDef.Source.PYTHON, DatasetDef.Source.SQL,
            DatasetDef.Source.RUN);
    private static final int DEPTH = 8;

    private ModelSources() {
    }

    /** The aliases of a model whose dataset's rows are staged (a connector query, a Python Transform, a model's answer). */
    public static Set<String> aliases(ModelView v) {
        Set<String> out = new LinkedHashSet<>();
        v.datasets().forEach((alias, r) -> {
            if (type(r) != null) {
                out.add(alias);
            }
        });
        return out;
    }

    /** The staging of a dataset whose rows come from a pack kind and get Python columns ({@code derive: { x: { python } }}, until wave B). */
    public static final String PYTHON_COLUMNS = "python-columns";

    public static String type(ResolvedDataset r) {
        if (r != null && !r.def().derivation().python().isEmpty()) {
            return PYTHON_COLUMNS;
        }
        return r != null && r.def().source() != null && STAGED.contains(r.def().source().type()) ? r.def().source().type() : null;
    }

    private static boolean isModel(ResolvedDataset r) {
        return DatasetDef.Source.MODEL.equals(type(r)) || DatasetDef.Source.SQL.equals(type(r));
    }


    // ---- the static check --------------------------------------------------------------------------------------------

    /**
     * Whether a model ({@code model:<name>}) or a dataset's implicit model ({@code dataset:<name>}) reaches itself through datasets whose source is a model:
     * the path, in words, when it does. Walks the published items (at most eight steps).
     */
    public static Optional<String> cycle(ModelCatalog catalog, String start, Map<String, ResolvedDataset> datasets) {
        List<String> path = new ArrayList<>();
        path.add(start);
        return walk(catalog, datasets, path);
    }

    private static String alias(Map<String, ResolvedDataset> datasets, ResolvedDataset r) {
        return datasets.entrySet().stream().filter(e -> e.getValue() == r).map(Map.Entry::getKey).findFirst().orElse(r.def().name());
    }

    private static Optional<String> walk(ModelCatalog catalog, Map<String, ResolvedDataset> datasets, List<String> path) {
        if (path.size() > DEPTH) {
            return Optional.empty();
        }
        for (ResolvedDataset r : datasets.values()) {
            String here = "dataset:" + r.def().name();
            if (path.size() > 1 && path.contains(here)) {
                return Optional.of(words(path, here));
            }
            if (!isModel(r)) {
                continue;
            }
            String ref = r.def().source().model();
            List<String> next = new ArrayList<>(path);
            if (!next.contains(here)) {
                next.add(here);
            }
            List<Map<String, ResolvedDataset>> targets = new ArrayList<>();
            String target;
            if (ref.startsWith(ImplicitModels.QUERY_PREFIX)) {
                String name = ref.substring(ImplicitModels.QUERY_PREFIX.length());
                target = "dataset:" + name;
                catalog.resolveDataset(name, Semver.Range.ANY, new LinkedHashSet<>(), new ArrayList<>()).ifPresent(d -> targets.add(Map.of(name, d)));
            } else {
                Semver.Ref parsed = Semver.Ref.parse(ref);
                String name = parsed == null ? ref : parsed.name();
                target = "model:" + name;
                targets.addAll(catalog.publishedModels(name));
            }
            if (next.contains(target)) {
                String asks = String.valueOf(r.def().source().modelQuery());
                if (r.def().source().modelQuery() != null && target.startsWith("model:") && !asks.contains(r.def().name()) && !asks.contains(alias(datasets, r) + ".")) {
                    continue;                                                      // a calculated table may be related in the model that produces it when its query does not read it
                }
                return Optional.of(words(next, target));
            }
            next.add(target);
            for (Map<String, ResolvedDataset> t : targets) {
                Optional<String> found = walk(catalog, t, next);
                if (found.isPresent()) {
                    return found;
                }
            }
        }
        return Optional.empty();
    }

    private static String words(List<String> path, String back) {
        List<String> all = new ArrayList<>(path);
        all.add(back);
        return "a model cannot read its own answer: " + String.join(" -> ", all);
    }
}
