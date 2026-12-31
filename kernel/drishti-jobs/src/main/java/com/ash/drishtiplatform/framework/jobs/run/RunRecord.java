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
package com.ash.drishtiplatform.framework.jobs.run;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One run as its journal rows fold it (the run record of plans' s16-run-record note; the Jobs design's run). Holds names and the handler's
 * words, never an input value, an upload handle or a secret.
 *
 * @param runId        {@code r-} and a sortable random id
 * @param job          what runs: the action id ({@code loads.run}), or a scheduled job's full name {@code <module>/<job>}
 * @param trigger      why it runs: {@code action} (a person started an action), or for a scheduled job {@code schedule}, {@code event},
 *                     {@code admin}, {@code retry} or {@code catch-up}
 * @param by           the person who started it (for a scheduled job: who pressed Run now, else the job's identity)
 * @param runAs        the identity it acts as (the starter of an action; a scheduled job's own identity)
 * @param node         the node that runs it
 * @param state        {@code queued}, {@code running}, {@code done}, {@code failed}, {@code cancelled}, or for a scheduled job also
 *                     {@code skipped} (nothing to do, or an overlap) and {@code refused} (not active, a full queue)
 * @param step         the step reported (0: none)
 * @param of           the steps in all (0: unknown)
 * @param fraction     0 to 1, or negative when unknown
 * @param words        the handler's words (or the server's, for a refusal, a timeout or a stopped node)
 * @param scheduledFor the time a schedule meant (null for a person's start)
 * @param started      when it left the queue (null while queued)
 * @param ended        when it ended (null before)
 * @param output       the typed output record (declared keys only)
 * @param inputNames   the names of the inputs it was started with
 * @param cancelAsked  who asked it to stop (null: nobody)
 * @param queued       when it was accepted
 */
public record RunRecord(String runId, String job, String trigger, String by, String runAs, String node, String state, int step, int of, double fraction,
        String words, Instant scheduledFor, Instant started, Instant ended, Map<String, Object> output, List<String> inputNames, String cancelAsked,
        Instant queued) {

    public static final String QUEUED = "queued";
    public static final String RUNNING = "running";
    public static final String DONE = "done";
    public static final String FAILED = "failed";
    public static final String CANCELLED = "cancelled";
    /** A scheduled job's fire that had nothing to do, or met its own run still running. */
    public static final String SKIPPED = "skipped";
    /** A scheduled job's fire refused: not active here, or its queue full. */
    public static final String REFUSED = "refused";
    /** The states, in the order a run passes them. */
    public static final List<String> STATES = List.of(QUEUED, RUNNING, DONE, FAILED, CANCELLED, SKIPPED, REFUSED);
    /** The most characters of a run's words. */
    public static final int WORDS_MAX = 500;

    public RunRecord {
        output = output == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(output));
        inputNames = inputNames == null ? List.of() : List.copyOf(inputNames);
        words = words == null ? "" : words;
    }

    /** Whether the run has ended (done, failed, cancelled, skipped or refused). */
    public boolean finished() {
        return DONE.equals(state) || FAILED.equals(state) || CANCELLED.equals(state) || SKIPPED.equals(state) || REFUSED.equals(state);
    }

    /** The percent the read shows (0 to 100), or null when the fraction is unknown. */
    public Integer percent() {
        return fraction < 0 ? null : (int) Math.round(Math.min(1, fraction) * 100);
    }

    RunRecord with(String state, String words, Instant started, Instant ended) {
        return new RunRecord(runId, job, trigger, by, runAs, node, state, step, of, fraction, words, scheduledFor, started, ended, output, inputNames,
                cancelAsked, queued);
    }

    RunRecord progress(int step, int of, double fraction, String words) {
        return new RunRecord(runId, job, trigger, by, runAs, node, state, step, of, fraction, words, scheduledFor, started, ended, output, inputNames,
                cancelAsked, queued);
    }

    RunRecord asked(String by) {
        return new RunRecord(runId, job, trigger, this.by, runAs, node, state, step, of, fraction, words, scheduledFor, started, ended, output, inputNames,
                by, queued);
    }

    RunRecord end(String state, String words, Instant ended, Map<String, Object> output) {
        return new RunRecord(runId, job, trigger, by, runAs, node, state, step, of, fraction, words, scheduledFor, started, ended, output, inputNames,
                cancelAsked, queued);
    }

    /**
     * The row of the read {@code kernel.job-runs} (the names the progress panel reads): id, action, by, state, step, of, percent,
     * words, started, ended, result, node, and for a scheduled job's run its trigger and the fire it ran for; seconds is how long an
     * ended run took from its start to its end, to a tenth of a second (empty while it runs or when it never started).
     */
    public Map<String, Object> row() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", runId);
        m.put("action", job);
        m.put("by", by);
        m.put("state", state);
        m.put("step", step == 0 ? null : step);
        m.put("of", of == 0 ? null : of);
        m.put("percent", percent());
        m.put("words", words);
        m.put("started", (started == null ? queued : started) == null ? null : (started == null ? queued : started).toString());
        m.put("ended", ended == null ? null : ended.toString());
        m.put("result", output.isEmpty() ? null : output);
        m.put("node", node);
        m.put("trigger", trigger);
        m.put("scheduledFor", scheduledFor == null ? null : scheduledFor.toString());
        m.put("seconds", seconds());
        return m;
    }

    /** How long an ended run took, start to end, to a tenth of a second; null while it runs or when it never started. */
    Double seconds() {
        if (started == null || ended == null) {
            return null;
        }
        return Math.max(0L, java.time.Duration.between(started, ended).toMillis()) / 100L / 10.0;
    }

    /** Trims words to what a run keeps: one line, at most {@value #WORDS_MAX} characters. */
    static String words(String w) {
        if (w == null) {
            return "";
        }
        String s = w.replaceAll("[\\r\\n\\t]+", " ").strip();
        return s.length() > WORDS_MAX ? s.substring(0, WORDS_MAX - 1) + "…" : s;
    }
}
