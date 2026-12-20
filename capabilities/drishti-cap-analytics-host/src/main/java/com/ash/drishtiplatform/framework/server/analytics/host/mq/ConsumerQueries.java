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
package com.ash.drishtiplatform.framework.server.analytics.host.mq;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.items.ItemStore;
import com.ash.drishtiplatform.framework.server.analytics.host.query.DatasetService;
import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.model.dataset.Resolver;
import com.ash.drishtiplatform.framework.server.model.mq.ModelCatalog;
import com.ash.drishtiplatform.framework.server.model.mq.ModelQuery;
import com.ash.drishtiplatform.framework.server.model.mq.ModelReader;
import com.ash.drishtiplatform.framework.server.model.mq.ModelView;
import com.ash.drishtiplatform.framework.server.model.mq.MqBound;
import com.ash.drishtiplatform.framework.server.model.mq.MqException;
import com.ash.drishtiplatform.framework.server.model.mq.QueryResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The consumers' path onto the model query language (docs/architecture/ARCHITECTURE.md §28 › The model layer: the specification of wave W1, sections 4.1 and 5.9, wave W1 package S5). A report visual (and
 * through it exports, subscriptions, boards, live tiles and embeds), an Analyse extract, an alert, a dataset test and an AI answer still build the engine
 * request they always built; here it becomes a model query on the dataset's model (the implicit model of a {@code rachana: 2} dataset, the compatibility
 * reader's model of a version-1 one) and goes through the one validator and compiler, as the reader. The endpoints keep their shapes: the answer is the
 * engine's result with the query's warnings added, plus the canonical model query that ran.
 */
public final class ConsumerQueries implements DatasetService.ModelGateway {

    private final ModelCatalog catalog;
    private final MqService mq;

    public ConsumerQueries(ModelCatalog catalog, MqService mq) {
        this.catalog = catalog;
        this.mq = mq;
    }

    @Override
    public DatasetService.Asked ask(Principal p, ItemStore.Item item, com.ash.drishtiplatform.api.analytics.ModelQuery q, boolean explain) {
        if (catalog.isVersion1(p, item)) {
            return new DatasetService.Asked(catalog.askVersion1(p, item, q, explain), null);   // a 2.1 live dataset's reports, until wave W3
        }
        try {
            MqBound b = catalog.bindItem(p, item);
            MqService.Ran ran = mq.run(b, of(b.view(), q), explain, true);
            return new DatasetService.Asked(ran.withWarnings(), ran.canonical());
        } catch (MqException e) {
            throw e.legacy();                                          // the endpoint's code as before; the problems keep the language's codes and fixes
        }
    }

    @Override
    public QueryResult detail(Principal p, ItemStore.Item item, com.ash.drishtiplatform.api.analytics.ModelQuery q) {
        if (catalog.isVersion1(p, item)) {
            return catalog.askVersion1(p, item, q, false);
        }
        MqBound b = catalog.bindItem(p, item);
        return seen(b, q);
    }

    private static QueryResult seen(MqBound b, com.ash.drishtiplatform.api.analytics.ModelQuery q) {
        QueryResult r = b.runner().run(b.view().flat(), q, false);
        b.runner().viewed(b.view().flat(), q, r.meta() == null ? List.of() : r.meta().tables(), r.rows());
        return r;
    }

    @Override
    public QueryResult detailModel(Principal p, String model, String consumer, com.ash.drishtiplatform.api.analytics.ModelQuery q) {
        MqBound b = consumer == null ? catalog.bind(p, model) : catalog.bindVia(p, model, consumer);
        return seen(b, q);
    }

    @Override
    public com.ash.drishtiplatform.framework.server.model.mq.LoadedDataset loadedModel(Principal p, String model, String consumer) {
        MqBound b = consumer == null ? catalog.bind(p, model) : catalog.bindVia(p, model, consumer);
        ModelView v = b.view();
        return new com.ash.drishtiplatform.framework.server.model.mq.LoadedDataset(v.id(), v.key(), v.flat(), v.hash());
    }

    @Override
    public DatasetService.Asked askModel(Principal p, String model, com.ash.drishtiplatform.api.analytics.ModelQuery q, boolean explain) {
        try {
            MqBound b = catalog.bind(p, model);
            ModelQuery mq0 = of(b.view(), q).withModel(model);
            MqService.Ran ran = mq.run(b, mq0, explain, true);
            return new DatasetService.Asked(ran.withWarnings(), ran.canonical());
        } catch (MqException e) {
            throw e.legacy();
        }
    }

    @Override
    public java.util.Optional<com.ash.drishtiplatform.framework.server.analytics.host.query.Footprints.Footprint> footprint(Principal p, ItemStore.Item item, com.ash.drishtiplatform.api.analytics.ModelQuery q) {
        try {
            if (catalog.isVersion1(p, item)) {
                return java.util.Optional.empty();
            }
            MqBound b = catalog.bindItem(p, item);
            return mq.footprint(b, of(b.view(), q));
        } catch (RuntimeException e) {
            return java.util.Optional.empty();                               // not sized: it runs as before and says why if it fails
        }
    }

    @Override
    public java.util.Optional<com.ash.drishtiplatform.framework.server.analytics.host.query.Footprints.Footprint> footprintModel(Principal p, String model, String consumer, Map<String, String> define,
            Map<String, Object> params, com.ash.drishtiplatform.api.analytics.ModelQuery q) {
        try {
            MqBound b = consumer == null ? catalog.bind(p, model) : catalog.bindVia(p, model, consumer);
            ModelQuery mq0 = withDefine(of(b.view(), q).withModel(model), define);
            return mq.footprint(b, params == null || params.isEmpty() ? mq0 : withParams(mq0, params));
        } catch (RuntimeException e) {
            return java.util.Optional.empty();
        }
    }

    @Override
    public java.util.Optional<DatasetService.AccessProfile> accessProfile(Principal p, ItemStore.Item item) {
        try {
            return catalog.isVersion1(p, item) ? java.util.Optional.empty() : java.util.Optional.of(profile(catalog.bindItem(p, item)));
        } catch (RuntimeException e) {
            return java.util.Optional.empty();                               // not told: the answer stays personal
        }
    }

    @Override
    public java.util.Optional<DatasetService.AccessProfile> accessProfileModel(Principal p, String model, String consumer) {
        try {
            return java.util.Optional.of(profile(consumer == null ? catalog.bind(p, model) : catalog.bindVia(p, model, consumer)));
        } catch (RuntimeException e) {
            return java.util.Optional.empty();
        }
    }

    private static DatasetService.AccessProfile profile(MqBound b) {
        return new DatasetService.AccessProfile(b.signature(), b.view().hash(), b.personal());
    }

    @Override
    public Dataset dataset(Principal p, String model) {
        return catalog.bind(p, model).view().flat();
    }

    @Override
    public Dataset dataset(Principal p, String model, String consumer) {
        return catalog.bindVia(p, model, consumer).view().flat();
    }

    @Override
    public DatasetService.Asked askModel(Principal p, String model, String consumer, com.ash.drishtiplatform.api.analytics.ModelQuery q, boolean explain) {
        return askModel(p, model, consumer, Map.of(), q, explain);
    }

    @Override
    public DatasetService.Asked askModel(Principal p, String model, String consumer, Map<String, String> define, com.ash.drishtiplatform.api.analytics.ModelQuery q, boolean explain) {
        try {
            MqBound b = consumer == null ? catalog.bind(p, model) : catalog.bindVia(p, model, consumer);
            ModelQuery mq0 = withDefine(of(b.view(), q).withModel(model), define);
            MqService.Ran ran = mq.run(b, mq0, explain, true);
            return new DatasetService.Asked(ran.withWarnings(), ran.canonical());
        } catch (MqException e) {
            throw e.legacy();
        }
    }

    @Override
    public DatasetService.Asked askModel(Principal p, String model, String consumer, Map<String, String> define, Map<String, Object> params, com.ash.drishtiplatform.api.analytics.ModelQuery q, boolean explain) {
        if (params == null || params.isEmpty()) {
            return askModel(p, model, consumer, define, q, explain);
        }
        try {
            MqBound b = consumer == null ? catalog.bind(p, model) : catalog.bindVia(p, model, consumer);
            ModelQuery mq0 = withParams(withDefine(of(b.view(), q).withModel(model), define), params);
            MqService.Ran ran = mq.run(b, mq0, explain, true);
            return new DatasetService.Asked(ran.withWarnings(), ran.canonical());
        } catch (MqException e) {
            throw e.legacy();
        }
    }

    @Override
    public Map<String, com.ash.drishtiplatform.framework.server.model.layer.ModelDef.Parameter> parameters(Principal p, String model, String consumer) {
        MqBound b = consumer == null ? catalog.bind(p, model) : catalog.bindVia(p, model, consumer);
        return b.view().def().calculation().parameters();
    }

    /** The query as MQ v2 with the reader's parameter values ({@code params}): what-if values bound into the measures, field parameters' choices. */
    static ModelQuery withParams(ModelQuery q, Map<String, Object> params) {
        Map<String, Object> all = new java.util.LinkedHashMap<>(q.params());
        all.putAll(params);
        return new ModelQuery(2, q.model(), q.define(), q.fields(), q.measures(), q.where(), q.having(), q.time(), q.sort(), q.limit(), q.totals(), q.drill(), q.shape(),
                all, q.options(), q.ext());
    }

    @Override
    public List<com.ash.drishtiplatform.framework.server.model.mq.LoadedDataset> publishedModels() {
        return catalog.publishedLoaded();
    }

    @Override
    public List<ModelReader> readersOf(String name) {
        return catalog.readersOf(name);
    }

    @Override
    public Map<String, Object> describe(Principal p, String model) {
        return catalog.describe(p, model);
    }

    @Override
    public Map<String, Object> describe(Principal p, String model, String consumer) {
        return catalog.describeVia(p, model, consumer);
    }

    @Override
    public Map<String, Object> describe(Principal p, String model, String consumer, String perspective) {
        try {
            return catalog.describe(p, model, perspective);
        } catch (MqException e) {
            if (consumer == null || !"DRS-9151".equals(e.problems().get(0).code())) {
                throw e;
            }
            return catalog.describeVia(p, model, consumer);                    // a reader within the report's envelope: the envelope already narrows it
        }
    }

    @Override
    public List<String> publishProblems(String model) {
        return catalog.publishProblems(model);
    }

    @Override
    public List<String> publishProblems(Principal p, String model) {
        return catalog.publishProblems(p, model);
    }

    /**
     * An engine request as a model query on a model: fields and measures as they are (a field without its table gets the table that has it), a filter on a
     * measure becomes a {@code having} ({@code between} two of them), the dates the {@code time} (one date an as-of, two a window), the sort, limit and layer
     * as they are.
     */
    public static ModelQuery of(ModelView v, com.ash.drishtiplatform.api.analytics.ModelQuery q) {
        Dataset ds = v.flat();
        Resolver resolver = new Resolver(ds);
        List<ModelQuery.Where> where = new ArrayList<>();
        List<ModelQuery.Having> having = new ArrayList<>();
        for (com.ash.drishtiplatform.api.analytics.ModelQuery.Filter f : q.filters()) {
            if (ds.measures().containsKey(f.field())) {
                if ("between".equals(f.op()) && f.values().size() == 2) {
                    having.add(new ModelQuery.Having(f.field(), "ge", List.of(number(f.values().get(0)))));
                    having.add(new ModelQuery.Having(f.field(), "le", List.of(number(f.values().get(1)))));
                } else {
                    having.add(new ModelQuery.Having(f.field(), f.op(), f.values().stream().map(ConsumerQueries::number).toList()));
                }
            } else {
                where.add(ModelQuery.Where.of(qualify(resolver, f.field()), f.op(), f.values()));
            }
        }
        ModelQuery.Time time = ModelQuery.Time.DEFAULT;
        if (q.from() != null) {
            time = q.to() == null || q.from().equals(q.to()) ? new ModelQuery.Time(q.from(), null, null, null, false) : new ModelQuery.Time(null, q.from(), q.to(), null, false);
        }
        List<String> fields = q.fields().stream().map(f -> qualify(resolver, f)).toList();
        List<ModelQuery.Sort> sort = q.orderBy().stream().map(s -> new ModelQuery.Sort(ds.measures().containsKey(s.by()) ? s.by() : qualify(resolver, s.by()), s.desc())).toList();
        return new ModelQuery(1, v.id(), Map.of(), fields, q.measures(), where, having, time, sort, q.limit(), null, null,
                ModelQuery.GROUPED, Map.of(), new ModelQuery.Options(q.layer(), false, "json"));
    }

    /** The query with a report's own measures as its {@code define} (the validator refuses one that shadows a model measure, DRS-9154). */
    static ModelQuery withDefine(ModelQuery q, Map<String, String> define) {
        if (define.isEmpty()) {
            return q;
        }
        Map<String, String> all = new java.util.LinkedHashMap<>(q.define());
        all.putAll(define);
        return new ModelQuery(q.mq(), q.model(), all, q.fields(), q.measures(), q.where(), q.having(), q.time(), q.sort(), q.limit(), q.totals(), q.drill(), q.shape(),
                q.params(), q.options(), q.ext());
    }

    /** A field as {@code table.column[.part]}: as written when it names its table, else with the table that has the column (left as written when none or several do). */
    static String qualify(Resolver r, String field) {
        if (field == null || field.isBlank()) {
            return field;
        }
        try {
            Resolver.ColRef ref = r.resolve(List.of(field.split("\\.", -1)), null);
            if (ref.column() != null && !field.startsWith(ref.table() + ".")) {
                return ref.table() + "." + field;
            }
        } catch (IllegalArgumentException e) {
            // the validator names the problem with its fix
        }
        return field;
    }

    private static Object number(Object v) {
        if (v instanceof String s) {
            try {
                return Double.parseDouble(s.strip());
            } catch (NumberFormatException e) {
                return v;
            }
        }
        return v;
    }
}
