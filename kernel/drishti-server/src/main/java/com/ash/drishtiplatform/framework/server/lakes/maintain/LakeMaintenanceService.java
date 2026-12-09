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
package com.ash.drishtiplatform.framework.server.lakes.maintain;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.ash.drishtiplatform.framework.server.loads.LoadService;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.WorkerSpec;
import com.ash.drishtiplatform.api.engine.host.process.JobResult;
import com.ash.drishtiplatform.api.engine.host.process.JobSpec;
import com.ash.drishtiplatform.api.engine.host.process.Supervisor;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Lake maintenance on the server (Admin, Lakes, Maintain; docs/guides/OPERATIONS_GUIDE.md section 16): retention, compaction, checkpoint and
 * vacuum of the lake tables, now or on schedules. The one place it runs: the console only displays. The engine is Drishti Lake's
 * {@code LakeMaintain} under the tools' {@code maintain.py}; the settings, schedules, ownership rule, history and a run are handled by
 * {@code tools/lake/maintapi.py}, started here as a supervised job per call (the server's own Python, {@code drishti.python}) with a JSON
 * request and a JSON answer in files under {@code <data>/lakes/maintenance-work}. Nothing is re-implemented in Java: this class owns the
 * run table (one run per lake at a time, progress, cancel), the schedule tick (30 seconds, on the one node that owns it in a cluster: the
 * first live node by name), the data-load signal of each changed table (as the administrator who started the run, as the lake build's),
 * and the words when it is off (no tools folder, no usable Python).
 *
 * <p>The files: {@code <data>/lakes/lake-maintenance.yaml} (settings and schedules, the file {@code drishti.py lake maintain} reads too) and
 * {@code <data>/lakes/maintenance-history.jsonl}. Only the roots of the tables this server's lake files place on its own disk are ever
 * touched, and only tables Drishti's lake build made.
 */
public final class LakeMaintenanceService {

    private static final Logger LOG = LoggerFactory.getLogger(LakeMaintenanceService.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    static final long TICK_SECONDS = 30;
    static final Duration CALL_LIMIT = Duration.ofMinutes(2);
    static final Duration RUN_LIMIT = Duration.ofHours(12);
    static final int RUNS_KEPT = 20;

    /** The local tables of this server's lake files. */
    public interface Tables {
        /** Every table on this server's disk with its figures ({@code table}, {@code root}, files, bytes, error...). */
        List<Map<String, Object>> figures();

        /** The same tables without reading any table log: {@code root} and {@code table} only. */
        List<Map<String, Object>> places();
    }

    /** Tells the server (and its cluster) that a maintained table changed, as the lake build does. */
    public interface Signals {
        /** Announces {@code body} for {@code pack} as {@code by}; a refusal is an exception, which the run reports beside the table. */
        Map<String, Object> send(String pack, LoadService.Announcement body, Principal by);
    }

    private final Path data;
    private final Path tools;
    private final Supervisor supervisor;
    private final Tables tables;
    private final Signals signals;
    private final BooleanSupplier scheduleOwner;
    private final Object guard = new Object();
    private final Map<String, Run> runs = new LinkedHashMap<>();
    private final ExecutorService pool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "lake-maintenance");
        t.setDaemon(true);
        return t;
    });
    private ScheduledExecutorService ticker;
    private volatile boolean told;

    /**
     * @param data the data folder ({@code drishti.data.dir}): the YAML, history and work files live under {@code <data>/lakes}
     * @param root the installation's folder, where {@code tools/lake/maintapi.py} is
     * @param scheduleOwner whether this node runs the schedules (the cluster's singleton rule; true on a single node)
     */
    public LakeMaintenanceService(Path data, Path root, Supervisor supervisor, Tables tables, Signals signals, BooleanSupplier scheduleOwner) {
        this.data = data.toAbsolutePath().normalize();
        this.tools = root.resolve("tools").toAbsolutePath().normalize();
        this.supervisor = supervisor;
        this.tables = tables;
        this.signals = signals;
        this.scheduleOwner = scheduleOwner;
    }

    /** A run: who, what, and where its child writes its progress. */
    private static final class Run {
        final String id;
        final Principal by;
        final boolean dryRun;
        final Map<String, List<String>> selection;
        final String schedule;
        final String note;
        final long started = System.currentTimeMillis();
        final Path out;
        final Path cancel;
        volatile boolean finished;
        volatile String failure;
        volatile Map<String, Map<String, Object>> signalled = Map.of();

        Run(String id, Principal by, boolean dryRun, Map<String, List<String>> selection, String schedule, String note, Path work) {
            this.id = id;
            this.by = by;
            this.dryRun = dryRun;
            this.selection = selection;
            this.schedule = schedule;
            this.note = note;
            this.out = work.resolve("run-" + id + ".json");
            this.cancel = work.resolve("run-" + id + ".cancel");
        }
    }

    // ------------------------------------------------------------------------------------------------------------------ the answers

    /** Tables with owner and settings, schedules, the last 50 history entries and the runs going now. */
    public Map<String, Object> overview() {
        Map<String, Object> o = new LinkedHashMap<>(call("overview", Map.of("figures", tables.figures(), "roots", roots())));
        List<Map<String, Object>> running = new ArrayList<>();
        synchronized (guard) {
            runs.values().stream().filter(r -> !r.finished).forEach(r -> running.add(view(r)));
        }
        o.put("running", running);
        return o;
    }

    /** The {@code drishti.py lake maintain} line doing the same from a terminal or cron. */
    public Map<String, Object> command(Map<String, Object> body) {
        return call("command", with(body, "tables", "dryRun"));
    }

    /** Saves per-table settings ({@code keep-business-days, target-file-mb, checkpoint, vacuum-hours}) for owned tables in the one YAML. */
    public Map<String, Object> saveSettings(Map<String, Object> body) {
        return call("settings", with(body, "tables", "settings"));
    }

    /** Adds a schedule (days and time, cron text, or after every build) for tables of one lake, kept in the one YAML as the signed-in administrator. */
    public Map<String, Object> addSchedule(Map<String, Object> body, Principal by) {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("body", body == null ? Map.of() : body);
        req.put("by", by.user());
        req.put("roles", by.roles());
        req.put("roots", roots());
        return call("schedule-add", req);
    }

    /** Pauses or resumes a schedule ({@code root, name, paused}). */
    public Map<String, Object> pauseSchedule(Map<String, Object> body) {
        return call("schedule-pause", with(body, "root", "name", "paused"));
    }

    /** Removes a schedule from the file ({@code root, name}). */
    public Map<String, Object> deleteSchedule(Map<String, Object> body) {
        return call("schedule-delete", with(body, "root", "name"));
    }

    private Map<String, Object> with(Map<String, Object> body, String... keys) {
        Map<String, Object> req = new LinkedHashMap<>();
        for (String k : keys) {
            if (body != null && body.containsKey(k)) {
                req.put(k, body.get(k));
            }
        }
        req.put("roots", roots());
        return req;
    }

    /** The lake roots of the local tables: the only ones maintenance may touch. */
    private List<String> roots() {
        Set<String> out = new TreeSet<>();
        for (Map<String, Object> t : tables.places()) {
            out.add(String.valueOf(t.get("root")));
        }
        return List.copyOf(out);
    }

    // ------------------------------------------------------------------------------------------------------------------ runs

    /** Starts a run ({@code 202} to the caller): the selection is checked first (owned tables under this server's roots), one run per lake. */
    public Map<String, Object> start(Map<String, Object> body, Principal by, String schedule, String note) {
        Map<String, Object> checked = call("check", with(body, "tables"));
        Map<String, List<String>> selection = selection(checked.get("tables"));
        Run run;
        synchronized (guard) {
            for (Run r : runs.values()) {
                if (!r.finished && r.selection.keySet().stream().anyMatch(selection::containsKey)) {
                    throw new DrishtiException(ErrorCode.LAKE_MAINTENANCE_CONFLICT,
                            "a maintenance run is already going on this lake (started by " + r.by.user() + "): wait for it, or cancel it");
                }
            }
            expire();
            run = new Run(Long.toHexString(System.nanoTime()) + Integer.toHexString((int) (Math.random() * 4096)), by,
                    body != null && Boolean.TRUE.equals(body.get("dryRun")), selection, schedule, note, work());
            runs.put(run.id, run);
        }
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("id", run.id);
        req.put("by", by.user());
        req.put("tables", selection);
        req.put("dryRun", run.dryRun);
        req.put("schedule", schedule);
        req.put("note", note);
        req.put("roots", roots());
        Run started = run;
        pool.execute(() -> execute(started, req));
        return view(run);
    }

    private void execute(Run run, Map<String, Object> req) {
        try {
            Path in = run.out.resolveSibling("run-" + run.id + ".in.json");
            Files.writeString(in, JSON.writeValueAsString(req), StandardCharsets.UTF_8);
            Files.deleteIfExists(run.cancel);
            JobResult r = job("run", run.id, in, run.out, run.cancel, RUN_LIMIT);
            Map<String, Object> state = read(run.out);
            if (state == null || "running".equals(state.get("state"))) {
                run.failure = r.timedOut() ? "stopped: the run passed its limit of " + RUN_LIMIT.toHours() + " h"
                        : "the maintenance job ended without an answer (exit " + r.exitCode() + "): " + tail(r.tail());
            } else if (state.get("signals") instanceof List<?> sigs && !sigs.isEmpty() && !run.dryRun) {
                run.signalled = sendSignals(run, sigs);
            }
        } catch (RuntimeException | IOException e) {
            LOG.warn("lake maintenance run {} failed: {}", run.id, e.getMessage());
            run.failure = e.getMessage() == null ? e.toString() : e.getMessage();
        } finally {
            run.finished = true;
            try {
                Files.deleteIfExists(run.out.resolveSibling("run-" + run.id + ".in.json"));
                Files.deleteIfExists(run.cancel);
            } catch (IOException e) {
                LOG.debug("lake maintenance: work files of run {} stay: {}", run.id, e.getMessage());
            }
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Map<String, Object>> sendSignals(Run run, List<?> sigs) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        for (Object o : sigs) {
            Map<String, Object> s = (Map<String, Object>) o;
            Map<String, Object> b = (Map<String, Object>) s.get("body");
            String table = String.valueOf(s.get("table"));
            Map<String, Object> sig = new LinkedHashMap<>();
            sig.put("date", b.get("businessDate"));
            try {
                signals.send(String.valueOf(s.get("pack")), new LoadService.Announcement(str(b.get("kind")), str(b.get("businessDate")), null, str(b.get("status")),
                        num(b.get("rows")), num(b.get("rejected")), str(b.get("source")), str(b.get("batchId")), null), run.by);
                sig.put("ok", true);
            } catch (RuntimeException e) {                                   // a failed signal is reported, the maintenance stands
                sig.put("ok", false);
                String m = String.valueOf(e.getMessage());
                sig.put("error", m.length() > 300 ? m.substring(0, 300) : m);
            }
            out.put(table, sig);
        }
        return out;
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private static Long num(Object o) {
        return o instanceof Number n ? n.longValue() : null;
    }

    private void expire() {
        List<Run> done = runs.values().stream().filter(r -> r.finished).sorted(java.util.Comparator.comparingLong(r -> r.started)).toList();
        for (int i = 0; i < done.size() - RUNS_KEPT; i++) {
            runs.remove(done.get(i).id);
            try {
                Files.deleteIfExists(done.get(i).out);
            } catch (IOException e) {
                LOG.debug("lake maintenance: {} stays: {}", done.get(i).out, e.getMessage());
            }
        }
    }

    /** One run as the page polls it. */
    public Map<String, Object> run(String id) {
        Run r;
        synchronized (guard) {
            r = runs.get(id);
        }
        if (r == null) {
            throw new DrishtiException(ErrorCode.LAKE_MAINTENANCE_NOT_FOUND, "no such maintenance run");
        }
        return view(r);
    }

    /** Stops the run before its next table (the table in hand finishes: a table is never left half maintained). */
    public Map<String, Object> cancel(String id) {
        Run r;
        synchronized (guard) {
            r = runs.get(id);
        }
        if (r == null) {
            throw new DrishtiException(ErrorCode.LAKE_MAINTENANCE_NOT_FOUND, "no such maintenance run");
        }
        try {
            if (!r.finished) {
                Files.writeString(r.cancel, "cancel", StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the run could not be told to stop: " + e.getMessage());
        }
        return view(r);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> view(Run r) {
        Map<String, Object> state = read(r.out);
        Map<String, Object> v = new LinkedHashMap<>();
        int total = r.selection.values().stream().mapToInt(List::size).sum();
        List<Map<String, Object>> results = state == null ? List.of() : new ArrayList<>((List<Map<String, Object>>) state.getOrDefault("results", List.of()));
        if (r.finished) {
            for (Map<String, Object> t : results) {
                Map<String, Object> sig = r.signalled.get(String.valueOf(t.get("name")));
                if (sig != null) {
                    t.put("signal", List.of(sig));
                }
            }
        }
        String st = !r.finished ? "running" : r.failure != null ? "failed" : state == null ? "failed" : String.valueOf(state.get("state"));
        v.put("id", r.id);
        v.put("by", r.by.user());
        v.put("dryRun", r.dryRun);
        v.put("schedule", r.schedule);
        v.put("note", r.note);
        v.put("state", st);
        v.put("current", r.finished || state == null ? null : state.get("current"));
        v.put("done", results.size());
        v.put("total", total);
        v.put("results", results);
        v.put("entry", state == null ? null : state.get("entry"));
        v.put("error", r.failure != null ? r.failure : state == null ? null : state.get("error"));
        v.put("cancelling", !r.finished && Files.exists(r.cancel));
        v.put("seconds", Math.round((System.currentTimeMillis() - r.started) / 100.0) / 10.0);
        return v;
    }

    // ------------------------------------------------------------------------------------------------------------------ schedules

    /** Starts the schedule tick (every {@value #TICK_SECONDS} seconds). */
    public synchronized void start() {
        if (ticker == null) {
            ticker = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "lake-maintenance-schedules");
                t.setDaemon(true);
                return t;
            });
            ticker.scheduleWithFixedDelay(this::tick, TICK_SECONDS, TICK_SECONDS, TimeUnit.SECONDS);
        }
    }

    /** Ends the tick and the run threads (the server's shutdown); a child already started ends on its own limit. */
    public synchronized void stop() {
        if (ticker != null) {
            ticker.shutdownNow();
        }
        pool.shutdownNow();
    }

    /** One tick: the schedules due now run, once, on the node that owns them. A failing tick is logged once and the next one tries again. */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> tick() {
        List<Map<String, Object>> started = new ArrayList<>();
        try {
            if (!scheduleOwner.getAsBoolean() || roots().isEmpty()) {
                return started;
            }
            Set<String> busy = new TreeSet<>();
            synchronized (guard) {
                runs.values().stream().filter(r -> !r.finished).forEach(r -> busy.addAll(r.selection.keySet()));
            }
            Map<String, Object> req = new LinkedHashMap<>();
            req.put("roots", roots());
            req.put("busy", List.copyOf(busy));
            for (Object o : (List<Object>) call("due", req).getOrDefault("due", List.of())) {
                Map<String, Object> d = (Map<String, Object>) o;
                Principal by = new Principal(String.valueOf(d.get("by")), (List<String>) d.getOrDefault("roles", List.of("admin")));
                try {
                    started.add(start(Map.of("tables", Map.of(String.valueOf(d.get("root")), d.get("tables"))), by, str(d.get("schedule")), str(d.get("note"))));
                } catch (DrishtiException e) {
                    LOG.warn("lake maintenance: schedule {} could not start: {}", d.get("schedule"), e.getMessage());
                }
            }
            told = false;
        } catch (DrishtiException e) {
            if (!told) {                                                      // no tools folder, no Python, a broken file: said once, not every tick
                LOG.warn("lake maintenance schedules: {}", e.getMessage());
                told = true;
            }
        } catch (RuntimeException e) {
            LOG.warn("lake maintenance schedules: a tick failed", e);
        }
        return started;
    }

    // ------------------------------------------------------------------------------------------------------------------ the tools

    private Path work() {
        try {
            return Files.createDirectories(data.resolve("lakes").resolve("maintenance-work"));
        } catch (IOException e) {
            throw new DrishtiException(ErrorCode.LAKE_MAINTENANCE_OFF, "lake maintenance is off: " + data.resolve("lakes") + " cannot be written: " + e.getMessage());
        }
    }

    /** One verb of maintapi.py: the request in a file, the answer read from another; the tool's own refusals become the server's errors. */
    private Map<String, Object> call(String verb, Map<String, Object> req) {
        Path work = work();
        String id = verb + "-" + Long.toHexString(System.nanoTime());
        Path in = work.resolve(id + ".in.json");
        Path out = work.resolve(id + ".out.json");
        try {
            Files.writeString(in, JSON.writeValueAsString(req), StandardCharsets.UTF_8);
            JobResult r = job(verb, id, in, out, null, CALL_LIMIT);
            Map<String, Object> answer = read(out);
            if (answer == null) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "lake maintenance (" + verb + ") gave no answer (exit " + r.exitCode() + "): " + tail(r.tail()));
            }
            if (answer.get("error") instanceof Map<?, ?> e) {
                throw refused(((Number) e.get("status")).intValue(), String.valueOf(e.get("detail")));
            }
            return answer;
        } catch (IOException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "lake maintenance (" + verb + "): " + e.getMessage());
        } finally {
            try {
                Files.deleteIfExists(in);
                Files.deleteIfExists(out);
            } catch (IOException e) {
                LOG.debug("lake maintenance: work files of {} stay: {}", id, e.getMessage());
            }
        }
    }

    private JobResult job(String verb, String id, Path in, Path out, Path cancel, Duration limit) {
        Path script = tools.resolve("lake").resolve("maintapi.py");
        if (!Files.isRegularFile(script)) {
            throw new DrishtiException(ErrorCode.LAKE_MAINTENANCE_OFF,
                    "lake maintenance is off: no " + script + " (the installation's tools folder; drishti.home names the installation)");
        }
        List<String> args = new ArrayList<>(List.of(verb, "--data", data.toString(), "--in", in.toString(), "--out", out.toString()));
        if (cancel != null) {
            args.addAll(List.of("--cancel", cancel.toString()));
        }
        JobSpec spec = new JobSpec("lake-maintain-" + verb, WorkerSpec.Kind.PYTHON, "maintapi", args, work().resolve("job-" + id),
                List.of(tools.resolve("lake"), tools), work().resolve("job-" + id + ".log"), limit, null);
        try {
            return supervisor.job(spec);
        } catch (EngineException e) {
            throw new DrishtiException(ErrorCode.LAKE_MAINTENANCE_OFF, "lake maintenance is off: " + e.getMessage());
        } finally {
            try {
                Files.deleteIfExists(work().resolve("job-" + id + ".log"));
            } catch (IOException e) {
                LOG.debug("lake maintenance: job log of {} stays: {}", id, e.getMessage());
            }
        }
    }

    private static DrishtiException refused(int status, String detail) {
        ErrorCode code = switch (status) {
            case 403 -> ErrorCode.FORBIDDEN;
            case 404 -> ErrorCode.LAKE_MAINTENANCE_NOT_FOUND;
            case 409 -> ErrorCode.LAKE_MAINTENANCE_CONFLICT;
            default -> ErrorCode.BAD_REQUEST;
        };
        return new DrishtiException(code, detail);
    }

    private static Map<String, Object> read(Path file) {
        try {
            return Files.isRegularFile(file) ? JSON.readValue(Files.readAllBytes(file), new TypeReference<LinkedHashMap<String, Object>>() { }) : null;
        } catch (IOException e) {
            return null;                                                      // half-written: the next poll reads it whole
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, List<String>> selection(Object tables) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        ((Map<String, Object>) tables).forEach((root, names) -> out.put(root, new ArrayList<>((List<String>) names)));
        return out;
    }

    private static String tail(String s) {
        if (s == null) {
            return "";
        }
        String t = s.strip();
        return t.length() > 400 ? t.substring(t.length() - 400) : t;
    }

}
