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
package com.ash.drishtiplatform.framework.engine.source;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.api.Subscription;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * A named connector: one configured instance of a plugin ({@code drishti.sources.connectors.<name>}), so a pack
 * or a site can run the same plugin several times (a Delta Lake per domain, two databases) under distinct names.
 * The manifest carries the connector's name, and {@code kinds}, when set, limits what it serves. Its {@link SourceShape} ({@code where},
 * {@code set}, {@code map}) shapes every record it serves, the same for every plugin; a connector of a trading system that is switched off
 * ({@link SourceSystems}) serves nothing, and no connector serves a row of a system that is off.
 */
final class ConnectorInstance implements SourcePlugin, com.ash.drishtiplatform.framework.common.support.HotDeclares {

    private final String name;
    private final Set<String> kinds;
    private final SourcePlugin delegate;
    private final SourceShape shape;
    private final SourceSystems systems;

    /** The plugin instance this connector runs. */
    SourcePlugin delegate() {
        return delegate;
    }

    ConnectorInstance(String name, Set<String> kinds, SourcePlugin delegate) {
        this(name, kinds, delegate, SourceShape.NONE, null);
    }

    ConnectorInstance(String name, Set<String> kinds, SourcePlugin delegate, SourceShape shape, SourceSystems systems) {
        this.name = name;
        this.kinds = Set.copyOf(kinds);
        this.delegate = delegate;
        this.shape = shape == null ? SourceShape.NONE : shape;
        this.systems = systems;
    }

    /** How this connector shapes what it reads. */
    SourceShape shape() {
        return shape;
    }

    /** True when the trading system this connector feeds is switched off: it serves nothing until it is on again. */
    boolean switchedOff() {
        return systems != null && shape.system().map(systems::off).orElse(false);
    }

    /** Nothing to shape and no system off: every call goes to the plugin as it is. */
    private boolean plain() {
        return shape.none() && (systems == null || systems.off().isEmpty());
    }

    /** The record as this connector serves it; null when its where leaves it out or its system is off. */
    private EntityDocument shaped(EntityDocument d) {
        if (d == null || plain()) {
            return d;
        }
        if (switchedOff()) {
            return null;
        }
        EntityDocument out = shape.apply(d);
        if (out != null && !out.deleted() && systems != null && !systems.off().isEmpty() && out.data() != null
                && systems.off(out.data().get(SourceShape.SOURCE_SYSTEM).asText())) {
            return null;
        }
        return out;
    }

    /**
     * The record as the store holds it, before {@code map} and {@code set} (Raw JSON shows the source's native record); empty when the
     * connector would not serve it.
     */
    Optional<EntityDocument> fetchNative(EntityRef ref, AsOf asOf) throws Exception {
        if (!serves(ref.kind()) || switchedOff()) {
            return Optional.empty();
        }
        Optional<EntityDocument> d = asOf == null ? delegate.fetch(ref) : delegate.fetch(ref, asOf);
        return d.filter(x -> shaped(x) != null);
    }

    @Override
    public PluginManifest manifest() {
        PluginManifest m = delegate.manifest();
        Set<String> served = kinds.isEmpty() ? m.kinds() : kinds;
        return new PluginManifest(name, m.version(), served, m.capabilities());
    }

    private boolean serves(String kind) {
        return kinds.isEmpty() || kind == null || kinds.contains(kind);
    }

    @Override
    public java.util.Map<java.time.LocalDate, Long> inventory(String kind, int maxDates) {
        return serves(kind) ? delegate.inventory(kind, maxDates) : java.util.Map.of();
    }

    @Override
    public void start(SourceContext context) throws Exception {
        delegate.start(context);
    }

    @Override
    public Optional<EntityDocument> fetch(EntityRef ref) throws Exception {
        return serves(ref.kind()) ? delegate.fetch(ref).map(this::shaped) : Optional.empty();
    }

    @Override
    public Optional<EntityDocument> fetch(EntityRef ref, AsOf asOf) throws Exception {
        return serves(ref.kind()) ? delegate.fetch(ref, asOf).map(this::shaped) : Optional.empty();
    }

    @Override
    public com.ash.drishtiplatform.api.HistoryRead history(com.ash.drishtiplatform.api.HistoryRequest request) throws Exception {
        return serves(request.ref().kind()) ? delegate.history(request) : com.ash.drishtiplatform.api.HistoryRead.NONE;
    }

    @Override
    public Optional<java.util.NavigableSet<java.time.LocalDate>> days(EntityRef ref, java.time.LocalDate from, java.time.LocalDate to) {
        return serves(ref.kind()) ? delegate.days(ref, from, to) : Optional.of(new java.util.TreeSet<>());
    }

    @Override
    public Optional<java.time.LocalDate> latestDate(String kind) {
        return serves(kind) ? delegate.latestDate(kind) : Optional.empty();
    }

    @Override
    public Optional<java.time.LocalDate> earliestDate(String kind) {
        return serves(kind) ? delegate.earliestDate(kind) : Optional.empty();
    }

    @Override
    public void declareHot(java.util.function.BiPredicate<String, String> wanted) {
        if (delegate instanceof com.ash.drishtiplatform.framework.common.support.HotDeclares d && !switchedOff()) {
            d.declareHot((target, kind) -> serves(kind) && wanted.test(target, kind));
        }
    }

    @Override
    public Optional<java.util.NavigableSet<java.time.LocalDate>> heldDates(String kind) {
        return serves(kind) ? delegate.heldDates(kind) : Optional.empty();
    }

    @Override
    public com.ash.drishtiplatform.api.DateCoverage coverage(String kind, AsOf asOf) {
        return serves(kind) ? delegate.coverage(kind, asOf) : com.ash.drishtiplatform.api.DateCoverage.NOT_HELD;
    }

    @Override
    public boolean timeTravel() {
        return delegate.timeTravel();
    }

    @Override
    public Subscription subscribe(EntityRef ref, Consumer<EntityDocument> listener) {
        if (!serves(ref.kind())) {
            return Subscription.NONE;
        }
        if (shape.none() && systems == null) {
            return delegate.subscribe(ref, listener);
        }
        return delegate.subscribe(ref, d -> {                  // each message filtered and mapped; a system switched off passes none
            EntityDocument s = shaped(d);
            if (s != null) {
                listener.accept(s);
            }
        });
    }

    @Override
    public Subscription subscribeKind(String kind, Consumer<EntityDocument> listener) {
        if (!serves(kind)) {
            return Subscription.NONE;
        }
        if (shape.none() && systems == null) {
            return delegate.subscribeKind(kind, listener);
        }
        return delegate.subscribeKind(kind, d -> {             // several live connectors of a kind: each passes its own system's records
            EntityDocument s = shaped(d);
            if (s != null) {
                listener.accept(s);
            }
        });
    }

    @Override
    public java.time.Instant lastUpdate() {
        return delegate.lastUpdate();
    }

    @Override
    public java.util.Set<String> columnar(String kind) {
        java.util.Set<String> stored = delegate.columnar(kind);
        if (shape.none() || stored.isEmpty()) {
            return stored;
        }
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        stored.forEach(c -> {
            String canonical = shape.canonicalName(c);
            if (canonical != null) {
                out.add(canonical);
            }
        });
        out.addAll(shape.set().keySet());
        out.addAll(shape.fixed().keySet());
        return out;
    }

    @Override
    public Optional<com.ash.drishtiplatform.api.ColumnSet> columns(String kind, java.util.Collection<String> paths, AsOf asOf) throws Exception {
        if (plain()) {
            return delegate.columns(kind, paths, asOf);
        }
        if (switchedOff()) {
            return Optional.empty();
        }
        return ShapedColumns.read(delegate, shape, systems, kind, paths, asOf);
    }

    /**
     * The source's own rows and vectors as views: only a connector without a shape gives them. A shaped connector gives none (its
     * {@code where}, {@code map} and {@code set} apply on the row path, which the caller then reads), and a switched-off one gives none
     * (it always has a shape: its system).
     */
    @Override
    public java.util.Optional<com.ash.drishtiplatform.api.BulkRead> bulk(com.ash.drishtiplatform.api.BulkRequest request) throws Exception {
        return asStored() ? delegate.bulk(request) : java.util.Optional.empty();
    }

    /** No shape: the source's rows are served as it stores them (a switch of another system leaves them so; the row path filters). */
    private boolean asStored() {
        return shape.none() && !switchedOff();
    }

    /** The file is the source's own rows and fields: a connector with a shape of its own has none to give. */
    @Override
    public java.util.Optional<com.ash.drishtiplatform.api.HotFile> hotFile(com.ash.drishtiplatform.api.BulkRequest request) throws Exception {
        return plain() && !switchedOff() ? delegate.hotFile(request) : java.util.Optional.empty();
    }

    @Override
    public boolean hotReady(String kind, AsOf asOf) {
        return plain() && !switchedOff() && delegate.hotReady(kind, asOf);
    }

    @Override
    public java.util.Set<String> vectorColumns(String kind) {
        return delegate.vectorColumns(kind);
    }

    @Override
    public boolean vectors(String kind, String column, java.util.List<String> texts, AsOf asOf, com.ash.drishtiplatform.api.VectorSink sink)
            throws Exception {
        return asStored() && delegate.vectors(kind, column, texts, asOf, sink);   // shaped or off: none, the row path reads
    }

    @Override
    public boolean vectors(String kind, String column, java.util.List<String> texts, AsOf asOf, com.ash.drishtiplatform.api.KeyRange range,
            com.ash.drishtiplatform.api.VectorSink sink) throws Exception {
        return asStored() && delegate.vectors(kind, column, texts, asOf, range, sink);
    }

    @Override
    public boolean documents(String kind, AsOf asOf, java.util.function.Consumer<EntityDocument> sink) throws Exception {
        if (!serves(kind)) {
            return true;                                       // a kind it does not serve: it holds none
        }
        if (plain()) {
            return delegate.documents(kind, asOf, sink);
        }
        if (switchedOff()) {
            return true;
        }
        return delegate.documents(kind, asOf, shape.where().pushdown(), d -> {      // the where reaches the store; every row is still tested
            EntityDocument s = shaped(d);
            if (s != null) {
                sink.accept(s);
            }
        });
    }

    @Override
    public Optional<com.ash.drishtiplatform.api.ArrowScan> scan(com.ash.drishtiplatform.api.ScanRequest request) throws Exception {
        // a shaped connector's rows are read through columns or documents, where its where, map and set apply
        return serves(request.kind()) && plain() ? delegate.scan(request) : Optional.empty();
    }

    @Override
    public Optional<com.ash.drishtiplatform.api.SqlTarget> sqlTarget() {
        return delegate.sqlTarget();
    }

    @Override
    public boolean pushes(EntityRef ref) {
        return serves(ref.kind()) && delegate.pushes(ref);
    }

    @Override
    public List<EntityRef> reverse(EntityRef target, String kind) {
        return serves(kind) ? delegate.reverse(target, kind) : List.of();
    }

    @Override
    public List<EntityRef> reverse(EntityRef target, String kind, AsOf asOf) {
        return serves(kind) ? delegate.reverse(target, kind, asOf) : List.of();
    }

    @Override
    public List<EntityHit> search(String kind, String text, int limit) {
        return serves(kind) ? mine(delegate.search(kind, text, limit).stream().filter(h -> serves(h.ref().kind())).toList(), null) : List.of();
    }

    @Override
    public List<EntityHit> search(String kind, String text, int limit, AsOf asOf) {
        return serves(kind) ? mine(delegate.search(kind, text, limit, asOf).stream().filter(h -> serves(h.ref().kind())).toList(), asOf) : List.of();
    }

    /** The hits that are this connector's records (its where; its system on): each checked by a read, the hits being few. */
    private List<EntityHit> mine(List<EntityHit> hits, AsOf asOf) {
        if (plain() || shape.where().all() && (systems == null || systems.off().isEmpty())) {
            return hits;
        }
        if (switchedOff()) {
            return List.of();
        }
        List<EntityHit> out = new java.util.ArrayList<>();
        for (EntityHit h : hits) {
            try {
                if ((asOf == null ? fetch(h.ref()) : fetch(h.ref(), asOf)).isPresent()) {
                    out.add(h);
                }
            } catch (Exception e) {
                out.add(h);                                    // the read failed: the hit stays (the record's own read says why)
            }
        }
        return out;
    }

    @Override
    public java.util.Optional<String> listingProblem(String kind) {
        return serves(kind) ? delegate.listingProblem(kind) : java.util.Optional.empty();
    }

    @Override
    public Optional<FieldNote> describeField(String kind, String field) {
        return serves(kind) ? delegate.describeField(kind, field) : Optional.empty();
    }

    @Override
    public java.util.Map<String, Object> cacheStats() {
        return delegate.cacheStats();
    }

    @Override
    public java.util.Optional<com.ash.drishtiplatform.api.TypeAheadIndex> typeAheadIndex() {
        return delegate.typeAheadIndex();
    }

    @Override
    public java.util.Optional<com.ash.drishtiplatform.api.pool.PoolStats> poolStats() {
        return delegate.poolStats();
    }

    @Override
    public boolean dependsOn(String kind) {
        return delegate.dependsOn(kind);
    }

    @Override
    public void purgeCaches() {
        delegate.purgeCaches();
    }

    @Override
    public void refreshVersions() {
        delegate.refreshVersions();
    }

    @Override
    public java.util.Optional<String> tableIdentity(String kind) {
        return delegate.tableIdentity(kind);
    }

    @Override
    public boolean holdsNone(String kind) {
        return switchedOff() || delegate.holdsNone(kind);
    }

    @Override
    public java.util.Optional<String> dataVersion(String kind) {
        // a system switched off moves the version, so a set paged from the store reads it again; registering the systems (every one on)
        // and switching back on to the same rows move nothing (a start no longer re-prepares the engines that read the kind)
        String tag = systems == null ? "" : systems.versionTag();
        return tag.isEmpty() ? delegate.dataVersion(kind) : delegate.dataVersion(kind).map(v -> v + tag);
    }

    @Override
    public java.util.Optional<String> dataVersion(String kind, java.time.LocalDate date) {
        return delegate.dataVersion(kind, date);
    }

    @Override
    public java.util.Optional<com.ash.drishtiplatform.api.RowEstimate> rowEstimate(String kind, java.time.LocalDate date) {
        return delegate.rowEstimate(kind, date);
    }

    @Override
    public com.ash.drishtiplatform.api.engine.Health health() {
        return delegate.health();                // the same check: the registry's guard asks this instance
    }

    @Override
    public java.util.Optional<String> livePaused() {
        return delegate.livePaused();
    }

    @Override
    public boolean memoryOnly() {
        return delegate.memoryOnly();
    }

    @Override
    public void close() {
        delegate.close();
    }

    // the lifecycle (docs/architecture/LIFECYCLE.md section 4): the instance is the plugin, so it passes suspend, resume and backlog on

    @Override
    public void suspend() {
        delegate.suspend();
    }

    @Override
    public void resume() {
        delegate.resume();
    }

    @Override
    public long backlog() {
        return delegate.backlog();
    }

    // a connector writes with its plugin's write path (ADMIN_GUIDE.md section 28.4): the instance is the plugin, so it passes it on

    @Override
    public java.util.Optional<String> writeKey() {
        return delegate.writeKey();
    }

    @Override
    public List<String> checkWrite(String command, java.util.Map<String, Object> block, java.util.Set<String> known) {
        return delegate.checkWrite(command, block, known);
    }

    @Override
    public com.ash.drishtiplatform.api.write.WriteResult write(com.ash.drishtiplatform.api.write.WriteCommand command) throws Exception {
        return delegate.write(command);
    }
}
