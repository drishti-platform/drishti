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

import com.ash.drishtiplatform.api.analytics.ModelQuery;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.items.ItemStore;
import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.model.dataset.Masks;
import com.ash.drishtiplatform.rachana.el.BusinessCalendar;
import java.time.LocalDate;

/**
 * Where a bound model's questions run (a port: the model capability binds a model to a reader, the analytics side answers). It reads the engine's generations
 * (how fresh the data is) and answers one engine request as the reader. Implemented by the server's dataset service.
 */
public interface ModelRuntime {

    /** The caller as the engine's row rules, masks and roles see them on a dataset. */
    QueryCaller caller(Principal p, Dataset ds);

    /** Refuses a text no one has reviewed over a kind of which a row rule shows the person a part only: its row rules would be their own. */
    void requireNotLimited(Principal p, Dataset ds);

    /** {@link #requireNotLimited} when the item is the person's own or not published. */
    void requireReviewed(Principal p, com.ash.drishtiplatform.framework.identity.items.ItemStore.Item item, Dataset ds);

    /** The current business date. */
    LocalDate currentDate();

    /** The default business calendar. */
    BusinessCalendar calendar();

    /** One engine request on a version-1 dataset item (the compatibility reader's model). */
    QueryResult queryItem(Principal p, ItemStore.Item item, ModelQuery q, boolean explain);

    /** As {@link #queryItem} on the item's dataset with local or guard measures ({@code ds}, told apart by {@code salt}). */
    QueryResult queryWith(Principal p, ItemStore.Item item, Dataset ds, String salt, ModelQuery q, boolean explain);

    /** One engine request on a model's dataset; the datasets whose rows are other questions' answers are staged as the reader. */
    QueryResult queryModel(Principal p, ModelView view, Dataset ds, String hash, ModelQuery q, boolean explain);

    /** The reader was given an answer of the model's dataset that read {@code tables}: the view audit ({@link MqRunner#viewed}). */
    void viewed(Principal p, ModelView view, Dataset ds, ModelQuery q, java.util.List<String> tables, int rows);

    /** What the request would read, from metadata only; opaque to the model layer (the engine's footprint). */
    Object footprint(Principal p, ModelView view, Dataset ds, String hash, ModelQuery q);

    /** Whether a measure reads masked for the reader (its columns, through the measures it is built from). */
    boolean measureMasked(Dataset flat, String measure, Masks masks);

    /** The generation a model's data is at (its layers and live tables). */
    long generation(String id, String key, Dataset flat);

    /** The generation of the data of one business date. */
    long generationAt(String key, Dataset flat, LocalDate date);

    /** The generation of a running live table of a model's (its layer key's). */
    long liveGeneration(String key, String table);
}
