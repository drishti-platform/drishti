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
package com.ash.drishtiplatform.framework.plugin.mongodb;

import com.ash.drishtiplatform.api.pluginkit.DrishtiTools;
import com.ash.drishtiplatform.framework.common.LoadLine;
import com.ash.drishtiplatform.framework.lakehost.DrishtiLake;
import com.ash.drishtiplatform.lake.load.RowFeed;
import com.ash.drishtiplatform.tools.time.LoadGuard;
import com.fasterxml.jackson.core.JsonFactory;
import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.BulkWriteOptions;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOneModel;
import com.mongodb.client.model.ReplaceOptions;
import com.mongodb.client.model.WriteModel;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.bson.BsonDocument;
import org.bson.Document;
import org.bson.conversions.Bson;

/**
 * Loads rows into MongoDB in {@link MongoLayout}: {@code java -cp <plugin classpath>
 * com.ash.drishtiplatform.framework.plugin.mongodb.MongoLoader FILE|- [uri] [database] [--keep-days N] [--ttl-days N]
 * [--doc-format string|bson] [--batch N] [--in-flight N] [--as-of yyyy-MM-dd] [--future-days N] [--zone Z]
 * [--max-drop-share F] [--force-drop]}. Each line is {@code {"domain", "kind", "id", "date", "doc",
 * "columns": {path: value}}} ({@code columns}, the fields the pack promotes, is optional), as
 * {@code make_data.py --jsonl} and {@code bulk_trades.py --jsonl} write it; {@code -} reads a stream, so a book of
 * millions loads without a file. Rows go to the domain's collection and their promoted fields to its {@code _columns}
 * collection (both created with zstd compression and the connector's index) in unordered bulk writes of {@code --batch} (1,000) replace-or-insert operations by {@code _id}, at most
 * {@code --in-flight} (16) batches at once on virtual threads: loading the same rows again changes nothing.
 *
 * <p>A load merges into the days it reaches: a document of the stream replaces the one of the same (kind, id, date),
 * and an entity the stream does not carry stays. Nothing is deleted, so a load that is killed half way leaves each
 * day it reached with some documents of the new load and the rest of the old (run it again to finish it); to take an
 * entity out of a day, delete its document. A day the database does not hold yet is recorded in
 * {@code <domain>_loading} before its first document is written, and the record goes once the load has written every
 * document: the connector does not show the day meanwhile, so a new day is never seen half loaded (and a day a killed
 * load began stays hidden until a load of it finishes). A row dated after tomorrow in the business zone is not loaded
 * and the load ends with an error naming it ({@link LoadGuard}).
 *
 * <p>{@code --keep-days N} then deletes, in every domain collection of the database, each kind's business days older
 * than its N newest on or before the newest business date of the load (a plain file's date, a tar's newest folder; a
 * day after it is neither counted nor deleted), and refuses
 * to delete more than {@code --max-drop-share} (0.5) of a kind's days without {@code --force-drop}. {@code --ttl-days
 * N} stamps each document with {@code expireAt} (its business date plus N days) and adds the TTL index, so MongoDB
 * deletes old days by itself. {@code python tools/drishti.py data load --store mongodb} runs it.
 */
public final class MongoLoader {

    private record Row(String domain, String kind, String id, LocalDate date, String doc, Map<String, Object> columns) {}

    private final MongoDatabase db;
    private final MongoLayout.DocFormat format;
    private final int ttlDays;
    private final int batchSize;
    private final Semaphore inFlight;
    private final int maxInFlight;
    private final LoadGuard guard;
    private final Map<String, MongoCollection<BsonDocument>> collections = new ConcurrentHashMap<>();
    private final Map<String, MongoCollection<BsonDocument>> columnCollections = new ConcurrentHashMap<>();
    private final Map<String, List<String>> newDays = new HashMap<>();     // domain -> the days this load writes, cleared of loading at the end
    private final java.util.Set<String> seenDays = new java.util.HashSet<>();
    private final AtomicLong written = new AtomicLong();
    private final AtomicReference<Exception> failed = new AtomicReference<>();
    private final long t0 = System.nanoTime();

    MongoLoader(MongoDatabase db, MongoLayout.DocFormat format, int ttlDays, int batchSize, int maxInFlight) {
        this(db, format, ttlDays, batchSize, maxInFlight, DrishtiTools.loadGuard(new String[0]));
    }

    MongoLoader(MongoDatabase db, MongoLayout.DocFormat format, int ttlDays, int batchSize, int maxInFlight, LoadGuard guard) {
        this.guard = guard;
        this.db = db;
        this.format = format;
        this.ttlDays = ttlDays;
        this.batchSize = batchSize;
        this.maxInFlight = maxInFlight;
        this.inFlight = new Semaphore(maxInFlight);
    }

    public static void main(String[] args) throws Exception {
        String file = args[0];
        String uri = args.length > 1 && !args[1].startsWith("--") ? args[1] : "mongodb://localhost:27017";
        String database = args.length > 2 && !args[2].startsWith("--") ? args[2] : "drishti";
        Map<String, String> options = new HashMap<>();
        for (int i = 0; i < args.length - 1; i++) {
            if (args[i].startsWith("--")) {
                options.put(args[i].substring(2), args[i + 1]);
            }
        }
        // --pool-size N (default 20, or DRISHTI_DB_POOL_SIZE): connections the load may use; writes in flight never exceed it
        int poolSize = Integer.parseInt(options.getOrDefault("pool-size", System.getenv().getOrDefault("DRISHTI_DB_POOL_SIZE", "20")));
        int inFlight = Math.min(Integer.parseInt(options.getOrDefault("in-flight", "16")), poolSize);
        MongoClientSettings settings = MongoClientSettings.builder().applyConnectionString(new ConnectionString(uri))
                .applyToConnectionPoolSettings(p -> p.maxSize(poolSize).maxWaitTime(6, java.util.concurrent.TimeUnit.HOURS)).build();
        try (MongoClient client = MongoClients.create(settings);
             RowFeed in = DrishtiLake.rowFeed(file, RowFeed.asOf(args))) {        // the load rules: each row's business date (RowFeed)
            MongoLoader loader = new MongoLoader(client.getDatabase(database),
                    MongoLayout.DocFormat.valueOf(options.getOrDefault("doc-format", "string").toUpperCase(java.util.Locale.ROOT)),
                    Integer.parseInt(options.getOrDefault("ttl-days", "0")), Integer.parseInt(options.getOrDefault("batch", "1000")), inFlight,
                    DrishtiTools.loadGuard(args));
            long n = loader.load(in);
            System.out.printf("mongodb: loaded %,d rows into database %s in %,.0f s%n", n, database, loader.seconds());
            if (options.containsKey("keep-days")) {
                long t1 = System.nanoTime();
                List<String> domains = client.getDatabase(database).listCollectionNames().into(new ArrayList<>()).stream()
                        .filter(c -> !c.endsWith(MongoLayout.COLUMNS_SUFFIX) && !c.endsWith(MongoLayout.LOADING_SUFFIX) && !c.startsWith("system.")).toList();
                long gone = loader.keepDays(Integer.parseInt(options.get("keep-days")), domains);
                System.out.printf("mongodb: deleted %,d documents older than each kind's %s newest business days in %,d ms%n", gone,
                        options.get("keep-days"), (System.nanoTime() - t1) / 1_000_000);
            }
            loader.guard.finish();
        }
    }

    private double seconds() {
        return (System.nanoTime() - t0) / 1e9;
    }

    /** Loads every line of {@code in}, each row under the business date the load rules give it ({@link RowFeed}); returns the rows written. */
    long load(RowFeed in) throws Exception {
        JsonFactory json = new JsonFactory();
        Map<String, List<Row>> batches = new HashMap<>();             // domain -> the batch being filled
        try (ExecutorService writers = Executors.newVirtualThreadPerTaskExecutor()) {
            String line;
            while ((line = in.next()) != null && failed.get() == null) {
                if (line.isBlank()) {
                    continue;
                }
                Row read = parse(json, line);
                Row row = new Row(read.domain(), read.kind(), read.id(), in.place(read.domain() + "/" + read.kind(), read.date()), read.doc(), read.columns());
                if (!guard.accept(row.date(), row.domain() + " " + row.kind() + " " + row.id())) {
                    continue;
                }
                if (seenDays.add(row.domain() + "\t" + MongoLayout.loadingKey(row.kind(), row.date()))) {
                    hideIfNew(row);
                }
                List<Row> batch = batches.computeIfAbsent(row.domain(), d -> new ArrayList<>(batchSize));
                batch.add(row);
                if (batch.size() >= batchSize) {
                    submit(writers, row.domain(), batch);
                    batches.remove(row.domain());
                }
            }
            for (Map.Entry<String, List<Row>> e : batches.entrySet()) {
                submit(writers, e.getKey(), e.getValue());
            }
            inFlight.acquire(maxInFlight);                             // every batch written
            inFlight.release(maxInFlight);
            in.notes().forEach(n -> System.err.println("mongodb: " + n));
        }
        if (failed.get() != null) {
            throw failed.get();                                        // the new days stay hidden: a load of them shows them
        }
        newDays.forEach((domain, keys) -> {
            var unused = db.getCollection(MongoLayout.loadingCollection(domain)).deleteMany(Filters.in(MongoLayout.KEY, keys));
        });
        return written.get();
    }

    /**
     * A day the domain does not hold yet is recorded as loading before its first document, so readers do not see it
     * half written; every day the load reaches is cleared of that record once the load has finished (a day a dead load
     * began is shown once a load of it finishes).
     */
    private void hideIfNew(Row row) {
        MongoCollection<BsonDocument> c = collection(row.domain());
        Bson day = Filters.and(Filters.eq(MongoLayout.KIND, row.kind()), Filters.eq(MongoLayout.DATE, MongoLayout.day(row.date())));
        String key = MongoLayout.loadingKey(row.kind(), row.date());
        if (c.find(day).projection(new Document(MongoLayout.KEY, 1)).limit(1).first() == null) {
            var unused = db.getCollection(MongoLayout.loadingCollection(row.domain()), BsonDocument.class).replaceOne(Filters.eq(MongoLayout.KEY, key),
                    new BsonDocument(MongoLayout.KEY, new org.bson.BsonString(key)), new ReplaceOptions().upsert(true));
        }
        newDays.computeIfAbsent(row.domain(), d -> new ArrayList<>()).add(key);
    }

    private void submit(ExecutorService writers, String domain, List<Row> rows) throws InterruptedException {
        MongoCollection<BsonDocument> c = collection(domain);
        MongoCollection<BsonDocument> narrow = columnCollections.get(domain);
        inFlight.acquire();
        writers.execute(() -> {
            try {
                List<WriteModel<BsonDocument>> models = new ArrayList<>(rows.size());
                List<WriteModel<BsonDocument>> columns = new ArrayList<>(rows.size());
                ReplaceOptions upsert = new ReplaceOptions().upsert(true);
                for (Row r : rows) {
                    BsonDocument d = MongoLayout.record(r.kind(), r.id(), r.date(), r.doc(), r.columns(), format,
                            ttlDays > 0 ? MongoLayout.expireAt(r.date(), ttlDays) : null);
                    models.add(new ReplaceOneModel<>(Filters.eq(MongoLayout.KEY, d.get(MongoLayout.KEY)), d, upsert));
                    if (!r.columns().isEmpty()) {
                        columns.add(new ReplaceOneModel<>(Filters.eq(MongoLayout.KEY, d.get(MongoLayout.KEY)), MongoLayout.columnsRecord(d), upsert));
                    }
                }
                c.bulkWrite(models, new BulkWriteOptions().ordered(false));
                if (!columns.isEmpty()) {
                    narrow.bulkWrite(columns, new BulkWriteOptions().ordered(false));
                }
                long before = written.getAndAdd(rows.size());
                if (before / 100_000 != (before + rows.size()) / 100_000) {
                    System.err.printf("mongodb: %,d rows (%,.0f s)%n", before + rows.size(), seconds());
                }
            } catch (Exception e) {
                failed.compareAndSet(null, e);
            } finally {
                inFlight.release();
            }
        });
    }

    /** The domain's collection (and its {@code _columns} collection), created and indexed on first use. */
    private MongoCollection<BsonDocument> collection(String domain) {
        return collections.computeIfAbsent(domain, d -> {
            MongoLayout.prepare(db, d, ttlDays > 0);
            columnCollections.put(d, db.getCollection(MongoLayout.columnsCollection(d), BsonDocument.class));
            return db.getCollection(d, BsonDocument.class);
        });
    }

    /**
     * Retention by deletion: for each kind of each domain's collection, every business day older than its {@code keep}
     * newest on or before the load's newest business date ({@link LoadGuard#asOf()}) is deleted (a range of the {@code day_ids} index), in both collections.
     * Every kind is checked first: when one would lose more than {@code --max-drop-share} of its days, nothing is
     * deleted (unless {@code --force-drop}). Returns the documents deleted.
     */
    long keepDays(int keep, java.util.Collection<String> domains) {
        record Cut(String domain, String kind, int before) {}
        List<Cut> cuts = new ArrayList<>();
        for (String domain : domains) {
            MongoCollection<Document> c = db.getCollection(domain);
            for (String kind : c.distinct(MongoLayout.KIND, String.class)) {
                List<LocalDate> dates = c.distinct(MongoLayout.DATE, Filters.eq(MongoLayout.KIND, kind), Integer.class).map(MongoLayout::date)
                        .into(new ArrayList<>());
                var from = guard.keepFromNewest(dates, keep);
                if (from.isPresent()) {
                    long dropping = dates.stream().filter(d -> d.isBefore(from.get())).count();
                    guard.checkDrop(domain + " " + kind, dropping, dates.size(), "business days");
                    cuts.add(new Cut(domain, kind, MongoLayout.day(from.get())));
                }
            }
        }
        long deleted = 0;
        for (Cut cut : cuts) {
            Bson older = Filters.and(Filters.eq(MongoLayout.KIND, cut.kind()), Filters.lt(MongoLayout.DATE, cut.before()));
            deleted += db.getCollection(cut.domain()).deleteMany(older).getDeletedCount();
            var unused = db.getCollection(MongoLayout.columnsCollection(cut.domain())).deleteMany(older);
        }
        return deleted;
    }

    private static Row parse(JsonFactory json, String line) throws java.io.IOException {
        LoadLine l = LoadLine.parse(json, line);
        return new Row(l.domain(), l.kind(), l.id(), l.day(), l.doc(), l.columns());
    }
}
