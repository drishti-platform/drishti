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
package com.ash.drishtiplatform.framework.server.analytics.host.query;

import com.ash.drishtiplatform.framework.server.hot.HotRefreshed;
import com.ash.drishtiplatform.framework.server.model.mq.LoadedDataset;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;

/**
 * The freshness push of hot memory (i12 L7): the {@code hot.refreshed} event of a (target, date) rebuilt because its inputs changed becomes one
 * {@link GenerationBus.Notice} of cause {@code refresh} and that date for every model or dataset key that reads one of the event's changed tables, so
 * the standing queries of those keys re-answer under the live-redraw rule (the bus coalesces; a group reading other dates is not moved). A refresh of a
 * table no model or dataset reads notifies nobody. The tables of the event are the hot target's input tables (the lake kinds the datasets' tables read:
 * {@code Dataset.tablesOfKind}), the same lookup a data-load signal uses. A listener never fails the refresh.
 */
public final class HotRefreshNotices {

    private final GenerationBus bus;
    private final Supplier<List<LoadedDataset>> published;
    private final ToLongFunction<String> generation;

    /**
     * @param bus the bus the notices go to
     * @param published every published dataset and model ({@code DatasetService::published}), read at each event
     * @param generation a key's generation now ({@code Layers::generation})
     */
    public HotRefreshNotices(GenerationBus bus, Supplier<List<LoadedDataset>> published, ToLongFunction<String> generation) {
        this.bus = bus;
        this.published = published;
        this.generation = generation;
    }

    /** The {@code hot.refreshed} listener: one notice per key that reads a changed table. Returns the keys notified. */
    public Set<String> onRefreshed(HotRefreshed ev) {
        Set<String> keys = new LinkedHashSet<>();
        if (ev.changedTables() == null || ev.changedTables().isEmpty()) {
            return keys;
        }
        for (LoadedDataset d : published.get()) {
            if (ev.changedTables().stream().anyMatch(t -> !d.dataset().tablesOfKind(t).isEmpty()) && keys.add(d.key())) {
                bus.publish(new GenerationBus.Notice(d.key(), null, "refresh", ev.date(), generation.applyAsLong(d.key()), null));
            }
        }
        return keys;
    }
}
