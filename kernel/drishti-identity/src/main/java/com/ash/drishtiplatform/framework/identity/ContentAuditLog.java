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
package com.ash.drishtiplatform.framework.identity;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.identity.collab.Seals;
import com.ash.drishtiplatform.framework.identity.content.ContentDocs;
import com.ash.drishtiplatform.framework.identity.content.ContentStore;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The audit trail in the content store (DATA_ARCHITECTURE.md › The content store: user content every node reaches, section 9): append-only, so no two nodes ever write the same document. Each node
 * appends to its own per-day segments {@code audit/<yyyy-MM-dd>/<node>-<nnnn>.jsonl} (a new segment past 512 KB), one JSON line per event,
 * each chained to the node's previous line by hash ({@code hash = sha256(prev, fields)}); {@code audit-heads/<node>.json} holds the node's
 * count and newest hash, so removed rows show. A read merges every node's segments, newest first. The lines follow the folders: an event whose time is of
 * an earlier day than the node's newest folder (a line that waited over midnight, a clock set back) keeps its time and goes into that newest folder.
 *
 * <p><b>Group commit.</b> A put writes the whole segment again, so one put per event would make many callers wait for each other's. A caller
 * puts its event in a queue and waits for its turn to write; whoever gets the turn writes every event waiting (at most {@link #GROUP}) with
 * one segment put and one head put, and the others find theirs stored. {@link #record} still returns only when the event and the head are in
 * the store, and a write that fails is thrown to every caller of the group.
 */
public final class ContentAuditLog {

    static final String ROOT = "audit/";
    static final String HEADS = "audit-heads/";
    static final int SEGMENT_BYTES = 512 * 1024;
    /** The most events one turn writes. */
    static final int GROUP = 500;

    private final ContentStore store;
    private final String node;
    private final ReentrantLock queueLock = new ReentrantLock();
    private final ArrayDeque<Waiting> queue = new ArrayDeque<>();
    /** The turn to write: held during the store's calls; guards the fields below and {@link Waiting}'s. */
    private final ReentrantLock turn = new ReentrantLock();
    private String day;
    /** The newest day folder this node has in the store: no line goes into an older one. */
    private String newest = "";
    /** The line number of the last head this log wrote: another one in the store means another process of this node wrote. */
    private long written = -1;
    private int segment;
    private String segmentVersion;
    private StringBuilder segmentText;
    private boolean loaded;

    public ContentAuditLog(ContentStore store, String node) {
        this.store = store;
        this.node = ContentDocs.name(node == null || node.isBlank() ? "node" : node);
    }

    /** One stored event with the node that wrote it and its place in that node's chain. */
    record Line(AuditLog.Event event, String node, long n, String hash) {}

    private static String dayOf(Instant at) {
        return at.atOffset(ZoneOffset.UTC).toLocalDate().toString();
    }

    private String segmentKey(String d, int seg) {
        return ROOT + d + "/" + node + "-" + String.format("%04d", seg) + ".jsonl";
    }

    private static String hashOf(String prev, AuditLog.Event e, String node, long n) {
        return Seals.sha(prev + '\u001e' + Seals.join(node, n, e.at(), e.actor(), e.action(), e.subject(), e.detail()));
    }

    /** An event whose caller waits for it: read and written by whoever holds the turn. */
    private static final class Waiting {
        final AuditLog.Event event;
        /** Its line is in a stored segment (the head may still be behind). */
        boolean stored;
        boolean done;
        RuntimeException failed;

        Waiting(AuditLog.Event event) {
            this.event = event;
        }
    }

    public void record(String actor, String action, String subject, String detail) {
        Waiting w;
        queueLock.lock();
        try {                                                               // the time is taken in the queue's order: no line of yesterday after one of today
            w = new Waiting(new AuditLog.Event(Instant.now(), actor == null ? "" : actor, action, subject == null ? "" : subject, detail == null ? "" : detail));
            queue.add(w);
        } finally {
            queueLock.unlock();
        }
        await(w);
    }

    /** Appends events together, each at its own time, in their order; returns when all are stored, or throws the first failure. */
    public void recordAll(List<AuditLog.Event> events) {
        if (events.isEmpty()) {
            return;
        }
        List<Waiting> mine = events.stream().map(e -> new Waiting(new AuditLog.Event(e.at(), e.actor() == null ? "" : e.actor(), e.action(),
                e.subject() == null ? "" : e.subject(), e.detail() == null ? "" : e.detail()))).toList();
        queueLock.lock();
        try {
            queue.addAll(mine);
        } finally {
            queueLock.unlock();
        }
        await(mine.get(mine.size() - 1));                                   // the queue is in order: when the last is done, all are
        mine.forEach(ContentAuditLog::orThrow);
    }

    /** Appends an event at its own time (the import of older events). */
    public void recordAt(AuditLog.Event e) {
        Waiting w = new Waiting(e);
        queueLock.lock();
        try {
            queue.add(w);
        } finally {
            queueLock.unlock();
        }
        await(w);
    }

    /** Waits for the turn, and writes what waits until {@code mine} is done (the queue is in order, so that is the events before it and one group). */
    private void await(Waiting mine) {
        turn.lock();
        try {
            while (!mine.done) {
                List<Waiting> group = new ArrayList<>();
                queueLock.lock();
                try {
                    while (group.size() < GROUP && !queue.isEmpty()) {
                        group.add(queue.poll());
                    }
                } finally {
                    queueLock.unlock();
                }
                RuntimeException failure = null;
                boolean ended = false;
                try {
                    write(group);
                    ended = true;
                } catch (RuntimeException ex) {
                    failure = ex;
                    ended = true;
                } finally {                                                 // an Error goes on to this caller; the others must not wait for ever, nor take their events for stored
                    failure = ended ? failure : new IllegalStateException("the audit trail was not written: the write of " + group.size() + " events broke off");
                    for (Waiting w : group) {
                        w.failed = w.failed == null ? failure : w.failed;
                        w.done = true;
                    }
                }
            }
        } finally {
            turn.unlock();
        }
        orThrow(mine);
    }

    private static void orThrow(Waiting mine) {
        if (mine.failed != null) {
            throw mine.failed;
        }
    }

    private void write(List<Waiting> group) {
        for (int attempt = 0; ; attempt++) {
            boolean stored = false;
            try {
                append(group);
                stored = true;
                return;
            } catch (DrishtiException ex) {
                if (ex.errorCode() != ErrorCode.CONTENT_CONFLICT || attempt >= 5) {
                    throw ex;
                }
                // another process writes as this node: re-read and retry what is not stored yet
            } finally {
                loaded = loaded && stored;                                  // after any failure the kept text may hold lines that are not stored: read the segment again
            }
        }
    }

    /** The newest line of this node's chain: its number and hash. */
    private record Tail(long count, String hash) {}

    private void append(List<Waiting> group) {
        Optional<ContentStore.Item> headItem = store.get(HEADS + node + ".json");
        Tail head = new Tail(0, "");
        if (headItem.isPresent()) {
            JsonNode h = read(headItem.get().bytes());
            head = new Tail(h.path("count").asLong(), h.path("hash").asText(""));
        }
        if (loaded && (head.count() != written || group.stream().anyMatch(w -> !w.stored && w.event.at() != null && dayOf(w.event.at()).compareTo(day) > 0))) {
            loaded = false;                                                 // another process may have opened a newer folder; a new day no longer shows what was added to the last one
        }
        Tail tail = loaded ? head : beyond(head);
        List<Waiting> unsaved = new ArrayList<>();
        for (Waiting w : group) {
            if (w.stored || w.failed != null) {
                continue;
            }
            String text;
            Tail next;
            String d;
            try {
                d = dayOf(w.event.at());
                d = d.compareTo(newest) < 0 ? newest : d;
                next = new Tail(tail.count() + 1, hashOf(tail.hash(), w.event, node, tail.count() + 1));
                text = lineOf(w.event, next);
            } catch (RuntimeException ex) {
                w.failed = ex;                                              // an event that cannot be a line fails its own caller only
                continue;
            }
            if (!loaded || !d.equals(day)) {
                save(unsaved);
                openSegment(d);
                newest = d;
            }
            if (segmentText.length() > SEGMENT_BYTES) {
                save(unsaved);
                segment++;
                segmentVersion = null;
                segmentText = new StringBuilder();
            }
            segmentText.append(text);
            unsaved.add(w);
            tail = next;
        }
        save(unsaved);
        if (tail.count() > head.count()) {
            ObjectNode h = ContentDocs.JSON.createObjectNode();
            h.put("count", tail.count());
            h.put("hash", tail.hash());
            store.put(HEADS + node + ".json", h.toString().getBytes(StandardCharsets.UTF_8), headItem.map(ContentStore.Item::version).orElse(null));
        }
        written = tail.count();
    }

    /** Puts the open segment when it has unsaved lines. */
    private void save(List<Waiting> unsaved) {
        if (unsaved.isEmpty()) {
            return;
        }
        segmentVersion = store.put(segmentKey(day, segment), segmentText.toString().getBytes(StandardCharsets.UTF_8), segmentVersion);
        unsaved.forEach(w -> w.stored = true);
        unsaved.clear();
    }

    private String lineOf(AuditLog.Event e, Tail at) {
        ObjectNode line = ContentDocs.JSON.createObjectNode();
        line.put("at", e.at().toString());
        line.put("actor", e.actor());
        line.put("action", e.action());
        line.put("subject", e.subject());
        line.put("detail", e.detail());
        line.put("node", node);
        line.put("n", at.count());
        line.put("hash", at.hash());
        return line + "\n";
    }

    /**
     * The end of the chain when the head is behind it: lines whose segment was stored and whose head was not (the write failed or the process stopped
     * between the two puts, or another process of this node is between them now). They are valid lines, so the chain goes on after them; a line
     * that does not follow the head is left for {@link #verify} to show.
     */
    private Tail beyond(Tail head) {
        List<String> mine = new ArrayList<>(store.list(ROOT).stream().filter(this::isMine).toList());
        newest = mine.isEmpty() ? "" : mine.get(mine.size() - 1).substring(ROOT.length(), mine.get(mine.size() - 1).lastIndexOf('/'));
        List<Line> after = new ArrayList<>();
        for (int i = mine.size() - 1; i >= 0; i--) {                         // newest segment first, until one that the head covers
            List<Line> ls = lines(store.get(mine.get(i)).map(ContentStore.Item::text).orElse(""));
            after.addAll(0, ls.stream().filter(l -> l.n() > head.count()).toList());
            if (ls.isEmpty() || ls.get(0).n() <= head.count() + 1) {
                break;
            }
        }
        Tail tail = head;
        for (Line l : after) {
            if (l.n() != tail.count() + 1 || !hashOf(tail.hash(), l.event(), node, l.n()).equals(l.hash())) {
                break;
            }
            tail = new Tail(l.n(), l.hash());
        }
        return tail;
    }

    private boolean isMine(String key) {
        return key.matches(java.util.regex.Pattern.quote(ROOT) + "[^/]+/" + java.util.regex.Pattern.quote(node) + "-\\d+\\.jsonl");
    }

    private void openSegment(String d) {
        day = d;
        int last = -1;
        String p = ROOT + d + "/" + node + "-";
        for (String k : store.list(p)) {
            String rest = k.substring(p.length());
            if (rest.endsWith(".jsonl")) {
                try {
                    last = Math.max(last, Integer.parseInt(rest.substring(0, rest.length() - ".jsonl".length())));
                } catch (NumberFormatException ignored) {
                    // not ours
                }
            }
        }
        segment = Math.max(0, last);
        Optional<ContentStore.Item> it = store.get(segmentKey(d, segment));
        segmentVersion = it.map(ContentStore.Item::version).orElse(null);
        segmentText = new StringBuilder(it.map(ContentStore.Item::text).orElse(""));
        loaded = true;
    }

    private static JsonNode read(byte[] bytes) {
        try {
            return ContentDocs.JSON.readTree(bytes);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<Line> lines(String text) {
        List<Line> out = new ArrayList<>();
        for (String l : text.split("\n")) {
            if (l.isBlank()) {
                continue;
            }
            JsonNode j = read(l.getBytes(StandardCharsets.UTF_8));
            out.add(new Line(new AuditLog.Event(Instant.parse(j.path("at").asText()), j.path("actor").asText(""), j.path("action").asText(""),
                    j.path("subject").asText(""), j.path("detail").asText("")), j.path("node").asText(""), j.path("n").asLong(), j.path("hash").asText("")));
        }
        return out;
    }

    /** Newest first, at most {@code limit}, optionally only events about or by {@code subject}: every node's segments, merged. */
    public List<AuditLog.Event> recent(int limit, String subject) {
        TreeMap<String, List<String>> days = new TreeMap<>(Comparator.reverseOrder());
        for (String k : store.list(ROOT)) {
            String rest = k.substring(ROOT.length());
            int slash = rest.indexOf('/');
            if (slash > 0) {
                days.computeIfAbsent(rest.substring(0, slash), x -> new ArrayList<>()).add(k);
            }
        }
        List<AuditLog.Event> out = new ArrayList<>();
        List<Line> older = new ArrayList<>();                               // lines of an earlier day than the folder they are in: shown with their own day
        days.put("", List.of());                                            // last: whatever is left
        for (Map.Entry<String, List<String>> folder : days.entrySet()) {
            List<Line> all = older;
            for (String k : folder.getValue()) {
                store.get(k).ifPresent(it -> all.addAll(lines(it.text())));
            }
            older = new ArrayList<>(all.stream().filter(l -> dayOf(l.event().at()).compareTo(folder.getKey()) < 0).toList());
            all.removeAll(new java.util.HashSet<>(older));
            all.sort(Comparator.comparing((Line l) -> l.event().at()).thenComparing(Line::node).thenComparingLong(Line::n).reversed());
            for (Line l : all) {
                if (subject == null || subject.isBlank() || subject.equals(l.event().subject()) || subject.equals(l.event().actor())) {
                    out.add(l.event());
                    if (out.size() >= Math.max(1, limit)) {
                        return out;
                    }
                }
            }
        }
        return out;
    }

    /** What the chains say is wrong (empty when they hold): a changed line, a removed line, or removed newest lines, per node. */
    public List<String> verify(int max) {
        Map<String, List<String>> byNode = new TreeMap<>();
        for (String k : store.list(ROOT)) {
            String name = k.substring(k.lastIndexOf('/') + 1);
            int dash = name.lastIndexOf('-');
            if (dash > 0) {
                byNode.computeIfAbsent(name.substring(0, dash), x -> new ArrayList<>()).add(k);
            }
        }
        TreeSet<String> nodes = new TreeSet<>(byNode.keySet());
        for (String k : store.list(HEADS)) {
            nodes.add(k.substring(HEADS.length(), k.length() - ".json".length()));
        }
        List<String> problems = new ArrayList<>();
        for (String n : nodes) {
            String prev = "";
            long count = 0;
            for (String k : byNode.getOrDefault(n, List.of())) {                // keys sort by day, then segment
                for (Line l : store.get(k).map(it -> lines(it.text())).orElse(List.of())) {
                    count++;
                    if ((l.n() != count || !hashOf(prev, l.event(), n, l.n()).equals(l.hash())) && problems.size() < max) {
                        problems.add("audit line " + n + "#" + l.n() + " was changed, or a line before it was removed");
                    }
                    prev = l.hash();
                }
            }
            Optional<ContentStore.Item> head = store.get(HEADS + n + ".json");
            if (head.isPresent()) {
                JsonNode h = read(head.get().bytes());
                if ((h.path("count").asLong() != count || !h.path("hash").asText("").equals(prev)) && problems.size() < max) {
                    problems.add("the audit trail of " + n + " lost its newest lines (sealed " + h.path("count").asLong() + ", found " + count + ")");
                }
            }
        }
        return problems;
    }
}
