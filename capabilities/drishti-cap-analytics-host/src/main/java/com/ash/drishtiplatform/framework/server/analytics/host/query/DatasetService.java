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

import com.ash.drishtiplatform.api.analytics.ModelQuery;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.graph.ReferenceCatalog;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.User;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.identity.items.ItemStore;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.data.ArrowIpcWriter;
import com.ash.drishtiplatform.framework.server.loads.LoadRecord;
import com.ash.drishtiplatform.framework.server.model.PackModels;
import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.model.dataset.DatasetParser;
import com.ash.drishtiplatform.framework.server.model.dataset.Masks;
import com.ash.drishtiplatform.framework.server.model.mq.LoadedDataset;
import com.ash.drishtiplatform.framework.server.model.mq.ModelItems;
import com.ash.drishtiplatform.framework.server.model.mq.ModelReader;
import com.ash.drishtiplatform.framework.server.model.mq.QueryCaller;
import com.ash.drishtiplatform.framework.server.model.mq.QueryMeta;
import com.ash.drishtiplatform.framework.server.model.mq.QueryResult;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import com.ash.drishtiplatform.framework.server.security.UserAttributes;
import com.ash.drishtiplatform.tools.codec.Hashes;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Datasets for the people who use them (ARCHITECTURE.md §28 › Rūpaka: the original design and every phase as built, sections 6 and 7): finds the dataset item the caller may read, parses it (once per version of
 * its text), checks it, and runs queries against it as that caller: their row rules, their masks, the kinds they may open. The BI shell's
 * catalogue and workspaces decide who sees which item ({@link ModelItems#readableItem}); this class decides what the data shows them.
 */
public final class DatasetService {

    private static final Logger LOG = LoggerFactory.getLogger(DatasetService.class);

    private record Parsed(String hash, DatasetParser.Result result) {}

    private final ModelItems bi;
    private final QueryService queries;
    private final QueryProperties props;
    private final Entitlements entitlements;
    private final SecurityProperties security;
    private final UserService users;
    private final AuditLog audit;
    private final PackRegistry packs;
    private final ReferenceCatalog graph;
    private final SourceGateway sources;
    /** Parsed datasets by item (2.9.7: bounded, 5,000 and an idle day; a miss parses the file again). */
    private final Map<String, Parsed> parsed = com.github.benmanes.caffeine.cache.Caffeine.newBuilder().maximumSize(5_000)
            .expireAfterAccess(java.time.Duration.ofDays(1)).<String, Parsed>build().asMap();
    private volatile DatasetRefresher refresher;
    private volatile FrameService frames;
    private volatile com.ash.drishtiplatform.framework.server.security.ViewAudit viewAudit = com.ash.drishtiplatform.framework.server.security.ViewAudit.off();

    public DatasetService(ModelItems bi, QueryService queries, QueryProperties props, Entitlements entitlements, SecurityProperties security, UserService users, AuditLog audit,
            PackRegistry packs, ReferenceCatalog graph, SourceGateway sources) {
        this.bi = bi;
        this.queries = queries;
        this.props = props;
        this.entitlements = entitlements;
        this.security = security;
        this.users = users;
        this.audit = audit;
        this.packs = packs;
        this.graph = graph;
        this.sources = sources;
    }

    /** The view audit (a contract's {@code audit: every-view}): a dataset built on such a kind writes one {@code data.view} line per kind beside its {@code bi-query} line. */
    public void viewAudit(com.ash.drishtiplatform.framework.server.security.ViewAudit views) {
        this.viewAudit = views == null ? com.ash.drishtiplatform.framework.server.security.ViewAudit.off() : views;
    }

    /**
     * One {@code data.view} line for each distinct kind the query read whose contract says {@code audit: every-view}: the kind is the subject, the dataset and
     * the question are in the detail. Only the tables the answer names ({@link QueryMeta#tables()}) and the caller may open count; a staged table's rows are
     * another question's answer, and count as the kinds that question is built on. A model's question comes here once, from the model query service, also
     * when its answer is served from a cache; a question of a dataset item comes from {@link #queryItem}. Cheap when no kind is audited (a map look-up per table). The {@code bi-query} or {@code bi-mq} line is unchanged.
     */
    public void viewed(Principal p, String dataset, Dataset ds, ModelQuery q, String what, List<String> tables, int rows, StagedTables staged) {
        if (viewAudit.kinds().isEmpty()) {
            return;
        }
        List<String> read = tables == null || tables.isEmpty() ? List.copyOf(ds.tables().keySet()) : tables;
        Set<String> kinds = new java.util.LinkedHashSet<>();
        Set<String> inner = new java.util.LinkedHashSet<>();
        for (String name : read) {
            Dataset.Table t = ds.tables().get(name);
            if (staged != null && staged.has(name)) {
                inner.add(name);
            } else if (t != null && t.kind() != null && viewAudit.audited(t.kind()) && entitlements.mayOpenKind(p, t.kind())) {
                kinds.add(viewAudit.auditedKind(t.kind()));
            }
        }
        if (!inner.isEmpty()) {
            staged.kinds(inner).stream().filter(k -> viewAudit.audited(k) && entitlements.mayOpenKind(p, k)).map(viewAudit::auditedKind).forEach(kinds::add);
        }
        if (kinds.isEmpty()) {
            return;
        }
        String date = q.from() == null ? null : q.to() == null || q.to().equals(q.from()) ? q.from().toString() : q.from() + ".." + q.to();
        String through = com.ash.drishtiplatform.framework.server.security.ViewAudit.through(p);
        for (String kind : kinds) {
            viewAudit.viewed(p, new com.ash.drishtiplatform.framework.server.security.ViewAudit.View("bi", kind, null, "dataset " + dataset + ": " + what, (long) rows, date, through));
        }
    }

    /** The current business date and the business-day calendar, for the dates a report's relative-date slicers mean. */
    public java.time.LocalDate currentDate() {
        return sources.currentDate();
    }

    /** The newest date on or before {@code d} every table of the dataset holds (a report's {@code as-of: aligned}); null when they cannot say. */
    public java.time.LocalDate alignedDate(Dataset ds, java.time.LocalDate d) {
        return queries.layers().aligned(ds, d);
    }

    public com.ash.drishtiplatform.rachana.el.BusinessCalendar calendar() {
        return sources.calendar();
    }

    /** The business dates the datasets' sources hold ({@code every}: each source listed all of them; else only the first and newest dates some told). */
    public record HeldDates(java.util.NavigableSet<java.time.LocalDate> dates, boolean every) {}

    /**
     * The dates the tables of {@code sets} read hold data for, from what their connectors already keep (no data read): a statement for a date without data
     * names the nearest dates with some (QA3B-02). A table without a kind (composed, derived) is skipped; a connector that cannot say adds nothing.
     */
    public HeldDates heldDates(java.util.Collection<Dataset> sets) {
        java.util.TreeSet<java.time.LocalDate> out = new java.util.TreeSet<>();
        boolean every = true;
        for (Dataset d : sets) {
            for (Dataset.Table t : d.tables().values()) {
                if (t.kind() == null || t.kind().isBlank()) {
                    continue;
                }
                List<com.ash.drishtiplatform.api.SourcePlugin> ps;
                try {
                    ps = sources.plugins(t.connector(), t.kind());
                } catch (RuntimeException e) {
                    continue;                                                 // a connector that is not running: nothing to tell
                }
                for (com.ash.drishtiplatform.api.SourcePlugin p : ps) {
                    try {
                        Optional<java.util.NavigableSet<java.time.LocalDate>> all = p.heldDates(t.kind());
                        if (all.isPresent()) {
                            out.addAll(all.get());
                            continue;
                        }
                        every = false;
                        p.earliestDate(t.kind()).ifPresent(out::add);
                        p.latestDate(t.kind()).ifPresent(out::add);
                    } catch (RuntimeException e) {
                        every = false;                                        // a table that cannot be read now says nothing of its dates
                    }
                }
            }
        }
        return new HeldDates(java.util.Collections.unmodifiableNavigableSet(out), every);
    }

    /** The service that asks the sources of composed and derived datasets (set once at start-up). */
    public void attach(FrameService frames) {
        this.frames = frames;
        frames.attach(this);
    }

    /** The scheduler that rebuilds datasets on their {@code refresh:} (set once at start-up); the dataset page shows its state. */
    public void attach(DatasetRefresher refresher) {
        this.refresher = refresher;
    }

    /**
     * The one path every consumer's question takes (docs/architecture/ARCHITECTURE.md §28 › The model layer: the specification of wave W1, section 5.9): an engine request on a dataset item becomes a model query
     * on the item's model (the implicit model of a {@code rachana: 2} dataset, the compatibility reader's model of a version-1 one), validated and compiled by the
     * model query compiler and run as the reader. Set once at start-up by the model layer.
     */
    public interface ModelGateway {
        Asked ask(Principal p, ItemStore.Item item, ModelQuery q, boolean explain);

        /** The item's model's rows as the reader, for the pivot engine (see {@link DatasetService#detail}). */
        QueryResult detail(Principal p, ItemStore.Item item, ModelQuery q);

        /** As {@link #detail} for a model named by reference, through a consumer when one is given. */
        QueryResult detailModel(Principal p, String model, String consumer, ModelQuery q);

        /**
         * The loaded form of a model named by reference as the reader asks it (its id, layers key and flattened dataset): what a report bound with
         * {@code model:} follows when its model reads live tables (a tick, a stream). Null without the model layer.
         */
        default LoadedDataset loadedModel(Principal p, String model, String consumer) {
            return null;
        }

        /** As {@link #ask} on a model named by reference ({@code trades@1}, {@code dataset:<name>}): a report bound with {@code model:}. */
        Asked askModel(Principal p, String model, ModelQuery q, boolean explain);

        /** As {@link #askModel(Principal, String, ModelQuery, boolean)} through a published consumer (its envelope for a reader without model read). */
        default Asked askModel(Principal p, String model, String consumer, ModelQuery q, boolean explain) {
            return askModel(p, model, q, explain);
        }

        /** As {@link #askModel(Principal, String, String, ModelQuery, boolean)} with a report's own measures sent as the model query's {@code define}. */
        default Asked askModel(Principal p, String model, String consumer, Map<String, String> define, ModelQuery q, boolean explain) {
            return askModel(p, model, consumer, q, explain);
        }

        /**
         * As {@link #askModel(Principal, String, String, Map, ModelQuery, boolean)} with the reader's parameter values (MQ v2 {@code params}: what-if values
         * and field parameters' choices); without values it is the call above.
         */
        default Asked askModel(Principal p, String model, String consumer, Map<String, String> define, Map<String, Object> params, ModelQuery q, boolean explain) {
            return askModel(p, model, consumer, define, q, explain);
        }

        /**
         * What the item's question would read, from metadata only (BI runs' planner, ARCHITECTURE.md §28 › BI runs: every BI query as a bounded, visible job (built in 2.6.7), section 4): the question as the model query {@link #ask} would
         * run, sized; empty when it cannot be sized without reading (BIR-06: a report visual is planned through this).
         */
        default java.util.Optional<com.ash.drishtiplatform.framework.server.analytics.host.query.Footprints.Footprint> footprint(Principal p, ItemStore.Item item, ModelQuery q) {
            return java.util.Optional.empty();
        }

        /** As {@link #footprint(Principal, ItemStore.Item, ModelQuery)} for a model named by reference, as {@link #askModel(Principal, String, String, Map, Map, ModelQuery, boolean)} asks it. */
        default java.util.Optional<com.ash.drishtiplatform.framework.server.analytics.host.query.Footprints.Footprint> footprintModel(Principal p, String model, String consumer, Map<String, String> define,
                Map<String, Object> params, ModelQuery q) {
            return java.util.Optional.empty();
        }

        /**
         * The reader's access profile on the item's model (ARCHITECTURE.md §28 › BI runs: every BI query as a bounded, visible job (built in 2.6.7), section 18.2b): their security signature (row part and mask part), the model view's hash
         * and whether the model reads answers asked as the reader. Empty when it cannot be told (a version-1 dataset, no model layer): keep answers personal.
         */
        default java.util.Optional<AccessProfile> accessProfile(Principal p, ItemStore.Item item) {
            return java.util.Optional.empty();
        }

        /** As {@link #accessProfile(Principal, ItemStore.Item)} for a model named by reference, through a consumer (or none). */
        default java.util.Optional<AccessProfile> accessProfileModel(Principal p, String model, String consumer) {
            return java.util.Optional.empty();
        }

        /** The model's parameters by name (what-if and field parameters), as the caller (or the consumer's envelope) reads the model; empty when it has none. */
        default Map<String, com.ash.drishtiplatform.framework.server.model.layer.ModelDef.Parameter> parameters(Principal p, String model, String consumer) {
            return Map.of();
        }

        /** As {@link #dataset(Principal, String)} through a published consumer. */
        default Dataset dataset(Principal p, String model, String consumer) {
            return dataset(p, model);
        }

        /** The model's engine dataset as the caller reads it (what a model-bound report's visuals are built against). */
        Dataset dataset(Principal p, String model);

        /** Every published model, flattened, as the scheduler and a data-load signal work over it (its layers are kept under the model's key). */
        default List<LoadedDataset> publishedModels() {
            return List.of();
        }

        /** The published models that read the dataset {@code name}, and its implicit model (what {@code POST /datasets/{id}/refresh} rebuilds). */
        default List<ModelReader> readersOf(String name) {
            return List.of();
        }

        /** The model as a designer or a reader of a report sees it ({@code GET /models/{id}/describe}). */
        Map<String, Object> describe(Principal p, String model);

        /** As {@link #describe(Principal, String)} through a published consumer: a reader without model read sees the consumer's envelope. */
        default Map<String, Object> describe(Principal p, String model, String consumer) {
            return describe(p, model);
        }

        /** As {@link #describe(Principal, String, String)} through a report's perspective: only its fields and measures (a report's Fields pane). */
        default Map<String, Object> describe(Principal p, String model, String consumer, String perspective) {
            return describe(p, model, consumer);
        }

        /** Why a report bound to the model cannot be published (a draft model, its Check, the security safeguard); empty when it can. */
        List<String> publishProblems(String model);

        /** As {@link #publishProblems(String)} for one publisher: they must also read the model (a report uses a model by reference, with read on it). */
        default List<String> publishProblems(Principal p, String model) {
            return publishProblems(model);
        }
    }

    /** The kind of {@link #modelRef}: an item that stands for a model a consumer is bound to, not a stored item. */
    public static final String MODEL_REF = "model-ref";

    /** A stand-in item for a model reference, so a consumer bound to a model ({@code model:} on a report) asks it through the same calls as a dataset item. */
    public static ItemStore.Item modelRef(String model) {
        return modelRef(model, "");
    }

    /** As {@link #modelRef(String)} for a published consumer: a reader without read on the model asks within the consumer's envelope. */
    public static ItemStore.Item modelRef(String model, String consumer) {
        return new ItemStore.Item(model, "", MODEL_REF, model, consumer == null ? "" : consumer, "", List.of(), "", "published", 1, "none", "", List.of(), List.of(), List.of(), "",
                null, null, null, "", null, "");
    }

    /** The consumer a model reference was taken through, or null. */
    public static String consumerOf(ItemStore.Item modelRef) {
        return modelRef == null || modelRef.description() == null || modelRef.description().isBlank() ? null : modelRef.description();
    }

    /** As {@link #modelRef(String, String)} with a report's own measures ({@code define}) and its perspective, carried in the reference's tags. */
    public static ItemStore.Item modelRef(String model, String consumer, Map<String, String> define, String perspective) {
        ItemStore.Item r = modelRef(model, consumer);
        List<String> tags = new ArrayList<>();
        define.forEach((k, v) -> tags.add(DEFINE + k + "=" + v));
        if (perspective != null) {
            tags.add(PERSPECTIVE + perspective);
        }
        return tags.isEmpty() ? r : new ItemStore.Item(r.id(), r.workspace(), r.kind(), r.title(), r.description(), r.owner(), tags, r.body(), r.status(), r.publishedVersion(),
                r.endorsement(), r.endorsedBy(), r.audienceRoles(), r.audienceUsers(), r.audiencePacks(), r.proposedBy(), r.proposedAt(), r.createdAt(), r.updatedAt(),
                r.updatedBy(), r.publishedAt(), r.publishedBy());
    }

    private static final String DEFINE = "define:";
    private static final String PERSPECTIVE = "perspective:";
    private static final String PARAM = "param:";
    private static final com.fasterxml.jackson.databind.ObjectMapper PARAM_JSON = new com.fasterxml.jackson.databind.ObjectMapper();

    /**
     * As {@code modelRef} with the reader's parameter values (what-if values and field parameters' choices) carried in the reference's tags, so every query
     * a visual asks through it is a model query with these {@code params}. The reference unchanged when there are none.
     */
    public static ItemStore.Item withParams(ItemStore.Item modelRef, Map<String, Object> params) {
        if (!isModelRef(modelRef) || params == null || params.isEmpty()) {
            return modelRef;
        }
        List<String> tags = new ArrayList<>(modelRef.tags().stream().filter(t -> !t.startsWith(PARAM)).toList());
        params.forEach((k, v) -> {
            try {
                tags.add(PARAM + k + "=" + PARAM_JSON.writeValueAsString(v));
            } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                throw new IllegalArgumentException("parameter " + k + " is not a plain value", e);
            }
        });
        ItemStore.Item r = modelRef;
        return new ItemStore.Item(r.id(), r.workspace(), r.kind(), r.title(), r.description(), r.owner(), tags, r.body(), r.status(), r.publishedVersion(),
                r.endorsement(), r.endorsedBy(), r.audienceRoles(), r.audienceUsers(), r.audiencePacks(), r.proposedBy(), r.proposedAt(), r.createdAt(), r.updatedAt(),
                r.updatedBy(), r.publishedAt(), r.publishedBy());
    }

    /** The parameter values a model reference carries (name to value), in order; empty when none. */
    public static Map<String, Object> paramsOf(ItemStore.Item modelRef) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (modelRef != null) {
            modelRef.tags().stream().filter(t -> t.startsWith(PARAM)).forEach(t -> {
                String kv = t.substring(PARAM.length());
                int eq = kv.indexOf('=');
                try {
                    out.put(kv.substring(0, eq), PARAM_JSON.readValue(kv.substring(eq + 1), Object.class));
                } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                    throw new IllegalStateException(e);
                }
            });
        }
        return out;
    }

    /** The model's parameters (what-if and field parameters) as the caller reads it, or through the consumer's envelope; empty without the model layer. */
    public Map<String, com.ash.drishtiplatform.framework.server.model.layer.ModelDef.Parameter> modelParameters(Principal p, String model, String consumer) {
        ModelGateway g = gateway;
        return g == null ? Map.of() : g.parameters(p, model, consumer);
    }

    /** The report's own measures a model reference carries (name to DEL), in order. */
    public static Map<String, String> defineOf(ItemStore.Item modelRef) {
        Map<String, String> out = new LinkedHashMap<>();
        if (modelRef != null) {
            modelRef.tags().stream().filter(t -> t.startsWith(DEFINE)).forEach(t -> {
                String kv = t.substring(DEFINE.length());
                int eq = kv.indexOf('=');
                out.put(kv.substring(0, eq), kv.substring(eq + 1));
            });
        }
        return out;
    }

    /** The perspective a model reference carries, or null. */
    public static String perspectiveOf(ItemStore.Item modelRef) {
        return modelRef == null ? null : modelRef.tags().stream().filter(t -> t.startsWith(PERSPECTIVE)).map(t -> t.substring(PERSPECTIVE.length())).findFirst().orElse(null);
    }

    public static boolean isModelRef(ItemStore.Item item) {
        return item != null && MODEL_REF.equals(item.kind());
    }

    private ModelGateway requireGateway() {
        ModelGateway g = gateway;
        if (g == null) {
            throw new DrishtiException(ErrorCode.REPORT_DATASET, "the model layer is not running on this server, so a report on a model cannot be read");
        }
        return g;
    }

    /** The engine dataset of a model, as the caller reads it. */
    public Dataset modelDataset(Principal p, String model) {
        return requireGateway().dataset(p, model);
    }

    /** As {@link #modelDataset(Principal, String)} through a published consumer (its envelope for a reader without model read). */
    public Dataset modelDataset(Principal p, String model, String consumer) {
        return requireGateway().dataset(p, model, consumer);
    }

    /**
     * Runs a connector-query dataset's SQL (docs/architecture/ARCHITECTURE.md §28 › The model layer: the specification of wave W1, section 1.2 B) in its SQL-capable connector, the values bound (never
     * interpolated). The reader must be able to open every kind the connector serves (the connector's entitlement); the dataset's own rules and masks apply
     * where the rows are read, in the model.
     */
    public QueryResult connectorQuery(Principal p, String connector, String sql, List<Object> values, int maxRows) {
        com.ash.drishtiplatform.api.SourcePlugin plugin = sources.plugin(connector, "")
                .orElseThrow(() -> new DrishtiException(ErrorCode.LAYER_DATASET_SOURCE, "no running connector '" + connector + "'"));
        for (String kind : plugin.manifest().kinds()) {
            if (!entitlements.mayOpen(p, kind)) {
                throw new DrishtiException(ErrorCode.QUERY_MASKED, "you may not open kind '" + kind + "' of connector '" + connector + "', so you may not read its queries");
            }
        }
        com.ash.drishtiplatform.api.SqlTarget target = plugin.sqlTarget().orElseThrow(() -> new DrishtiException(ErrorCode.LAYER_DATASET_SOURCE,
                "connector '" + connector + "' has no SQL target: a connector query runs in DuckDB or PostgreSQL connectors"));
        long t0 = System.nanoTime();
        List<com.ash.drishtiplatform.framework.server.data.ArrowIpcWriter.Column> cols;
        try {
            cols = target.with(c -> {
                try (java.sql.PreparedStatement ps = c.prepareStatement(sql)) {
                    ps.setQueryTimeout((int) Math.max(1, props.timeout().toSeconds()));
                    for (int i = 0; i < values.size(); i++) {
                        ps.setObject(i + 1, values.get(i));
                    }
                    try (java.sql.ResultSet rs = ps.executeQuery()) {
                        return com.ash.drishtiplatform.framework.server.analytics.host.query.DuckDbEngine.read(rs, maxRows + 1);
                    }
                }
            });
        } catch (DrishtiException e) {
            throw e;
        } catch (Exception e) {
            throw new DrishtiException(ErrorCode.LAYER_DATASET_SOURCE, "the query of connector '" + connector + "' failed: " + e.getMessage());
        }
        int rows = cols.isEmpty() ? 0 : cols.get(0).values().length;
        if (rows > maxRows) {
            throw new DrishtiException(ErrorCode.QUERY_ROWS, "the connector query answers more than " + maxRows + " rows (drishti.analytics.query.max-rows)");
        }
        audit.record(p.user(), "bi-connector-query", connector, rows + " rows");
        return new QueryResult(cols, rows, new QueryMeta("connector", null, rows, (System.nanoTime() - t0) / 1e6, false, List.of(), List.of(), List.of(), List.of(), null, 0));
    }

    /** Runs a Python-source dataset's Transform over its inputs (model queries already asked as the reader); see {@link FrameService#transformOf}. */
    public QueryResult transform(Principal p, String datasetKey, String dataset, String python, Map<String, QueryResult> inputs, Map<String, Object> params,
            Map<String, String> declared, String fingerprint) {
        if (frames == null) {
            throw new DrishtiException(ErrorCode.PYTHON_BUSY, "the Python Transform runner is not wired on this server");
        }
        return frames.transformOf(p, datasetKey, dataset, python, inputs, params, declared, fingerprint);
    }

    /** The largest answer one query may give (drishti.analytics.query.max-rows). */
    public int maxRows() {
        return props.maxRows();
    }

    /** Why a report bound to the model cannot be published; empty when it can. */
    public List<String> modelPublishProblems(String model) {
        return requireGateway().publishProblems(model);
    }

    /** As above, for one publisher (who must read the model). */
    public List<String> modelPublishProblems(Principal p, String model) {
        return requireGateway().publishProblems(p, model);
    }

    /** The model as the caller sees it. */
    public Map<String, Object> describeModel(Principal p, String model) {
        return requireGateway().describe(p, model);
    }

    /** As {@link #describeModel(Principal, String)} through a published consumer (its envelope for a reader without model read). */
    public Map<String, Object> describeModel(Principal p, String model, String consumer) {
        return consumer == null ? describeModel(p, model) : requireGateway().describe(p, model, consumer);
    }

    /** As {@link #describeModel(Principal, String, String)} through a report's perspective (null: the whole model). */
    public Map<String, Object> describeModel(Principal p, String model, String consumer, String perspective) {
        return perspective == null ? describeModel(p, model, consumer) : requireGateway().describe(p, model, consumer, perspective);
    }

    /** A consumer's answer: the engine's result (the model query's warnings ahead of the engine's) and the canonical model query that ran (null without the gateway). */
    public record Asked(QueryResult result, Map<String, Object> query) {}

    private volatile ModelGateway gateway;

    public void attach(ModelGateway gateway) {
        this.gateway = gateway;
    }

    /**
     * Asks a dataset item a consumer's question as the caller, through the model query language (reports, exports, subscriptions, boards, embeds, alerts,
     * extracts, AI). Without the model layer wired (unit tests of one service) the engine is asked directly.
     */
    public Asked asked(Principal p, ItemStore.Item item, ModelQuery q, boolean explain) {
        if (isModelRef(item)) {
            Map<String, Object> params = paramsOf(item);
            return params.isEmpty() ? requireGateway().askModel(p, item.id(), consumerOf(item), defineOf(item), q, explain)
                    : requireGateway().askModel(p, item.id(), consumerOf(item), defineOf(item), params, q, explain);
        }
        ModelGateway g = gateway;
        return g == null ? new Asked(queryItem(p, item, q, explain), null) : g.ask(p, item, q, explain);
    }

    /**
     * The model's rows for the pivot engine (a detail query run under {@link QueryService#aggregating}, so it runs as the engine's statement
     * over those rows): straight to the model's runner as the reader, never through the model query's answer shaping or its result cache.
     */
    public QueryResult detail(Principal p, ItemStore.Item item, ModelQuery q) {
        ModelGateway g = gateway;
        if (isModelRef(item)) {
            return requireGateway().detailModel(p, item.id(), consumerOf(item), q);
        }
        return g == null ? queryItem(p, item, q, false) : g.detail(p, item, q);
    }

    /** What {@link #asked} would read, from metadata only; empty when the model layer is not running or the question cannot be sized without reading. */
    public java.util.Optional<com.ash.drishtiplatform.framework.server.analytics.host.query.Footprints.Footprint> footprint(Principal p, ItemStore.Item item, ModelQuery q) {
        ModelGateway g = gateway;
        if (g == null) {
            return java.util.Optional.empty();
        }
        return isModelRef(item) ? g.footprintModel(p, item.id(), consumerOf(item), defineOf(item), paramsOf(item), q) : g.footprint(p, item, q);
    }

    /**
     * A reader's access profile on a model: their security signature (the row part and the mask part, ARCHITECTURE.md §28 › BI runs: every BI query as a bounded, visible job (built in 2.6.7), section 9.3), the hash of the model view
     * they read and whether the model reads answers asked as them ({@code personal}: the signature is then theirs alone).
     */
    public record AccessProfile(String signature, String view, boolean personal) {}

    /** The caller's access profile on what {@link #asked} would read; empty when it cannot be told (answers then stay personal). */
    public java.util.Optional<AccessProfile> accessProfile(Principal p, ItemStore.Item item) {
        ModelGateway g = gateway;
        if (g == null) {
            return java.util.Optional.empty();
        }
        return isModelRef(item) ? g.accessProfileModel(p, item.id(), consumerOf(item)) : g.accessProfile(p, item);
    }

    public QueryResult ask(Principal p, ItemStore.Item item, ModelQuery q, boolean explain) {
        return asked(p, item, q, explain).result();
    }

    /** As {@link #ask(Principal, ItemStore.Item, ModelQuery, boolean)} for a dataset the caller names (id, name or file name) and may read. */
    public QueryResult ask(Principal p, String id, ModelQuery q, boolean explain) {
        return ask(p, datasetItem(p, id), q, explain);
    }

    /** Every published dataset that parses, ready to query: what the scheduler and a data-load signal work over. */
    public List<LoadedDataset> published() {
        List<LoadedDataset> all = new ArrayList<>();
        for (ItemStore.Item i : bi.allDatasets()) {
            String body = bi.publishedBody(i);
            DatasetParser.Result res = parse(i.id(), body);
            if (res.ok()) {
                all.add(new LoadedDataset(i.id(), Layers.key(i.id()), res.dataset(), hash(body)));
            }
        }
        ModelGateway g = gateway;
        if (g != null) {
            all.addAll(g.publishedModels());                                  // a model's tables keep layers under the model: a load clears and rebuilds them too
        }
        return all;
    }

    /**
     * Adds an error for every table that names a connector no one has configured (a typing slip, a deleted connector file): such a dataset is "has errors",
     * not a good one that fails at its first query. A connector that exists but is stopped is a warning (it may come back).
     */
    DatasetParser.Result withConnectors(DatasetParser.Result r) {
        if (r.dataset() == null) {
            return r;
        }
        List<DatasetParser.Problem> more = new ArrayList<>();
        for (Dataset.Table t : r.dataset().tables().values()) {
            if (Dataset.FRAME.equals(t.mode()) || t.connector() == null || t.connector().isBlank()) {
                continue;
            }
            try {
                if (sources.plugin(t.connector(), t.kind()).isEmpty()) {
                    more.add(new DatasetParser.Problem("error", "DRS-9010", "tables." + t.name() + ".source.connector", "connector '" + t.connector() + "' does not exist: check Admin, Connectors"));
                }
            } catch (DrishtiException e) {
                boolean missing = String.valueOf(e.getMessage()).contains("no such connector");
                more.add(new DatasetParser.Problem(missing ? "error" : "warning", "DRS-9010", "tables." + t.name() + ".source.connector",
                        missing ? "connector '" + t.connector() + "' does not exist: check Admin, Connectors" : e.getMessage()));
            } catch (RuntimeException e) {
                // the gateway cannot say: leave the dataset as the parser found it
            }
        }
        if (more.isEmpty()) {
            return r;
        }
        List<DatasetParser.Problem> all = new ArrayList<>(r.problems());
        all.addAll(more);
        return new DatasetParser.Result(r.dataset(), all);
    }

    // ---- resolving ---------------------------------------------------------------------------------------------------

    private static String hash(String text) {
        return Hashes.sha256Hex(text).substring(0, 16);
    }

    private DatasetParser.Result parse(String id, String body) {
        String h = hash(body);
        Parsed p = parsed.get(id);
        if (p == null || !p.hash().equals(h)) {
            p = new Parsed(h, DatasetParser.parse(body));
            parsed.put(id, p);
        }
        return p.result();
    }

    private ItemStore.Item datasetItem(Principal p, String id) {
        ItemStore.Item i = bi.readableItem(p, id);
        if (!"dataset".equals(i.kind()) && !"table".equals(i.kind())) {
            throw new DrishtiException(ErrorCode.BI_NOT_FOUND, "'" + id + "' is not a dataset");
        }
        return i;
    }

    private LoadedDataset loaded(Principal p, ItemStore.Item item) {
        String body = bi.bodyFor(p, item);
        DatasetParser.Result r = parse(item.id(), body);
        if (!r.ok()) {
            throw new DrishtiException(ErrorCode.DATASET_INVALID, "dataset '" + item.title() + "' has errors: " + r.firstError());
        }
        requireReviewed(p, item, r.dataset());
        return new LoadedDataset(item.id(), Layers.key(item.id()), r.dataset(), hash(body));
    }

    // ---- the reader --------------------------------------------------------------------------------------------------

    public QueryCaller caller(Principal p, Dataset ds) {
        Optional<User> u = security.enabled() ? users.find(p.user()) : Optional.empty();
        Map<String, List<Object>> attrs = UserAttributes.of(p.user(), p.roles(), u.map(User::desk).orElse(""), u.map(User::email).orElse(""));
        Set<String> denied = new java.util.HashSet<>();
        ds.tables().values().stream().filter(t -> !Dataset.FRAME.equals(t.kind())).forEach(t -> {         // a composed or derived dataset's sources are checked in their own queries
            if (!reads(p, ds, t)) {
                denied.add(t.name());
            }
        });
        return new QueryCaller(p.user(), Set.copyOf(p.roles()), security.enabled(), attrs, masks(p, ds), denied);
    }

    /**
     * Whether the person reads this table of the dataset. With a row rule on its kind they do only when the dataset declares row rules for the table
     * (those then decide) or publishes a table that declares {@code rows: open} (KERNEL_AND_MODULES.md section 19.10). One without either, as every
     * dataset a pack generates, is the kind itself under another name.
     */
    private boolean reads(Principal p, Dataset ds, Dataset.Table t) {
        if (entitlements.mayOpen(p, t.kind())) {
            return true;
        }
        Dataset.TableSecurity own = ds.security().tables().get(t.name());
        boolean ruled = !ds.security().rows().isEmpty() || own != null && (own.rowsOpen() || own.layers().stream().anyMatch(l -> !l.isEmpty()));
        return ruled && entitlements.mayOpenKind(p, t.kind());
    }

    /**
     * Refuses a dataset the person writes themself, or a draft no one has reviewed, over a kind a row rule limits for them: its row rules would be
     * their own, and could let every record pass.
     */
    public void requireNotLimited(Principal p, Dataset ds) {
        ds.tables().values().stream().filter(t -> t.kind() != null && entitlements.limited(p, t.kind())).findFirst().ifPresent(t -> {
            throw Entitlements.limitedRefusal(t.kind());
        });
    }

    /** {@link #requireNotLimited(Principal, Dataset)} for an item that is the person's own or not published. */
    public void requireReviewed(Principal p, ItemStore.Item item, Dataset ds) {
        if (!item.isPublished() || p.user().equals(item.owner())) {
            requireNotLimited(p, ds);
        }
    }

    /** A column is masked for the caller when Drishti's field masks name it ({@code drishti.security.redact}) or the dataset lists it and the caller lacks {@code raw}. */
    public Masks masks(Principal p, Dataset ds) {
        boolean raw = entitlements.rawPower(p);           // a declared mask holds whatever drishti.security.redact names
        return (table, column) -> {
            Dataset.Table t = ds.tables().get(table);
            Dataset.Column c = t == null ? null : t.columns().get(column);
            String leaf = c == null ? column : c.path().substring(c.path().lastIndexOf('.') + 1);
            if (entitlements.masked(p, column) || entitlements.masked(p, leaf)) {
                return true;
            }
            return !raw && (ds.security().masked().contains(column) || ds.security().masked().contains(table + "." + column));
        };
    }

    // ---- the API -----------------------------------------------------------------------------------------------------

    /** The datasets the caller may see, with what is wrong with each. */
    public List<Map<String, Object>> list(Principal p) {
        return list(p, false);
    }

    /** As above; with {@code drafts} the caller's own unpublished datasets follow, each marked by its status (a picker greys them out with the reason). */
    public List<Map<String, Object>> list(Principal p, boolean drafts) {
        List<Map<String, Object>> out = new ArrayList<>();
        List<ItemStore.Item> seen = new ArrayList<>(bi.datasetItems(p));
        if (drafts) {
            seen.addAll(bi.draftDatasets(p));
        }
        for (ItemStore.Item i : seen) {
            DatasetParser.Result r = withConnectors(parse(i.id(), bi.bodyFor(p, i)));
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", i.id());
            m.put("title", i.title());
            m.put("description", i.description());
            m.put("endorsement", i.endorsement());
            m.put("tags", i.tags());
            m.put("sample", i.tags().contains(ModelItems.SAMPLE_TAG));
            m.put("shipped", ModelItems.isShipped(i.id()));
            m.put("valid", r.ok());
            m.put("status", i.status());
            m.put("personal", !ModelItems.isShipped(i.id()) && bi.personalWorkspace(i.workspace()));
            m.put("errors", r.problems().stream().filter(DatasetParser.Problem::error).count());
            if (r.dataset() != null) {
                m.put("tables", r.dataset().tables().size());
                m.put("measures", r.dataset().measures().size());
                m.put("relationships", r.dataset().relationships().size());
            }
            out.add(m);
        }
        return out;
    }

    /** One dataset's model as the Model view and the preview need it, for this caller. */
    public Map<String, Object> model(Principal p, String id) {
        return modelOf(p, datasetItem(p, id));
    }

    /** The model of a dataset item the caller has been given (the dataset a report reads, reached through the report). */
    public Map<String, Object> modelOf(Principal p, ItemStore.Item item) {
        String id = item.id();
        String body = bi.bodyFor(p, item);
        DatasetParser.Result r = withConnectors(parse(id, body));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("title", item.title());
        m.put("problems", r.problems().stream().map(x -> Map.of("level", x.level(), "code", x.code(), "path", x.path(), "message", x.message())).toList());
        m.put("valid", r.ok());
        if (r.dataset() == null) {
            return m;
        }
        Dataset d = r.dataset();
        m.put("name", d.name());
        m.put("version", d.version());
        m.put("description", d.description().isBlank() ? item.description() : d.description());
        m.put("sample", d.sample());
        m.put("engine", d.engine());
        m.putAll(shape(p, d));
        Set<String> mine = Set.copyOf(p.roles());
        List<Map<String, Object>> ruleRows = new ArrayList<>();                 // a version-1 dataset's rules, then each table's (the layer binds them per table)
        d.security().rows().forEach(x -> ruleRows.add(Map.of("role", x.role(), "where", x.where(), "appliesToYou", mine.contains(x.role()))));
        d.security().tables().forEach((t, s) -> s.layers().forEach(l -> l.forEach(x -> ruleRows.add(Map.of("table", t, "role", x.role(), "where", x.where(),
                "appliesToYou", mine.contains(x.role()))))));
        m.put("security", Map.of("rows", ruleRows,
                "masked", d.security().masked(), "rowRulesEnforced", security.enabled()));
        m.put("rollups", d.rollups().stream().map(x -> Map.of("name", x.name(), "table", x.table(), "by", x.by(), "measures", x.measures())).toList());
        if (r.ok() && refresher != null) {
            m.put("refresh", refresher.status(new LoadedDataset(id, Layers.key(id), d, "")));
        }
        if (r.ok()) {
            m.put("layers", withLive(Layers.key(id), d, queries.layers().inventory(Layers.key(id), d)));
        }
        return m;
    }

    /** The parts of a dataset a designer draws: tables with their columns, relationships, measures, hierarchies. */
    private Map<String, Object> shape(Principal p, Dataset d) {
        Map<String, Object> m = new LinkedHashMap<>();
        Masks masks = masks(p, d);
        List<Map<String, Object>> tables = new ArrayList<>();
        for (Dataset.Table t : d.tables().values()) {
            Map<String, Object> tm = new LinkedHashMap<>();
            tm.put("name", t.name());
            tm.put("connector", t.connector());
            tm.put("kind", t.kind());
            tm.put("each", t.each());
            tm.put("mode", t.mode());
            tm.put("onLoad", t.onLoad());
            tm.put("schedule", t.schedule());
            tm.put("description", t.description());
            tm.put("access", reads(p, d, t) ? "ok" : "no-access");
            List<Map<String, Object>> cols = new ArrayList<>();
            boolean frame = Dataset.FRAME.equals(t.mode());                    // a composed or derived dataset's table has the columns it was built with and no more
            if (!frame) {
                cols.add(column("id", "id", "string", true, null, false, "the entity id"));
            }
            for (Dataset.Column c : t.columns().values()) {
                Map<String, Object> cm = column(c.name(), c.path(), c.type(), c.key(), c.expr(), masks.masked(t.name(), c.name()), c.description());
                cm.put("format", c.format());
                cols.add(cm);
            }
            if (!frame) {
                cols.add(column("businessDate", "businessDate", "date", false, null, false, "the business date of the row"));
            }
            if (t.each() != null) {
                cols.add(column("index", "index", "integer", false, null, false, "the position in the array"));
            }
            tm.put("columns", cols);
            tables.add(tm);
        }
        m.put("tables", tables);
        m.put("relationships", d.relationships().stream().map(x -> {
            Map<String, Object> rm = new LinkedHashMap<>();
            rm.put("from", x.fromTable() + "." + x.fromColumn());
            rm.put("to", x.toTable() + "." + x.toColumn());
            rm.put("cardinality", x.cardinality());
            rm.put("direction", x.direction());
            rm.put("active", x.active());
            return rm;
        }).toList());
        List<Map<String, Object>> measures = new ArrayList<>();
        for (Dataset.Measure x : d.measures().values()) {
            Map<String, Object> mm = new LinkedHashMap<>();
            mm.put("name", x.name());
            mm.put("expr", x.expr());
            mm.put("python", x.python());
            mm.put("inputs", x.inputs());
            mm.put("by", x.by());
            mm.put("format", x.format());
            mm.put("description", x.description());
            mm.put("rollups", d.rollups().stream().filter(ro -> ro.measures().contains(x.name())).map(Dataset.Rollup::name).toList());
            measures.add(mm);
        }
        m.put("measures", measures);
        m.put("hierarchies", d.hierarchies());
        if (d.framed()) {
            m.put("composition", composition(d));
        }
        return m;
    }

    /** What a composed or derived dataset is made of, for the Model view: its sources with what they are asked, and how they are joined or which Transform reads them. */
    private static Map<String, Object> composition(Dataset d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", d.composed() ? "composed" : "derived");
        List<Map<String, Object>> sources = new ArrayList<>();
        for (Dataset.Input in : d.inputs()) {
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("alias", in.alias());
            s.put("dataset", in.dataset());
            s.put("by", in.by().stream().map(n -> n.as() == null ? n.source() : n.source() + " as " + n.as()).toList());
            s.put("fields", in.fields().stream().map(n -> n.as() == null ? n.source() : n.source() + " as " + n.as()).toList());
            s.put("measures", in.measures().stream().map(n -> n.as() == null ? n.source() : n.source() + " as " + n.as()).toList());
            s.put("filters", in.filters().stream().map(f -> f.field() + " " + f.op() + " " + f.values()).toList());
            sources.add(s);
        }
        m.put("sources", sources);
        if (d.composed()) {
            m.put("joins", d.compose().joins().stream().map(j -> {
                Map<String, Object> jm = new LinkedHashMap<>();
                jm.put("left", j.left());
                jm.put("right", j.right());
                jm.put("on", j.on());
                jm.put("type", j.type());
                jm.put("allowRepeat", j.allowRepeat());
                return jm;
            }).toList());
            m.put("frame", d.compose().frame().stream().map(f -> Map.of("name", f.name(), "from", f.alias(), "type", f.type(), "measure", f.measure())).toList());
        } else {
            m.put("transform", d.derived().transform());
            m.put("params", d.derived().params());
        }
        return m;
    }

    private static Map<String, Object> column(String name, String path, String type, boolean key, String expr, boolean masked, String description) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("name", name);
        c.put("path", path);
        c.put("type", type);
        c.put("key", key);
        c.put("calculated", expr != null);
        c.put("expr", expr);
        c.put("masked", masked);
        c.put("description", description);
        return c;
    }

    /** Checks YAML without storing it. */
    public Map<String, Object> validate(Principal p, String yaml) {
        DatasetParser.Result r = withConnectors(DatasetParser.parse(yaml));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("valid", r.ok());
        m.put("problems", r.problems().stream().map(x -> Map.of("level", x.level(), "code", x.code(), "path", x.path(), "message", x.message())).toList());
        if (r.dataset() != null) {
            m.put("tables", r.dataset().tables().keySet());
            m.put("measures", r.dataset().measures().keySet());
            if (p != null) {
                m.put("model", shape(p, r.dataset()));            // the same tables, columns and relationships the dataset page shows: what the Model view draws from a draft
            }
        }
        return m;
    }

    /** Runs a query against a dataset as the caller. */
    public QueryResult query(Principal p, String id, ModelQuery q, boolean explain) {
        return queryItem(p, datasetItem(p, id), q, explain);
    }

    /** The parsed dataset with this id, name or file name, as the caller reads it, or DRS-9010 when it has errors. */
    public Dataset parsed(Principal p, String id) {
        return parsedDataset(p, datasetItem(p, id));
    }

    /** The parsed dataset of an item, or DRS-9010 when it has errors. */
    public Dataset parsedDataset(Principal p, ItemStore.Item item) {
        return loaded(p, item).dataset();
    }

    /** The state of a dataset's live tables (generation, last update, state, counters), starting them when they are not running: {@code state: none} without live tables. */
    public Map<String, Object> liveTick(Principal p, ItemStore.Item item) {
        return queries.liveTick(isModelRef(item) ? requireGateway().loadedModel(p, item.id(), consumerOf(item)) : loaded(p, item));
    }

    /** A reader of the dataset's live state for a stream: the dataset is resolved once; each call reads the tables' counters (and starts a table that was closed as idle). */
    public java.util.function.Supplier<Map<String, Object>> liveWatch(Principal p, ItemStore.Item item) {
        LoadedDataset ds = isModelRef(item) ? requireGateway().loadedModel(p, item.id(), consumerOf(item)) : loaded(p, item);
        queries.liveTick(ds);
        return () -> queries.liveTick(ds);
    }

    /** Runs a query against a dataset item the caller reaches through something else (a report): the row rules and masks are still the caller's. */
    public QueryResult queryItem(Principal p, ItemStore.Item item, ModelQuery q, boolean explain) {
        String id = item.id();
        LoadedDataset ds = loaded(p, item);
        QueryResult r = queries.query(ds, q, caller(p, ds.dataset()), explain, framesOf(p, ds, q));
        audit.record(p.user(), "bi-query", id, q.fields().size() + " fields, " + q.measures().size() + " measures, " + r.rows() + " rows from " + r.meta().layer()
                + (r.meta().cached() ? " (cached)" : ""));
        viewed(p, id, ds.dataset(), q, q.fields().size() + " fields, " + q.measures().size() + " measures", r.meta().tables(), r.rows(), null);
        return r;
    }

    /**
     * Runs a query against a dataset item as the caller with the dataset widened (a model query's local measures, the currency guard's counts): the item's
     * own layers, frames and security; {@code salt} keeps such answers apart in the result cache.
     */
    public QueryResult queryWith(Principal p, ItemStore.Item item, Dataset ds, String salt, ModelQuery q, boolean explain) {
        LoadedDataset base = loaded(p, item);
        LoadedDataset wide = new LoadedDataset(base.id(), base.key(), ds, base.hash() + "|" + salt);
        QueryResult r = queries.query(wide, q, caller(p, ds), explain, framesOf(p, wide, q));
        audit.record(p.user(), "bi-query", item.id(), "model query: " + q.fields().size() + " fields, " + q.measures().size() + " measures, " + r.rows() + " rows from " + r.meta().layer());
        viewed(p, item.id(), ds, q, "model query: " + q.fields().size() + " fields, " + q.measures().size() + " measures", r.meta().tables(), r.rows(), null);
        return r;
    }

    /** Runs a query against a data model's flattened dataset as the caller (its security per dataset, the caller's masks and kinds). Audited as {@code bi-mq}. */
    public QueryResult queryModel(Principal p, String id, String key, Dataset ds, String hash, ModelQuery q, boolean explain) {
        return queryModel(p, id, key, ds, hash, q, explain, null);
    }

    /** As {@link #queryModel(Principal, String, String, Dataset, String, ModelQuery, boolean)} with tables whose rows are another model's answer ({@code staged}). */
    public QueryResult queryModel(Principal p, String id, String key, Dataset ds, String hash, ModelQuery q, boolean explain, com.ash.drishtiplatform.framework.server.analytics.host.query.StagedTables staged) {
        LoadedDataset loaded = new LoadedDataset(id, key, ds, hash);
        QueryResult r = staged == null ? queries.query(loaded, q, caller(p, ds), explain) : queries.query(loaded, q, caller(p, ds), explain, staged);
        audit.record(p.user(), "bi-mq", id, q.fields().size() + " fields, " + q.measures().size() + " measures, " + r.rows() + " rows from " + r.meta().layer()
                + (r.meta().cached() ? " (cached)" : ""));
        return r;
    }

    /** What a model's request would read, from metadata only, as the reader (BI runs' planner); builds nothing and records no audit row. */
    public com.ash.drishtiplatform.framework.server.analytics.host.query.Footprints.Footprint footprint(Principal p, String id, String key, Dataset ds, String hash, ModelQuery q) {
        return queries.footprint(new LoadedDataset(id, key, ds, hash), q, caller(p, ds));
    }

    /** The data generation of a dataset's layers and live tables (starting its live tables): what a standing query watches. */
    /** The generation bus of the query engine (wave B: live batches, loads and refreshes pushed to standing queries). */
    public com.ash.drishtiplatform.framework.server.analytics.host.query.GenerationBus bus() {
        return queries.bus();
    }

    /** A running live table's generation (0 when it does not run). */
    public long liveGeneration(String key, String table) {
        return queries.live().find(key, table).map(com.ash.drishtiplatform.framework.server.analytics.host.query.LiveTable::generation).orElse(0L);
    }

    /** The generation of one business date of a dataset or model's layers (wave B: an as-of answer's cache key; a back-dated load moves only its date). */
    public long generationAt(String key, java.time.LocalDate date) {
        return queries.layers().generation(key, date);
    }

    /** As {@link #generationAt(String, java.time.LocalDate)}, after checking the dataset's sources for data no load signal announced. */
    public long generationAt(String key, Dataset ds, java.time.LocalDate date) {
        queries.syncVersions(key, ds);
        return queries.layers().generation(key, date);
    }

    public long generation(String id, String key, Dataset ds) {
        queries.syncVersions(key, ds);                                    // a rebuilt lake moves the generation before any cached answer is read
        Object live = queries.liveTick(new LoadedDataset(id, key, ds, "")).get("generation");
        return queries.layers().generation(key) * 1_000_003L + (live instanceof Number n ? n.longValue() : 0L);
    }

    private com.ash.drishtiplatform.framework.server.analytics.host.query.Frames framesOf(Principal p, LoadedDataset ds, ModelQuery q) {
        return ds.dataset().framed() && frames != null ? frames.framesFor(p, ds, q) : null;
    }

    /**
     * Asks a source of a composed or derived dataset a question as the reader: their row rules, masks and entitlements apply inside it (a source is reached through
     * the dataset that names it, as a report reaches its dataset). Not audited on its own: the query that needed it is.
     */
    public QueryResult querySource(Principal p, ItemStore.Item source, ModelQuery q) {
        LoadedDataset ds = loaded(p, source);
        return queries.query(ds, q, caller(p, ds.dataset()), false, framesOf(p, ds, q));
    }

    /**
     * Runs a query against the text of a draft dataset (a reviewer's data preview): the draft's own layers, the caller's row rules and masks. Not audited
     * as a read of the stored dataset: the reviewer asks to see what would be published.
     */
    public QueryResult queryDraft(Principal p, ItemStore.Item item, String body, ModelQuery q) {
        DatasetParser.Result r = DatasetParser.parse(body);
        if (!r.ok()) {
            throw new DrishtiException(ErrorCode.DATASET_INVALID, "the draft of '" + item.title() + "' has errors: " + r.firstError());
        }
        LoadedDataset ds = new LoadedDataset(item.id() + "~review", Layers.key(item.id() + "~review"), r.dataset(), hash(body));
        requireNotLimited(p, ds.dataset());
        QueryResult res = queries.query(ds, q, caller(p, ds.dataset()), false, framesOf(p, ds, q));
        audit.record(p.user(), "bi-query", item.id(), "review preview: " + res.rows() + " rows from " + res.meta().layer());
        viewed(p, item.id(), ds.dataset(), q, "review preview", res.meta().tables(), res.rows(), null);
        return res;
    }

    /** The answer as JSON for a small result: columns with their types and the rows. */
    public Map<String, Object> json(QueryResult r) {
        return json(r, props.jsonMaxRows());
    }

    /**
     * As above with a caller's own ceiling instead of {@code drishti.analytics.query.json-max-rows}: a statement's table or an export's table reads every row it
     * prints (up to its own {@code max-rows}), never what one screen shows (QA2-01).
     */
    public Map<String, Object> json(QueryResult r, int maxRows) {
        if (r.rows() > maxRows) {
            throw new DrishtiException(ErrorCode.QUERY_ROWS, "the answer has " + r.rows() + " rows, more than the " + maxRows
                    + " an answer in JSON may hold (drishti.analytics.query.json-max-rows): ask for format=arrow, or limit it");
        }
        List<Map<String, Object>> cols = new ArrayList<>();
        for (ArrowIpcWriter.Column c : r.columns()) {
            cols.add(Map.of("name", c.name(), "type", switch (c.kind()) {
                case TEXT -> "string";
                case INT64 -> "integer";
                case FLOAT64 -> "decimal";
            }, "masked", r.meta().masked().contains(c.name())));
        }
        List<List<Object>> rows = new ArrayList<>(r.rows());
        for (int i = 0; i < r.rows(); i++) {
            List<Object> row = new ArrayList<>(r.columns().size());
            for (ArrowIpcWriter.Column c : r.columns()) {
                row.add(c.values()[i]);
            }
            rows.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("columns", cols);
        out.put("rows", rows);
        out.put("rowCount", r.rows());
        out.put("meta", meta(r));
        return out;
    }

    public Map<String, Object> meta(QueryResult r) {
        QueryMeta m = r.meta();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("layer", m.layer());
        out.put("rollup", m.rollup());
        out.put("rows", m.rows());
        out.put("millis", m.millis());
        out.put("cached", m.cached());
        out.put("dates", m.dates());
        out.put("dataAsOf", QueryMeta.dataAsOf(null, m));   // each table's date (2.6.7 patch); the asked date is the page's
        out.put("tables", m.tables());
        out.put("masked", m.masked());
        out.put("warnings", m.warnings());
        out.put("generation", m.generation());
        if (m.sql() != null) {
            out.put("sql", m.sql());
        }
        return out;
    }

    /** The answer as an Arrow IPC stream; over the byte limit it is DRS-9023. */
    public byte[] arrow(QueryResult r) {
        byte[] bytes = ArrowIpcWriter.write(r.columns(), r.rows());
        if (bytes.length > props.maxBytes()) {
            throw new DrishtiException(ErrorCode.QUERY_BYTES, "the answer is " + bytes.length + " bytes, over the " + props.maxBytes() + " allowed (drishti.analytics.query.max-bytes): filter or group by less");
        }
        return bytes;
    }

    /** Clears a dataset's layers for the current business date and reads them again, in the background; the dataset's refresh state says how it went. */
    public Map<String, Object> refresh(Principal p, String id) {
        ItemStore.Item item = datasetItem(p, id);
        String layerName = layerDatasetName(p, item);
        if (layerName != null) {
            return refreshLayerDataset(p, item, layerName);
        }
        LoadedDataset ds = loaded(p, item);
        java.time.LocalDate today = sources.currentDate();
        List<String> touched = ds.dataset().tables().values().stream().filter(t -> "cached".equals(t.mode())).map(Dataset.Table::name).toList();
        audit.record(p.user(), "bi-dataset-refresh", id, "layers of " + today + " cleared and rebuilt");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("dataset", id);
        out.put("date", today.toString());
        out.put("refreshing", touched);
        if (refresher != null) {
            out.put("state", refresher.runNow(ds, p.user()));
        } else {
            queries.onLoad(ds.dataset().tables().values().stream().findFirst().map(Dataset.Table::kind).orElse(""), today, List.of(ds));
        }
        return out;
    }

    /** The name of a {@code rachana: 2} dataset item (one of the model layer), or null for a version 1 dataset. */
    private String layerDatasetName(Principal p, ItemStore.Item item) {
        String body = bi.bodyFor(p, item);
        if (!com.ash.drishtiplatform.framework.server.model.layer.DatasetDefParser.isTable(body)) {
            return null;
        }
        com.ash.drishtiplatform.framework.server.model.layer.DatasetDef d = com.ash.drishtiplatform.framework.server.model.layer.DatasetDefParser.parse(body).dataset();
        if (d == null) {
            throw new DrishtiException(ErrorCode.LAYER_DATASET_INVALID, "'" + item.title() + "' has errors: Check it on its page before a refresh");
        }
        return d.name();
    }

    /**
     * A refresh of a dataset of the model layer: its kept Python Transform results are dropped (the next question runs the Transform again, as its reader),
     * and in every published model that reads it, and its implicit model, the tables that read it are cleared and rebuilt in the background.
     */
    private Map<String, Object> refreshLayerDataset(Principal p, ItemStore.Item item, String name) {
        int dropped = frames == null ? 0 : frames.transforms().invalidateNamed(name);
        ModelGateway g = gateway;
        List<ModelReader> readers = g == null ? List.of() : g.readersOf(name);
        readers.forEach(r -> queries.layers().bump(r.loaded().key()));
        java.time.LocalDate today = sources.currentDate();
        audit.record(p.user(), "bi-dataset-refresh", item.id(), "dataset " + name + ": " + dropped + " kept Transform result(s) dropped, tables of " + readers.size() + " model(s) rebuilt");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("dataset", item.id());
        out.put("date", today.toString());
        out.put("refreshing", readers.stream().flatMap(r -> r.tables().stream().map(t -> r.loaded().id() + "/" + t)).toList());
        out.put("models", readers.stream().map(r -> r.loaded().id()).toList());
        out.put("transformResultsDropped", dropped);
        if (refresher != null) {
            out.put("state", refresher.runNow(item.id(), readers, p.user()));
        } else {
            readers.forEach(r -> queries.refresh(r.loaded(), r.tables(), today));
        }
        return out;
    }

    /** Runs a derived dataset's Transform now for the caller (see {@link DatasetController#runTransform}). */
    public Map<String, Object> runTransform(Principal p, String id) {
        ItemStore.Item item = datasetItem(p, id);
        throw new DrishtiException(ErrorCode.QUERY_INVALID, "'" + item.title() + "': derived datasets were removed in 2.2; a Python dataset (source.python) runs its "
                + "Transform when it is asked (write a derived dataset as tables and a model; docs/guides/rupaka/TABLES_AND_MODELS.md)");
    }

    /** The refresh state of a dataset the caller may read: its schedule, last run, status, next run, failures. */
    public Map<String, Object> refreshState(Principal p, String id) {
        ItemStore.Item item = datasetItem(p, id);
        if (layerDatasetName(p, item) != null) {
            if (refresher == null) {
                return Map.of("enabled", false, "scheduled", false);
            }
            // a `refresh:` schedule is run by the scheduler on the implicit one-table dataset (as its table's job, beside Refresh now's state under the
            // same id): show the schedule and its state, not "on demand"
            String body = bi.bodyFor(p, item);
            DatasetParser.Result r = parse(item.id(), body);
            if (r.ok()) {
                Map<String, Object> scheduled = refresher.status(new LoadedDataset(item.id(), Layers.key(item.id()), r.dataset(), hash(body)));
                if (Boolean.TRUE.equals(scheduled.get("scheduled"))) {
                    return scheduled;
                }
            }
            return refresher.status(item.id());
        }
        LoadedDataset ds = loaded(p, item);
        return refresher == null ? Map.of("enabled", false, "scheduled", false) : refresher.status(ds);
    }

    public List<Map<String, Object>> layers(Principal p, String id) {
        ItemStore.Item item = datasetItem(p, id);
        Dataset d = loaded(p, item).dataset();
        return withLive(Layers.key(id), d, queries.layers().inventory(Layers.key(id), d));
    }

    /** A live table has no partitions on disk: its entry says how the in-memory table is doing (state, rows, entities followed, how many push, last change) or that it is not started. */
    private List<Map<String, Object>> withLive(String key, Dataset d, List<Map<String, Object>> inventory) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> e : inventory) {
            Map<String, Object> m = new LinkedHashMap<>(e);
            Dataset.Table t = d.tables().get(String.valueOf(e.get("table")));
            if (t != null && t.isHistory() && queries.keepsLive(d)) {
                m.put("history", queries.live().find(key, t.of()).map(x -> x.historyStats()).orElse(Map.of("state", "not started", "table", t.name())));
            }
            if (t != null && t.isLive() && queries.keepsLive(d)) {
                m.put("live", queries.live().find(key, t.name()).map(x -> {
                    Map<String, Object> st = new LinkedHashMap<>(x.status().toMap());
                    st.put("aggregates", x.aggregateStats());
                    return st;
                }).orElse(Map.of("state", "not started", "table", t.name())));
            }
            out.add(m);
        }
        return out;
    }

    public Map<String, Object> engine() {
        Map<String, Object> m = new LinkedHashMap<>(queries.stats());
        m.put("engine", "duckdb");
        m.put("storeDir", queries.layers().root().toString());
        m.put("live", queries.live().stats());
        if (frames != null) {
            m.put("transforms", frames.transforms().stats());
        }
        m.put("limits", Map.of("timeoutSeconds", props.timeout().toSeconds(), "maxRows", props.maxRows(), "maxBytes", props.maxBytes(), "maxConcurrent", props.maxConcurrent(),
                "maxConcurrentPerUser", props.maxConcurrentPerUser(), "jsonMaxRows", props.jsonMaxRows()));
        return m;
    }

    public PackModels models(Principal p) {
        return new PackModels(packs, graph, sources, props.inferSample(), props.inferMinMatch(), kind -> entitlements.mayOpen(p, kind));
    }

    // ---- data loads --------------------------------------------------------------------------------------------------

    /** A data-load signal: clears and rebuilds the date for every published dataset that reads the kind (those that refresh {@code after-load} are left to the scheduler). */
    public void onLoad(LoadRecord r) {
        List<LoadedDataset> all = published().stream().filter(d -> !DatasetRefresher.afterLoad(d.dataset())).toList();
        List<String> touched = queries.onLoad(r.kind(), r.businessDate(), all);
        if (!touched.isEmpty()) {
            LOG.info("data load {} {}: BI layers cleared for {}", r.kind(), r.businessDate(), touched);
        }
        if (refresher != null) {
            refresher.onLoad(r.kind(), r.businessDate());
        }
    }
}
