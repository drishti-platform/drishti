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

import com.ash.drishtiplatform.api.kernel.preview.ActionHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs what a person started (the run layer of Drishti Jobs): each run on its own virtual thread, admitted by the limits per
 * person and per contract ({@link JobSettings}; over them a start is refused in words, {@code ACT-429}, never queued silently), with its timeout
 * and cooperative cancel. Every state change is one row of the {@link RunJournal}; a poll every second reads the other nodes' rows (a cancel asked
 * there reaches a run here within two seconds), writes this node's beat every ten seconds, ends runs past their timeout and starts queued runs
 * whose person has room. Rights are checked again when a run leaves the queue: a person who lost the right meanwhile gets a failed run with the
 * words, and nothing ran. A run is never repeated: no retry, no catch-up, no rerun after a stopped node.
 */
public final class RunExecutor implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(RunExecutor.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] B32 = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
    /** The most bytes of a run's output record as JSON. */
    public static final int OUTPUT_MAX = 4096;

    /** What a run does: the handler's work, handed the run's context. */
    @FunctionalInterface
    public interface Body {
        Result run(ActionHandler.Run run) throws Exception;
    }

    /**
     * What a run came to: done with words and output, or not done with the words why. {@code state} names a scheduled job's other end
     * ({@link RunRecord#SKIPPED}, {@link RunRecord#REFUSED}); null for done or failed.
     */
    public record Result(boolean done, String words, Map<String, Object> output, String state) {
        public Result(boolean done, String words, Map<String, Object> output) {
            this(done, words, output, null);
        }

        public static Result done(String words, Map<String, Object> output) {
            return new Result(true, words, output);
        }

        public static Result failed(String words) {
            return new Result(false, words, Map.of());
        }

        /** A scheduled job's run that ended skipped or refused, in words. */
        public static Result ended(String state, String words) {
            if (!RunRecord.SKIPPED.equals(state) && !RunRecord.REFUSED.equals(state)) {
                throw new IllegalArgumentException("a run ends skipped or refused this way, not " + state);
            }
            return new Result(true, words, Map.of(), state);
        }
    }

    /**
     * A start.
     *
     * @param job        the action id
     * @param by         the person
     * @param inputNames the names of the inputs (never values)
     * @param timeout    the contract's timeout (the site's ceiling cuts it)
     * @param output     the declared output record ({@code name: type}); other keys are dropped
     * @param recheck    the rights checked again as the run leaves the queue: null when it may run, else the words why not
     * @param body       the work
     */
    public record Start(String job, String by, List<String> inputNames, Duration timeout, Map<String, String> output, Supplier<String> recheck, Body body) {}

    /**
     * A scheduled job's start: admitted by the scheduler (its limits, not a person's), so it starts at once.
     *
     * @param job          the job's full name
     * @param trigger      {@code schedule}, {@code event}, {@code admin}, {@code retry} or {@code catch-up}
     * @param by           who pressed Run now, else the job's identity
     * @param runAs        the job's identity
     * @param scheduledFor the fire this run stands for
     * @param timeout      the declared timeout; null = none (a scheduled job is not cut to the actions' ceiling)
     * @param body         the work
     */
    public record Scheduled(String job, String trigger, String by, String runAs, Instant scheduledFor, Duration timeout, Body body) {}

    /** A start or cancel refused, with its code ({@code ACT-429}, {@code ACT-409}, {@code ACT-404}) and words. */
    public static final class Refused extends RuntimeException {
        private final String code;

        public Refused(String code, String words) {
            super(words);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }

    private final RunJournal journal;
    private final JobSettings settings;
    private final Clock clock;
    private final Map<String, Local> local = new LinkedHashMap<>();
    private volatile boolean closed;
    private Thread poller;
    private Instant lastBeat = Instant.EPOCH;

    public RunExecutor(RunJournal journal, JobSettings settings, Clock clock) {
        this.journal = journal;
        this.settings = settings;
        this.clock = clock;
    }

    public RunJournal journal() {
        return journal;
    }

    public JobSettings settings() {
        return settings;
    }

    /** Reads the journal, ends this node's runs left open by an earlier process ("the node stopped"), and starts the poll. */
    public synchronized RunExecutor start() {
        recover();
        poller = Thread.ofVirtual().name("jobs-run-poll").start(this::poll);
        return this;
    }

    /** The first half of {@link #start} without the poll: a run of this node left open by an earlier process is failed, never run again. */
    public synchronized RunExecutor recover() {
        journal.refresh();
        for (RunRecord r : journal.list(x -> !x.finished() && journal.node().equals(x.node()), Integer.MAX_VALUE)) {
            journal.append(RunRecord.FAILED, Map.of("runId", r.runId(), "words", RunJournal.NODE_STOPPED));
            LOG.warn("run {} of {} was open when this node stopped: failed, not run again", r.runId(), r.job());
        }
        beat();
        return this;
    }

    // ------------------------------------------------------------------------------------------------------------ start

    /**
     * Accepts a run: started now when its person has room, else queued when the queues have room, else refused ({@code ACT-429}). Answers the
     * run's id. Never runs the body on the caller's thread.
     */
    public String submit(Start s) {
        String id;
        synchronized (this) {
            if (closed) {
                throw new Refused("ACT-503", "the server is stopping: start it again later");
            }
            List<RunRecord> open = journal.list(r -> !r.finished(), Integer.MAX_VALUE);
            long running = open.stream().filter(r -> s.by().equals(r.by()) && RunRecord.RUNNING.equals(r.state())).count();
            long queuedMine = open.stream().filter(r -> s.by().equals(r.by()) && RunRecord.QUEUED.equals(r.state())).count();
            long queuedJob = open.stream().filter(r -> s.job().equals(r.job()) && RunRecord.QUEUED.equals(r.state())).count();
            if (running >= settings.maxRunningPerPerson()) {
                if (queuedMine >= settings.maxQueuedPerPerson()) {
                    throw new Refused("ACT-429", "you have " + running + " runs running and " + queuedMine + " waiting, the most this server allows ("
                            + JobSettings.MAX_QUEUED_PER_PERSON + "): start this again when one has ended");
                }
                if (queuedJob >= settings.maxQueuedPerContract()) {
                    throw new Refused("ACT-429", queuedJob + " runs of " + s.job() + " are waiting already, the most this server allows ("
                            + JobSettings.MAX_QUEUED_PER_CONTRACT + "): start this again later");
                }
            }
            id = newId();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("runId", id);
            row.put("job", s.job());
            row.put("trigger", "action");
            row.put("by", s.by());
            row.put("runAs", s.by());
            row.put("inputNames", s.inputNames() == null ? List.of() : List.copyOf(s.inputNames()));
            journal.append(RunJournal.K_QUEUED, row);
            local.put(id, new Local(id, s, settings.timeout(s.timeout())));
            pump();
        }
        return id;
    }

    /** Starts a scheduled job's run at once on its own virtual thread (the scheduler has admitted it); answers the run's id. */
    public String submitScheduled(Scheduled s) {
        synchronized (this) {
            if (closed) {
                throw new Refused("ACT-503", "the server is stopping");
            }
            String id = newId();
            journal.append(RunJournal.K_QUEUED, scheduledRow(id, s.job(), s.trigger(), s.by(), s.runAs(), s.scheduledFor(), null));
            Local l = new Local(id, new Start(s.job(), s.by(), List.of(), s.timeout(), Map.of(), null, s.body()), s.timeout());
            l.runAs = s.runAs();
            local.put(id, l);
            try {
                launch(l);
            } catch (RuntimeException x) {                            // its start row could not be written: nothing of the run is left here
                local.remove(id);
                try {                                                 // best effort: the queued row gets its end, so no read shows it queued
                    journal.append(RunRecord.FAILED, Map.of("runId", id, "words", RunRecord.words("not started: " + describe(x))));
                } catch (RuntimeException again) {
                    x.addSuppressed(again);
                }
                throw x;
            }
            return id;
        }
    }

    /**
     * Records a scheduled job's run that the executor did not carry as one ended run: a fire that did not run ({@link RunRecord#SKIPPED},
     * {@link RunRecord#REFUSED}: {@code started} null), or a run of a quiet job, journalled only when its state changed. Writes the queued row,
     * the start row when it started, and its end. Answers the run's id.
     */
    public String recordEnded(String job, String trigger, String by, String runAs, Instant scheduledFor, Instant started, String state, String words) {
        if (!RunRecord.STATES.contains(state) || RunRecord.QUEUED.equals(state) || RunRecord.RUNNING.equals(state)) {
            throw new IllegalArgumentException("a recorded run has ended: done, failed, cancelled, skipped or refused, not " + state);
        }
        synchronized (this) {
            String id = newId();
            journal.append(RunJournal.K_QUEUED, scheduledRow(id, job, trigger, by, runAs, scheduledFor, null));
            if (started != null) {
                journal.append(RunJournal.K_START, Map.of("runId", id));
            }
            journal.append(state, Map.of("runId", id, "words", RunRecord.words(words)));
            return id;
        }
    }

    private static Map<String, Object> scheduledRow(String id, String job, String trigger, String by, String runAs, Instant scheduledFor, String words) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("runId", id);
        row.put("job", job);
        row.put("trigger", trigger);
        row.put("by", by);
        row.put("runAs", runAs);
        row.put("scheduledFor", scheduledFor);
        row.put("words", words);
        return row;
    }

    /** Starts this node's queued runs whose person has room, oldest first. */
    private synchronized void pump() {
        for (Local l : new ArrayList<>(local.values())) {
            if (l.thread != null || l.over || l.runAs != null) {
                continue;
            }
            long running = journal.list(r -> l.start.by().equals(r.by()) && RunRecord.RUNNING.equals(r.state()), Integer.MAX_VALUE).size();
            if (running >= settings.maxRunningPerPerson()) {
                continue;
            }
            launch(l);
        }
    }

    private void launch(Local l) {
        String why;
        try {
            why = l.start.recheck() == null ? null : l.start.recheck().get();
        } catch (RuntimeException e) {
            why = "the rights could not be checked again";
        }
        if (why != null) {
            end(l, RunRecord.FAILED, "not started: " + why, null);
            return;
        }
        if (l.cancelAsked) {
            end(l, RunRecord.CANCELLED, "cancelled before it started", null);
            return;
        }
        l.started = clock.instant();
        journal.append(RunJournal.K_START, Map.of("runId", l.id));
        l.thread = Thread.ofVirtual().name("job-run-" + l.id).start(() -> body(l));
    }

    private void body(Local l) {
        Result res = null;
        try {
            res = l.start.body().run(l);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            res = Result.failed(l.cancelAsked ? "stopped when asked" : "interrupted");
        } catch (Exception e) {
            LOG.error("run {} of {} failed: {}", l.id, l.start.job(), describe(e), e);
            res = Result.failed("the job failed: " + e.getClass().getSimpleName() + "; an administrator can see the server log under run " + l.id);
        } finally {
            if (res == null) {                                        // an error of the JVM: the run still ends, the error goes on
                LOG.error("run {} of {} ended by an error of the JVM", l.id, l.start.job());
                res = Result.failed("the job failed: an error of the JVM; an administrator can see the server log under run " + l.id);
            }
            ended(l, res);
        }
    }

    private void ended(Local l, Result res) {
        synchronized (this) {
            if (l.over) {
                return;                                               // ended already (timeout): a late answer changes nothing
            }
            flush(l, true);
            if (res.done() && res.state() != null) {
                end(l, res.state(), res.words(), null);
            } else if (res.done()) {
                end(l, RunRecord.DONE, res.words(), output(res.output(), l.start.output()));
            } else if (l.cancelAsked) {
                end(l, RunRecord.CANCELLED, res.words() == null || res.words().isBlank() ? "cancelled when asked" : res.words(), null);
            } else {
                end(l, RunRecord.FAILED, res.words(), null);
            }
            pump();
        }
    }

    private void end(Local l, String state, String words, Map<String, Object> output) {
        l.over = true;
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("runId", l.id);
        row.put("words", RunRecord.words(words));
        if (output != null && !output.isEmpty()) {
            row.put("output", output);
        }
        journal.append(state, row);
        local.remove(l.id);
        for (java.util.function.Consumer<RunRecord> e : ended) {
            journal.get(l.id).ifPresent(r -> {
                try {
                    e.accept(r);
                } catch (RuntimeException x) {
                    LOG.warn("run end listener: {}", x.getClass().getSimpleName());
                }
            });
        }
    }

    private final List<java.util.function.Consumer<RunRecord>> ended = new java.util.concurrent.CopyOnWriteArrayList<>();

    /**
     * Adds a listener told of each run this node ends (the audit's end event, the scheduler's slots); never of another node's. It is called
     * under the executor's lock: it must not wait for another lock.
     */
    public RunExecutor onEnd(java.util.function.Consumer<RunRecord> listener) {
        this.ended.add(listener);
        return this;
    }

    /** The declared keys of an output only, each of a plausible type; dropped whole past {@value #OUTPUT_MAX} bytes. */
    static Map<String, Object> output(Map<String, Object> given, Map<String, String> declared) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (given == null || declared == null) {
            return out;
        }
        declared.forEach((k, type) -> {
            Object v = given.get(k);
            boolean ok = switch (type) {
                case "integer", "number" -> v instanceof Number;
                case "boolean" -> v instanceof Boolean;
                case "list" -> v instanceof List<?>;
                default -> v instanceof String s && s.length() <= RunRecord.WORDS_MAX;
            };
            if (ok) {
                out.put(k, v);
            }
        });
        try {
            if (JSON.writeValueAsBytes(out).length > OUTPUT_MAX) {
                LOG.warn("a run's output is over {} bytes: dropped", OUTPUT_MAX);
                return new LinkedHashMap<>();
            }
        } catch (java.io.IOException e) {
            return new LinkedHashMap<>();
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------------------ cancel

    /**
     * Asks a run to stop, as {@code who} (the caller has decided they may). One {@code cancel-asked} row; a run here sees it at once, a run on
     * another node within two seconds. A run already ended is refused ({@code ACT-409}); a cancel already asked is answered again, not repeated.
     * Answers the run as it now reads.
     */
    public RunRecord cancel(String runId, String who) {
        synchronized (this) {
            RunRecord r = journal.get(runId).orElseThrow(() -> new Refused("ACT-404", "no such run"));
            if (r.finished()) {
                throw new Refused("ACT-409", "this run has ended (" + r.state() + "): there is nothing to cancel");
            }
            if (r.cancelAsked() == null) {
                journal.append(RunJournal.K_CANCEL_ASKED, Map.of("runId", runId, "askedBy", who));
            }
            Local l = local.get(runId);
            if (l != null) {
                l.cancelAsked = true;
                if (l.thread == null) {
                    end(l, RunRecord.CANCELLED, "cancelled before it started", null);
                }
            }
            return journal.get(runId).orElseThrow();
        }
    }

    // ------------------------------------------------------------------------------------------------------------ the poll

    private void poll() {
        while (!closed) {
            try {
                Thread.sleep(1000);
                tick();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (RuntimeException e) {
                LOG.warn("run poll: {}", e.getClass().getSimpleName());
            }
        }
    }

    /** One round of the poll (public for tests and for a node that drives it itself). */
    public synchronized void tick() {
        journal.refresh();
        Instant now = clock.instant();
        for (Local l : new ArrayList<>(local.values())) {
            if (!l.cancelAsked) {
                journal.get(l.id).filter(r -> r.cancelAsked() != null).ifPresent(r -> {
                    l.cancelAsked = true;
                    if (l.thread == null) {
                        end(l, RunRecord.CANCELLED, "cancelled before it started", null);
                    }
                });
            }
            if (l.over) {
                continue;
            }
            flush(l, false);
            if (l.started != null && l.timeout != null && l.started.plus(l.timeout).isBefore(now)) {
                end(l, RunRecord.FAILED, l.cancelAsked ? "did not stop when asked, and was stopped at its timeout of " + words(l.timeout)
                        : "did not finish within its timeout of " + words(l.timeout), null);
                l.thread.interrupt();
            }
        }
        if (!lastBeat.plus(RunJournal.BEAT).isAfter(now)) {
            beat();
        }
        pump();
    }

    private void beat() {
        lastBeat = clock.instant();
        journal.append(RunJournal.K_BEAT, Map.of());
    }

    private void flush(Local l, boolean force) {
        Map<String, Object> p = l.pending;
        if (p == null) {
            return;
        }
        Instant now = clock.instant();
        if (force || !l.lastWrite.plus(Duration.ofSeconds(1)).isAfter(now)) {
            l.pending = null;
            l.lastWrite = now;
            journal.append(RunJournal.K_PROGRESS, p);
        }
    }

    static String words(Duration d) {
        long s = d.toSeconds();
        return s % 3600 == 0 ? (s / 3600) + " h" : s % 60 == 0 ? (s / 60) + " min" : s + " s";
    }

    @Override
    public void close() {
        closed = true;
        Thread p = poller;
        if (p != null) {
            p.interrupt();
            try {
                p.join(java.time.Duration.ofSeconds(5));             // no journal write after close returns
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    static String newId() {
        byte[] b = new byte[16];
        RANDOM.nextBytes(b);
        long t = System.currentTimeMillis();
        StringBuilder s = new StringBuilder("r-");
        for (int i = 9; i >= 0; i--) {
            s.append(B32[(int) ((t >>> (i * 5)) & 31)]);
        }
        for (int i = 0; i < 16; i++) {
            s.append(B32[(b[i] & 0xff) % 32]);
        }
        return s.toString();
    }

    /** One run on this node: its start, its thread, and the context the handler is handed. */
    private final class Local implements ActionHandler.Run {
        final String id;
        final Start start;
        final Duration timeout;
        /** A scheduled job's identity; null for a person's action. */
        String runAs;
        volatile boolean cancelAsked;
        volatile boolean over;
        Thread thread;
        Instant started;
        Map<String, Object> pending;
        Instant lastWrite = Instant.EPOCH;
        int step;
        int of;
        double fraction = -1;
        String words = "";

        Local(String id, Start start, Duration timeout) {
            this.id = id;
            this.start = start;
            this.timeout = timeout;
        }

        @Override
        public String runId() {
            return id;
        }

        @Override
        public String runAs() {
            return runAs != null ? runAs : start.by();
        }

        @Override
        public boolean cancelled() {
            return cancelAsked || over;
        }

        @Override
        public void progress(String w, double f) {
            report(step, of, f < 0 ? -1 : Math.min(1, f), w);
        }

        @Override
        public void step(int n, int ofAll) {
            report(n, ofAll, fraction, words);
        }

        @Override
        public void step(int n, int ofAll, String w) {
            report(n, ofAll, fraction, w == null || w.isBlank() ? words : w);
        }

        @Override
        public void log(String line) {
            LOG.info("run {} of {}: {}", id, start.job(), RunRecord.words(line));
        }

        private void report(int n, int ofAll, double f, String w) {
            synchronized (RunExecutor.this) {
                if (over) {
                    return;
                }
                step = Math.max(0, n);
                of = Math.max(0, ofAll);
                fraction = f;
                words = RunRecord.words(w);
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("runId", id);
                row.put("step", step);
                row.put("of", of);
                row.put("fraction", fraction);
                row.put("words", words);
                pending = row;
                flush(this, false);
            }
        }
    }

    /** An exception in words for the log: its message and its first cause. */
    public static String describe(Throwable x) {
        String out = x.getClass().getName() + (x.getMessage() == null ? "" : ": " + x.getMessage());
        Throwable c = x.getCause();
        return c == null || c == x ? out : out + " (caused by " + c.getClass().getName() + (c.getMessage() == null ? "" : ": " + c.getMessage()) + ")";
    }
}
