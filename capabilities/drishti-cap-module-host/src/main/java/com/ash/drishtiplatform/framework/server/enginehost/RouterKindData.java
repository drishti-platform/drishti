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
package com.ash.drishtiplatform.framework.server.enginehost;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.VectorSink;
import com.ash.drishtiplatform.framework.common.support.VectorReads;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.enginehost.KindData;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * The engines' read API over the server's router (EN-40): a kind or lake table read the normal way (its connectors, the read order, the
 * lake connectors over Drishti Lake's {@code TableSnapshot.columns} and {@code vectors}), so an engine never sees a connector, a credential
 * or a path. Row rules and masks are the host's ({@code LakeInputs}), applied to what this returns.
 */
final class RouterKindData implements KindData {

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(RouterKindData.class);

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    private final SourceRouter router;
    private final Duration budget;
    private final VectorReads.Options reads;

    private final Function<String, Path> contracts;

    /** As below with no data contracts: no column is supplied by the host. */
    RouterKindData(SourceRouter router, Duration budget, VectorReads.Options reads) {
        this(router, budget, reads, kind -> null);
    }

    /**
     * {@code reads}: how many files of a date a vector read may decode at once and the decoded bytes it may hold waiting;
     * {@code contracts}: a kind's data contract file, or null when the running packs have none.
     */
    RouterKindData(SourceRouter router, Duration budget, VectorReads.Options reads, Function<String, Path> contracts) {
        this.contracts = contracts;
        this.router = router;
        this.budget = budget;
        this.reads = reads;
    }

    /** The contract of a kind among the running packs' ({@code contracts/<kind>.contract.yaml}), read when asked: packs come and go. */
    static Function<String, Path> contractsOf(PackRegistry packs) {
        return kind -> packs.packs().stream().filter(p -> p.kinds().contains(kind) && p.dir() != null)
                .map(p -> p.dir().resolve("contracts").resolve(kind + ".contract.yaml")).filter(Files::isRegularFile).findFirst().orElse(null);
    }

    @Override
    public String datedBy(String kind) {
        Path file = contracts.apply(kind);
        if (file == null) {
            return null;
        }
        try {
            JsonNode dated = YAML.readTree(Files.readAllBytes(file)).path("dated-by");
            return dated.isTextual() && !dated.asText().isBlank() ? dated.asText() : null;
        } catch (IOException e) {
            LOG.warn("engine input: the contract of {} cannot be read: {}", kind, e.toString());
            return null;
        }
    }

    private static AsOf asOf(LocalDate date) {
        return date == null ? AsOf.LATEST : AsOf.of(date);
    }

    @Override
    public boolean serves(String kind) {
        return !router.readers(kind).isEmpty();
    }

    @Override
    public Optional<java.util.NavigableSet<LocalDate>> dates(String kind) {
        return router.heldDates(kind);
    }

    @Override
    public Optional<LocalDate> latest(String kind) {
        return router.latestDate(kind);
    }

    @Override
    public Optional<String> stamp(String kind, LocalDate date) {
        return router.dataVersion(kind, asOf(date));
    }

    @Override
    public Optional<ColumnSet> columns(String kind, Collection<String> paths, LocalDate date) {
        Optional<ColumnSet> c = router.columns(kind, paths, asOf(date), budget);
        if (c.isPresent()) {
            return c;
        }
        Optional<ColumnSet> d = fromDocuments(kind, paths, date);
        if (d.isPresent()) {
            return d;
        }
        // a large kind with some asked fields not kept as columns: the kept ones (the others read as absent; the engine names them)
        java.util.Set<String> held = router.columnar(kind);
        java.util.List<String> kept = paths.stream().filter(held::contains).toList();
        return kept.isEmpty() || kept.size() == paths.size() ? Optional.empty() : router.columns(kind, kept, asOf(date), budget);
    }

    /** Most documents a kind without columns is read by (a small reference kind: scenario sets, limits); more answers absent. */
    static final int DOCUMENT_ROWS = 200_000;

    /**
     * A kind whose source keeps no columns for these paths (a document kind: a field holding a list, such as a scenario set's dates) read
     * as documents into columns: a number field as numbers, a list as its items joined by commas, anything else as text. Empty when the
     * kind has no documents on the date or more than {@link #DOCUMENT_ROWS}.
     */
    private Optional<ColumnSet> fromDocuments(String kind, Collection<String> paths, LocalDate date) {
        java.util.List<com.ash.drishtiplatform.api.EntityDocument> docs = new java.util.ArrayList<>();
        boolean[] over = {false};
        try {
            router.documents(kind, asOf(date), d -> {
                if (docs.size() >= DOCUMENT_ROWS) {
                    over[0] = true;
                } else if (!d.deleted()) {
                    docs.add(d);
                }
            });
        } catch (com.ash.drishtiplatform.framework.engine.source.CorrectionsUnreadable e) {
            throw e;                                                // never an engine input on uncorrected values
        } catch (RuntimeException e) {
            return Optional.empty();
        }
        if (docs.isEmpty() || over[0]) {
            return Optional.empty();
        }
        return toColumns(rows(docs, null), paths, date);
    }

    /**
     * The engine file's read of a reference kind (ENGINE SPEC {@code inputs.<name>.as-of}, {@code .field}): with {@code onOrBefore} each
     * record's latest version on or before the date, as the in-tree loaders read documents as of a date (the kind's own documents of the
     * date, else every record listed across dates and fetched as of it); with {@code field} the items of each record's list-of-records
     * field are the rows, each with its record's fields beside its own (a credit limit's {@code BUCKETS} under its {@code LIMIT_ID}).
     */
    @Override
    public Optional<ColumnSet> columns(String kind, Collection<String> paths, LocalDate date, boolean onOrBefore, String field) {
        if (!onOrBefore && field == null) {
            return columns(kind, paths, date);
        }
        java.util.Map<String, com.ash.drishtiplatform.api.EntityDocument> docs = new java.util.LinkedHashMap<>();
        try {
            boolean whole = router.documents(kind, asOf(date), d -> docs.put(d.ref().id(), d));
            if (!whole) {                                           // as the in-tree loaders: the listing only when the kind cannot be read whole
                docs.clear();                                       // (a Delta lake connector reads documents entity by entity: the listing, then the fetch)
                var listing = router.listAcross(kind, DOCUMENT_ROWS, budget, asOf(date), new com.ash.drishtiplatform.rachana.bind.SourceFailures());
                var refs = listing.hits().stream().map(h -> h.ref()).toList();
                router.fetchAll(refs, budget, asOf(date)).forEach((ref, d) -> docs.put(ref.id(), d));
            }
        } catch (com.ash.drishtiplatform.framework.engine.source.CorrectionsUnreadable e) {
            throw e;                                                // never an engine input on uncorrected values
        } catch (RuntimeException e) {
            LOG.warn("engine input: reading {} as documents (field {}) failed: {}", kind, field, e.toString());
            return Optional.empty();
        }
        java.util.List<com.ash.drishtiplatform.api.EntityDocument> live = docs.values().stream().filter(d -> !d.deleted()).toList();
        if (live.isEmpty() || live.size() > DOCUMENT_ROWS) {
            LOG.warn("engine input: {} holds {} documents on {} (field {}): none or more than {}", kind, live.size(), date, field, DOCUMENT_ROWS);
            return Optional.empty();
        }
        Optional<ColumnSet> read = toColumns(rows(live, field), paths, date);
        if (read.isEmpty()) {
            LOG.warn("engine input: {} on {}: {} documents gave no rows for field {} (paths {})", kind, date, live.size(), field, paths);
        }
        return read;
    }

    /** A row read from documents: its id and its fields (an item's own, then its record's). */
    private record DocRow(String id, java.util.function.Function<String, com.ash.drishtiplatform.api.DataNode> get) {}

    private static java.util.List<DocRow> rows(java.util.List<com.ash.drishtiplatform.api.EntityDocument> docs, String field) {
        java.util.List<com.ash.drishtiplatform.api.EntityDocument> sorted = new java.util.ArrayList<>(docs);
        sorted.sort(java.util.Comparator.comparing(d -> d.ref().id()));
        java.util.List<DocRow> out = new java.util.ArrayList<>();
        for (com.ash.drishtiplatform.api.EntityDocument d : sorted) {
            com.ash.drishtiplatform.api.DataNode data = d.data();
            if (field == null) {
                out.add(new DocRow(d.ref().id(), data::get));
                continue;
            }
            com.ash.drishtiplatform.api.DataNode items = data.get(field);
            for (int j = 0; items instanceof com.ash.drishtiplatform.api.DataNode.Arr && j < items.size(); j++) {
                com.ash.drishtiplatform.api.DataNode item = items.get(j);
                out.add(new DocRow(d.ref().id() + "#" + j, p -> {
                    com.ash.drishtiplatform.api.DataNode v = item.get(p);
                    return v.isMissing() ? data.get(p) : v;
                }));
            }
        }
        return out;
    }

    /** Rows into columns: a number field as numbers, a list as its items joined by commas, anything else as text. */
    private static Optional<ColumnSet> toColumns(java.util.List<DocRow> docs, Collection<String> paths, LocalDate date) {
        int n = docs.size();
        if (n == 0) {
            return Optional.empty();
        }
        String[] ids = new String[n];
        java.util.Map<String, double[]> numbers = new java.util.LinkedHashMap<>();
        java.util.Map<String, String[]> texts = new java.util.LinkedHashMap<>();
        for (String p : paths) {
            boolean numeric = true;
            boolean any = false;
            for (DocRow d : docs) {
                com.ash.drishtiplatform.api.DataNode v = d.get().apply(p);
                if (!v.isMissing() && !v.isNull()) {
                    any = true;
                    numeric &= v.unwrap() instanceof Number;
                }
            }
            if (!any) {
                continue;                                              // the documents do not hold it: absent, the engine names it
            }
            double[] num = numeric ? new double[n] : null;
            String[] txt = numeric ? null : new String[n];
            for (int i = 0; i < n; i++) {
                com.ash.drishtiplatform.api.DataNode v = docs.get(i).get().apply(p);
                if (numeric) {
                    num[i] = v.isMissing() || v.isNull() ? Double.NaN : v.asDouble();
                } else if (v.isMissing() || v.isNull()) {
                    txt[i] = null;
                } else if (v.size() > 0 && !(v.unwrap() instanceof String)) {
                    java.util.List<String> items = new java.util.ArrayList<>();
                    for (int j = 0; j < v.size(); j++) {
                        items.add(v.get(j).asText());
                    }
                    txt[i] = String.join(",", items);
                } else {
                    txt[i] = v.asText();
                }
            }
            if (numeric) {
                numbers.put(p, num);
            } else {
                texts.put(p, txt);
            }
        }
        for (int i = 0; i < n; i++) {
            ids[i] = docs.get(i).id();
        }
        return Optional.of(new ColumnSet(ids, numbers, texts, date));
    }

    @Override
    public Optional<HostFile> hostFile(String kind, java.util.List<String> paths, java.util.List<String> vectors, LocalDate date) {
        if (router.overrides(kind, paths, asOf(date)).touches(paths)) {
            // the engine would read the source's file as it is: with write-back corrections on the fields it reads, it takes the routes that
            // lay them over (columns, vectors) instead
            LOG.info("engine input: {} on {} has write-back corrections on the fields read; no host file (read as columns and vectors)", kind, date);
            return Optional.empty();
        }
        try {
            return router.hotFile(new com.ash.drishtiplatform.api.BulkRequest(kind, asOf(date), paths, vectors, null, null, true))
                    .map(f -> new HostFile(f.file(), f.numbers(), f.texts(), f.paths(), f.rows(), f.businessDate(), f::close));
        } catch (Exception e) {
            LOG.warn("engine input: no host file of {} on {}: {}", kind, date, e.toString());
            return Optional.empty();
        }
    }

    @Override
    public boolean hot(String kind, LocalDate date) {
        try {
            return router.hotReady(kind, asOf(date));
        } catch (Exception e) {
            LOG.warn("engine input: cannot tell whether {} on {} is hot: {}", kind, date, e.toString());
            return false;
        }
    }

    @Override
    public java.util.Set<String> columnar(String kind) {
        return router.columnar(kind);
    }

    @Override
    public boolean vectors(String kind, String column, List<String> texts, LocalDate date, VectorSink sink) throws Exception {
        if (mapped(kind, column, texts, date, sink)) {
            return true;
        }
        // the source may decode several files at once; the rows still reach the sink in file order, on this thread
        if (router.vectors(kind, column, texts, asOf(date), VectorReads.parallel(sink, reads))) {
            return true;
        }
        // a kind that keeps the vector as a list field of its documents (a small one: the FX scenarios of a date), in id order
        java.util.List<com.ash.drishtiplatform.api.EntityDocument> docs = new java.util.ArrayList<>();
        router.documents(kind, asOf(date), d -> {
            if (!d.deleted() && docs.size() <= DOCUMENT_ROWS) {
                docs.add(d);
            }
        });
        if (docs.isEmpty() || docs.size() > DOCUMENT_ROWS) {
            return false;
        }
        docs.sort(java.util.Comparator.comparing(d -> d.ref().id()));
        boolean any = false;
        for (com.ash.drishtiplatform.api.EntityDocument d : docs) {
            com.ash.drishtiplatform.api.DataNode v = d.data().get(column);
            if (!(v instanceof com.ash.drishtiplatform.api.DataNode.Arr) || v.size() == 0) {
                continue;                                              // only a list of numbers is a vector (a marker object is not)
            }
            double[] values = new double[v.size()];
            for (int j = 0; j < values.length; j++) {
                values[j] = v.get(j).asDouble();
            }
            String[] t = new String[texts.size()];
            for (int k = 0; k < t.length; k++) {
                com.ash.drishtiplatform.api.DataNode x = d.data().get(texts.get(k));
                t[k] = x.isMissing() || x.isNull() ? null : x.asText();
            }
            sink.row(d.ref().id(), values, values.length, t);
            any = true;
        }
        return any;
    }

    /**
     * The vector column of a hot date read through {@code bulk} (views over the mapped entry, no heap copy of the column): each row is
     * copied into the one reused array the sink contract gives, then the lease is released. False when no source answers mapped (a cold
     * date, a text the entry does not hold as text): the caller then reads as it always did.
     */
    private boolean mapped(String kind, String column, List<String> texts, LocalDate date, VectorSink sink) throws Exception {
        Optional<com.ash.drishtiplatform.api.BulkRead> got = router.bulk(
                new com.ash.drishtiplatform.api.BulkRequest(kind, asOf(date), texts, List.of(column), null, null, true));
        if (got.isEmpty()) {
            return false;
        }
        // write-back's corrections of the text columns, patched row by row (the mapped entry holds the source's values)
        com.ash.drishtiplatform.framework.engine.source.Overrides laid = router.overrides(kind, texts, asOf(date));
        try (com.ash.drishtiplatform.api.BulkRead b = got.get()) {
            com.ash.drishtiplatform.api.engine.DoubleVectors v = b.doubles(column);
            if (v == null) {
                return false;                                          // held as floats here: the plain read decodes them
            }
            for (String t : texts) {
                if (b.columns().carrier(t) != com.ash.drishtiplatform.api.engine.ColumnSchema.Carrier.TEXT) {
                    return false;
                }
            }
            double[] values = new double[v.width()];
            String[] out = new String[texts.size()];
            for (int i = 0; i < b.rows(); i++) {
                int n = v.length(i);
                if (n > 0) {
                    v.row(i).get(values, 0, n);
                }
                for (int k = 0; k < out.length; k++) {
                    out[k] = b.columns().text(texts.get(k), i);
                }
                sink.row(b.id(i), values, n, laid.isEmpty() ? out : laid.patchTexts(b.id(i), texts, out));
            }
        }
        return true;
    }
}
