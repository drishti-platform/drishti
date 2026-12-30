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
package com.ash.drishtiplatform.framework.server.genui;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The ship rule of the local model (memory local-sutra-model, S16-10): whether a local model may write applications on this server, decided ONLY from the numbers
 * of a measured run on the held-out tasks (the file {@code tools/genui_local_eval.py} writes; {@code drishti.genui.local-app.ship-rule}). No file, a file for
 * another model, too few tasks, or numbers under the bars: {@code off}. The bars (each a setting): compile within three tries at least {@code on} % (80), the
 * GPU median seconds per page at most {@code p50Seconds} (10) and, when a hosted model was measured on the same tasks, within {@code hostedGap} points of it (10;
 * with no hosted number the clause is PENDING-KEY and does not block); {@code on} when all hold; {@code experimental} when compile within three is at least
 * {@code experimental} % (60) but another bar fails; below that {@code off} (not offered for free requests). The word {@code measure} in place of a file offers it
 * on a measuring server while the numbers are taken (state {@code measure}, every draft marked). Read once at start: a new run needs a restart.
 */
final class GenUiShipRule {

    /** The setting's word for a measuring server: offered while the rule is measured (the run of tools/genui_local_eval.py), every draft marked; never on a server people use. */
    static final String MEASURE = "measure";
    private static final ObjectMapper JSON = new ObjectMapper();

    private GenUiShipRule() {}

    /** The bars (percent, seconds, points) and the fewest held-out tasks a run must have. */
    record Bars(double on, double experimental, double p50Seconds, double hostedGap, int minTasks) {
        static Bars defaults() {
            return new Bars(80, 60, 10, 10, 100);
        }
    }

    /**
     * The verdict: {@code off}, {@code experimental} or {@code on}, why (in words), and the numbers it was read from (for the admin answer; names and numbers only).
     */
    record Verdict(String state, String reason, Map<String, Object> numbers) {
        boolean offered() {
            return !"off".equals(state);
        }

        /** Experimental numbers, or a measuring run: every draft says so. */
        boolean experimental() {
            return "experimental".equals(state) || MEASURE.equals(state);
        }

        static Verdict off(String reason) {
            return new Verdict("off", reason, Map.of());
        }
    }

    /**
     * The verdict of the run in {@code path} for the model {@code model} (its id on the model server, as the provider file names it). The numbers always carry
     * {@code server_model}, the id this server's local model has, which a held-out run records as its {@code model}.
     */
    static Verdict read(String path, String model, Bars bars) {
        Verdict v = readFile(path, model, bars);
        Map<String, Object> numbers = new LinkedHashMap<>(v.numbers());
        numbers.put("server_model", model == null ? "" : model.strip());
        return new Verdict(v.state(), v.reason(), numbers);
    }

    private static Verdict readFile(String path, String model, Bars bars) {
        if (path == null || path.isBlank()) {
            return Verdict.off("no ship-rule numbers: set drishti.genui.local-app.ship-rule to the result file of a held-out run (tools/genui_local_eval.py)");
        }
        if (MEASURE.equals(path.strip())) {
            return new Verdict(MEASURE, "a measuring run of the ship rule: offered for the run only, never on a server people use", Map.of());
        }
        Map<String, Object> run;
        String label = label(path);
        try {
            Object o = JSON.readValue(Files.readString(Path.of(path.strip())), Object.class);
            if (!(o instanceof Map<?, ?>)) {
                return Verdict.off("the ship-rule file " + label + " is not a JSON object");
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) o;
            run = m;
        } catch (IOException | RuntimeException e) {
            return Verdict.off("the ship-rule file " + label + " could not be read (" + e.getClass().getSimpleName() + ")");
        }
        return judge(run, model, bars);
    }

    /** The file's name only: an answer of the server never shows a path of the server (review S15 R1 7.8). */
    static String label(String path) {
        try {
            Path f = Path.of(path.strip()).getFileName();
            return f == null ? "(unnamed)" : f.toString();
        } catch (RuntimeException e) {
            return "(unnamed)";
        }
    }

    /** The verdict of one run's numbers (the file's object). */
    static Verdict judge(Map<String, Object> run, String model, Bars bars) {
        Map<String, Object> numbers = new LinkedHashMap<>();
        for (String k : new String[] {"model", "split", "tasks", "built_tasks", "ending_tasks", "compile_within_3", "compile_first", "p50_seconds", "device", "hosted_compile_within_3", "run_at"}) {
            if (run.get(k) != null) {
                numbers.put(k, run.get(k));
            }
        }
        if (!"heldout".equals(String.valueOf(run.get("split")))) {
            return new Verdict("off", "the numbers are not of the held-out tasks (split: " + run.get("split") + ")", numbers);
        }
        String measured = String.valueOf(run.getOrDefault("model", ""));
        if (model == null || model.isBlank() || !measured.equalsIgnoreCase(model.strip())) {
            return new Verdict("off", "the numbers were measured on the model '" + measured + "'; this server's local model is '" + (model == null ? "" : model.strip()) + "'", numbers);
        }
        // the tasks that should build count (review S15 R1 7.8): a task whose right answer is a decline is not a task of compile_within_3
        Double tasks = num(run.get("built_tasks"));
        if (tasks == null || tasks < bars.minTasks()) {
            return new Verdict("off", "the run has " + (tasks == null ? "no" : String.valueOf(tasks.intValue())) + " held-out tasks that should build (built_tasks; declines"
                    + " are not counted); the rule needs " + bars.minTasks(), numbers);
        }
        Double c3 = num(run.get("compile_within_3"));
        if (c3 == null) {
            return new Verdict("off", "the run has no compile_within_3", numbers);
        }
        if (c3 < bars.experimental()) {
            return new Verdict("off", pct(c3) + " compile within three tries, under " + pct(bars.experimental()) + ": not offered", numbers);
        }
        Double p50 = num(run.get("p50_seconds"));
        boolean gpu = "gpu".equalsIgnoreCase(String.valueOf(run.get("device")));
        Double hosted = num(run.get("hosted_compile_within_3"));
        StringBuilder misses = new StringBuilder();
        if (c3 < bars.on()) {
            misses.append("; ").append(pct(c3)).append(" compile within three tries, under ").append(pct(bars.on()));
        }
        if (!gpu || p50 == null || p50 > bars.p50Seconds()) {
            misses.append("; the GPU median is ").append(gpu && p50 != null ? String.format(Locale.ROOT, "%.1f s", p50) : "not measured").append(", the bar ")
                    .append(String.format(Locale.ROOT, "%.0f s", bars.p50Seconds()));
        }
        if (hosted != null && hosted - c3 > bars.hostedGap()) {
            misses.append("; ").append(String.format(Locale.ROOT, "%.1f", hosted - c3)).append(" points under the hosted model, the bar ")
                    .append(String.format(Locale.ROOT, "%.0f", bars.hostedGap()));
        }
        String pending = hosted == null ? " (the hosted clause is PENDING-KEY: no hosted run on these tasks)" : "";
        if (misses.length() > 0) {
            return new Verdict("experimental", "offered as experimental" + misses + pending, numbers);
        }
        return new Verdict("on", pct(c3) + " compile within three tries, GPU median " + String.format(Locale.ROOT, "%.1f s", p50) + pending, numbers);
    }

    private static String pct(double v) {
        return String.format(Locale.ROOT, "%.1f %%", v);
    }

    private static Double num(Object o) {
        if (o instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return o == null ? null : Double.valueOf(String.valueOf(o));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
