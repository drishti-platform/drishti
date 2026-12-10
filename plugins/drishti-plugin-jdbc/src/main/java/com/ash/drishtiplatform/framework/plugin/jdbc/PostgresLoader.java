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
package com.ash.drishtiplatform.framework.plugin.jdbc;

import com.ash.drishtiplatform.api.pluginkit.DrishtiTools;
import com.ash.drishtiplatform.tools.time.LoadGuard;
import com.ash.drishtiplatform.framework.common.LoadLine;
import com.fasterxml.jackson.core.JsonFactory;
import java.io.StringReader;
import java.sql.Connection;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.postgresql.PGConnection;
import com.ash.drishtiplatform.framework.common.pool.PoolSettings;
import com.ash.drishtiplatform.framework.common.pool.ResourcePool;
import com.ash.drishtiplatform.framework.lakehost.DrishtiLake;
import com.ash.drishtiplatform.lake.load.RowFeed;

/**
 * Loads rows into PostgreSQL in {@link PostgresLayout}: {@code java -cp <plugin classpath>
 * com.ash.drishtiplatform.framework.plugin.jdbc.PostgresLoader FILE|- [jdbc-url] [--user U] [--password P] [--writers N] [--batch N]
 * [--recreate] [--keep-months N] [--as-of yyyy-MM-dd] [--future-days N] [--zone Z] [--max-drop-share F]
 * [--force-drop] [--pool-size N]}. Each line is {@code {"domain", "kind", "id", "date", "doc", "columns": {path: value}}}, as
 * {@code make_data.py --jsonl} and {@code bulk_trades.py --jsonl} write it; {@code -} reads a stream. The input and the business date
 * each row is filed under follow the load rules ({@link RowFeed}): a tar of {@code <kind>/<YYYY-MM-DD>/} folders, or a file (or a
 * stream) of one kind and one date ({@code --as-of}, its {@code .ready} file's date, its name's, or the business today); a row's own
 * {@code date} is kept as data and only counted when it differs.
 *
 * <p>Each data domain goes to {@code <domain>.entities}. A kind's business date is replaced whole, and readers never
 * see it half done ({@link PostgresStage}): rows are written with {@code COPY} in batches of {@code --batch} (2,000) on
 * {@code --writers} connections at once (8) into a stage nobody reads; once the stream has ended, each (kind, date)
 * is published in one transaction (the day's rows replaced, the day recorded in {@code entity_dates}), up to
 * {@code --writers} days at once. A load that fails or is killed leaves every day as it was. {@code --recreate}
 * builds each domain the stream reaches anew in a shadow schema and swaps it in in one transaction. A promoted path
 * seen with a value for the first time becomes a column ({@code double precision} for a number). At the end the
 * partitions written are vacuumed and analysed (so a day's ids come from the index alone).
 *
 * <p>Dates are guarded ({@link LoadGuard}): a row dated after tomorrow in the business zone is not loaded (the load
 * then ends with an error naming it), and {@code --keep-months N} drops the partitions older than the N newest months
 * counted back from the newest business date of the load (a plain file's date, a tar's newest folder), never from the
 * newest date the store holds, and refuses to drop more than
 * {@code --max-drop-share} of a domain's rows without {@code --force-drop}. {@code python tools/drishti.py data load --store postgres} runs it.
 */
public final class PostgresLoader {

    private record Row(String schema, String kind, String id, LocalDate date, String doc, Map<String, Object> columns, long line) {}

    /** The business date given for a plain input ({@code --as-of}; {@link RowFeed}), null: its name's, or today. */
    private LocalDate asOf;

    private final String url;
    private final String user;
    private final String password;
    private final int writers;
    private final int batchSize;
    private final PoolSettings poolSettings;
    private final boolean recreate;
    private final LoadGuard guard;
    private final Map<String, PostgresStage> stages = new LinkedHashMap<>();
    private final AtomicReference<Exception> failed = new AtomicReference<>();
    private final AtomicLong written = new AtomicLong();

    private PostgresLoader(String url, String user, String password, int writers, int batchSize, boolean recreate, LoadGuard guard,
            PoolSettings poolSettings) {
        this.url = url;
        this.user = user;
        this.password = password;
        // the pool holds the admin connection (it keeps the load's advisory lock) and the writers: never more writers than it can lend
        // units of work queue behind the connections for as long as a batch or a day takes; the admin lease lasts the whole load
        this.poolSettings = poolSettings.withSize(Math.max(2, poolSettings.size())).withWaits(java.time.Duration.ofHours(6), java.time.Duration.ofHours(6));
        this.writers = Math.min(Math.max(1, writers), this.poolSettings.size() - 1);
        this.batchSize = Math.max(1, batchSize);
        this.recreate = recreate;
        this.guard = guard;
    }

    public static void main(String[] args) throws Exception {
        String file = args[0];
        String url = args.length > 1 && !args[1].startsWith("--") ? args[1] : env("DRISHTI_PG_URL", "jdbc:postgresql://localhost:5432/drishti");
        String user = option(args, "--user", env("DRISHTI_PG_USER", "drishti"));
        String password = option(args, "--password", env("DRISHTI_PG_PASSWORD", "drishti"));
        int writers = Integer.parseInt(option(args, "--writers", "8"));
        int batch = Integer.parseInt(option(args, "--batch", "2000"));
        int keepMonths = Integer.parseInt(option(args, "--keep-months", "0"));
        boolean recreate = List.of(args).contains("--recreate");
        // --pool-size N (default 20, or DRISHTI_DB_POOL_SIZE): connections the load may hold at once, the admin connection included
        Map<String, String> pool = new HashMap<>();
        pool.put("pool-size", option(args, "--pool-size", env("DRISHTI_DB_POOL_SIZE", String.valueOf(PoolSettings.DEFAULT_SIZE))));
        PostgresLoader loader = new PostgresLoader(url, user, password, writers, batch, recreate, DrishtiTools.loadGuard(args), PoolSettings.resolve(pool));
        loader.asOf = RowFeed.asOf(args);
        loader.load(file, keepMonths);
    }

    private static String env(String name, String fallback) {
        String v = System.getenv(name);
        return v == null || v.isBlank() ? fallback : v;
    }

    private static String option(String[] args, String name, String fallback) {
        for (int i = 0; i < args.length - 1; i++) {
            if (args[i].equals(name)) {
                return args[i + 1];
            }
        }
        return fallback;
    }

    private void load(String file, int keepMonths) throws Exception {
        long t0 = System.nanoTime();
        java.util.Properties props = new java.util.Properties();
        props.setProperty("user", user);
        props.setProperty("password", password);
        try (ResourcePool<Connection> pool = JdbcPool.create("postgres-loader", poolSettings, url, props);
             var adminLease = pool.borrow()) {                          // held for the whole load: it keeps the advisory lock
            Connection admin = adminLease.get();
            try {
                stage(admin, pool, file);
                System.err.printf("postgres: %,d rows staged in %,.1f s%n", written.get(), (System.nanoTime() - t0) / 1e9);
                publish(admin, pool);
            } finally {
                for (PostgresStage s : stages.values()) {
                    try {
                        s.close(admin);                                // after a failure: the stage goes, the domain is as it was
                    } catch (Exception e) {
                        System.err.println("postgres: could not drop the stage of " + s + ": " + e.getMessage());
                    }
                }
            }
            vacuum(admin);
            retain(admin, keepMonths);
        }
        System.out.printf("postgres: loaded %,d rows in %,.1f s%n", written.get(), (System.nanoTime() - t0) / 1e9);
        guard.finish();
    }

    /** Reads the stream and COPYs every row into its domain's stage, on {@code writers} connections at once. */
    private void stage(Connection admin, ResourcePool<Connection> pool, String file) throws Exception {
        Semaphore inFlight = new Semaphore(writers * 2);
        JsonFactory json = new JsonFactory();
        try (RowFeed in = DrishtiLake.rowFeed(file, asOf);
             ExecutorService copy = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Row> batch = new ArrayList<>(batchSize);
            String line;
            long lineNo = 0;
            while ((line = in.next()) != null && failed.get() == null) {
                lineNo++;
                if (line.isBlank()) {
                    continue;
                }
                Row read = parse(json, line, lineNo);
                Row row = new Row(read.schema(), read.kind(), read.id(), in.place(read.schema() + "/" + read.kind(), read.date()), read.doc(),
                        read.columns(), read.line());
                if (!guard.accept(row.date(), row.schema() + " " + row.kind() + " " + row.id())) {
                    continue;
                }
                if (!batch.isEmpty() && !batch.get(0).schema().equals(row.schema())) {
                    submit(copy, pool, inFlight, batch);
                    batch = new ArrayList<>(batchSize);
                }
                prepare(admin, row);
                batch.add(row);
                if (batch.size() == batchSize) {
                    submit(copy, pool, inFlight, batch);
                    batch = new ArrayList<>(batchSize);
                }
            }
            if (!batch.isEmpty() && failed.get() == null) {
                submit(copy, pool, inFlight, batch);
            }
            inFlight.acquire(writers * 2);                                 // every batch written
            in.notes().forEach(n -> System.err.println("postgres: " + n));
        }
        if (failed.get() != null) {
            throw failed.get();
        }
    }

    /** Before a row is staged: its domain's stage, its month's partition, its new columns, and its day counted. */
    private void prepare(Connection admin, Row row) throws Exception {
        PostgresStage s = stages.get(row.schema());
        if (s == null) {
            s = PostgresStage.open(admin, row.schema(), recreate);
            stages.put(row.schema(), s);
        }
        s.add(admin, row.kind(), row.date());
        for (Map.Entry<String, Object> e : row.columns().entrySet()) {
            if (e.getValue() != null && !s.columns().containsKey(PostgresLayout.column(e.getKey()))) {
                s.addColumn(admin, e.getKey(), e.getValue() instanceof Double);
            }
        }
    }

    private void submit(ExecutorService copy, ResourcePool<Connection> pool, Semaphore inFlight, List<Row> batch) throws InterruptedException {
        PostgresStage s = stages.get(batch.get(0).schema());
        Map<String, Boolean> columns = new LinkedHashMap<>();                // the promoted columns these rows carry
        for (Row r : batch) {
            r.columns().forEach((path, v) -> {
                String c = PostgresLayout.column(path);
                if (s.columns().containsKey(c)) {
                    columns.put(c, s.columns().get(c));
                }
            });
        }
        String into = s.into();
        inFlight.acquire();
        copy.execute(() -> {
            try {
                try (var lease = pool.borrow()) {                    // one batch, then back to the pool
                    write(lease.get(), into, batch, columns);
                }
                written.addAndGet(batch.size());
                if (written.get() / 100_000 != (written.get() - batch.size()) / 100_000) {
                    System.err.printf("postgres: %,d rows%n", written.get());
                }
            } catch (Exception e) {
                failed.compareAndSet(null, e);
            } finally {
                inFlight.release();
            }
        });
    }

    /** One batch with COPY (text format). */
    private static void write(Connection c, String into, List<Row> batch, Map<String, Boolean> columns) throws Exception {
        StringBuilder sql = new StringBuilder("COPY ").append(into).append(" (kind, id, business_date, doc, ").append(PostgresStage.LINE);
        columns.keySet().forEach(n -> sql.append(", \"").append(n).append('"'));
        sql.append(") FROM STDIN");
        StringBuilder data = new StringBuilder(batch.size() * 8_192);
        Map<String, String> paths = new HashMap<>();
        for (Row r : batch) {
            r.columns().keySet().forEach(p -> paths.putIfAbsent(PostgresLayout.column(p), p));
        }
        for (Row r : batch) {
            escape(data, r.kind()).append('\t');
            escape(data, r.id()).append('\t').append(r.date()).append('\t');
            escape(data, r.doc());
            data.append('\t').append(r.line());
            for (Map.Entry<String, Boolean> col : columns.entrySet()) {
                Object v = r.columns().get(paths.get(col.getKey()));
                data.append('\t');
                if (v == null || col.getValue() && !(v instanceof Double)) {
                    data.append("\\N");
                } else if (v instanceof Double d) {
                    data.append(!col.getValue() && d == Math.rint(d) && !Double.isInfinite(d) ? String.valueOf(d.longValue()) : String.valueOf(d));
                } else {
                    escape(data, v.toString());
                }
            }
            data.append('\n');
        }
        ((PGConnection) c.unwrap(PGConnection.class)).getCopyAPI().copyIn(sql.toString(), new StringReader(data.toString()));
    }

    private static StringBuilder escape(StringBuilder out, String s) {
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> out.append(ch);
            }
        }
        return out;
    }

    /**
     * Publishes every staged day: a recreated domain swapped in whole; otherwise each (kind, date) in a transaction
     * of its own, up to {@code writers} at once. A day that fails to publish (a duplicate id) stays as it was.
     */
    private void publish(Connection admin, ResourcePool<Connection> pool) throws Exception {
        long t0 = System.nanoTime();
        int published = 0;
        List<Future<Long>> done = new ArrayList<>();
        try (ExecutorService swaps = Executors.newVirtualThreadPerTaskExecutor()) {
            for (PostgresStage s : stages.values()) {
                s.reportDuplicates(admin, 10);                       // named before anything is published
            }
            for (PostgresStage s : stages.values()) {
                if (s.recreate()) {
                    s.publishRecreated(admin);
                    published += s.days().values().stream().mapToInt(Map::size).sum();
                    continue;
                }
                s.indexStage(admin);
                for (var k : s.days().entrySet()) {
                    for (LocalDate day : k.getValue().keySet()) {
                        done.add(swaps.submit(() -> {
                            try (var lease = pool.borrow()) {            // one day, then back to the pool
                                return s.publishDay(lease.get(), k.getKey(), day);
                            }
                        }));
                    }
                }
            }
            Exception first = null;
            for (Future<Long> f : done) {
                try {
                    f.get();
                    published++;
                } catch (ExecutionException e) {
                    first = first == null && e.getCause() instanceof Exception x ? x : first;
                }
            }
            if (first != null) {
                throw first;
            }
        }
        System.err.printf("postgres: %d business days published in %,.1f s%n", published, (System.nanoTime() - t0) / 1e9);
    }

    /** The partitions written, vacuumed and analysed: the visibility map gives a day's ids from the index alone. */
    private void vacuum(Connection admin) throws Exception {
        try (Statement st = admin.createStatement()) {
            for (PostgresStage s : stages.values()) {
                for (String p : s.partitions()) {
                    st.execute("VACUUM (ANALYZE) " + p);
                }
            }
        }
    }

    /**
     * {@code --keep-months N}: in each domain loaded, the partitions of the months before the N newest counted back
     * from {@code --as-of} dropped with their dates in one transaction; refused when that is more than
     * {@code --max-drop-share} of the domain's rows.
     */
    private void retain(Connection admin, int keepMonths) throws Exception {
        if (keepMonths <= 0) {
            return;
        }
        LocalDate keepFrom = guard.keepFromMonths(keepMonths);
        for (String schema : stages.keySet()) {
            List<String> old = PostgresLayout.partitionsBefore(admin, schema, keepFrom);
            if (old.isEmpty()) {
                continue;
            }
            long[] rows = PostgresLayout.rowsBefore(admin, schema, keepFrom);
            guard.checkDrop(schema, rows[0], rows[1], "rows");
            boolean auto = admin.getAutoCommit();
            admin.setAutoCommit(false);
            try (Statement st = admin.createStatement()) {
                for (String p : old) {
                    st.execute("DROP TABLE " + schema + "." + p);
                }
                st.execute("DELETE FROM " + schema + "." + PostgresLayout.DATES + " WHERE business_date < '" + keepFrom + "'");
                admin.commit();
            } catch (Exception e) {
                admin.rollback();
                throw e;
            } finally {
                admin.setAutoCommit(auto);
            }
            old.forEach(p -> System.out.println("postgres: dropped " + schema + "." + p + " (keeping from " + keepFrom + ")"));
        }
    }

    /** One input line as a row; a line that cannot be loaded fails the load, naming the line and the id. */
    private static Row parse(JsonFactory json, String text, long lineNo) throws java.io.IOException {
        String id = null;
        try {
            Row r = parseRow(json, text, lineNo);
            id = r.id();
            nulFree(lineNo, id, "id", r.id());
            nulFree(lineNo, id, "kind", r.kind());
            nulFree(lineNo, id, "doc", r.doc());
            for (Map.Entry<String, Object> c : r.columns().entrySet()) {
                nulFree(lineNo, id, "column " + c.getKey(), c.getKey());
                nulFree(lineNo, id, "column " + c.getKey(), c.getValue() instanceof String v ? v : null);
            }
            return r;
        } catch (java.io.IOException | RuntimeException e) {
            if (e.getMessage() != null && e.getMessage().startsWith("line ")) {
                throw e;
            }
            throw new java.io.IOException("line " + lineNo + (id == null ? "" : " (id " + id + ")") + ": " + e.getMessage(), e);
        }
    }

    private static void nulFree(long lineNo, String id, String what, String value) throws java.io.IOException {
        if (value != null && value.indexOf('\0') >= 0) {
            throw new java.io.IOException("line " + lineNo + " (id " + id + "): the " + what + " contains \\u0000, which PostgreSQL text cannot hold; "
                    + "remove it from the source data. Nothing was published");
        }
    }

    private static Row parseRow(JsonFactory json, String line, long lineNo) throws java.io.IOException {
        LoadLine l = LoadLine.parseValuesOnly(json, line);
        if (l.domain() == null || l.kind() == null || l.id() == null || l.doc() == null) {
            throw new java.io.IOException("a row needs domain, kind, id and doc: " + (line.length() > 200 ? line.substring(0, 200) + "…" : line));
        }
        return new Row(PostgresLayout.schema(l.domain()), l.kind(), l.id(), l.day(), l.doc(), l.columns(), lineNo);
    }
}
