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
package com.ash.drishtiplatform.framework.plugin.aerospike;

import com.ash.drishtiplatform.api.pluginkit.DrishtiTools;
import com.ash.drishtiplatform.framework.common.LoadLine;
import com.ash.drishtiplatform.framework.lakehost.DrishtiLake;
import com.ash.drishtiplatform.lake.load.RowFeed;
import com.aerospike.client.AerospikeClient;
import com.aerospike.client.Host;
import com.aerospike.client.policy.ClientPolicy;
import com.aerospike.client.policy.WritePolicy;
import com.ash.drishtiplatform.tools.time.LoadGuard;
import com.fasterxml.jackson.core.JsonFactory;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Loads rows into Aerospike in {@link AerospikeLayout}: {@code java -cp <plugin classpath>
 * com.ash.drishtiplatform.framework.plugin.aerospike.AerospikeLoader FILE|- [hosts] [namespace] [--pool-size N] [--ttl-days N] [--future-days N] [--zone Z]}. Each line is
 * {@code {"domain", "kind", "id", "date", "doc", "columns": {path: value}}} ({@code columns}, the fields the pack
 * promotes, is optional), as {@code make_data.py --jsonl} and {@code bulk_trades.py --jsonl} write it; {@code -} reads
 * a stream, so a book of millions loads without a file. Up to 128 writes are in flight; each kind's business dates are
 * recorded once at the end. {@code --ttl-days} lets Aerospike expire each day's documents after that long (history
 * retention without a maintenance job; counted from when each document is written, never from a business date). A row
 * dated after tomorrow in the business zone is not loaded, and the load ends with an error naming it ({@link LoadGuard}).
 * {@code python tools/drishti.py data load --store aerospike} runs it.
 */
public final class AerospikeLoader {

    private AerospikeLoader() {
    }

    public static void main(String[] args) throws Exception {
        String file = args[0];
        String hosts = args.length > 1 && !args[1].startsWith("--") ? args[1] : "localhost:3000";
        String namespace = args.length > 2 && !args[2].startsWith("--") ? args[2] : "test";
        int ttlDays = 0;
        LoadGuard guard = DrishtiTools.loadGuard(args);
        for (int i = 0; i < args.length - 1; i++) {
            if (args[i].equals("--ttl-days")) {
                ttlDays = Integer.parseInt(args[i + 1]);
            }
        }
        WritePolicy policy = new WritePolicy();
        policy.expiration = ttlDays > 0 ? ttlDays * 86_400 : -1;          // -1: never expires
        policy.sendKey = true;
        JsonFactory json = new JsonFactory();
        Map<String, Set<LocalDate>> dates = new ConcurrentHashMap<>();     // "domain\u001fkind" -> its business dates
        AtomicLong n = new AtomicLong();
        AtomicReference<Exception> failed = new AtomicReference<>();
        // --pool-size N (default 20, or DRISHTI_DB_POOL_SIZE): connections to each node; writes in flight never exceed it
        int poolSize = Integer.parseInt(option(args, "--pool-size", System.getenv().getOrDefault("DRISHTI_DB_POOL_SIZE", "20")));
        Semaphore inFlight = new Semaphore(poolSize);
        long t0 = System.nanoTime();
        ClientPolicy client = new ClientPolicy();
        client.maxConnsPerNode = poolSize;                                  // never fewer than the writes in flight
        try (AerospikeClient c = new AerospikeClient(client, Host.parseHosts(hosts, 3000));
             RowFeed in = DrishtiLake.rowFeed(file, RowFeed.asOf(args));          // the load rules: each row's business date (RowFeed)
             ExecutorService writers = Executors.newVirtualThreadPerTaskExecutor()) {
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
                dates.computeIfAbsent(row.domain() + "\u001f" + row.kind(), k -> ConcurrentHashMap.newKeySet()).add(row.date());
                inFlight.acquire();
                writers.execute(() -> {
                    try {
                        AerospikeLayout.write(c, policy, namespace, row.domain(), row.kind(), row.id(), row.date(), row.doc(), row.columns());
                        long done = n.incrementAndGet();
                        if (done % 100_000 == 0) {
                            System.err.printf("aerospike: %,d rows (%,.0f s)%n", done, (System.nanoTime() - t0) / 1e9);
                        }
                    } catch (Exception e) {
                        failed.compareAndSet(null, e);
                    } finally {
                        inFlight.release();
                    }
                });
            }
            inFlight.acquire(poolSize);                                        // every write finished
            if (failed.get() != null) {
                throw failed.get();
            }
            in.notes().forEach(note -> System.err.println("aerospike: " + note));
            dates.forEach((k, ds) -> {
                String[] dk = k.split("\u001f", 2);
                AerospikeLayout.addDates(c, policy, namespace, dk[0], dk[1], ds);
            });
        }
        System.out.printf("aerospike: loaded %,d rows into namespace %s in %,.0f s%n", n.get(), namespace, (System.nanoTime() - t0) / 1e9);
        guard.finish();
    }

    private record Row(String domain, String kind, String id, LocalDate date, String doc, Map<String, Object> columns) {}

    private static Row parse(JsonFactory json, String line) throws java.io.IOException {
        LoadLine l = LoadLine.parse(json, line);
        return new Row(l.domain(), l.kind(), l.id(), l.day(), l.doc(), l.columns());
    }

    private static String option(String[] args, String name, String fallback) {
        for (int i = 0; i < args.length - 1; i++) {
            if (args[i].equals(name)) {
                return args[i + 1];
            }
        }
        return fallback;
    }
}
