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
package com.ash.drishtiplatform.framework.server.bi.engine;

import com.ash.drishtiplatform.api.analytics.ModelQuery;
import com.ash.drishtiplatform.framework.server.data.ArrowIpcWriter;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.api.SqlTarget;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.server.bi.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.bi.dataset.Rollups;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The query engine's front door (ARCHITECTURE.md §28 › Rūpaka: the original design and every phase as built, section 7): takes a visual query against a dataset, for a reader, and answers it from the smallest layer
 * that can. In order: admission (server and per-user concurrency), the result cache, the plan (names checked against the model, joins chosen, row
 * rules attached), the layer (a rollup that covers the query, else the columns layer, else a direct push down or a live snapshot), the compiled
 * parameterised SQL on the engine, the row and byte limits, and the cache. Every refusal carries a DRS-90xx code.
 */
public final class QueryService implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(QueryService.class);

    /** A dataset ready to query: the id it is stored under, its layer key, the parsed model and a fingerprint of its text. */
    public record Loaded(String id, String key, Dataset dataset, String hash) {}

    /** The reader: roles and attributes for the row rules, the masks, whether rules apply at all (security on), and the tables over kinds they may not open. */
    public record Caller(String user, Set<String> roles, boolean enforce, Map<String, List<Object>> attributes, SqlCompiler.Masks masks, Set<String> denied) {

        public Caller(String user, Set<String> roles, boolean enforce, Map<String, List<Object>> attributes, SqlCompiler.Masks masks) {
            this(user, roles, enforce, attributes, masks, Set.of());
        }
    }

    /** What was done, for the preview and the access log. */
    /**
     * @param tableDates the business date each table was read at, for an answer as of one date (or the latest): a fact and a dimension may each
     *        stand at their own latest date on or before the asked one (2.6.7 patch); empty for a window or when nothing dated was read
     */
    public record Meta(String layer, String rollup, int rows, double millis, boolean cached, List<String> dates, List<String> tables, List<String> masked,
            List<String> warnings, String sql, long generation, Map<String, String> tableDates) {

        public Meta {
            tableDates = tableDates == null ? Map.of() : java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(tableDates));
        }

        public Meta(String layer, String rollup, int rows, double millis, boolean cached, List<String> dates, List<String> tables, List<String> masked,
                List<String> warnings, String sql, long generation) {
            this(layer, rollup, rows, millis, cached, dates, tables, masked, warnings, sql, generation, Map.of());
        }
    }

    /** The answer: columns (typed) and what was done. */
    public record Result(List<ArrowIpcWriter.Column> columns, int rows, Meta meta) {}

    private final QueryProperties props;
    private final AnalyticEngine engine;
    private final Layers layers;
    private final LiveTables liveTables;
    private final GenerationBus bus = new GenerationBus();
    private final SourceGateway sources;
    private final Cache<String, Result> cache;
    private volatile Admission admission;
    private volatile Events events = Events.NONE;

    /**
     * What the engine tells the metrics (wave B, docs/architecture/ARCHITECTURE.md §28 section 6.8): a query's time and rows by model and layer, the wait for a
     * place, a refusal by code, a source fragment's time by connector, a layer rebuild's time.
     */
    public interface Events {
        default void query(String model, String layer, double seconds, int rows) {}

        default void admission(double seconds) {}

        default void refusal(String code) {}

        default void fragment(String connector, String tier, double seconds) {}

        default void rebuild(double seconds) {}

        Events NONE = new Events() {};
    }

    public void events(Events e) {
        this.events = e == null ? Events.NONE : e;
        Events now = this.events;
        pools.onFragment((c, s) -> now.fragment(c, "source", s));
    }

    public Admission admission() {
        return admission;
    }
    private final Executor background = Executors.newVirtualThreadPerTaskExecutor();
    private static final java.util.concurrent.ScheduledExecutorService RETENTION = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "drishti-bi-retention");
        t.setDaemon(true);
        return t;
    });

    /** Applies the layers' retention ({@code store-max-dates}, {@code store-max-gb}); never throws. */
    public Layers.Trimmed trimStore() {
        try {
            return layers.trim((long) (props.storeMaxGb() * (1L << 30)), props.storeMaxDates());
        } catch (RuntimeException e) {
            LOG.warn("BI store: the retention could not run: {}", e.toString());
            return new Layers.Trimmed(0, 0, 0);
        }
    }
    private final AtomicLong queries = new AtomicLong();
    private final AtomicLong hits = new AtomicLong();
    private final AtomicLong rejected = new AtomicLong();
    private final Map<String, AtomicLong> byLayer = new ConcurrentHashMap<>();

    public QueryService(QueryProperties props, AnalyticEngine engine, SourceGateway sources, Clock clock) {
        this(props, BiLiveProperties.defaults(), engine, sources, clock);
    }

    public QueryService(QueryProperties props, BiLiveProperties liveProps, AnalyticEngine engine, SourceGateway sources, Clock clock) {
        this.props = props;
        this.engine = engine;
        this.sources = sources;
        this.liveTables = new LiveTables(engine, sources, liveProps, clock, bus);
        this.layers = new Layers(engine, sources, props, clock);
        this.layers.clearIfLakeRebuilt();                       // a lake rebuilt while the server was down (lake demo's stamp)
        // the store's retention (2.9.7): at start, then every ten minutes, on one daemon thread
        java.lang.ref.WeakReference<QueryService> me = new java.lang.ref.WeakReference<>(this);   // a service dropped (tests) is not kept alive
        java.util.concurrent.ScheduledFuture<?>[] task = new java.util.concurrent.ScheduledFuture<?>[1];
        task[0] = RETENTION.scheduleWithFixedDelay(() -> {
            QueryService q = me.get();
            if (q == null) {
                task[0].cancel(false);
            } else {
                q.trimStore();
            }
        }, 1, 600, java.util.concurrent.TimeUnit.SECONDS);
        this.admission = new Admission(props.maxConcurrent(), props.maxConcurrentPerUser(), ExecProperties.defaults().perModelShare());
        // one budget in bytes; every entry weighs at least budget / entries, so the entry count is bounded too
        long budget = Math.max(1, props.cacheMaxBytes());
        long floor = props.cacheEntries() == 0 ? budget : Math.max(1, budget / props.cacheEntries());
        this.cache = props.cacheEntries() == 0 ? null : Caffeine.newBuilder().maximumWeight(budget)
                .weigher((String k, Result v) -> (int) Math.min(Integer.MAX_VALUE, Math.max(floor, 256L + (long) v.rows() * Math.max(1, v.columns().size()) * 24)))
                .expireAfterWrite(props.cacheTtl()).recordStats().build();
    }

    private volatile ExecProperties exec = ExecProperties.defaults();
    private volatile FragmentPools pools = new FragmentPools(exec, Clock.systemUTC());

    /** The execution settings (wave B): fragment pools and circuit breakers per connector, work classes, memory and cost budgets. */
    public void exec(ExecProperties e) {
        this.exec = e;
        this.pools = new FragmentPools(e, Clock.systemUTC());
        this.admission = new Admission(props.maxConcurrent(), props.maxConcurrentPerUser(), e.perModelShare(), e.backgroundShare(), e.standingShare());
        Events now = this.events;
        this.pools.onFragment((c, x) -> now.fragment(c, "source", x));
    }

    public ExecProperties execProperties() {
        return exec;
    }

    /** The connectors' fragment pools and breakers. */
    public FragmentPools pools() {
        return pools;
    }

    /** The name a table's fragments are pooled under: its running connector's, else what the table names. */
    String connectorOf(Dataset.Table t) {
        return sources.plugin(t.connector(), t.kind()).map(p -> p.manifest().name()).orElse(t.connector().isBlank() ? t.kind() : t.connector());
    }

    /** Whether a table's connector keeps columns for its kind (a column scan builds its layer, not record by record). */
    boolean columnar(Dataset.Table t) {
        return sources.plugin(t.connector(), t.kind()).map(p -> !p.columnar(t.kind()).isEmpty()).orElse(false);
    }

    private final Footprints footprints = new Footprints(this);
    private volatile Layers.RowHistory history = Layers.RowHistory.NONE;

    /** The learned rows per day of tables (BI runs' {@code RunHistory}): the estimate's third source after built layers and the source's metadata. */
    public void history(Layers.RowHistory h) {
        this.history = h == null ? Layers.RowHistory.NONE : h;
    }

    /**
     * What a question would read, from metadata only (docs/architecture/ARCHITECTURE.md §28 › BI runs: every BI query as a bounded, visible job (built in 2.6.7), section 4.1): its tables' dates and rows, the rollup the optimiser
     * would choose, the data versions. Builds nothing, opens no data file and takes no admission place.
     */
    public Footprints.Footprint footprint(Loaded ds, ModelQuery q, Caller who) {
        syncVersions(ds.key(), ds.dataset());
        return footprints.of(ds, q, who, history);
    }

    /** The capability descriptor of the connector a table reads (null when none runs). */
    public ConnectorCapabilities capabilities(Dataset.Table t) {
        return sources.plugin(t.connector(), t.kind()).map(p -> ConnectorCapabilities.of(p, t.kind(), exec)).orElse(null);
    }

    /** The generation bus of this node (wave B): live batches, loads and refreshes, pushed to standing queries. */
    public GenerationBus bus() {
        return bus;
    }

    /** The results cache (Admin, Caches), or null when it is off. */
    public com.github.benmanes.caffeine.cache.Cache<String, Result> resultCache() {
        return cache;
    }

    /** The engine's settings (the disk budget reads the store's caps). */
    public QueryProperties props() {
        return props;
    }

    public Layers layers() {
        return layers;
    }

    /** The live tables of the server (ARCHITECTURE.md §28 › Rūpaka: the original design and every phase as built, section 12). */
    public LiveTables live() {
        return liveTables;
    }

    /** Whether a dataset has a live table the engine keeps in memory (live tables are snapshots when {@code drishti.bi.live.enabled} is false). */
    public boolean keepsLive(Dataset d) {
        return liveTables.properties().enabled() && d.tables().values().stream().anyMatch(Dataset.Table::isLive);
    }

    /**
     * The state of a dataset's live tables for a browser, starting them when they are not running: {@code generation}, {@code lastUpdate}, {@code state} and per
     * table the counters. Empty ({@code state: none}) for a dataset without live tables.
     */
    public Map<String, Object> liveTick(Loaded ds) {
        if (keepsLive(ds.dataset())) {
            for (Dataset.Table t : ds.dataset().tables().values()) {
                if (t.isLive()) {
                    liveTables.ensure(ds.key(), ds.dataset(), t, sampler(ds));
                }
            }
            liveTables.touch(ds.key());
        }
        return liveTables.tick(ds.key());
    }

    public QueryProperties properties() {
        return props;
    }

    public Map<String, Object> stats() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("queries", queries.get());
        m.put("cacheHits", hits.get());
        m.put("rejectedBusy", rejected.get());
        m.put("cacheEntries", cache == null ? 0 : cache.estimatedSize());
        m.put("layerBuilds", layers.builds());
        Map<String, Long> l = new LinkedHashMap<>();
        byLayer.forEach((k, v) -> l.put(k, v.get()));
        m.put("byLayer", l);
        m.put("admission", admission.stats());
        m.put("connectors", pools.stats());                                     // wave B: fragment pools and circuit breakers
        m.put("bus", Map.of("published", bus.published(), "delivered", bus.delivered()));
        return m;
    }

    // ---- query -------------------------------------------------------------------------------------------------------

    public Result query(Loaded ds, ModelQuery q, Caller who, boolean explain) {
        return query(ds, q, who, explain, null, null);
    }

    /**
     * The aggregation the pivot engine asks over a model's rows (ARCHITECTURE.md section 26.9): {@code detail} is a query of shape rows (no
     * measures) whose SQL, compiled as the reader (row rules, masks, joins, layers, dates) but not run, becomes the FROM item of the
     * statement {@code outer} writes (one grouping-sets statement of the engine's function states). The statement runs here, in the
     * engine that holds the model's layers, so no row leaves it; the answer is the statement's columns.
     */
    public interface Outer {
        /** The statement over the detail query (its SQL and parameters, its columns named by their fields). */
        SqlCompiler.Compiled wrap(SqlCompiler.Compiled detail);

        /** What the statement computes, for the result cache's key. */
        String signature();

        /** The most rows (groups) the statement may answer. */
        int maxRows();

        /**
         * Whether an answer may come from a result cache. False for a statement that reads its answer with the plan {@link #wrap} made
         * (an answer served again would skip the wrap): its answers are computed every time, and no cache keeps them.
         */
        default boolean cacheable() {
            return true;
        }
    }

    /** True when this thread asks no statement, or one whose answers may be cached (see {@link Outer#cacheable()}). */
    public static boolean cacheableAggregation() {
        Outer o = OUTER.get();
        return o == null || o.cacheable();
    }

    private static final ThreadLocal<Outer> OUTER = new ThreadLocal<>();

    /**
     * Runs {@code work} (a model's detail query asked through the dataset service, the model query service or a runner: whatever reaches
     * {@link #query} on this thread first) with {@code outer}'s statement over it (see {@link Outer}).
     */
    public static <T> T aggregating(Outer outer, java.util.function.Supplier<T> work) {
        Outer before = OUTER.get();
        OUTER.set(outer);
        try {
            return work.get();
        } finally {
            if (before == null) {
                OUTER.remove();
            } else {
                OUTER.set(before);
            }
        }
    }

    /** The pivot engine's statement this thread is asking for (null: none): a cache that keys answers on the question keys on it too. */
    public static Outer aggregation() {
        return OUTER.get();
    }

    /** Runs {@code outer}'s statement over {@code detail} as the reader (see {@link Outer}). */
    public Result aggregate(Loaded ds, ModelQuery detail, Caller who, Outer outer) {
        if (!detail.measures().isEmpty() || !detail.detail()) {
            throw new IllegalArgumentException("the pivot engine reads a model's rows: a detail query with no measures");
        }
        OUTER.set(outer);
        try {
            return query(ds, detail, who, false, null, null);
        } finally {
            OUTER.remove();
        }
    }

    /**
     * As {@link #query(Loaded, ModelQuery, Caller, boolean)} for a composed or derived dataset: {@code frames} supplies the rows of its one table (the sources
     * asked as the reader, or the Transform's result) when the result cache does not already hold the answer.
     */
    public Result query(Loaded ds, ModelQuery q, Caller who, boolean explain, Frames frames) {
        return query(ds, q, who, explain, frames, null);
    }

    /** As {@link #query(Loaded, ModelQuery, Caller, boolean)} for a model with tables whose rows are another query's answer ({@code staged}, asked as the reader). */
    public Result query(Loaded ds, ModelQuery q, Caller who, boolean explain, StagedTables staged) {
        return query(ds, q, who, explain, null, staged);
    }

    private Result query(Loaded ds, ModelQuery q, Caller who, boolean explain, Frames frames, StagedTables staged) {
        Outer outer = OUTER.get();
        OUTER.remove();                                    // the sources and staged tables asked below are queries of their own, never wrapped
        try {
            return query(ds, q, who, explain, frames, staged, outer);
        } finally {
            if (outer != null) {
                OUTER.set(outer);
            }
        }
    }

    private Result query(Loaded ds, ModelQuery q, Caller who, boolean explain, Frames frames, StagedTables staged, Outer outer) {
        queries.incrementAndGet();
        syncVersions(ds.key(), ds.dataset());
        Frames.Rows rows = null;
        if (frames != null && ds.dataset().framed() && (explain || cache == null || cache.getIfPresent(cacheKey(ds, q, who) + "|frames:" + frames.fingerprint()) == null)) {
            rows = frames.load();                   // the sources are asked before this query takes a place of its own: they are queries too, and must not wait for it
        }
        String stagedKey = staged == null ? "" : "|staged:" + staged.fingerprint();
        Map<String, StagedTables.Answer> inner = Map.of();
        if (staged != null && (explain || cache == null || cache.getIfPresent(cacheKey(ds, q, who) + stagedKey) == null)) {
            inner = innerAnswers(ds.dataset(), q, who, staged);               // likewise asked before this query takes its place
        }
        String key = cache == null || (outer != null && !outer.cacheable()) ? null : cacheKey(ds, q, who) + (frames == null ? "" : "|frames:" + frames.fingerprint()) + stagedKey
                + (outer == null ? "" : "|pivot:" + outer.signature());
        if (key != null && !explain) {
            Result hit = cache.getIfPresent(key);
            if (hit != null) {
                hits.incrementAndGet();
                Meta m = hit.meta();
                return new Result(hit.columns(), hit.rows(), new Meta(m.layer(), m.rollup(), m.rows(), 0, true, m.dates(), m.tables(), m.masked(), m.warnings(), null, m.generation(), m.tableDates()));
            }
        }
        QueryContext.Ctx ctx = QueryContext.current();
        Admission.Ticket ticket;
        try {
            ticket = admission.enter(who.user(), ds.key(), ctx.workClass(), ctx.admissionWait() != null ? ctx.admissionWait() : props.admission());   // work classes, a person's and a model's share (wave B)
        } catch (DrishtiException e) {
            rejected.incrementAndGet();
            events.refusal(e.errorCode().code());
            throw e;
        }
        try (ticket) {
            events.admission(ticket.waitedNanos() / 1e9);
            long t0 = System.nanoTime();
            Frames.Rows framedRows = ds.dataset().framed() ? (rows != null || frames == null ? rows : frames.load()) : null;
            Result r;
            OUTER.set(outer);
            try {
                r = ds.dataset().framed() ? runFramed(ds, q, who, framedRows, explain) : run(ds, q, who, explain, inner);
            } finally {
                OUTER.remove();
            }
            events.query(ds.key(), r.meta() == null ? "" : r.meta().layer(), (System.nanoTime() - t0) / 1e9, r.rows());
            if (key != null && !explain) {
                cache.put(key, r);
            }
            return r;
        } catch (DrishtiException e) {
            events.refusal(e.errorCode().code());
            throw e;
        }
    }

    /** The time limit of the work on this thread: its class's, its budget's, the engine's, whichever is shortest. */
    java.time.Duration timeout() {
        QueryContext.Ctx ctx = QueryContext.current();
        java.time.Duration t = props.timeout();
        java.time.Duration cls = ctx.workClass() == QueryContext.WorkClass.INTERACTIVE ? exec.interactive() : exec.background();
        t = cls.compareTo(t) < 0 ? cls : t;
        if (ctx.budgetMillis() != null && ctx.budgetMillis() > 0 && java.time.Duration.ofMillis(ctx.budgetMillis()).compareTo(t) < 0) {
            t = java.time.Duration.ofMillis(ctx.budgetMillis());
        }
        return t;
    }

    /**
     * The planner's estimate of the rows a query reads (the layers' row counts of the dates it reads, the live tables' rows), refused above the budget
     * ({@code options.budget.rows}, else {@code drishti.bi.exec.max-estimated-rows}) with the estimate and the fix ({@code DRS-9029}).
     */
    void estimate(Dataset d, SqlCompiler.Plan plan, Map<String, Layers.Layer> cols, Map<String, LiveTable> inMemory) {
        long rows = 0;
        for (String t : plan.tables()) {
            Layers.Layer l = cols.get(t);
            if (l != null) {
                rows += l.rows();
            }
            LiveTable lt = inMemory.get(t);
            if (lt != null) {
                rows += lt.status().rows();
            }
        }
        QueryContext.Ctx ctx = QueryContext.current();
        long budget = ctx.budgetRows() != null && ctx.budgetRows() > 0 ? ctx.budgetRows() : exec.maxEstimatedRows();
        if (rows > budget) {
            refuse(d, plan, rows, budget, ctx);
        }
    }

    /**
     * The synchronous cost refusal ({@code DRS-9029}) from the question's footprint, before any build: the rows its tables hold by their built
     * partitions' metadata and their sources' row estimates. Dates nobody can size count nothing here; {@link #estimate} after the build still
     * covers them. A question a rollup answers is never refused here.
     */
    private void preEstimate(Loaded ds, ModelQuery q, Caller who, Dataset d, SqlCompiler.Plan plan) {
        long rows;
        try {
            rows = Footprints.knownRows(footprints.of(ds, q, who, history));
        } catch (RuntimeException e) {
            return;                                                             // metadata that cannot be read now: the check after the build stands
        }
        QueryContext.Ctx ctx = QueryContext.current();
        long budget = ctx.budgetRows() != null && ctx.budgetRows() > 0 ? ctx.budgetRows() : exec.maxEstimatedRows();
        if (rows > budget) {
            refuse(d, plan, rows, budget, ctx);
        }
    }

    private static void refuse(Dataset d, SqlCompiler.Plan plan, long rows, long budget, QueryContext.Ctx ctx) {
        String rollups = d.rollups().stream().filter(r -> plan.tables().contains(r.table())).map(r -> r.name() + " " + r.by()).toList().toString();
        throw new DrishtiException(ErrorCode.QUERY_COST, "the query would read about " + rows + " rows, over its budget of " + budget
                + (ctx.budgetRows() != null ? " (options.budget.rows)" : " (drishti.bi.exec.max-estimated-rows)") + ": add a date filter or a narrower window"
                + ("[]".equals(rollups) ? "" : ", or ask only the fields of a rollup " + rollups));
    }

    /** What the history of a live table asks the engine with: the system, no row rules, no masks (the history holds raw values and readers' masks apply when they read it). */
    private LiveTables.Sampler sampler(Loaded ds) {
        Caller system = new Caller("history", Set.of(), false, Map.of(), SqlCompiler.Masks.NONE);
        return q -> query(ds, q, system, false);
    }

    private String cacheKey(Loaded ds, ModelQuery q, Caller who) {
        StringBuilder masked = new StringBuilder();
        for (Dataset.Table t : ds.dataset().tables().values()) {
            for (Dataset.Column c : t.columns().values()) {
                if (who.masks().masked(t.name(), c.name())) {
                    masked.append(t.name()).append('.').append(c.name()).append(',');
                }
            }
        }
        List<String> matched = ds.dataset().security().rows().stream().filter(r -> who.roles().contains(r.role())).map(r -> r.role() + "=" + r.where()).sorted().toList();
        return ds.key() + "|" + ds.hash() + "|g" + layers.generation(ds.key()) + "|L" + liveTables.generation(ds.key()) + "|" + q + "|rows:" + who.enforce() + matched + who.attributes() + "|masked:" + masked
                + "|denied:" + new java.util.TreeSet<>(who.denied()) + (who.enforce() ? TableRules.fingerprint(ds.dataset(), who.roles()) : "");
    }

    /** The rows of a parquet file (a Python Transform's result) as an answer, at most {@code maxRows} (more is DRS-9022). */
    public Result readParquet(java.nio.file.Path file, int maxRows) {
        AnalyticEngine.Answer a = engine.query("SELECT * FROM read_parquet('" + TableBuilder.literal(file) + "')", List.of(), maxRows + 1, props.timeout());
        if (a.rows() > maxRows) {
            throw new DrishtiException(ErrorCode.QUERY_ROWS, "the Transform's result has more than " + maxRows + " rows");
        }
        return new Result(a.columns(), a.rows(), new Meta("transform", null, a.rows(), a.millis(), false, List.of(), List.of(), List.of(), List.of(), null, 0));
    }

    /** The inner answers of the staged tables the query plans to read, asked as the reader. */
    private static Map<String, StagedTables.Answer> innerAnswers(Dataset d, ModelQuery q, Caller who, StagedTables staged) {
        SqlCompiler.Reader reader = new SqlCompiler.Reader(who.enforce(), who.roles(), who.attributes(), HistoryMasks.over(d, who.masks()));
        Map<String, StagedTables.Answer> out = new LinkedHashMap<>();
        for (String t : new SqlCompiler(d, Dialect.DUCKDB).plan(q, reader).tables()) {
            if (staged.has(t)) {
                out.put(t, staged.answer(t));
            }
        }
        return out;
    }

    /** Writes the inner answers as one partition each (files the caller deletes when the query is done). */
    private Map<String, Layers.Layer> stage(Dataset d, Map<String, StagedTables.Answer> inner) {
        Map<String, Layers.Layer> out = new LinkedHashMap<>();
        if (inner.isEmpty()) {
            return out;
        }
        java.nio.file.Path dir = java.nio.file.Path.of(props.storeDir(), "staged");
        try {
            java.nio.file.Files.createDirectories(dir);
        } catch (java.io.IOException e) {
            throw new DrishtiException(ErrorCode.QUERY_INVALID, "cannot write the staged answers under " + dir + ": " + e.getMessage());
        }
        for (Map.Entry<String, StagedTables.Answer> e : inner.entrySet()) {
            java.nio.file.Path file = dir.resolve("s-" + java.util.UUID.randomUUID() + ".parquet");
            long n = engine.with(conn -> StagedTables.write(conn, file, d.tables().get(e.getKey()), e.getValue()));
            out.put(e.getKey(), new Layers.Layer(List.of(new Layers.Partition(e.getValue().date(), file, n, "staged")), List.of(), 0));
        }
        return out;
    }

    private Result run(Loaded ds, ModelQuery q, Caller who, boolean explain, Map<String, StagedTables.Answer> inner) {
        Map<String, Layers.Layer> staged = stage(ds.dataset(), inner);
        try {
            return run(ds, q, who, explain, staged, inner);
        } finally {
            staged.values().forEach(l -> l.partitions().forEach(p -> {
                try {
                    java.nio.file.Files.deleteIfExists(p.file());
                } catch (java.io.IOException ignored) {
                    // scratch: the next start of the store removes what is left
                }
            }));
        }
    }

    private Result run(Loaded ds, ModelQuery q, Caller who, boolean explain, Map<String, Layers.Layer> staged, Map<String, StagedTables.Answer> inner) {
        Dataset d = ds.dataset();
        SqlCompiler.Reader reader = new SqlCompiler.Reader(who.enforce(), who.roles(), who.attributes(), HistoryMasks.over(d, who.masks()));
        Set<String> modes = new LinkedHashSet<>();
        SqlCompiler probe = new SqlCompiler(d, Dialect.DUCKDB);
        SqlCompiler.Plan plan = probe.plan(q, reader);
        plan.tables().forEach(t -> modes.add(d.tables().get(t).mode()));
        if (modes.contains("direct")) {
            for (String t : plan.tables()) {
                if (who.denied().contains(t)) {
                    throw new DrishtiException(ErrorCode.QUERY_MASKED, "you may not open kind '" + d.tables().get(t).kind() + "' (table " + t + ")");
                }
            }
            return direct(ds, q, plan, reader, who, explain);
        }
        if (staged.isEmpty() && !explain) {
            preEstimate(ds, q, who, d, plan);                                   // the cost budget from metadata, before any layer is built (ARCHITECTURE §28 › BI runs, 2.3)
        }
        List<String> warnings = new ArrayList<>();
        Map<String, Layers.Layer> cols = new LinkedHashMap<>();
        Map<String, LiveTable> inMemory = new LinkedHashMap<>();
        Map<String, LiveHistory> histories = new LinkedHashMap<>();
        for (String t : plan.tables()) {
            Dataset.Table table = d.tables().get(t);
            if (staged.containsKey(t)) {
                cols.put(t, staged.get(t));
                inner.get(t).result().meta().warnings().forEach(w -> warnings.add(t + ": " + w));
                continue;
            }
            if (who.denied().contains(t)) {
                cols.put(t, new Layers.Layer(List.of(), List.of(), 0));
                warnings.add("you may not open " + table.kind() + ": " + t + " has no rows for you");
                continue;
            }
            if (table.isHistory()) {
                if (!liveTables.properties().enabled()) {
                    throw new DrishtiException(ErrorCode.QUERY_INVALID, "table '" + t + "' is the history of the live table " + table.of() + ", and live tables are off (drishti.bi.live.enabled)");
                }
                LiveTable lt = liveTables.ensure(ds.key(), d, d.tables().get(table.of()), sampler(ds));
                histories.put(t, lt.history().orElseThrow(() -> new DrishtiException(ErrorCode.QUERY_INVALID, "the history of " + table.of() + " is not running")));
                cols.put(t, new Layers.Layer(List.of(), List.of(), 0));
                continue;
            }
            if (table.isLive() && liveTables.properties().enabled()) {
                LiveTable lt = liveTables.ensure(ds.key(), d, table, sampler(ds));
                inMemory.put(t, lt);
                cols.put(t, new Layers.Layer(List.of(), List.of(), 0));
                if (lt.state() == LiveTable.State.FAILED) {
                    warnings.add("the live feed of " + t + " is failing: " + lt.status().error());
                } else if (lt.status().error() != null) {
                    warnings.add("live " + t + ": " + lt.status().error());
                }
                continue;
            }
            Layers.Layer layer = "live".equals(table.mode()) ? layers.live(ds.key(), table) : pools.run(connectorOf(table), () -> layers.columnsAsOf(ds.key(), table, q.from(), q.to()));
            cols.put(t, layer);
            warnings.addAll(layer.warnings());
        }
        Dataset.Rollup rollup = "columns".equals(q.layer()) || !staged.isEmpty() || plan.tables().stream().anyMatch(who.denied()::contains) ? null : route(d, plan, q, inMemory);
        if ("rollup".equals(q.layer()) && rollup == null) {
            throw new DrishtiException(ErrorCode.QUERY_INVALID, "no rollup of this dataset can answer the query (layer: rollup was asked for)");
        }
        if (rollup == null) {
            estimate(d, plan, cols, inMemory);                                  // the cost budget before anything runs (wave B, section 6.7)
        }
        Map<String, SqlCompiler.Source> from = new LinkedHashMap<>();
        Map<String, String> components = null;
        String layerName = modes.contains("live") || modes.contains("history") ? "live" : "columns";
        if (rollup != null && inMemory.get(rollup.table()) != null) {
            LiveAggregate kept = inMemory.get(rollup.table()).aggregate(rollup.name()).orElseThrow();
            components = Layers.componentColumns(d, rollup);
            from.put(rollup.table(), new SqlCompiler.Source("(SELECT * FROM " + kept.table() + ") AS " + Dialect.quote(rollup.table()), List.of()));
        } else if (rollup != null) {
            Layers.Layer rl = layers.rollup(ds.key(), d, rollup, cols.get(rollup.table()));
            components = Layers.componentColumns(d, rollup);
            String rel = rl.files().isEmpty() ? emptyRollup(d, rollup, components) : "SELECT * FROM " + files(rl.files());
            from.put(rollup.table(), new SqlCompiler.Source("(" + rel + ") AS " + Dialect.quote(rollup.table()), List.of()));
            for (String t : plan.tables()) {                                       // a dimension joined for its row rules reads its columns layer
                if (!t.equals(rollup.table())) {
                    from.put(t, TableRelations.cached(d, d.tables().get(t), cols.get(t).files(), Dialect.DUCKDB));
                }
            }
            layerName = "rollup";
        } else {
            for (String t : plan.tables()) {
                LiveTable lt = inMemory.get(t);
                LiveHistory hh = histories.get(t);
                from.put(t, hh != null ? hh.source(d, Dialect.DUCKDB) : lt != null ? lt.source(d, Dialect.DUCKDB) : TableRelations.cached(d, d.tables().get(t), cols.get(t).files(), Dialect.DUCKDB));
            }
        }
        int cap = q.limit() != null ? Math.min(q.limit(), props.maxRows()) : props.maxRows() + 1;
        List<String> dates = new ArrayList<>();
        cols.values().forEach(l -> l.partitions().forEach(p -> {
            if (p.date() != null && p.rows() > 0 && !dates.contains(p.date().toString())) {
                dates.add(p.date().toString());
            }
        }));
        java.util.Collections.sort(dates);
        Map<String, String> tableDates = new java.util.TreeMap<>();
        if (q.to() == null || q.to().equals(q.from())) {                       // as of one date (or the latest): the date each table stands at
            cols.forEach((t, l) -> l.partitions().stream().filter(p -> p.date() != null && p.rows() > 0).map(Layers.Partition::date)
                    .max(java.util.Comparator.naturalOrder()).ifPresent(x -> tableDates.put(t, x.toString())));
        }
        SqlCompiler.MoreSources more = (t, lo, hi) -> {
            if (from.containsKey(t) && java.util.Objects.equals(lo, q.from()) && java.util.Objects.equals(hi, q.to()) && rollup == null) {
                return from.get(t);
            }
            Dataset.Table table = d.tables().get(t);
            if (table == null) {
                throw new DrishtiException(ErrorCode.QUERY_INVALID, "no table '" + t + "' in this model");
            }
            if (who.denied().contains(t)) {
                return TableRelations.cached(d, table, List.of(), Dialect.DUCKDB);
            }
            boolean sameDates = java.util.Objects.equals(lo, q.from()) && java.util.Objects.equals(hi, q.to());
            if (table.isLive() && liveTables.properties().enabled() || table.isHistory()) {
                if (!sameDates) {
                    throw new DrishtiException(ErrorCode.MQ_TIME, "'" + t + "' is a live table: it holds the current state, not " + lo + " (an as_of or an opening balance needs a snapshot dataset)");
                }
                LiveTable lt = liveTables.ensure(ds.key(), d, table.isHistory() ? d.tables().get(table.of()) : table, sampler(ds));
                return table.isHistory() ? lt.history().orElseThrow().source(d, Dialect.DUCKDB) : lt.source(d, Dialect.DUCKDB);
            }
            Layers.Layer layer = "live".equals(table.mode()) ? layers.live(ds.key(), table) : pools.run(connectorOf(table), () -> layers.columnsAsOf(ds.key(), table, lo, hi));
            layer.warnings().forEach(w -> warnings.add(t + (sameDates ? "" : " at " + lo) + ": " + w));
            return TableRelations.cached(d, table, layer.files(), Dialect.DUCKDB);
        };
        Outer outer = OUTER.get();
        SqlCompiler.Compiled c = probe.compile(plan, reader, from, outer == null ? cap : Integer.MAX_VALUE, components, timeContext(d, q, dates), more);
        if (outer != null) {
            c = outer.wrap(c);                                                    // the pivot engine's grouping-sets statement over the reader's rows
            cap = outer.maxRows() + 1;
        }
        AnalyticEngine.Answer a = engine.query(c.sql(), c.params(), cap, timeout());
        Result done = finish(ds, q, c, a, layerName, rollup == null ? null : rollup.name(), dates, warnings, explain);
        Meta m = done.meta();
        return new Result(done.columns(), done.rows(), new Meta(m.layer(), m.rollup(), m.rows(), m.millis(), m.cached(), m.dates(), m.tables(), m.masked(),
                m.warnings(), m.sql(), m.generation(), tableDates));
    }

    /** The compiled query and its answer, from a connection that holds the staging tables. */
    private record Framed(SqlCompiler.Compiled compiled, AnalyticEngine.Answer answer) {}

    /**
     * A composed or derived dataset's query (ARCHITECTURE.md §28 › Rūpaka: the original design and every phase as built, section 20.10): the one table is the join of the sources' answers (staged in the engine) or the
     * Transform's result file, and the dataset's own measures, row rules and masks run over it like over any table. The sources were asked as the reader, so what
     * the reader may not see never reaches this table.
     */
    private Result runFramed(Loaded ds, ModelQuery q, Caller who, Frames.Rows rows, boolean explain) {
        Dataset d = ds.dataset();
        Outer outer = OUTER.get();
        OUTER.remove();                                                       // the framed path wraps its own compile (below)
        try {
            return runFramed(ds, q, who, rows, explain, outer);
        } finally {
            if (outer != null) {
                OUTER.set(outer);
            }
        }
    }

    private Result runFramed(Loaded ds, ModelQuery q, Caller who, Frames.Rows rows, boolean explain, Outer outer) {
        Dataset d = ds.dataset();
        if (rows == null) {
            throw new DrishtiException(ErrorCode.QUERY_INVALID, "dataset '" + d.name() + "' is " + (d.composed() ? "composed" : "derived") + ": it is queried through the dataset service, which asks its sources");
        }
        SqlCompiler.Masks own = who.masks();
        SqlCompiler.Reader reader = new SqlCompiler.Reader(who.enforce(), who.roles(), who.attributes(), (table, column) -> own.masked(table, column) || rows.masked().contains(column));
        SqlCompiler probe = new SqlCompiler(d, Dialect.DUCKDB);
        SqlCompiler.Plan plan = probe.plan(q, reader);
        int cap = q.limit() != null ? Math.min(q.limit(), props.maxRows()) : props.maxRows() + 1;
        TimeWindows.Context time = timeContext(d, q, rows.dates());
        Framed f = engine.with(conn -> {
            Map<String, String> staged = Map.of();
            try {
                SqlCompiler.Source src;
                if (d.composed()) {
                    staged = FrameSql.stageAll(conn, d.compose(), rows.answers());
                    src = new SqlCompiler.Source("(" + FrameSql.joined(d, staged) + ") AS " + Dialect.quote(Dataset.JOINED), List.of());
                } else {
                    Set<String> present = new LinkedHashSet<>();
                    try (java.sql.Statement st = conn.createStatement(); ResultSet rs = st.executeQuery("SELECT column_name FROM (DESCRIBE SELECT * FROM read_parquet('"
                            + TableBuilder.literal(rows.parquet()) + "'))")) {
                        while (rs.next()) {
                            present.add(rs.getString(1));
                        }
                    }
                    src = FrameSql.parquet(d, rows.parquet(), present);
                }
                String table = d.composed() ? Dataset.JOINED : Dataset.RESULT;
                SqlCompiler.Compiled c = probe.compile(plan, reader, Map.of(table, src), outer == null ? cap : Integer.MAX_VALUE, null, time);
                int max = cap;
                if (outer != null) {
                    c = outer.wrap(c);                                        // the pivot engine's grouping-sets statement over the frame's rows
                    max = outer.maxRows() + 1;
                }
                long t0 = System.nanoTime();
                try (PreparedStatement ps = conn.prepareStatement(c.sql())) {
                    ps.setQueryTimeout((int) Math.max(1, props.timeout().toSeconds()));
                    for (int i = 0; i < c.params().size(); i++) {
                        ps.setObject(i + 1, c.params().get(i));
                    }
                    try (ResultSet rs = ps.executeQuery()) {
                        List<ArrowIpcWriter.Column> cols = DuckDbEngine.read(rs, max);
                        return new Framed(c, new AnalyticEngine.Answer(cols, cols.isEmpty() ? 0 : cols.get(0).values().length, (System.nanoTime() - t0) / 1e6));
                    }
                }
            } finally {
                FrameSql.drop(conn, staged.values());
            }
        });
        return finish(ds, q, f.compiled(), f.answer(), d.composed() ? "composed" : "derived", null, rows.dates(), new ArrayList<>(rows.warnings()), explain);
    }

    /**
     * The as-of date of the time-intelligence measures: the end of the query's dates, else its start, else the newest date the query read, else the current
     * business date.
     */
    private TimeWindows.Context timeContext(Dataset d, ModelQuery q, List<String> readDates) {
        LocalDate asOf = q.to() != null ? q.to() : q.from() != null ? q.from() : !readDates.isEmpty() ? LocalDate.parse(readDates.get(readDates.size() - 1)) : sources.currentDate();
        Dataset.Model m = d.model();
        return new TimeWindows.Context(asOf, q.from(), m.holidays() == null ? sources.calendar() : com.ash.drishtiplatform.rachana.el.BusinessCalendar.of(m.holidays()), m.fiscalYearStart());
    }

    private Result finish(Loaded ds, ModelQuery q, SqlCompiler.Compiled c, AnalyticEngine.Answer a, String layer, String rollup, List<String> dates,
            List<String> warnings, boolean explain) {
        if (q.limit() == null && a.rows() > props.maxRows()) {
            throw new DrishtiException(ErrorCode.QUERY_ROWS, "the answer has more than " + props.maxRows() + " rows (drishti.bi.query.max-rows): group by less, filter, or set a limit");
        }
        byLayer.computeIfAbsent(layer, k -> new AtomicLong()).incrementAndGet();
        List<String> masked = c.columns().stream().filter(SqlCompiler.Out::masked).map(SqlCompiler.Out::name).toList();
        List<String> w = new ArrayList<>(warnings);
        w.addAll(c.notes());
        Meta meta = new Meta(layer, rollup, a.rows(), Math.round(a.millis() * 100) / 100.0, false, dates, new ArrayList<>(c.tables()), masked, w.stream().distinct().toList(),
                explain ? c.sql() : null, layers.generation(ds.key()));
        return new Result(a.columns(), a.rows(), meta);
    }

    // ---- routing -----------------------------------------------------------------------------------------------------

    /**
     * The first rollup that can answer the plan, or null: one fact table, only its grouped columns, only measures made of its stored aggregates. Security-aware:
     * the columns of the reader's row rules on the fact must be grouped by the rollup, and a dimension joined only for its row rules (a dimension's rules reach
     * the facts that reference it) may stay when the fact joins it directly, many-to-one, on a column the rollup groups by: each rollup row then belongs to
     * exactly one row of the dimension, so the rule keeps or drops it whole, as it would each fact row.
     */
    Dataset.Rollup route(Dataset d, SqlCompiler.Plan plan, ModelQuery q, Map<String, LiveTable> inMemory) {
        if (d.rollups().isEmpty() || plan.measures().isEmpty() || plan.multiFact() || SqlCompiler.usesContext(d, plan)) {
            return null;                                                       // a filter context or a balance reads rows a rollup does not hold
        }
        String table = plan.tables().size() == 1 ? plan.tables().iterator().next() : plan.base();
        Set<String> joinedOn = ruleOnlyJoins(d, plan, table);
        if (table == null || joinedOn == null) {
            return null;
        }
        if (d.tables().get(table).shape() != null) {
            return null;                                                       // a de-duplicated or grouped table: its rollup would add the rows it drops
        }
        boolean live = "live".equals(d.tables().get(table).mode());
        if (live && inMemory.get(table) == null) {
            return null;                                                       // a live table kept as a snapshot has no aggregates to read
        }
        if (plan.filters().stream().anyMatch(f -> f.measure() != null)) {
            return null;
        }
        Set<String> used = new LinkedHashSet<>(plan.columnsOf(table));
        for (String rc : plan.ruleColumns(d)) {
            if (rc.startsWith(table + ".")) {                                     // the fact's own rules read its grouped columns; a dimension's are joined
                used.add(rc.substring(rc.indexOf('.') + 1));
            }
        }
        used.addAll(joinedOn);
        for (Dataset.Rollup r : d.rollups()) {
            if (!r.table().equals(table) || live && inMemory.get(table).aggregate(r.name()).isEmpty()) {
                continue;
            }
            Set<String> by = new LinkedHashSet<>(r.by());
            by.add(Dataset.DATE);
            if (!by.containsAll(used)) {
                continue;
            }
            Map<String, String> have = Layers.componentColumns(d, r);
            boolean ok = true;
            for (String m : plan.measureNames()) {
                Map<String, com.ash.drishtiplatform.framework.server.bi.dataset.Node.Call> need = Rollups.components(d, d.measures().get(m), table);
                if (need == null || !have.keySet().containsAll(need.keySet())) {
                    ok = false;
                    break;
                }
            }
            if (ok) {
                return r;
            }
        }
        return null;
    }

    /**
     * The fact's columns that join the plan's other tables, when every other table is a dimension joined directly from the fact (many-to-one) and only for
     * its row rules (no field or filter reads it); an empty set for a one-table plan; null when a rollup cannot answer the plan.
     */
    static Set<String> ruleOnlyJoins(Dataset d, SqlCompiler.Plan plan, String fact) {
        Set<String> out = new LinkedHashSet<>();
        if (fact == null || plan.tables().size() == 1) {
            return out;
        }
        if (plan.fields().stream().anyMatch(f -> f.ref() == null || !fact.equals(f.ref().table()))
                || plan.filters().stream().anyMatch(f -> f.ref() != null && !fact.equals(f.ref().table()))) {
            return null;
        }
        Set<String> joined = new LinkedHashSet<>();
        for (SqlCompiler.Join j : plan.joins()) {
            Dataset.TableSecurity s = d.security().tables().get(j.toTable());
            if (j.semi() != null) {
                return null;                                                       // a many-to-many is read through its bridge, never by one key
            }
            if (!fact.equals(j.fromTable()) || s == null || !s.dimension() || !plan.tables().contains(j.toTable())) {
                return null;                                                       // a chain, a fact on the one side, or a table read for more than its rules
            }
            joined.add(j.toTable());
            out.add(j.fromColumn());
        }
        Set<String> others = new LinkedHashSet<>(plan.tables());
        others.remove(fact);
        return joined.equals(others) ? out : null;
    }

    /** No date to read: a rollup-shaped table with no rows, so the aggregates are null (counts 0) instead of an error. */
    private static String emptyRollup(Dataset d, Dataset.Rollup r, Map<String, String> components) {
        List<String> cols = new ArrayList<>();
        cols.add("CAST(NULL AS DATE) AS " + Dialect.quote(Dataset.DATE));
        for (String by : r.by()) {
            cols.add("CAST(NULL AS " + TableRelations.sqlType(d.tables().get(r.table()).columns().get(by).type(), Dialect.DUCKDB) + ") AS " + Dialect.quote(by));
        }
        components.values().forEach(c -> cols.add("CAST(NULL AS DOUBLE) AS " + Dialect.quote(c)));
        return "SELECT " + String.join(", ", cols) + " WHERE 1 = 0";
    }

    private static String files(List<java.nio.file.Path> files) {
        if (files.isEmpty()) {
            return "(SELECT 1 AS x WHERE FALSE)";
        }
        return "read_parquet([" + String.join(", ", files.stream().map(f -> "'" + TableBuilder.literal(f) + "'").toList()) + "], union_by_name = true)";
    }

    // ---- direct (push down) ------------------------------------------------------------------------------------------

    private Result direct(Loaded ds, ModelQuery q, SqlCompiler.Plan plan, SqlCompiler.Reader reader, Caller who, boolean explain) {
        Dataset d = ds.dataset();
        if (OUTER.get() != null) {
            throw new DrishtiException(ErrorCode.QUERY_INVALID, "dataset '" + d.name() + "' reads its source directly: its totals are not "
                    + "computed by the pivot engine (they would read every row back); totals stay the visual's own figures");
        }
        SqlTarget target = null;
        ConnectorCapabilities caps = null;
        for (String t : plan.tables()) {
            Dataset.Table table = d.tables().get(t);
            if (!"direct".equals(table.mode())) {
                throw new DrishtiException(ErrorCode.QUERY_INVALID, "table '" + t + "' is " + table.mode() + " and another table of the query is direct: a direct query joins only direct tables of one store");
            }
            SourcePlugin p = sources.plugin(table.connector(), table.kind()).orElseThrow(() -> new DrishtiException(ErrorCode.QUERY_SOURCE,
                    "no running connector serves kind '" + table.kind() + "'"));
            SqlTarget st = p.sqlTarget().orElseThrow(() -> new DrishtiException(ErrorCode.QUERY_SOURCE,
                    "connector '" + p.manifest().name() + "' is not a SQL store, so table '" + t + "' cannot be direct: use mode: cached"));
            if (target != null && target != st && !sameStore(target, st)) {
                throw new DrishtiException(ErrorCode.QUERY_INVALID, "direct tables of one query must live in one store; '" + t + "' is in another connector");
            }
            target = st;
            caps = ConnectorCapabilities.of(p, table.kind(), exec);
        }
        Dialect dialect = caps.sqlDialect();                                    // the connector's capability descriptor says the dialect (wave B)
        final String connector = caps.connector();
        SqlCompiler compiler = new SqlCompiler(d, dialect);
        SqlCompiler.Plan p = compiler.plan(q, reader);
        Map<String, SqlCompiler.Source> from = new LinkedHashMap<>();
        for (String t : p.tables()) {
            from.put(t, TableRelations.direct(d, d.tables().get(t), target, dialect, q.from(), q.to()));
        }
        int cap = q.limit() != null ? Math.min(q.limit(), props.maxRows()) : props.maxRows() + 1;
        final SqlTarget store = target;
        SqlCompiler.MoreSources more = (t, lo, hi) -> TableRelations.direct(d, d.tables().get(t), store, dialect, lo, hi);
        SqlCompiler.Compiled c = compiler.compile(p, reader, from, cap, null, timeContext(d, q, List.of()), more);
        long t0 = System.nanoTime();
        final SqlTarget into = target;
        AnalyticEngine.Answer a = pools.run(connector, () -> {                  // the connector's fragment pool and circuit breaker (wave B)
            try {
                return into.with(conn -> {
                    try (PreparedStatement ps = conn.prepareStatement(c.sql())) {
                        ps.setQueryTimeout((int) Math.max(1, props.timeout().toSeconds()));
                        for (int i = 0; i < c.params().size(); i++) {
                            ps.setObject(i + 1, c.params().get(i));
                        }
                        try (ResultSet rs = ps.executeQuery()) {
                            List<ArrowIpcWriter.Column> cols = DuckDbEngine.read(rs, cap);
                            return new AnalyticEngine.Answer(cols, cols.isEmpty() ? 0 : cols.get(0).values().length, (System.nanoTime() - t0) / 1e6);
                        }
                    }
                });
            } catch (DrishtiException e) {
                throw e;
            } catch (SQLException e) {
                throw new DrishtiException(e.getMessage() != null && e.getMessage().toLowerCase().contains("timeout") ? ErrorCode.QUERY_TIMEOUT : ErrorCode.QUERY_SOURCE,
                        "the store could not run the query: " + e.getMessage().lines().findFirst().orElse(""));
            } catch (Exception e) {
                throw new DrishtiException(ErrorCode.QUERY_SOURCE, "the store could not run the query: " + e.getMessage());
            }
        });
        return finish(ds, q, c, a, "direct", null, List.of(), List.of(), explain);
    }

    private static boolean sameStore(SqlTarget a, SqlTarget b) {
        return a.equals(b);
    }

    // ---- data loads --------------------------------------------------------------------------------------------------

    /**
     * The source holds new data that no load signal announced (a lake rebuilt, a date restated): moves the dataset's generation, drops its cached
     * answers and tells standing queries. Called before any cache of an answer is read (here, and by the model query's own cache). Cheap.
     */
    public boolean syncVersions(String key, Dataset dataset) {
        if (!layers.sync(key, dataset)) {
            return false;
        }
        if (cache != null) {
            cache.asMap().keySet().removeIf(k -> k.startsWith(key + "|"));
        }
        bus.publish(new GenerationBus.Notice(key, null, "load", null, layers.generation(key), null));
        return true;
    }

    /**
     * A data-load signal for a kind on a business date: clears the date's partitions of every table of the given datasets that read the kind,
     * drops their cached results, and (unless disabled) rebuilds the date in the background for tables that ask for it. Returns the datasets touched.
     */
    public List<String> onLoad(String kind, LocalDate date, List<Loaded> datasets) {
        List<String> touched = new ArrayList<>();
        for (Loaded ds : datasets) {
            // a table whose stored date was built from the data the source holds now is left alone: a burst of signals for the same data
            // (2,976 in QA3B-07) cleared and rebuilt each date of each table 25 times; only a date whose data changed is cleared
            List<Dataset.Table> stale = ds.dataset().tablesOfKind(kind).stream().filter(t -> !layers.fresh(ds.key(), t, date)).toList();
            if (stale.size() < ds.dataset().tablesOfKind(kind).size()) {
                unchangedSignals.incrementAndGet();
            }
            if (stale.isEmpty()) {
                continue;
            }
            List<String> tables = layers.invalidate(ds.key(), ds.dataset(), stale, date);
            if (tables.isEmpty()) {
                continue;
            }
            touched.add(ds.id());
            bus.publish(new GenerationBus.Notice(ds.key(), null, date != null && date.isBefore(sources.currentDate()) ? "backdated" : "load", date, layers.generation(ds.key()), null));
            if (cache != null) {
                cache.asMap().keySet().removeIf(k -> k.startsWith(ds.key() + "|"));
            }
            if (props.eagerRebuild()) {
                for (Dataset.Table t : stale) {
                    // only a date a page has read (its partition is stored): the others are built when asked, not by every signal of a backfill
                    if (t.onLoad() && "cached".equals(t.mode()) && (date == null || layers.holds(ds.key(), t, date))) {
                        queueRebuild(ds, t, date);
                    }
                }
            }
        }
        return touched;
    }

    /**
     * Whether every cached table of the dataset ({@code only}: these, null for all) that reads one of {@code kinds} (null: any) holds the date as
     * built from the data the source holds now (its source can say its data version, and it matches): a refresh of that date for a signal
     * of those kinds would read the same data again.
     */
    public boolean fresh(Loaded ds, java.util.Collection<String> only, LocalDate date, java.util.Collection<String> kinds) {
        List<Dataset.Table> tables = ds.dataset().tables().values().stream()
                .filter(t -> "cached".equals(t.mode()) && (only == null || only.contains(t.name())) && (kinds == null || kinds.contains(t.kind()))).toList();
        return date != null && !tables.isEmpty() && tables.stream().allMatch(t -> layers.fresh(ds.key(), t, date));
    }

    /** What a refresh did: the date rebuilt, the tables, the rows read and how long it took. */
    public record Refreshed(String date, List<String> tables, long rows, long millis, List<String> warnings) {}

    /**
     * Rebuilds the layers of a dataset for one business date, now and on this thread, so a failure comes back to the caller (the scheduler retries it with the
     * shared policy): the date's partitions of the cached tables are cleared, the cached results of the dataset dropped, and the columns and rollup layers read
     * again. Live and direct tables hold no layer and are left alone.
     *
     * @param only the tables to rebuild, or null for every cached table of the dataset
     */
    /**
     * {@link #refresh} as background work (docs/architecture/ARCHITECTURE.md §28 › BI runs: every BI query as a bounded, visible job (built in 2.6.7), section 10.1): in the {@code BACKGROUND} class and through admission, under
     * its cap ({@code drishti.bi.exec.background-share}), so a scheduled or after-load refresh never holds the places interactive questions need.
     * It waits for a place as long as background work may run ({@code drishti.bi.exec.background}).
     */
    public Refreshed refreshInBackground(Loaded ds, java.util.Collection<String> only, LocalDate date) {
        QueryContext.Ctx ctx = new QueryContext.Ctx(QueryContext.WorkClass.BACKGROUND, null, null);
        return QueryContext.with(ctx, () -> {
            try (Admission.Ticket t = admission.enter("refresh", ds.key(), QueryContext.WorkClass.BACKGROUND, exec.background())) {
                return refresh(ds, only, date);
            }
        });
    }

    public Refreshed refresh(Loaded ds, java.util.Collection<String> only, LocalDate date) {
        long t0 = System.nanoTime();
        List<Dataset.Table> tables = ds.dataset().tables().values().stream()
                .filter(t -> "cached".equals(t.mode()) && (only == null || only.contains(t.name()))).toList();
        for (String kind : tables.stream().map(Dataset.Table::kind).distinct().toList()) {
            layers.invalidate(ds.key(), ds.dataset(), kind, date);
        }
        if (cache != null) {
            cache.asMap().keySet().removeIf(k -> k.startsWith(ds.key() + "|"));
        }
        long rows = 0;
        List<String> warnings = new ArrayList<>();
        String shown = date.toString();
        for (Dataset.Table t : tables) {
            Layers.Layer l = layers.columns(ds.key(), t, date, date);
            if (l.rows() == 0) {
                // The business date has no data in this source: do not keep an empty layer for it. Resolve the as-of as a query does (the latest the source
                // holds) and say so, so the dataset keeps answering from real rows.
                layers.invalidate(ds.key(), ds.dataset(), t.kind(), date);
                Layers.Layer latest = layers.columns(ds.key(), t, null, null);
                String found = latest.partitions().stream().filter(x -> x.rows() > 0).map(x -> String.valueOf(x.date())).findFirst().orElse(null);
                if (found == null) {
                    layers.invalidate(ds.key(), ds.dataset(), t.kind(), date);
                    warnings.add("warning: 0 rows for " + date + " in " + t.name() + "; the source holds no data");
                } else {
                    warnings.add("warning: 0 rows for " + date + "; latest data " + found);
                    shown = found;
                    l = latest;
                }
            }
            rows += l.rows();
            warnings.addAll(l.warnings());
            for (Dataset.Rollup r : ds.dataset().rollups()) {
                if (r.table().equals(t.name())) {
                    layers.rollup(ds.key(), ds.dataset(), r, l);
                }
            }
        }
        bus.publish(new GenerationBus.Notice(ds.key(), null, date.isBefore(sources.currentDate()) ? "backdated" : "refresh", date, layers.generation(ds.key()), null));
        events.rebuild((System.nanoTime() - t0) / 1e9);
        return new Refreshed(shown, tables.stream().map(Dataset.Table::name).toList(), rows, Math.round((System.nanoTime() - t0) / 1e6), warnings.stream().distinct().toList());
    }

    /** Signals that found at least one table's date already built from the data the source holds (nothing cleared for it). */
    private final java.util.concurrent.atomic.AtomicLong unchangedSignals = new java.util.concurrent.atomic.AtomicLong();
    /** Background rebuilds run, and those skipped because the date was already built from the data held now (by a query or a rebuild). */
    private final java.util.concurrent.atomic.AtomicLong rebuildsRun = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong rebuildsSkipped = new java.util.concurrent.atomic.AtomicLong();
    /** Background rebuilds at once over every table: a burst over many tables reads the sources a few at a time, not all at once. */
    static final int REBUILDS_AT_ONCE = 2;
    private final java.util.concurrent.Semaphore rebuildSlots = new java.util.concurrent.Semaphore(REBUILDS_AT_ONCE, true);

    /** The dates waiting to be rebuilt for one table of one dataset, and whether its one rebuild runs (QA3A-01). */
    private static final class Rebuilds {
        final java.util.TreeSet<LocalDate> dates = new java.util.TreeSet<>();
        Loaded ds;
        boolean running;
    }

    private final java.util.concurrent.ConcurrentHashMap<String, Rebuilds> rebuilds = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicInteger rebuildsRunning = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicInteger rebuildsPeak = new java.util.concurrent.atomic.AtomicInteger();

    /**
     * Rebuilds a table's date in the background, one date at a time per table: a burst of data-load signals (sixty business dates in a row)
     * queues the dates, each once, behind the one rebuild running, instead of starting a read per signal beside the others (QA3A-01).
     */
    private void queueRebuild(Loaded ds, Dataset.Table t, LocalDate date) {
        String key = ds.key() + "\u001f" + t.name();
        Rebuilds r = rebuilds.computeIfAbsent(key, k -> new Rebuilds());
        boolean start;
        synchronized (r) {
            r.dates.add(date == null ? LocalDate.MIN : date);
            r.ds = ds;                                       // the dataset as published last
            start = !r.running;
            r.running = true;
        }
        if (start) {
            background.execute(() -> drain(r, t));
        }
    }

    private void drain(Rebuilds r, Dataset.Table t) {
        int now = rebuildsRunning.incrementAndGet();
        rebuildsPeak.accumulateAndGet(now, Math::max);
        try {
            while (true) {
                LocalDate d;
                Loaded ds;
                synchronized (r) {
                    if (r.dates.isEmpty()) {
                        r.running = false;
                        return;
                    }
                    d = r.dates.pollLast();                   // the newest first: the date pages most likely show
                    ds = r.ds;
                }
                LocalDate date = d == LocalDate.MIN ? null : d;
                if (date != null && layers.fresh(ds.key(), t, date)) {
                    rebuildsSkipped.incrementAndGet();        // built meanwhile from the data held now (a query, the rebuild before): nothing to read
                    continue;
                }
                rebuildSlots.acquireUninterruptibly();
                try {
                    if (date != null && layers.fresh(ds.key(), t, date)) {
                        rebuildsSkipped.incrementAndGet();
                        continue;
                    }
                    rebuildsRun.incrementAndGet();
                    rebuild(ds, t, date);
                } finally {
                    rebuildSlots.release();
                }
            }
        } finally {
            rebuildsRunning.decrementAndGet();
        }
    }

    /** Background rebuilds run since the start (tests and the health page: bounded by the dates whose data changed, not by the signals). */
    public long rebuildsRun() {
        return rebuildsRun.get();
    }

    /** Background rebuilds skipped: the date was already built from the data held now. */
    public long rebuildsSkipped() {
        return rebuildsSkipped.get();
    }

    /** Signals that found a table's date already built from the data held now. */
    public long unchangedSignals() {
        return unchangedSignals.get();
    }

    /** The most table rebuilds that ran at once since the start (tests: one per table, whatever the signals). */
    int rebuildsPeak() {
        return rebuildsPeak.get();
    }

    /** Dates waiting to be rebuilt, over every table. */
    public int rebuildsWaiting() {
        return rebuilds.values().stream().mapToInt(r -> {
            synchronized (r) {
                return r.dates.size();
            }
        }).sum();
    }

    private void rebuild(Loaded ds, Dataset.Table t, LocalDate date) {
        try {
            Layers.Layer l = layers.columns(ds.key(), t, date, date);
            for (Dataset.Rollup r : ds.dataset().rollups()) {
                if (r.table().equals(t.name())) {
                    layers.rollup(ds.key(), ds.dataset(), r, l);
                }
            }
            LOG.info("BI layer rebuilt: {} {} {} ({} rows)", ds.id(), t.name(), date, l.rows());
        } catch (RuntimeException e) {
            LOG.warn("BI layer rebuild of {} {} {} failed: {}", ds.id(), t.name(), date, e.getMessage());
        }
    }

    @Override
    public void close() {
        liveTables.close();
        bus.close();
        engine.close();
    }
}
