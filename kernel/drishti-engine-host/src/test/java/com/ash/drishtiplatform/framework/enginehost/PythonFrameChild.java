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
package com.ash.drishtiplatform.framework.enginehost;

import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.engine.Answer;
import com.ash.drishtiplatform.api.engine.Tables;
import com.ash.drishtiplatform.api.engine.host.arrow.ArrowTableFiles;
import com.ash.drishtiplatform.api.engine.host.process.Supervisor;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;

/**
 * The child JVM of {@link PythonFrameRoundTripTest}: the PACKAGED python engine JAR (the one the build puts in {@code lib/engines}) hosted by the
 * real {@link EngineHost} on the real worker {@link Supervisor}, with table files on a direct-memory budget, at the heap the parent gave it
 * (the test passes -Xmx1024m). It asks a transform over a 20-column frame, twice at once, and prints one line a result:
 * {@code RESULT <name> <value>}.
 * Args: python JAR, interpreter, work folder, python.yaml of the site, rows.
 */
public final class PythonFrameChild {

    static final int COLUMNS = 20;
    static final String TEXT = "def run(t, params):\n    t = t.copy()\n    t['total'] = t[[c for c in t.columns if c.startswith('c')]].sum(axis=1)\n    return t\n";

    private PythonFrameChild() {
    }

    static String sha384(String text) throws Exception {
        return HexFormat.of().formatHex(com.ash.drishtiplatform.tools.codec.Hashes.digest("SHA-384").digest(text.getBytes(StandardCharsets.UTF_8)));
    }

    static Fixtures.Kinds kinds(int rows) throws Exception {
        Fixtures.Kinds k = new Fixtures.Kinds();
        k.put("code-item", new ColumnSet(new String[] {"code-1"}, Map.of(), Map.of("NAME", new String[] {"wide-total"}, "VERSION", new String[] {"1"},
                "HASH", new String[] {sha384(TEXT)}, "INTERFACE", new String[] {"transform"}, "ENTRY", new String[] {""}, "PACKAGES", new String[] {"pandas"},
                "TEXT", new String[] {TEXT}), LocalDate.of(2026, 12, 3)));
        String[] ids = new String[rows];
        Map<String, double[]> numbers = new TreeMap<>();
        for (int c = 0; c < COLUMNS; c++) {
            double[] v = new double[rows];
            for (int r = 0; r < rows; r++) {
                v[r] = r + c;
            }
            numbers.put("c" + c, v);
        }
        for (int r = 0; r < rows; r++) {
            ids[r] = "w" + r;
        }
        k.put("wide", new ColumnSet(ids, numbers, Map.of(), LocalDate.of(2026, 12, 3)));
        return k;
    }

    static HostedEngine.Ask ask() {
        List<String> cols = new ArrayList<>();
        for (int c = 0; c < COLUMNS; c++) {
            cols.add("c" + c + ":number");
        }
        return new HostedEngine.Ask(List.of("transform"), Map.of("item", "wide-total", "tables", List.of(Map.of("name", "wide", "columns", cols)),
                "frames", List.of("wide")), Map.of(), null, false);
    }

    public static void main(String[] args) {
        int code = 0;
        try {
            run(args);
        } catch (Throwable t) {
            t.printStackTrace(System.out);
            code = 1;
        }
        System.exit(code);                                              // the ask pool's threads never keep a failed child alive
    }

    private static void run(String[] args) throws Exception {
        Path jar = Path.of(args[0]);
        String python = args[1];
        Path root = Path.of(args[2]);
        int rows = Integer.parseInt(args[4]);
        Path lib = Files.createDirectories(root.resolve("lib/engines"));
        Files.copy(jar, lib.resolve(jar.getFileName()));
        Path engines = Files.createDirectories(root.resolve("config/engines"));
        Files.writeString(engines.resolve("python.yaml"), Files.readString(Path.of(args[3])).replace("${DRISHTI_COMPUTE_ENABLED:false}", "true"));
        long heap = Runtime.getRuntime().maxMemory();
        System.out.println("RESULT heapMb " + (heap >> 20));
        EngineHostSettings settings = EngineHostSettings.of(k -> null, root, root.resolve("config"), root.resolve("data"));
        ArrowTableFiles.Root arrow = new ArrowTableFiles.Root(512L << 20);
        try (Supervisor sup = new Supervisor(root.resolve("workers"), Supervisor.Os.current(), python);
                EngineHost host = new EngineHost(settings, PythonFrameChild.class.getClassLoader(), new EngineHost.Ports(kinds(rows), KindContracts.NONE, PackUses.NONE,
                        Fixtures::where, new Outputs(null), null, Set.of("row-rules"), Function.identity(), id -> false, null, (id, file) -> file, sup))) {
            host.memory(heap, heap / 4);
            host.tableFiles(arrow::child, 256L << 20);
            host.start();
            HostedEngine py = host.require("python");
            System.out.println("RESULT state " + py.lifecycle());
            ExecutorService pool = Executors.newFixedThreadPool(2);
            List<Future<Answer>> two = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                two.add(pool.submit(() -> py.ask(ask(), FaultHome.ANN)));
            }
            for (int i = 0; i < 2; i++) {
                Answer a = two.get(i).get();
                System.out.println("RESULT status" + i + " " + a.status());
                System.out.println("RESULT words" + i + " missing " + a.missing() + " notes " + a.notes() + " tables " + a.tables().stream().map(t -> t.schema().name()).toList());
                List<Object[]> out = a.table("transform") == null ? List.of() : Tables.rows(a.table("transform"));
                System.out.println("RESULT rows" + i + " " + out.size());
                String cells = out.isEmpty() ? "" : String.valueOf(out.get(out.size() - 1)[2]);
                System.out.println("RESULT last" + i + " " + cells);
            }
            pool.shutdownNow();
            System.out.println("RESULT tableFilesHeld " + host.tableFilesBytes());
            System.out.println("RESULT heapSliceUsed " + ((Number) py.budgetView().get("usedBytes")).longValue());
            System.out.println("RESULT arrowHeld " + arrow.allocated());
        }
        arrow.close();
    }
}
