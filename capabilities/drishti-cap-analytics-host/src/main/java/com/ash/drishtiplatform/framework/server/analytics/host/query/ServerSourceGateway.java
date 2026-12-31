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

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.engine.time.BusinessDates;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The engine's way to the data on the server: the connectors by their logical names ({@code config/connectors/<name>.yaml}), through the
 * connector registry, and the router for the slow path of reading documents. There is no BI-only route to a store (ARCHITECTURE.md §28 › Rūpaka: the original design and every phase as built, section 6.1).
 */
public final class ServerSourceGateway implements SourceGateway {

    private final SourceRegistry registry;
    private final SourceRouter router;
    private final BusinessDates dates;
    private final QueryProperties props;
    private final com.ash.drishtiplatform.framework.engine.live.TopicHub hub;

    public ServerSourceGateway(SourceRegistry registry, SourceRouter router, BusinessDates dates, QueryProperties props) {
        this(registry, router, dates, props, null);
    }

    /** @param hub the live views' topics: with it, a live table shares each entity's one source subscription with the views that show it (null: the router is asked directly) */
    public ServerSourceGateway(SourceRegistry registry, SourceRouter router, BusinessDates dates, QueryProperties props, com.ash.drishtiplatform.framework.engine.live.TopicHub hub) {
        this.registry = registry;
        this.router = router;
        this.dates = dates;
        this.props = props;
        this.hub = hub;
    }

    /** How long a query waits for a named connector that is being (re)started: its drain and its start. */
    static final java.time.Duration RESTART_WAIT = java.time.Duration.ofSeconds(30);

    @Override
    public Optional<SourcePlugin> plugin(String connector, String kind) {
        if (connector != null && !connector.isBlank()) {
            Optional<SourcePlugin> named = registry.connector(connector, RESTART_WAIT);       // a connector restarting is waited for, not reported as not running
            if (named.isEmpty()) {
                String why = registry.connectorStatuses().containsKey(connector) ? " (" + registry.connectorStatuses().get(connector).state().toLowerCase() + ")" : " (no such connector)";
                throw new DrishtiException(ErrorCode.QUERY_SOURCE, "connector '" + connector + "' is not running" + why + ": check Admin, Connectors");
            }
            return named;
        }
        List<SourcePlugin> readers = router.readers(kind);                                // the kind's sources as the resolution orders them
        return readers.stream().filter(p -> !p.manifest().kinds().isEmpty())
                .max(Comparator.comparingInt((SourcePlugin p) -> p.columnar(kind).size())).or(() -> readers.stream().findFirst());
    }

    @Override
    public List<SourcePlugin> plugins(String connector, String kind) {
        if (connector == null || connector.isBlank()) {
            List<SourcePlugin> union = router.unionOf(kind);
            if (!union.isEmpty()) {
                return union;
            }
        }
        return SourceGateway.super.plugins(connector, kind);
    }

    @Override
    public String editRevision(String kind) {
        return router.editRevision(kind);
    }

    @Override
    public com.ash.drishtiplatform.framework.engine.source.Overrides overrides(String kind, Collection<String> paths, LocalDate date) {
        return router.overrides(kind, paths, asOf(date));
    }

    @Override
    public List<EntityRef> ids(String kind, LocalDate date, int limit) {
        List<EntityHit> hits = router.search(kind, "", limit, props.recordReadBudget(), asOf(date));
        return hits.stream().map(EntityHit::ref).toList();
    }

    @Override
    public Map<EntityRef, EntityDocument> read(Collection<EntityRef> refs, LocalDate date) {
        AsOf at = asOf(date);
        corrections(refs, at);                                  // a table is built from these: refused when the corrections cannot be read
        return router.fetchAll(refs, props.recordReadBudget(), at);
    }

    /**
     * Write-back's corrections of each kind among {@code refs} (one cached read per kind). A table is built from the records read here, so
     * when the corrections cannot be read the read is refused ({@link com.ash.drishtiplatform.framework.engine.source.CorrectionsUnreadable}),
     * never answered with the source's values.
     */
    private Map<String, com.ash.drishtiplatform.framework.engine.source.Overrides> corrections(Collection<EntityRef> refs, AsOf at) {
        Map<String, com.ash.drishtiplatform.framework.engine.source.Overrides> out = new java.util.HashMap<>();
        for (EntityRef r : refs) {
            out.computeIfAbsent(r.kind(), k -> router.overrides(k, null, at));
        }
        return out;
    }

    @Override
    public List<EntityRef> ids(List<SourcePlugin> plugins, String kind, LocalDate date, int limit) {
        if (plugins == null || plugins.isEmpty()) {
            return ids(kind, date, limit);
        }
        AsOf at = asOf(date);
        java.util.LinkedHashSet<EntityRef> out = new java.util.LinkedHashSet<>();
        for (SourcePlugin p : plugins) {
            int left = limit - out.size();
            if (left <= 0) {
                break;
            }
            List<EntityHit> hits = p.manifest().capabilities().dated() ? p.search(kind, "", left, at) : p.search(kind, "", left);
            hits.forEach(h -> out.add(h.ref()));
        }
        return List.copyOf(out);
    }

    @Override
    public Map<EntityRef, EntityDocument> read(List<SourcePlugin> plugins, Collection<EntityRef> refs, LocalDate date) {
        if (plugins == null || plugins.isEmpty()) {
            return read(refs, date);
        }
        AsOf at = asOf(date);
        Map<EntityRef, EntityDocument> out = new java.util.LinkedHashMap<>();
        // write-back's corrections, as the router's reads (a gateway with no router, over given plugins only, has none)
        com.ash.drishtiplatform.framework.engine.source.DocumentLayer layer = router == null ? null : router.layer();
        Map<String, com.ash.drishtiplatform.framework.engine.source.Overrides> laid = router == null ? Map.of() : corrections(refs, at);
        for (EntityRef r : refs) {
            for (SourcePlugin p : plugins) {
                Optional<EntityDocument> d;
                try {
                    d = p.manifest().capabilities().dated() ? p.fetch(r, at) : p.fetch(r);
                } catch (Exception e) {                // this connector does not hold it (or failed): as the router, the row is left out
                    d = Optional.empty();
                }
                if (d.isPresent()) {
                    out.put(r, layer != null && laid.get(r.kind()).has(r.id()) ? layer.apply(d.get(), at) : d.get());
                    break;
                }
            }
        }
        return out;
    }

    @Override
    public com.ash.drishtiplatform.api.Subscription subscribe(String connector, EntityRef ref, java.util.function.Consumer<EntityDocument> listener) {
        if (connector != null && !connector.isBlank()) {
            Optional<SourcePlugin> named = registry.connector(connector, RESTART_WAIT);
            if (named.isPresent()) {
                try {
                    return named.get().subscribe(ref, listener);
                } catch (UnsupportedOperationException e) {
                    return com.ash.drishtiplatform.api.Subscription.NONE;                      // the connector cannot push: the table is read again on a timer
                }
            }
        }
        return hub != null ? hub.subscribe(ref, listener) : router.subscribe(ref, listener);
    }

    /**
     * The as-of a read is made at. No date: live, today's business date. A date: exactly that date, never rolled to a business day. The
     * engine reads a date for a partition it files under that date, and the date is one a source said it holds ({@code heldDates},
     * {@code latestDate}) or the one a query asked, already checked; data does land on a holiday or a weekend of the server's calendar (a
     * load on Thanksgiving, another market's business day), and rolling it back here read the day before: 0 rows for a date the source
     * holds, filed as that date's empty partition. A future date, or one before the history window, is still refused.
     */
    private AsOf asOf(LocalDate date) {
        if (date == null) {
            return dates.resolve(AsOf.LATEST);
        }
        AsOf checked = dates.resolve(AsOf.of(date));                 // refuses a future date or one before the history window
        return new AsOf(date, checked.knownAt(), false);
    }

    @Override
    public LocalDate currentDate() {
        return dates.current();
    }

    @Override
    public com.ash.drishtiplatform.rachana.el.BusinessCalendar calendar() {
        return dates.calendar();
    }
}
