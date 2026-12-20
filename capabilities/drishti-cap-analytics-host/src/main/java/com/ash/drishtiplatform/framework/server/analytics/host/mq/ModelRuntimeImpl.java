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

import com.ash.drishtiplatform.api.analytics.ModelQuery;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.items.ItemStore;
import com.ash.drishtiplatform.framework.server.analytics.host.query.DatasetService;
import com.ash.drishtiplatform.framework.server.analytics.host.query.SqlCompiler;
import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.model.dataset.Dialect;
import com.ash.drishtiplatform.framework.server.model.dataset.Masks;
import com.ash.drishtiplatform.framework.server.model.mq.ModelCatalog;
import com.ash.drishtiplatform.framework.server.model.mq.ModelRuntime;
import com.ash.drishtiplatform.framework.server.model.mq.ModelSources;
import com.ash.drishtiplatform.framework.server.model.mq.ModelView;
import com.ash.drishtiplatform.framework.server.model.mq.QueryCaller;
import com.ash.drishtiplatform.framework.server.model.mq.QueryResult;
import com.ash.drishtiplatform.rachana.el.BusinessCalendar;
import java.time.LocalDate;

/**
 * Where the model capability's bound questions run: the dataset service answers them, and the model's staged datasets (other questions' answers, connector
 * queries, Python Transforms) are asked as the reader through {@link DatasetSources}.
 */
public final class ModelRuntimeImpl implements ModelRuntime {

    private final DatasetService datasets;
    private final MqService mq;
    private volatile ModelCatalog catalog;

    public ModelRuntimeImpl(DatasetService datasets, MqService mq) {
        this.datasets = datasets;
        this.mq = mq;
    }

    /** The catalogue this runtime serves (set once, right after it is built: the catalogue holds the runtime). */
    public void catalog(ModelCatalog catalog) {
        this.catalog = catalog;
    }

    @Override
    public QueryCaller caller(Principal p, Dataset ds) {
        return datasets.caller(p, ds);
    }

    @Override
    public void requireNotLimited(Principal p, Dataset ds) {
        datasets.requireNotLimited(p, ds);
    }

    @Override
    public void requireReviewed(Principal p, com.ash.drishtiplatform.framework.identity.items.ItemStore.Item item, Dataset ds) {
        datasets.requireReviewed(p, item, ds);
    }

    @Override
    public LocalDate currentDate() {
        return datasets.currentDate();
    }

    @Override
    public BusinessCalendar calendar() {
        return datasets.calendar();
    }

    @Override
    public QueryResult queryItem(Principal p, ItemStore.Item item, ModelQuery q, boolean explain) {
        return datasets.queryItem(p, item, q, explain);
    }

    @Override
    public QueryResult queryWith(Principal p, ItemStore.Item item, Dataset ds, String salt, ModelQuery q, boolean explain) {
        return datasets.queryWith(p, item, ds, salt, q, explain);
    }

    @Override
    public QueryResult queryModel(Principal p, ModelView v, Dataset ds, String hash, ModelQuery q, boolean explain) {
        // connector, Python and model-answer datasets are staged, as the reader
        DatasetSources staged = ModelSources.aliases(v).isEmpty() ? null : new DatasetSources(catalog, datasets, mq, p, v, q);
        return datasets.queryModel(p, v.id(), v.key(), ds, hash, q, explain, staged);
    }

    @Override
    public void viewed(Principal p, ModelView v, Dataset ds, ModelQuery q, java.util.List<String> tables, int rows) {
        DatasetSources staged = ModelSources.aliases(v).isEmpty() ? null : new DatasetSources(catalog, datasets, mq, p, v, q);
        datasets.viewed(p, v.id(), ds, q, "model " + q.fields().size() + " fields, " + q.measures().size() + " measures", tables, rows, staged);
    }

    @Override
    public Object footprint(Principal p, ModelView v, Dataset ds, String hash, ModelQuery q) {
        return datasets.footprint(p, v.id(), v.key(), ds, hash, q);
    }

    @Override
    public boolean measureMasked(Dataset flat, String measure, Masks masks) {
        return new SqlCompiler(flat, Dialect.DUCKDB).measureMasked(measure, masks);
    }

    @Override
    public long generation(String id, String key, Dataset flat) {
        return datasets.generation(id, key, flat);
    }

    @Override
    public long generationAt(String key, Dataset flat, LocalDate date) {
        return datasets.generationAt(key, flat, date);
    }

    @Override
    public long liveGeneration(String key, String table) {
        return datasets.liveGeneration(key, table);
    }
}
