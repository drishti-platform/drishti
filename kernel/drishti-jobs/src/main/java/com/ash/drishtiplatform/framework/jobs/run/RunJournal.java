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

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The run journal: one JSON row per state change of a run, under
 * {@code <data>/jobs/journal/<yyyy-mm>/<node>.jsonl}. <b>One writer per file:</b> a node appends only to its own file (appends from two nodes to
 * one file are not safe on a shared NFS or EFS folder: there is no atomic append across clients), and every node reads every file of the month
 * folders together, so a run started on one node is read, and asked to stop, from any other. A half-written last line is left for the next read.
 *
 * <p>Row kinds: {@code queued}, {@code start}, {@code progress}, {@code cancel-asked}, {@code done}, {@code failed}, {@code cancelled}, and
 * {@code beat} (a node is alive: one every {@link #BEAT}). A run whose node wrote nothing for {@link #STOPPED_AFTER} and that has not ended reads
 * as {@code failed}, "the node stopped". A row after a run's end changes nothing. The journal is not the audit; it holds names and the handler's
 * words, never an input value, a handle or a secret.
 */
public final class RunJournal {

    private static final Logger LOG = LoggerFactory.getLogger(RunJournal.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<LinkedHashMap<String, Object>> ROW = new TypeReference<>() {};
    private static final Pattern NODE = Pattern.compile("[^A-Za-z0-9_.-]");

    /** How often a running node writes its beat. */
    public static final Duration BEAT = Duration.ofSeconds(10);
    /** A node that wrote nothing for this long is taken as stopped. */
    public static final Duration STOPPED_AFTER = Duration.ofSeconds(30);
    /** The words of a run lost with its node. */
    public static final String NODE_STOPPED = "the node stopped";

    public static final String K_QUEUED = "queued";
    public static final String K_START = "start";
    public static final String K_PROGRESS = "progress";
    public static final String K_CANCEL_ASKED = "cancel-asked";
    public static final String K_BEAT = "beat";

    private final Path root;
    private final String node;
    private final String file;
    private final Clock clock;
    private final Duration keep;
    private final java.util.concurrent.locks.ReentrantLock lock = new java.util.concurrent.locks.ReentrantLock();   // file work under it: a lock, never a monitor
    private final Map<Path, Long> offsets = new HashMap<>();
    private final Map<String, RunRecord> runs = new LinkedHashMap<>();
    private final Map<String, Instant> seen = new HashMap<>();

    /**
     * @param root  {@code <data>/jobs/journal}
     * @param node  this node's id ({@code local} on a single server)
     * @param clock the clock of every row
     * @param keep  how long ended runs stay readable ({@code drishti.jobs.keep})
     */
    public RunJournal(Path root, String node, Clock clock, Duration keep) {
        this.root = root.toAbsolutePath().normalize();
        this.node = node == null || node.isBlank() ? "local" : node;
        this.file = NODE.matcher(this.node).replaceAll("_") + ".jsonl";
        this.clock = clock;
        this.keep = keep;
    }

    /** This node's id. */
    public String node() {
        return node;
    }

    /** The folder of the journal. */
    public Path root() {
        return root;
    }

    // ------------------------------------------------------------------------------------------------------------ write

    /**
     * Appends one row to this node's file of the row's month (one write of the whole line, under one lock) and reads it back with every other
     * node's new rows. {@code kind} and {@code at} and {@code node} are set here.
     */
    public void append(String kind, Map<String, Object> fields) {
        Instant at = clock.instant();
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("kind", kind);
        row.put("at", at.toString());
        row.put("node", node);
        fields.forEach((k, v) -> {
            if (v != null) {
                row.put(k, v instanceof Instant i ? i.toString() : v);
            }
        });
        byte[] line;
        try {
            line = (JSON.writeValueAsString(row) + "\n").getBytes(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        lock.lock();
        try {
            Path f = root.resolve(month(at)).resolve(file);
            try {
                Files.createDirectories(f.getParent());
                try (FileChannel ch = FileChannel.open(f, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND)) {
                    ByteBuffer b = ByteBuffer.wrap(line);
                    while (b.hasRemaining()) {
                        ch.write(b);
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException("the run journal cannot be written (" + f + ")", e);
            }
            refresh();
        } finally {
            lock.unlock();
        }
    }

    static String month(Instant at) {
        return YearMonth.from(at.atOffset(ZoneOffset.UTC)).toString();
    }

    // ------------------------------------------------------------------------------------------------------------ read

    /** Reads every node's new rows of the months still kept (each file from where the last read stopped). */
    public void refresh() {
        lock.lock();
        try {
            for (Path dir : months()) {
                List<Path> files;
                try (Stream<Path> s = Files.list(dir)) {
                    files = s.filter(p -> p.getFileName().toString().endsWith(".jsonl")).sorted().toList();
                } catch (IOException e) {
                    continue;
                }
                for (Path f : files) {
                    read(f);
                }
            }
        } finally {
            lock.unlock();
        }
    }

    private List<Path> months() {
        List<Path> out = new ArrayList<>();
        YearMonth now = YearMonth.from(clock.instant().atOffset(ZoneOffset.UTC));
        YearMonth first = YearMonth.from(clock.instant().minus(keep).atOffset(ZoneOffset.UTC)).minusMonths(1);
        for (YearMonth m = first; !m.isAfter(now); m = m.plusMonths(1)) {
            Path d = root.resolve(m.toString());
            if (Files.isDirectory(d)) {
                out.add(d);
            }
        }
        return out;
    }

    private void read(Path f) {
        long from = offsets.getOrDefault(f, 0L);
        try (FileChannel ch = FileChannel.open(f, StandardOpenOption.READ)) {
            long size = ch.size();
            if (size <= from) {
                return;
            }
            ByteBuffer b = ByteBuffer.allocate((int) Math.min(size - from, 16L * 1024 * 1024));
            ch.read(b, from);
            byte[] bytes = b.array();
            int n = b.position();
            int start = 0;
            for (int i = 0; i < n; i++) {
                if (bytes[i] == '\n') {
                    line(new String(bytes, start, i - start, StandardCharsets.UTF_8), f);
                    start = i + 1;
                }
            }
            offsets.put(f, from + start);                             // a half-written last line waits for the next read
        } catch (IOException e) {
            LOG.debug("run journal file {} not read now: {}", f, e.getClass().getSimpleName());
        }
    }

    private void line(String s, Path f) {
        if (s.isBlank()) {
            return;
        }
        Map<String, Object> row;
        try {
            row = JSON.readValue(s, ROW);
        } catch (IOException e) {
            LOG.warn("run journal {}: a row that is not JSON is skipped", f.getFileName());
            return;
        }
        apply(row);
    }

    @SuppressWarnings("unchecked")
    void apply(Map<String, Object> row) {
        String kind = str(row.get("kind"));
        Instant at = instant(row.get("at"));
        String from = str(row.get("node"));
        if (from != null && at != null) {
            seen.merge(from, at, (a, b) -> a.isAfter(b) ? a : b);
        }
        String id = str(row.get("runId"));
        if (id == null || kind == null || K_BEAT.equals(kind)) {
            return;
        }
        RunRecord r = runs.get(id);
        if (K_QUEUED.equals(kind)) {
            if (r == null) {
                runs.put(id, new RunRecord(id, str(row.get("job")), str(row.get("trigger")), str(row.get("by")), str(row.get("runAs")), from,
                        RunRecord.QUEUED, 0, 0, -1, str(row.get("words")), instant(row.get("scheduledFor")), null, null, Map.of(),
                        row.get("inputNames") instanceof List<?> l ? l.stream().map(String::valueOf).toList() : List.of(), null, at));
            }
            return;
        }
        if (r == null || r.finished()) {
            return;                                                   // a row after the end (or of a run no longer kept) changes nothing
        }
        switch (kind) {
            case K_START -> runs.put(id, r.with(RunRecord.RUNNING, r.words(), at, null));
            case K_PROGRESS -> runs.put(id, r.progress(intOr(row.get("step"), r.step()), intOr(row.get("of"), r.of()),
                    row.get("fraction") instanceof Number x ? x.doubleValue() : r.fraction(), row.containsKey("words") ? str(row.get("words")) : r.words()));
            case K_CANCEL_ASKED -> {
                if (r.cancelAsked() == null) {
                    runs.put(id, r.asked(str(row.get("askedBy"))));
                }
            }
            case RunRecord.DONE, RunRecord.FAILED, RunRecord.CANCELLED, RunRecord.SKIPPED, RunRecord.REFUSED -> runs.put(id, r.end(kind, row.containsKey("words") ? str(row.get("words")) : r.words(),
                    at, row.get("output") instanceof Map<?, ?> o ? (Map<String, Object>) o : Map.of()));
            default -> {
                // a kind of a later release: left alone
            }
        }
    }

    /**
     * A run as any node reads it now: its rows folded, and failed "the node stopped" when its node has written nothing for
     * {@link #STOPPED_AFTER} and it has not ended. Empty when no such run is kept.
     */
    public java.util.Optional<RunRecord> get(String runId) {
        lock.lock();
        try {
            RunRecord r = runs.get(runId);
            return r == null ? java.util.Optional.empty() : java.util.Optional.of(view(r));
        } finally {
            lock.unlock();
        }
    }

    /** The runs that match, as read now, newest first. */
    public List<RunRecord> list(Predicate<RunRecord> which, int limit) {
        List<RunRecord> out = new ArrayList<>();
        lock.lock();
        try {
            for (RunRecord r : runs.values()) {
                RunRecord v = view(r);
                if (which.test(v)) {
                    out.add(v);
                }
            }
        } finally {
            lock.unlock();
        }
        out.sort(Comparator.comparing(RunRecord::queued, Comparator.nullsLast(Comparator.naturalOrder())).reversed()
                .thenComparing(RunRecord::runId, Comparator.reverseOrder()));
        return out.size() > limit ? List.copyOf(out.subList(0, limit)) : out;
    }

    /** A person's runs, newest first. */
    public List<RunRecord> mine(String person, int limit) {
        return list(r -> person != null && person.equals(r.by()), limit);
    }

    /** One job's runs, newest first. */
    public List<RunRecord> byJob(String job, int limit) {
        return list(r -> job != null && job.equals(r.job()), limit);
    }

    /** When a node last wrote a row, or null. */
    public Instant lastSeen(String node) {
        lock.lock();
        try {
            return seen.get(node);
        } finally {
            lock.unlock();
        }
    }

    private RunRecord view(RunRecord r) {
        if (r.finished() || node.equals(r.node())) {
            return r;                                                 // this node's own open runs are its executor's to end
        }
        Instant last = seen.get(r.node());
        Instant now = clock.instant();
        if (last == null || last.plus(STOPPED_AFTER).isBefore(now)) {
            return r.end(RunRecord.FAILED, NODE_STOPPED, last == null ? now : last.plus(STOPPED_AFTER), r.output());
        }
        return r;
    }

    // ------------------------------------------------------------------------------------------------------------ keep

    /** Forgets runs ended before {@code keep} and deletes month folders wholly older than it. Answers how many runs were forgotten. */
    public int prune() {
        Instant edge = clock.instant().minus(keep);
        int n = 0;
        lock.lock();
        try {
            var it = runs.values().iterator();
            while (it.hasNext()) {
                RunRecord r = it.next();
                if (r.finished() && r.ended() != null && r.ended().isBefore(edge)) {
                    it.remove();
                    n++;
                }
            }
            YearMonth oldest = YearMonth.from(edge.atOffset(ZoneOffset.UTC));
            if (Files.isDirectory(root)) {
                try (Stream<Path> s = Files.list(root)) {
                    for (Path d : s.filter(Files::isDirectory).toList()) {
                        YearMonth m;
                        try {
                            m = YearMonth.parse(d.getFileName().toString());
                        } catch (RuntimeException e) {
                            continue;
                        }
                        if (m.isBefore(oldest)) {
                            deleteTree(d);
                            offsets.keySet().removeIf(p -> p.startsWith(d));
                        }
                    }
                } catch (IOException e) {
                    LOG.debug("run journal folder not listed now: {}", e.getClass().getSimpleName());
                }
            }
        } finally {
            lock.unlock();
        }
        return n;
    }

    private static void deleteTree(Path d) throws IOException {
        try (Stream<Path> s = Files.walk(d)) {
            for (Path p : s.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }

    static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    static Instant instant(Object o) {
        try {
            return o == null ? null : Instant.parse(String.valueOf(o));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static int intOr(Object o, int fallback) {
        return o instanceof Number n ? n.intValue() : fallback;
    }
}
