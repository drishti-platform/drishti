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
package com.ash.drishtiplatform.framework.server.genui.tools;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.genui.GenUiAudit;
import com.ash.drishtiplatform.framework.server.genui.GenUiBoardView;
import com.ash.drishtiplatform.framework.server.genui.GenUiBoards;
import com.ash.drishtiplatform.framework.server.genui.GenUiCheck;
import com.ash.drishtiplatform.framework.server.genui.GenUiException;
import com.ash.drishtiplatform.rachana.stream.StreamAssembler;
import com.ash.drishtiplatform.rachana.stream.StreamLimits;
import com.ash.drishtiplatform.rachana.stream.StreamStep;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Framed streaming on the server (Rachana spec/1/STREAMING.md; the tools {@code begin_ui}, {@code add_panel}, {@code end_ui} on the Drishti
 * backend): an agent sends a head, its panels one by one and the end; Rachana's {@link StreamAssembler} assembles them, compiling every frame
 * <b>as the caller</b> with the server's own check ({@link GenUiCheck#verify}) and view ({@link GenUiBoardView}); the end settles the assembled
 * Sutra as a normal board version of the caller (what {@code POST /boards} stores, checked again).
 *
 * <ul>
 *   <li><b>Problems to the agent, ops to the readers.</b> A call answers {@code {board, accepted, state, streaming, problems, held?}}: never an
 *   op (an op can carry a panel's dataset). The ops are kept for the stream's owner, whose board page reads them ({@link #ops}).</li>
 *   <li><b>Session-scoped.</b> A stream belongs to the user who began it; another user's call answers {@code 404 RGK-195}, as an unknown or an
 *   ended one does. At most {@code maxOpen} open streams a user. Streams live in this node's memory: an agent keeps its calls on one node
 *   (the stream id says which), and a node that stops ends its streams.</li>
 *   <li><b>Time.</b> Each call first ticks every open stream, so a quiet agent's stream ends ({@code RCH-5043}); a finished stream is kept
 *   {@link #KEEP_ENDED_MS} more so its board page reads the end op, then forgotten.</li>
 *   <li><b>Ops are numbered and bounded</b>: op {@code n} keeps its number for the stream's life, so a reader that asks
 *   {@code after} never skips or repeats one; a reader that fell behind what was dropped is told ({@code from} past its {@code after}). A
 *   stream keeps at most {@link #MAX_OPS} ops and {@link #MAX_STREAM_BYTES} bytes of them, and the node at most {@link #MAX_NODE_BYTES}
 *   across every stream; the oldest go first.</li>
 *   <li><b>AI off.</b> With {@code drishti.ai.enabled} false nothing new is streamed ({@code RGK-215}); boards already made still open.</li>
 * </ul>
 */
public final class GenUiStreams {

    /** One open stream. */
    static final class Open {
        final String id;
        final String owner;
        final StreamAssembler asm;
        final String title;
        final Deque<Map<String, Object>> ops = new ArrayDeque<>();
        final Deque<Integer> sizes = new ArrayDeque<>();
        long first;                                         // the number of the oldest op kept
        long bytes;
        long endedAt = -1;
        boolean gone;                                       // forgotten: its bytes are no longer the node's
        String state = "open";
        /** The person of the call being taken now: each frame is compiled with the rights they hold at that call, never those of the begin. */
        Principal caller;

        Open(String id, String owner, StreamAssembler asm, String title) {
            this.id = id;
            this.owner = owner;
            this.asm = asm;
            this.title = title;
        }
    }

    static final int MAX_OPS = 2000;
    /** Bytes of ops one stream keeps (its panels' datasets included). */
    static final long MAX_STREAM_BYTES = 4L * 1024 * 1024;
    /** Bytes of ops this node keeps across every stream of every user. */
    static final long MAX_NODE_BYTES = 32L * 1024 * 1024;
    /** How long a finished stream is kept for its board page to read the end. */
    static final long KEEP_ENDED_MS = 60_000;

    /** A reader's ops: the ops numbered {@code from} to {@code next - 1}; {@code from > after} when the ones between were dropped. */
    public record Ops(List<Map<String, Object>> ops, long from, long next, String state) {}

    private final GenUiCheck check;
    private final GenUiBoardView views;
    private final GenUiBoards boards;
    private final GenUiAudit audit;
    private final ObjectMapper json;
    private final StreamLimits limits;
    private final int maxOpen;
    private final boolean ai;
    private final LongSupplier clock;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Open> open = new ConcurrentHashMap<>();
    private final Object opening = new Object();
    private long nodeBytes;

    public GenUiStreams(GenUiCheck check, GenUiBoardView views, GenUiBoards boards, GenUiAudit audit, ObjectMapper json, StreamLimits limits, int maxOpen,
            boolean ai, LongSupplier clock) {
        this.check = check;
        this.views = views;
        this.boards = boards;
        this.audit = audit;
        this.json = json == null ? new ObjectMapper() : json;
        this.limits = limits == null ? StreamLimits.DEFAULTS : StreamLimits.DEFAULTS.lowered(limits);
        this.maxOpen = Math.max(1, maxOpen);
        this.ai = ai;
        this.clock = clock == null ? System::currentTimeMillis : clock;
    }

    /** {@code {head, plan?, title?}}: opens a stream for the caller and takes its head. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> begin(Principal who, Map<String, Object> body) {
        if (!ai) {
            throw new GenUiException(403, "RGK-215", "AI is off on this server: nothing new is streamed (boards already made still open)");
        }
        reap();
        if (body == null || !(body.get("head") instanceof Map<?, ?> head)) {
            throw GenUiException.bad("head is required: the Sutra's head frame (rachana, sutra, version, title, data ...)");
        }
        String id = newId();
        Open[] self = new Open[1];
        StreamAssembler asm = new StreamAssembler(text -> compile(self[0].caller, id, text), limits);
        String title = body.get("title") instanceof String t ? t.strip() : "";
        Open o = new Open(id, who.user(), asm, title.length() > 200 ? title.substring(0, 200) : title);
        self[0] = o;
        synchronized (opening) {                            // the count and the place are taken together: two begins never both pass the limit
            long mine = open.values().stream().filter(x -> x.owner.equals(who.user()) && "open".equals(x.state)).count();
            if (mine >= maxOpen) {
                throw new GenUiException(429, "RGK-196", "at most " + maxOpen + " open streams a user: end one with end_ui first");
            }
            open.put(id, o);
        }
        StreamStep step;
        try {
            synchronized (o) {
                o.caller = who;
                step = asm.begin((Map<String, Object>) head, body.get("plan") instanceof List<?> p ? p : null, clock.getAsLong());
                keep(o, step);
            }
        } catch (RuntimeException e) {
            forget(o);
            throw e;
        }
        if (!"open".equals(step.state())) {
            forget(o);
        }
        return answer(o, step);
    }

    /** {@code {panel}}: one panel frame of the caller's open stream. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> panel(Principal who, String id, Map<String, Object> body) {
        Open o = mine(who, id);
        if (body == null || !(body.get("panel") instanceof Map<?, ?> frame)) {
            throw GenUiException.bad("panel is required: one panel frame");
        }
        synchronized (o) {
            o.caller = who;
            StreamStep step = o.asm.panel((Map<String, Object>) frame, clock.getAsLong());
            keep(o, step);
            return answer(o, step);
        }
    }

    /** The end: the assembled Sutra is compiled whole; when it is accepted it becomes a board version of the caller (checked again). */
    public Map<String, Object> end(Principal who, String id) {
        Open o = mine(who, id);
        Map<String, Object> out;
        String assembled;
        synchronized (o) {
            o.caller = who;
            StreamStep step = o.asm.end(clock.getAsLong());
            keep(o, step);
            out = answer(o, step);
            assembled = step.assembled() != null ? step.assembled() : o.asm.assembled();
            if (step.matched() != null) {
                out.put("matched", step.matched());
            }
        }
        out.put("stream", id);
        if (!"done".equals(out.get("state")) || assembled == null) {
            out.put("published", false);
            return out;
        }
        Map<String, Object> verdict = check.verify(who, assembled);                 // the board is stored only after its own check, as POST /boards does
        if (!Boolean.TRUE.equals(verdict.get("ok"))) {
            audit.check(who, "genui.refuse", null, verdict);
            out.put("published", false);
            out.put("problems", verdict.get("problems"));
            return out;
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> plan = (Map<String, Object>) verdict.get("plan");
        GenUiBoards.Board b = boards.create(who.user(), new GenUiBoards.Draft(o.title.isEmpty() ? "streamed board" : o.title, assembled,
                String.valueOf(verdict.get("sutra_hash")), o.title, strings(plan.get("tables")), strings(plan.get("fragments")), null));
        try {
            audit.publish(who, b);
        } catch (RuntimeException e) {
            boards.delete(who.user(), b.id());
            throw GenUiException.notRecorded();
        }
        out.put("published", true);
        out.put("board", b.id());
        out.put("version", b.version());
        out.put("fragments", b.fragments());
        out.put("tables", b.tables());
        return out;
    }

    /**
     * The ops of the caller's stream numbered {@code after} and on (its board page paints them); the owner only, never an agent's answer (no
     * token reaches it: {@code token-never}).
     */
    public Ops ops(Principal who, String id, long after) {
        reap();
        Open o = mineAny(who, id);
        synchronized (o) {
            long from = Math.max(Math.max(0, after), o.first);
            List<Map<String, Object>> all = new ArrayList<>(o.ops);
            long next = o.first + all.size();
            int skip = (int) Math.min(all.size(), from - o.first);
            return new Ops(List.copyOf(all.subList(skip, all.size())), Math.min(from, next), next, o.state);
        }
    }

    /** Ticks every open stream (a quiet one ends) and forgets the ones finished more than {@link #KEEP_ENDED_MS} ago. */
    public void reap() {
        long now = clock.getAsLong();
        for (Open o : List.copyOf(open.values())) {
            boolean gone;
            synchronized (o) {
                if ("open".equals(o.state)) {
                    keep(o, o.asm.tick(now));
                }
                gone = !"open".equals(o.state) && now - o.endedAt > KEEP_ENDED_MS;
            }
            if (gone) {
                forget(o);
            }
        }
    }

    /** Open streams now (health and tests). */
    public int openCount() {
        return (int) open.values().stream().filter(o -> "open".equals(o.state)).count();
    }

    /** Bytes of ops this node keeps now (tests). */
    public synchronized long keptBytes() {
        return nodeBytes;
    }

    // ---- helpers ---------------------------------------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private StreamAssembler.Compiled compile(Principal who, String id, String text) {
        Map<String, Object> verdict = check.verify(who, text);
        List<Map<String, Object>> problems = verdict.get("problems") instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();
        if (!Boolean.TRUE.equals(verdict.get("ok"))) {
            return new StreamAssembler.Compiled(problems, null);
        }
        try {
            Map<String, Object> view = json.convertValue(views.view(who, id, text), Map.class);
            return new StreamAssembler.Compiled(problems, view);
        } catch (GenUiException e) {
            return new StreamAssembler.Compiled(List.of(Map.of("code", e.code(), "severity", "error", "message", e.getMessage())), null);
        } catch (RuntimeException | StackOverflowError e) {   // never a 500 from one frame: the frame is refused in words
            return new StreamAssembler.Compiled(List.of(Map.of("code", "RCH-2001", "severity", "error", "message",
                    "the frame could not be compiled" + (e instanceof StackOverflowError ? ": it is nested too deeply" : ""))), null);
        }
    }

    private Open mine(Principal who, String id) {
        reap();
        Open o = id == null ? null : open.get(id);
        if (o == null || !o.owner.equals(who.user()) || !"open".equals(o.state)) {
            throw new GenUiException(404, "RGK-195", "no open stream on that board (it ended, expired, or is not yours): begin_ui starts a new one");
        }
        return o;
    }

    private Open mineAny(Principal who, String id) {
        Open o = id == null ? null : open.get(id);
        if (o == null || !o.owner.equals(who.user())) {
            throw GenUiException.notFound("stream");
        }
        return o;
    }

    /** Keeps a step's ops under the stream's and the node's budgets; the caller holds the stream's lock. */
    private void keep(Open o, StreamStep step) {
        o.state = step.state();
        if (!"open".equals(o.state) && o.endedAt < 0) {
            o.endedAt = clock.getAsLong();
        }
        for (Map<String, Object> op : step.ops()) {
            int size = size(op);
            synchronized (this) {
                if (o.gone) {
                    continue;
                }
                if (nodeBytes + size > MAX_NODE_BYTES) {
                    dropEnded(o, size);                     // finished streams give way to open ones before an open one loses ops
                }
                while (!o.ops.isEmpty() && (o.ops.size() >= MAX_OPS || o.bytes + size > MAX_STREAM_BYTES || nodeBytes + size > MAX_NODE_BYTES)) {
                    o.ops.pollFirst();
                    int gone = o.sizes.pollFirst();
                    o.bytes -= gone;
                    nodeBytes -= gone;
                    o.first++;
                }
                if (size > MAX_STREAM_BYTES || nodeBytes + size > MAX_NODE_BYTES) {
                    o.first++;                              // too large to keep at all (this stream holds none now): counted, a reader sees the gap
                    continue;
                }
                o.ops.addLast(op);
                o.sizes.addLast(size);
                o.bytes += size;
                nodeBytes += size;
            }
        }
    }

    /** Forgets finished streams other than {@code keeping}, the longest finished first, until {@code size} more bytes fit; holds this lock. */
    private void dropEnded(Open keeping, int size) {
        List<Open> ended = new ArrayList<>(open.values().stream().filter(x -> x != keeping && x.endedAt >= 0 && !x.gone).toList());
        ended.sort(java.util.Comparator.comparingLong(x -> x.endedAt));
        for (Open x : ended) {
            if (nodeBytes + size <= MAX_NODE_BYTES) {
                return;
            }
            if (open.remove(x.id, x)) {
                nodeBytes -= x.bytes;
                x.bytes = 0;
                x.gone = true;
            }
        }
    }

    private void forget(Open o) {
        if (open.remove(o.id, o)) {
            synchronized (o) {
                synchronized (this) {
                    if (!o.gone) {
                        nodeBytes -= o.bytes;
                    }
                    o.gone = true;
                }
                o.ops.clear();
                o.sizes.clear();
                o.bytes = 0;
            }
        }
    }

    private int size(Map<String, Object> op) {
        try {
            return json.writeValueAsBytes(op).length;
        } catch (Exception e) {
            return 1024;
        }
    }

    /** A step as the agent's answer: the problems, never an op. */
    private static Map<String, Object> answer(Open o, StreamStep step) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("board", o.id);
        out.put("accepted", step.accepted());
        out.put("state", step.state());
        out.put("streaming", "open".equals(step.state()));
        out.put("problems", step.problems());
        if (!step.held().isEmpty()) {
            out.put("held", step.held());
        }
        return out;
    }

    private String newId() {
        byte[] b = new byte[12];
        random.nextBytes(b);
        return "s" + HexFormat.of().formatHex(b);
    }

    private static List<String> strings(Object o) {
        return o instanceof List<?> l ? l.stream().map(String::valueOf).toList() : List.of();
    }
}
