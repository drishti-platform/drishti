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
package com.ash.drishtiplatform.framework.server.record;

import com.ash.drishtiplatform.framework.server.model.mq.FormulaProbe;
import com.ash.drishtiplatform.framework.server.model.mq.QueryPlanCheck;
import com.ash.drishtiplatform.rachana.el.FunctionProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.TreeMap;

/**
 * The preflight of the answer harness (i10 W5.4): what must hold before a single case is asked, or every comparison after it proves nothing. It fails the run
 * (an {@link IllegalStateException} naming the difference) when
 * <ul>
 * <li>a services file does not resolve ({@code FormulaProbe}, {@code QueryPlanCheck}, the rachana {@code FunctionProvider}: the holder would be {@code null}
 * and the checks pass silently) or resolves to the old package (cut map risk 2);</li>
 * <li>the engine's classes are on the class path more than once (risk 1: the engine's statics and thread-locals would exist twice);</li>
 * <li>the two sides differ in DuckDB's version, threads, memory limit, the pivot core's shards or local shards (risk 3), or a recording was made with another
 * DuckDB version or thread count than this run.</li>
 * </ul>
 */
public final class Preflight {

    /** The engine's package: the services of the new code live here. */
    static final String ENGINE = "com.ash.drishtiplatform.engines.analytics.";
    private static final String HOST_QUERY = "com.ash.drishtiplatform.framework.server.analytics.host.query.";
    /** The recording's count of formulas in the corpus: the corpus the run reads must have as many. */
    static final int FORMULAS_IN_CORPUS = 76;

    private Preflight() {}

    /** The providers each services file resolves to, by interface name (a sorted list of class names). */
    public static Map<String, Object> services() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(FormulaProbe.class.getName(), names(ServiceLoader.load(FormulaProbe.class)));
        out.put(QueryPlanCheck.class.getName(), names(ServiceLoader.load(QueryPlanCheck.class)));
        out.put(FunctionProvider.class.getName(), names(ServiceLoader.load(FunctionProvider.class)));
        return out;
    }

    private static List<String> names(Iterable<?> providers) {
        List<String> out = new ArrayList<>();
        providers.forEach(p -> out.add(p.getClass().getName()));
        Collections.sort(out);
        return out;
    }

    /** Fails when a services file is left behind, resolves to nothing or to the old package, or the engine is on the class path twice. */
    @SuppressWarnings("unchecked")
    public static void requireServices() throws IOException {
        Map<String, Object> s = services();
        List<String> problems = new ArrayList<>();
        List<String> probe = (List<String>) s.get(FormulaProbe.class.getName());
        if (!probe.equals(List.of(HOST_QUERY + "EngineFormulaProbe"))) {
            problems.add("FormulaProbe resolves to " + probe + ", expected [" + HOST_QUERY + "EngineFormulaProbe]");
        }
        List<String> plan = (List<String>) s.get(QueryPlanCheck.class.getName());
        if (!plan.equals(List.of(HOST_QUERY + "EnginePlanCheck"))) {
            problems.add("QueryPlanCheck resolves to " + plan + ", expected [" + HOST_QUERY + "EnginePlanCheck]");
        }
        List<String> functions = (List<String>) s.get(FunctionProvider.class.getName());
        if (functions.stream().filter(n -> n.equals(ENGINE + "rachana.EngineFunctions")).count() != 1) {
            problems.add("the rachana FunctionProvider of the engine (" + ENGINE + "rachana.EngineFunctions) is not found exactly once in " + functions);
        }
        try {
            FormulaProbe.engine();
        } catch (IllegalStateException e) {
            problems.add(e.getMessage());
        }
        List<URL> copies = Collections.list(Preflight.class.getClassLoader().getResources(ENGINE.replace('.', '/') + "core/PivotCore.class"));
        if (copies.size() != 1) {
            problems.add("the engine's classes are on the class path " + copies.size() + " times (exactly one copy is allowed): " + copies);
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException("harness preflight: " + String.join("; ", problems));
        }
    }

    /**
     * Fails when the formula corpus is missing or does not hold the recording's {@value #FORMULAS_IN_CORPUS} formulas (a changed corpus is another
     * run's cases, and every comparison with the recording after it proves nothing). Called before any case.
     */
    public static void requireCorpus(Path corpus) throws IOException {
        if (!Files.isRegularFile(corpus)) {
            throw new IllegalStateException("harness preflight: the formula corpus is missing: " + corpus
                    + " (set -Ddrishti.engines.home to the drishti-platform-engines checkout, or -Ddrishti.record.corpus to the file)");
        }
        Object formulas = new ObjectMapper(new YAMLFactory()).readValue(corpus.toFile(), Map.class).get("formulas");
        int count = formulas instanceof List<?> l ? l.size() : formulas instanceof Map<?, ?> m ? m.size() : -1;
        if (count != FORMULAS_IN_CORPUS) {
            throw new IllegalStateException("harness preflight: " + corpus + " holds " + count + " formulas, the recording's corpus " + FORMULAS_IN_CORPUS);
        }
    }

    /** Fails when a recording was made with another DuckDB version or thread count than this run asks. */
    @SuppressWarnings("unchecked")
    public static void againstRecording(Map<String, Object> now, Path recording, int threads) throws IOException {
        Map<String, Object> manifest = new ObjectMapper().readValue(recording.resolve("manifest.json").toFile(), Map.class);
        Map<String, Object> adapter = new TreeMap<>((Map<String, Object>) manifest.get("adapter"));
        List<String> problems = new ArrayList<>();
        if (!String.valueOf(adapter.get("duckdb")).equals(String.valueOf(now.get("duckdb")))) {
            problems.add("DuckDB: recorded " + adapter.get("duckdb") + ", now " + now.get("duckdb"));
        }
        if (!String.valueOf(manifest.get("duckThreads")).equals(String.valueOf(threads))) {
            problems.add("DuckDB threads: recorded " + manifest.get("duckThreads") + ", asked " + threads);
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException("harness preflight: " + recording + " was recorded with other settings: " + String.join("; ", problems));
        }
    }
}
