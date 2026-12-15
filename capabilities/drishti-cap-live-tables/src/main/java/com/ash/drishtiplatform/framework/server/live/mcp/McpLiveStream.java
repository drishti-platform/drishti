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
package com.ash.drishtiplatform.framework.server.live.mcp;

import com.ash.drishtiplatform.rachana.live.spi.LiveStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.DoubleSupplier;

/**
 * One live table over one SAJHA streaming tool (the Java port of Rachana's {@code drishti_rachana.live.mcp_stream}, the mapping of its DESIGN
 * "Live tables from MCP streams"; the nine shared vectors prove both). A streaming tool is not push: a call opens a subscription and returns a
 * signed cursor and a first bounded result, {@code sajha_stream_read} gives the next one, {@code sajha_stream_close} ends it. This class holds
 * ONE upstream subscription per table, shared by every reader, and is the table's {@link LiveStream}: keyed events are {@code upsert}s and
 * {@code delete}s, a gap or an expired subscription is {@code gap} (the engine reads the state view again through {@link McpSnapshotSource}),
 * an unreachable source is {@code state(false, words)}. A feed that is off, unknown or unreachable never fails a start: the table exists,
 * empty or with its last rows, and {@link #feed()} says why. Nothing here names a user: the calls are the host's, through {@link Tools}.
 */
public final class McpLiveStream implements LiveStream {

    /** The tool that reads the next bounded result of an open subscription. */
    public static final String READ_TOOL = "sajha_stream_read";
    /** The tool that ends a subscription. */
    public static final String CLOSE_TOOL = "sajha_stream_close";

    private static final List<String> OFF_WORDS = List.of("unknown tool", "no such tool", "tool not found", "not allowed", "not open to", "streams are off",
            "streams.enabled", "disabled", "not configured", "not enabled", "no tool", "no mcp server", "is not available");
    private static final List<String> GONE_WORDS = List.of("expired", "unknown stream", "unknown subscription", "no such stream", "no such subscription",
            "invalid cursor", "cursor");

    /** One call of a tool: the tool's own object (the structured result), or an exception (a {@link FeedException}, or any failure: it is a feed state). */
    @FunctionalInterface
    public interface Tools {
        Map<String, Object> call(String tool, Map<String, Object> arguments) throws Exception;
    }

    /**
     * A feed that cannot be shown as it is. {@code code}: {@code too-big} (the state view does not fit a snapshot), {@code off} (not configured or
     * not allowed), {@code cap} (more feeds than the host allows), {@code waiting} (cannot be reached now), {@code gone} (the subscription expired).
     */
    public static final class FeedException extends Exception {
        private static final long serialVersionUID = 1L;
        private final String code;

        public FeedException(String code, String message) {
            super(message);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }

    /** What a page that reads this table shows: {@code live | waiting | stale | off}, since when (seconds of the clock, epoch seconds in the host; 0 when not known), and why. */
    public record Feed(String state, double since, String reason) {}

    /** One read's change: whole rows to update or add, the keys (in key order) to remove, and whether the feed was read again from its state view. */
    public record Patch(List<Map<String, Object>> update, List<Map<String, Object>> add, List<List<Object>> remove, boolean resync) {}

    /** The settings of one feed (seconds, except {@code waitMs}). */
    public record Config(String tool, Map<String, Object> arguments, List<String> key, List<String> columns, int tail, int waitMs, double poll,
            double pollFloor, double backoffMax, double backoffAfter, double staleAfter, double offRetry, double linger) {

        public Config {
            arguments = arguments == null ? Map.of() : Map.copyOf(arguments);
            key = key == null ? List.of() : List.copyOf(key);
            columns = columns == null || columns.isEmpty() ? null : List.copyOf(columns);
        }

        /** The host's defaults for a tool (keyed by {@code key}; the rest as the vectors use them). */
        public static Config of(String tool, Map<String, Object> arguments, List<String> key, List<String> columns, double poll, double linger) {
            return of(tool, arguments, key, columns, poll, linger, 15000);
        }

        /** As above with the long poll's wait: 0 reads timed (the server's own timeout leaves no room for a held read). */
        public static Config of(String tool, Map<String, Object> arguments, List<String> key, List<String> columns, double poll, double linger, int waitMs) {
            return new Config(tool, arguments, key, columns, 200, waitMs, poll, 0.25, 5.0, 30.0, 30.0, 30.0, linger);
        }
    }

    /** The long-polling reads a host holds at once (SAJHA holds a worker thread per waiting read): over the cap a read is a timed one. */
    public static final class Waiters {
        private final int max;
        private final AtomicInteger n = new AtomicInteger();

        public Waiters(int max) {
            this.max = Math.max(0, max);
        }

        boolean acquire() {
            while (true) {
                int c = n.get();
                if (c >= max) {
                    return false;
                }
                if (n.compareAndSet(c, c + 1)) {
                    return true;
                }
            }
        }

        void release() {
            n.updateAndGet(c -> Math.max(0, c - 1));
        }
    }

    private final java.util.concurrent.locks.ReentrantLock io = new java.util.concurrent.locks.ReentrantLock();     // one call to SAJHA at a time (open, read, resync)
    private final Tools tools;
    private final Config cfg;
    private final Waiters waiters;
    private final DoubleSupplier clock;
    private final ScheduledExecutorService scheduler;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Map<String, Map<String, Object>> rows = new LinkedHashMap<>();
    private final Map<String, List<Object>> keys = new LinkedHashMap<>();
    private String streamId = "";
    private String cursor = "";
    private long lastSeq;
    private boolean timed;
    private Double quietSince;
    private String state = "waiting";
    private double since;
    private String reason = "not opened yet";
    private Double lastOk;
    private int failures;
    private int epoch;
    private boolean openedOnce;
    private boolean stopped;
    private int run;                                  // the generation of the follow: a stop and a start each move it, so an old chain or answer is told from the current one
    private boolean lastHeld = true;                  // the last read was a held long poll (or none yet): only then is the next read due at once
    private int refs;
    private ScheduledFuture<?> tick;
    private ScheduledFuture<?> closer;
    private volatile String told = "";

    /** With a scheduler (the polling and the linger run on it) and the clock in seconds; null scheduler: the owner calls {@link #readOnce} itself. */
    public McpLiveStream(Tools tools, Config cfg, Waiters waiters, DoubleSupplier clock, ScheduledExecutorService scheduler) {
        this.tools = tools;
        this.cfg = cfg;
        this.waiters = waiters == null ? new Waiters(4) : waiters;
        this.clock = clock;
        this.scheduler = scheduler;
        this.since = clock.getAsDouble();
    }

    public Config config() {
        return cfg;
    }

    // ---- status --------------------------------------------------------------------------------------------------------------------

    /** The feed's state as a page shows it: live turns stale when no message came for {@code staleAfter} seconds. */
    public synchronized Feed feed() {
        String s = state;
        String r = reason;
        if ("live".equals(s) && lastOk != null && clock.getAsDouble() - lastOk > cfg.staleAfter()) {
            s = "stale";
            r = "no message for " + (int) (clock.getAsDouble() - lastOk) + " s";
        }
        return new Feed(s, since, r == null || r.isEmpty() ? null : r);
    }

    /** Whether the feed is closed and no page reads it (nothing is wrong with it: Health does not count it). */
    public synchronized boolean idle() {
        return stopped && refs == 0;
    }

    public synchronized int epoch() {
        return epoch;
    }

    /** The rows held now (copies), in arrival order. */
    public synchronized List<Map<String, Object>> rows() {
        List<Map<String, Object>> out = new ArrayList<>(rows.size());
        for (Map<String, Object> r : rows.values()) {
            out.add(new LinkedHashMap<>(r));
        }
        return out;
    }

    private void set(String s, String why) {
        if (!s.equals(state) || !java.util.Objects.equals(why, reason)) {
            state = s;
            reason = why;
            since = clock.getAsDouble();
        }
    }

    // ---- rows ----------------------------------------------------------------------------------------------------------------------

    private Map<String, Object> row(Object data) {
        Map<?, ?> d = data instanceof Map<?, ?> m ? m : Map.of("value", data == null ? "" : data);
        Map<String, Object> row = new LinkedHashMap<>();
        if (cfg.columns() != null) {
            for (String c : cfg.columns()) {
                row.put(c, scalar(d.get(c)));
            }
        } else {
            for (Map.Entry<?, ?> e : d.entrySet()) {
                row.put(String.valueOf(e.getKey()), scalar(e.getValue()));
            }
        }
        return row;
    }

    /** A nested value as its compact JSON text with sorted keys (a table cell is a scalar). */
    private static Object scalar(Object v) {
        if (v instanceof Map<?, ?> || v instanceof List<?>) {
            StringBuilder sb = new StringBuilder();
            json(v, sb);
            return sb.toString();
        }
        return v;
    }

    private static void json(Object v, StringBuilder sb) {
        if (v instanceof Map<?, ?> m) {
            sb.append('{');
            boolean first = true;
            for (Object k : m.keySet().stream().map(String::valueOf).sorted().toList()) {
                sb.append(first ? "" : ",");
                first = false;
                quote(String.valueOf(k), sb);
                sb.append(':');
                json(m.get(k), sb);
            }
            sb.append('}');
        } else if (v instanceof List<?> l) {
            sb.append('[');
            for (int i = 0; i < l.size(); i++) {
                sb.append(i == 0 ? "" : ",");
                json(l.get(i), sb);
            }
            sb.append(']');
        } else if (v instanceof CharSequence s) {
            quote(s.toString(), sb);
        } else {
            sb.append(v);
        }
    }

    private static void quote(String s, StringBuilder sb) {
        sb.append('"');
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
    }

    private String keyText(Map<String, Object> row) {
        StringBuilder sb = new StringBuilder();
        for (String k : cfg.key()) {
            sb.append(String.valueOf(row.get(k))).append('\u001f');
        }
        return sb.toString();
    }

    private List<Object> keyValues(Map<String, Object> row) {
        List<Object> out = new ArrayList<>(cfg.key().size());
        for (String k : cfg.key()) {
            out.add(row.get(k));
        }
        return out;
    }

    // ---- calls ---------------------------------------------------------------------------------------------------------------------

    private Map<String, Object> call(String name, Map<String, Object> args) throws FeedException {
        try {
            Map<String, Object> r = tools.call(name, args);
            return r == null ? Map.of() : r;
        } catch (FeedException e) {
            throw e;
        } catch (Exception e) {
            String msg = String.valueOf(e.getMessage());
            String low = msg.toLowerCase(Locale.ROOT);
            if (READ_TOOL.equals(name) && GONE_WORDS.stream().anyMatch(low::contains)) {
                throw new FeedException("gone", msg);
            }
            if (OFF_WORDS.stream().anyMatch(low::contains)) {
                throw new FeedException("off", "not configured: " + cut(msg, 120));
            }
            throw new FeedException("waiting", msg.isEmpty() || "null".equals(msg) ? e.getClass().getSimpleName() : cut(msg, 160));
        }
    }

    private static String cut(String s, int n) {
        return s.length() <= n ? s : s.substring(0, n);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Object o) {
        return o instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();
    }

    private static long seqOf(Map<String, Object> m) {
        return m.get("seq") instanceof Number n ? n.longValue() : 0;
    }

    private void checkWhole(Map<String, Object> res, int n) throws FeedException {
        Object total = res.get("total_keys");
        String stop = String.valueOf(res.get("stop_reason"));
        if ("max_rows".equals(stop) || "max_bytes".equals(stop) || total instanceof Integer t && t > n || total instanceof Long l && l > n) {
            throw new FeedException("too-big", "the feed has " + (total instanceof Number ? total : "more") + " keys; " + n
                    + " can be read. Narrow it or raise streams.limits.max_state_rows");
        }
    }

    /** As {@link #checkWhole}, and a subscription the answer opened is closed before the refusal (SAJHA allows few per identity; an oversized feed must not starve the others). */
    private void checkWholeOrClose(Map<String, Object> res, int n) throws FeedException {
        try {
            checkWhole(res, n);
        } catch (FeedException e) {
            Object sid = res.get("stream_id");
            if (sid != null && !String.valueOf(sid).isEmpty()) {
                closeQuietly(String.valueOf(sid));
            }
            throw e;
        }
    }

    /** Ends a subscription at the server, best effort (SAJHA's idle expiry is the safety net); never under the state's lock. */
    private void closeQuietly(String sid) {
        try {
            tools.call(CLOSE_TOOL, Map.of("stream_id", sid));
        } catch (Exception e) {
            // SAJHA's idle expiry closes it
        }
    }

    /** Whether the follow was stopped, or stopped and started again, since {@code myRun} was read (call under the monitor). */
    private boolean gone(int myRun) {
        return stopped || run != myRun;
    }

    /** What opening the subscription gave: the rows, the stream and its cursor, and the highest sequence number seen. */
    private record Opened(List<Map<String, Object>> rows, String streamId, String cursor, long lastSeq) {}

    /** Opens the subscription: the state view (keyed) or the last {@code tail} events (appending). The call only: nothing is changed, no lock is held. */
    private Opened fetchOpen() throws FeedException {
        Map<String, Object> args = new LinkedHashMap<>(cfg.arguments());
        List<Map<String, Object>> items;
        Map<String, Object> res;
        if (!cfg.key().isEmpty()) {
            args.put("mode", "state");
            res = call(cfg.tool(), args);
            items = list(res.get("rows"));
            checkWholeOrClose(res, items.size());
        } else {
            args.put("mode", "events");
            args.put("start", Map.of("last", cfg.tail()));
            res = call(cfg.tool(), args);
            items = list(res.get("events"));
        }
        List<Map<String, Object>> out = new ArrayList<>(items.size());
        long max = 0;
        for (Map<String, Object> i : items) {
            out.add(row(i.get("data")));
            max = Math.max(max, seqOf(i));
        }
        Object sid = res.get("stream_id");
        Object cur = res.get("cursor");
        if (sid == null || cur == null || String.valueOf(sid).isEmpty() || String.valueOf(cur).isEmpty()) {
            throw new FeedException("waiting", "the tool did not open a stream (no stream_id or cursor)");
        }
        return new Opened(out, String.valueOf(sid), String.valueOf(cur), max);
    }

    private void applyOpen(Opened o) {
        streamId = o.streamId();
        cursor = o.cursor();
        lastSeq = o.lastSeq();
    }

    private void install(List<Map<String, Object>> fresh) {
        rows.clear();
        keys.clear();
        int i = 0;
        for (Map<String, Object> r : fresh) {
            String k = cfg.key().isEmpty() ? String.valueOf(i++) : keyText(r);
            rows.put(k, r);
            keys.put(k, keyValues(r));
        }
    }

    /**
     * The table's first rows (the snapshot source's): opens the stream when it is not open. {@code too-big} raises with words; an off or unreachable
     * feed answers the rows it holds (none at first) and says why in {@link #feed()}. The call is made outside the state's lock, one at a time.
     */
    public List<Map<String, Object>> snapshot() throws FeedException {
        synchronized (this) {
            if (!streamId.isEmpty()) {
                return rows();
            }
        }
        io.lock();
        try {
            synchronized (this) {
                if (!streamId.isEmpty()) {
                    return rows();
                }
            }
            int myRun;
            synchronized (this) {
                myRun = run;
            }
            try {
                Opened o = fetchOpen();
                boolean dropped;
                synchronized (this) {
                    dropped = run != myRun;                  // stopped (and maybe started) while the call was out: the answer is not ours to apply
                    if (!dropped) {
                        applyOpen(o);
                        install(o.rows());
                        openedOnce = true;
                        ok();
                    }
                }
                if (dropped) {
                    closeQuietly(o.streamId());
                }
            } catch (FeedException e) {
                synchronized (this) {
                    if ("too-big".equals(e.code())) {
                        set("waiting", e.getMessage());
                        throw e;
                    }
                    failed(e);
                }
            }
            return rows();
        } finally {
            io.unlock();
        }
    }

    private void ok() {
        failures = 0;
        lastOk = clock.getAsDouble();
        set("live", null);
    }

    private void failed(FeedException e) {
        failures++;
        set("off".equals(e.code()) ? "off" : "waiting", e.getMessage());
        if ("gone".equals(e.code())) {
            streamId = "";
        }
    }

    // ---- reading -------------------------------------------------------------------------------------------------------------------

    private Patch diff(List<Map<String, Object>> fresh, boolean resync) {
        Map<String, Map<String, Object>> now = new LinkedHashMap<>();
        Map<String, List<Object>> nowKeys = new LinkedHashMap<>();
        for (Map<String, Object> r : fresh) {
            String k = keyText(r);
            now.put(k, r);
            nowKeys.put(k, keyValues(r));
        }
        List<Map<String, Object>> upd = new ArrayList<>();
        for (Map.Entry<String, Map<String, Object>> e : now.entrySet()) {
            if (!e.getValue().equals(rows.get(e.getKey()))) {
                upd.add(e.getValue());
            }
        }
        List<List<Object>> gone = new ArrayList<>();
        for (Map.Entry<String, List<Object>> e : keys.entrySet()) {
            if (!now.containsKey(e.getKey())) {
                gone.add(e.getValue());
            }
        }
        rows.clear();
        rows.putAll(now);
        keys.clear();
        keys.putAll(nowKeys);
        return upd.isEmpty() && gone.isEmpty() ? null : new Patch(upd, List.of(), gone, resync);
    }


    /** Reads the state view again (a gap or an expired cursor): a new epoch and the difference. The calls are made outside the state's lock; null when the follow was stopped meanwhile. */
    private Patch resync(int myRun) throws FeedException {
        String sid;
        String cur;
        synchronized (this) {
            if (gone(myRun)) {
                return null;
            }
            epoch++;
            sid = streamId;
            cur = cursor;
        }
        if (!sid.isEmpty()) {
            try {
                Map<String, Object> res = call(READ_TOOL, Map.of("stream_id", sid, "cursor", cur, "mode", "state"));
                List<Map<String, Object>> items = list(res.get("rows"));
                checkWholeOrClose(res, items.size());
                synchronized (this) {
                    if (gone(myRun)) {
                        return null;
                    }
                    if (res.get("cursor") != null) {
                        cursor = String.valueOf(res.get("cursor"));
                    }
                    List<Map<String, Object>> fresh = new ArrayList<>(items.size());
                    long max = 0;
                    for (Map<String, Object> i : items) {
                        fresh.add(row(i.get("data")));
                        max = Math.max(max, seqOf(i));
                    }
                    lastSeq = max;
                    return diff(fresh, true);
                }
            } catch (FeedException e) {
                if (!"gone".equals(e.code())) {
                    throw e;
                }
            }
        }
        Opened o = fetchOpen();
        synchronized (this) {
            if (!gone(myRun)) {
                applyOpen(o);
                return diff(o.rows(), true);
            }
        }
        closeQuietly(o.streamId());
        return null;
    }

    private double interval() {
        double base = Math.max(cfg.poll(), cfg.pollFloor());
        if (failures > 0) {
            return Math.min(cfg.backoffMax(), base * Math.pow(2, Math.min(failures, 5)));
        }
        if (quietSince != null && clock.getAsDouble() - quietSince >= cfg.backoffAfter()) {
            return Math.max(base, cfg.backoffMax());
        }
        return base;
    }

    /**
     * One read of the feed: the change as a {@link Patch}, or null. A failure is a feed state ({@link #feed()}), not an exception, except a state
     * view too big to show ({@link FeedException} {@code too-big}). The call to SAJHA (a long poll up to {@code wait_ms}) holds no lock of the state:
     * {@link #feed()}, {@link #rows()} and the snapshot answer meanwhile.
     */
    public Patch readOnce() throws FeedException {
        io.lock();
        try {
            boolean open;
            int myRun;
            synchronized (this) {
                if (stopped) {
                    return null;
                }
                open = !streamId.isEmpty();
                myRun = run;
            }
            try {
                if (!open) {
                    Opened o = fetchOpen();
                    synchronized (this) {
                        if (!gone(myRun)) {
                            applyOpen(o);
                            ok();
                            if (!openedOnce) {
                                openedOnce = true;
                                install(o.rows());
                                return null;
                            }
                            epoch++;
                            return diff(o.rows(), true);
                        }
                    }
                    closeQuietly(o.streamId());                  // stopped while the call was out: the subscription it opened is closed, nothing applied
                    return null;
                }
                return readEvents(myRun);
            } catch (FeedException e) {
                synchronized (this) {
                    if (gone(myRun)) {
                        return null;
                    }
                    if ("too-big".equals(e.code())) {
                        set("waiting", e.getMessage());
                        throw e;
                    }
                    failed(e);
                }
                return null;
            }
        } finally {
            io.unlock();
        }
    }

    private Patch readEvents(int myRun) throws FeedException {
        Map<String, Object> args = new LinkedHashMap<>();
        boolean held = false;
        synchronized (this) {
            args.put("stream_id", streamId);
            args.put("cursor", cursor);
            args.put("mode", "events");
            if (!timed && cfg.waitMs() > 0) {
                held = waiters.acquire();
                if (held) {
                    args.put("wait_ms", cfg.waitMs());
                }
            }
        }
        Map<String, Object> res;
        try {
            res = call(READ_TOOL, args);
        } finally {
            if (held) {
                waiters.release();
            }
        }
        synchronized (this) {
            if (gone(myRun)) {
                return null;                         // stopped while the read was out: the answer is dropped (and a gap in it is not read again)
            }
            lastHeld = held;
            if (res.get("cursor") != null) {
                cursor = String.valueOf(res.get("cursor"));
            }
            if (truthy(res.get("retry_after_ms"))) {
                timed = true;
            } else if (held) {
                timed = false;
            }
            Object src = res.get("source");
            if (src instanceof Map<?, ?> sm && Boolean.FALSE.equals(sm.get("ok")) || "source_error".equals(res.get("stop_reason"))) {
                Object err = src instanceof Map<?, ?> sm2 ? sm2.get("error") : null;
                set("waiting", "the source is not reachable: " + cut(err == null || String.valueOf(err).isEmpty() ? "source error" : String.valueOf(err), 120));
                lastOk = clock.getAsDouble();
                return null;
            }
            ok();
            if (!truthy(res.get("gap"))) {
                List<Map<String, Object>> events = list(res.get("events"));
                if (events.isEmpty()) {
                    if (quietSince == null) {
                        quietSince = clock.getAsDouble();
                    }
                    return null;
                }
                quietSince = null;
                return apply(events);
            }
        }
        return resync(myRun);                       // the events of this answer are older than the state read; they are dropped
    }

    private static boolean truthy(Object o) {
        return o != null && !Boolean.FALSE.equals(o) && !(o instanceof Number n && n.doubleValue() == 0) && !(o instanceof CharSequence s && s.length() == 0)
                && !(o instanceof Map<?, ?> m && m.isEmpty()) && !(o instanceof List<?> l && l.isEmpty());
    }

    private Patch apply(List<Map<String, Object>> events) {
        List<Map<String, Object>> sorted = new ArrayList<>(events);
        sorted.sort(Comparator.comparingLong(McpLiveStream::seqOf));
        if (cfg.key().isEmpty()) {
            List<Map<String, Object>> add = new ArrayList<>();
            for (Map<String, Object> ev : sorted) {
                if (seqOf(ev) > lastSeq) {
                    lastSeq = seqOf(ev);
                    add.add(row(ev.get("data")));
                }
            }
            return add.isEmpty() ? null : new Patch(List.of(), add, List.of(), false);
        }
        Map<String, Map<String, Object>> upd = new LinkedHashMap<>();
        Map<String, List<Object>> gone = new LinkedHashMap<>();
        for (Map<String, Object> ev : sorted) {
            long seq = seqOf(ev);
            if (seq <= lastSeq) {
                continue;                            // at-least-once: a second copy of an event is dropped
            }
            lastSeq = seq;
            Object data = ev.get("data");
            Map<String, Object> r = row(data);
            String k = keyText(r);
            if (truthy(ev.get("tombstone")) || data instanceof Map<?, ?> dm && Boolean.TRUE.equals(dm.get("tombstone"))) {
                upd.remove(k);
                gone.put(k, keyValues(r));
                rows.remove(k);
                keys.remove(k);
            } else {
                gone.remove(k);
                upd.put(k, r);
                rows.put(k, r);
                keys.put(k, keyValues(r));
            }
        }
        if (upd.isEmpty() && gone.isEmpty()) {
            return null;
        }
        return new Patch(new ArrayList<>(upd.values()), List.of(), new ArrayList<>(gone.values()), false);
    }

    // ---- life ----------------------------------------------------------------------------------------------------------------------

    /** Ends the follow and closes the upstream subscription (never throws; SAJHA's idle expiry is the safety net). */
    public void stop() {
        String sid;
        synchronized (this) {
            sid = stopLocked();
        }
        if (!sid.isEmpty()) {
            closeQuietly(sid);
        }
    }

    /** The close of the linger: only when no reader came back (a closer already running when a reader subscribed finds {@code refs > 0} and leaves the feed alone). */
    private void stopIfIdle() {
        String sid;
        synchronized (this) {
            closer = null;
            if (refs > 0) {
                return;
            }
            sid = stopLocked();
        }
        if (!sid.isEmpty()) {
            closeQuietly(sid);
        }
    }

    /** Under the monitor: the follow ends (its chain and any answer out are void), the state says no one reads it; the stream id to close. */
    private String stopLocked() {
        stopped = true;
        run++;
        String sid = streamId;
        streamId = "";
        if (tick != null) {
            tick.cancel(false);
            tick = null;
        }
        lastOk = null;
        set("waiting", "no reader: it opens when a page reads the table");
        return sid;
    }

    /** A reader subscribed: cancels a pending close and starts following. */
    @Override
    public AutoCloseable subscribe(Listener l) {
        synchronized (this) {
            listeners.add(l);
            refs++;
            if (closer != null) {
                closer.cancel(false);
                closer = null;
            }
            if (stopped) {
                set("waiting", "opening the feed");
            }
            stopped = false;
            if (scheduler != null && tick == null) {
                int myRun = ++run;
                tick = scheduler.schedule(() -> poll(myRun), 0, TimeUnit.MILLISECONDS);
            }
        }
        told = "";
        if (openedOnce || failures > 0) {
            announce(l);                              // a first reader hears nothing until the feed has tried once
        }
        return () -> release(l);
    }

    private void release(Listener l) {
        synchronized (this) {
            listeners.remove(l);
            refs = Math.max(0, refs - 1);
            if (refs == 0 && scheduler != null && cfg.linger() >= 0) {
                closer = scheduler.schedule(this::stopIfIdle, (long) (cfg.linger() * 1000), TimeUnit.MILLISECONDS);
            }
        }
    }

    /** When the next round is due (seconds): at once after a held long poll, else after the poll interval (never a tight loop against the server). */
    synchronized double nextDelay() {
        if ("off".equals(state)) {
            return cfg.offRetry();
        }
        return "waiting".equals(state) || timed || failures > 0 || cfg.waitMs() <= 0 || !lastHeld ? interval() : 0.0;
    }

    /** One round of the follow, then the next one scheduled: the first round opens the stream. A round of an older chain does nothing. */
    void poll(int myRun) {
        double next;
        try {
            Patch p = null;
            boolean first;
            boolean tooBig = false;
            synchronized (this) {
                if (gone(myRun)) {
                    return;
                }
                first = streamId.isEmpty() && !openedOnce;
            }
            try {
                if (first) {
                    snapshot();
                } else {
                    p = readOnce();
                }
            } catch (FeedException e) {
                told = "";                           // too-big: the state is already waiting with words
                tooBig = true;
            }
            if (p != null) {
                dispatch(p);
            }
            announce(null);
            next = tooBig ? cfg.offRetry() : nextDelay();
        } catch (RuntimeException e) {
            next = cfg.backoffMax();                 // a listener's failure never stops the follow
        }
        synchronized (this) {
            if (!gone(myRun) && scheduler != null && !scheduler.isShutdown()) {
                tick = scheduler.schedule(() -> poll(myRun), (long) (next * 1000), TimeUnit.MILLISECONDS);
            }
        }
    }

    private void dispatch(Patch p) {
        for (Listener l : listeners) {
            try {
                if (p.resync()) {
                    l.gap("the feed was read again from its state view (epoch " + epoch() + ")");
                    continue;
                }
                for (Map<String, Object> r : p.update()) {
                    l.upsert(r, null);
                }
                for (Map<String, Object> r : p.add()) {
                    l.upsert(r, null);
                }
                for (List<Object> k : p.remove()) {
                    l.delete(k, null, null);
                }
            } catch (RuntimeException e) {
                // one reader's failure never reaches the others
            }
        }
    }

    /** Tells the listeners the feed's state when it changed (to one listener: its first word). */
    private void announce(Listener only) {
        Feed f = feed();
        String now = f.state() + "|" + f.reason();
        if (only == null && now.equals(told)) {
            return;
        }
        if (only == null) {
            told = now;
        }
        boolean up = "live".equals(f.state());
        String why = up ? null : ("off".equals(f.state()) ? "off: " : "stale".equals(f.state()) ? "stale: " : "waiting: ") + (f.reason() == null ? "" : f.reason());
        for (Listener l : only == null ? listeners : Collections.singletonList(only)) {
            try {
                l.state(up, why);
            } catch (RuntimeException e) {
                // as above
            }
        }
    }
}

