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
package com.ash.drishtiplatform.framework.server.desktop;

import com.ash.drishtiplatform.api.kernel.preview.DesktopSource;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.admission.AdmissionGate;
import com.ash.drishtiplatform.framework.server.admission.Work;
import com.ash.drishtiplatform.framework.server.data.ArrowIpcWriter;
import com.ash.drishtiplatform.framework.server.security.RetentionHolder;
import com.ash.drishtiplatform.framework.server.security.ViewAudit;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Builds and sends desktop grants (browser analytics, "the grant"): a grant is one request and keeps no state on the server. The source
 * writes its rows, as the person, into Arrow batches off-heap ({@link ArrowIpcWriter.Batches}, a capped child of the process's Arrow memory);
 * passing a cap ends the build with a refusal in words and nothing is sent. Built whole, the stream's rows and bytes are exact, so the audit
 * lines carry them and are written before the first byte leaves (a refused audit refuses the grant), and the answer carries its
 * {@code Content-Length}. Limits per node: grants a minute per person and grants in flight. Estimates read counts only and write no line.
 */
public final class DesktopGrants {

    /** A text column with more distinct values than this is an identifier list, not a dimension (unless it is the row key). */
    public static final int MAX_DISTINCT = 100_000;
    /** The schema metadata key of a grant's facts. */
    public static final String METADATA = "drishti.grant";

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final SecureRandom RANDOM = new SecureRandom();

    private final DesktopSettings settings;
    private final ViewAudit audit;
    private final Supplier<AdmissionGate> gate;
    private final LongSupplier clock;
    private final Semaphore inFlight;
    /** The people with a grant being built or sent on this node: one each. */
    private final java.util.Set<String> holding = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final Window grantsWindow = new Window();
    private final Window estimatesWindow = new Window();

    /** Estimates a person may ask a minute on a node: five times {@code grants-per-minute} (an estimate may count rows). */
    public static final int ESTIMATES_PER_GRANT = 5;

    /** Per person, the times of the last minute's asks (one window for grants, one for estimates); people with none are forgotten. */
    static final class Window {
        private final Map<String, ArrayDeque<Long>> times = new java.util.HashMap<>();

        /** Takes one ask at {@code now}: 0 when it fits under {@code max} a minute, else the seconds to wait (nothing taken). */
        synchronized long take(String who, long now, int max) {
            if (times.size() > 256) {
                times.values().removeIf(d -> prune(d, now).isEmpty());
            }
            ArrayDeque<Long> d = prune(times.computeIfAbsent(who, k -> new ArrayDeque<>()), now);
            if (d.size() >= max) {
                return Math.max(1, (60_000 - (now - d.peekFirst()) + 999) / 1000);
            }
            d.addLast(now);
            return 0;
        }

        synchronized int people() {
            return times.size();
        }

        private static ArrayDeque<Long> prune(ArrayDeque<Long> d, long now) {
            while (!d.isEmpty() && now - d.peekFirst() >= 60_000) {
                d.pollFirst();
            }
            return d;
        }
    }

    public DesktopGrants(DesktopSettings settings, ViewAudit audit, Supplier<AdmissionGate> gate, LongSupplier clock) {
        this.settings = settings;
        this.audit = audit;
        this.gate = gate == null ? () -> null : gate;
        this.clock = clock == null ? System::currentTimeMillis : clock;
        this.inFlight = new Semaphore(settings.maxInFlight());
    }

    /** The bytes a row of these columns takes on the wire (values and validity; a text cell is its 32-bit code). */
    static long rowBytes(List<DesktopSource.Column> columns) {
        double b = 0;
        for (DesktopSource.Column c : columns) {
            b += switch (c.type()) {
                case FLOAT64, INT64 -> 8;
                case BOOLEAN -> 0.125;
                case TEXT -> 4;
                case FLOAT64_VECTOR -> 8.0 * Math.max(1, c.width());
            } + 0.125;
        }
        return (long) Math.ceil(b);
    }

    /**
     * The estimate of an ask whose checks 1 to 5 passed: {@code {rows, bytes, columns, asOf, dataVersion, refusals}}, with a {@code DSK-413}
     * refusal when it would pass a cap. Reads counts only; no view line.
     */
    public Map<String, Object> estimate(Principal p, DesktopSource source, DesktopSource.Ask ask, List<DesktopSource.Column> columns) {
        int max = settings.grantsPerMinute() * ESTIMATES_PER_GRANT;
        long wait = estimatesWindow.take(p.user(), clock.getAsLong(), max);
        if (wait > 0) {
            throw new DesktopRefusal(429, DesktopRefusal.RATE, "You asked for " + max + " desktop estimates in the last minute, the most allowed "
                    + "here: ask again in " + wait + " s", wait);
        }
        AdmissionGate g = gate.get();
        if (g != null) {                                               // an estimate may count rows: busy protection as a grant
            g.admit(Work.DOWNLOAD, p.user(), "Desktop estimate " + source.id());
        }
        DesktopSource.Estimate e = source.estimate(p, ask, settings.maxRows());
        long bytes = e.rows() * rowBytes(columns);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("rows", e.rows());
        m.put("bytes", bytes);
        m.put("columns", columns.stream().map(DesktopGrants::column).toList());
        m.put("asOf", e.asOf());
        m.put("dataVersion", e.dataVersion());
        List<Map<String, Object>> refusals = new ArrayList<>();
        if (e.rows() > settings.maxRows() || bytes > settings.maxGrantBytes()) {
            refusals.add(tooBig(e.rows(), bytes, e.rows() > settings.maxRows()).asMap());
        }
        m.put("refusals", refusals);
        return m;
    }

    static Map<String, Object> column(DesktopSource.Column c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", c.name());
        m.put("type", c.type().name().toLowerCase(java.util.Locale.ROOT));
        m.put("unit", c.unit());
        if (c.type() == DesktopSource.Type.FLOAT64_VECTOR) {
            m.put("width", c.width());
        }
        return m;
    }

    private DesktopRefusal tooBig(long rows, long bytes, boolean atLeast) {
        boolean byRows = rows > settings.maxRows();
        String cap = byRows ? String.format("%,d rows", settings.maxRows()) : settings.maxGrantMb() + " MB";
        return new DesktopRefusal(413, DesktopRefusal.TOO_BIG, String.format("%s%,d rows / %s MB is more than a desktop grant may hold (%s): "
                + "ask for a narrower scope or fewer columns, or work from the server", atLeast ? "At least " : "", rows,
                (bytes + (1 << 20) - 1) >> 20, cap));
    }

    /**
     * Check 6: one grant in flight a person (two stalled tabs of one person never hold the node's permits), a permit of the node's grants in
     * flight (released by {@link #release}), then this person's grants a minute; a refusal of any takes nothing (busy does not spend the
     * person's grants).
     */
    void admitLimits(Principal p) {
        if (!holding.add(p.user())) {
            throw new DesktopRefusal(429, DesktopRefusal.BUSY, "You have a desktop grant being built or sent now: ask again when it has arrived", 5);
        }
        if (!inFlight.tryAcquire()) {
            holding.remove(p.user());
            throw new DesktopRefusal(429, DesktopRefusal.BUSY, "The server is busy with other desktop grants: try again in a moment", 5);
        }
        long wait = grantsWindow.take(p.user(), clock.getAsLong(), settings.grantsPerMinute());
        if (wait > 0) {
            release(p);
            throw new DesktopRefusal(429, DesktopRefusal.RATE, "You asked for " + settings.grantsPerMinute()
                    + " desktop grants in the last minute, the most allowed here: ask again in " + wait + " s", wait);
        }
    }

    void release(Principal p) {
        holding.remove(p.user());
        inFlight.release();
    }

    /** Grants being built or sent now (Admin, tests). */
    public int inFlight() {
        return settings.maxInFlight() - inFlight.availablePermits();
    }

    /** A grant built whole, off-heap, waiting to be sent: close it to give the memory back. */
    static final class Built implements AutoCloseable {
        final String id;
        final ArrowIpcWriter.Batches batches;
        final Map<String, String> metadata;
        final long streamBytes;
        final String asOf;

        Built(String id, ArrowIpcWriter.Batches batches, Map<String, String> metadata, long streamBytes, String asOf) {
            this.id = id;
            this.batches = batches;
            this.metadata = metadata;
            this.streamBytes = streamBytes;
            this.asOf = asOf;
        }

        long rows() {
            return batches.rows();
        }

        void write(java.io.OutputStream out) throws IOException {
            batches.write(out, metadata);
        }

        @Override
        public void close() {
            batches.close();
        }
    }

    /** Check 8: the source's rows, as the person, into a capped off-heap build; a refusal in words when a cap is passed. */
    Built build(Principal p, DesktopSource source, DesktopSource.Ask ask, List<DesktopSource.Column> columns) throws IOException {
        List<ArrowIpcWriter.Batches.Spec> specs = columns.stream().map(c -> new ArrowIpcWriter.Batches.Spec(c.name(), switch (c.type()) {
            case FLOAT64 -> ArrowIpcWriter.Batches.Type.FLOAT64;
            case INT64 -> ArrowIpcWriter.Batches.Type.INT64;
            case BOOLEAN -> ArrowIpcWriter.Batches.Type.BOOL;
            case TEXT -> ArrowIpcWriter.Batches.Type.TEXT;
            case FLOAT64_VECTOR -> ArrowIpcWriter.Batches.Type.FLOAT64_VECTOR;
        }, c.type() == DesktopSource.Type.FLOAT64_VECTOR ? c.width() : 0)).toList();
        long hardCap = settings.maxGrantBytes() + HEADROOM;                // at most max-grant-mb (+16 MiB) off-heap a grant
        ArrowIpcWriter.Batches b = new ArrowIpcWriter.Batches("desktop-grant", specs, hardCap);
        boolean handed = false;
        try {
            DesktopRefusal[] refused = {null};
            DesktopSource.Written written = source.write(p, ask, batch -> {
                if (refused[0] != null) {
                    return false;
                }
                if (batch != null && batch.rows() > 0) {                 // refused before the batch is copied off-heap
                    long next = b.bodyBytes() + (long) batch.rows() * rowBytes(columns);
                    if (next > settings.maxGrantBytes() || b.rows() + batch.rows() > settings.maxRows()) {
                        refused[0] = tooBig(b.rows() + batch.rows(), next, true);
                        return false;
                    }
                    long dictionaries = b.bodyBytes() - b.batchBytes();   // built off-heap at the end: room kept for them, twice (the vector grows)
                    long held = b.allocated() + b.allocationFor(Math.min(batch.rows(), DesktopSource.MAX_BATCH_ROWS)) + 2 * dictionaries;
                    if (held > hardCap) {                                 // what the memory really takes, Arrow's rounding of odd batches included
                        refused[0] = tooBig(b.rows() + batch.rows(), held - HEADROOM, true);
                        return false;
                    }
                }
                try {
                    append(source, b, columns, batch);
                } catch (DesktopRefusal r) {
                    refused[0] = r;
                    return false;
                } catch (org.apache.arrow.memory.OutOfMemoryException e) {
                    refused[0] = tooBig(b.rows(), b.bodyBytes() + settings.maxGrantBytes(), true);
                    return false;
                }
                DesktopRefusal over = check(b, columns);
                if (over != null) {
                    refused[0] = over;
                    return false;
                }
                return true;
            });
            if (refused[0] != null) {
                throw refused[0];
            }
            String id = HexFormat.of().formatHex(bytes16());
            if (written == null) {
                throw wrong(source, "no business date (write returns what it read)");
            }
            String asOf = written.asOf();
            String version = written.dataVersion();
            Map<String, Object> facts = new LinkedHashMap<>();
            facts.put("id", id);
            facts.put("source", source.id());
            facts.put("kinds", source.kinds());
            facts.put("asOf", asOf);
            facts.put("dataVersion", version == null ? "" : version);
            facts.put("rows", b.rows());
            facts.put("bytes", b.bodyBytes());
            facts.put("columns", columns.stream().map(DesktopGrants::column).toList());
            facts.put("preview", true);
            Map<String, String> metadata = Map.of(METADATA, json(facts));
            Built built = new Built(id, b, metadata, b.streamBytes(metadata), asOf);
            handed = true;
            return built;
        } finally {
            if (!handed) {
                b.close();
            }
        }
    }

    /** Off-heap room above max-grant-mb for the dictionaries' build and Arrow's rounding of small buffers. */
    static final long HEADROOM = 16L << 20;

    private static byte[] bytes16() {
        byte[] r = new byte[16];
        RANDOM.nextBytes(r);
        return r;
    }

    private static String json(Object o) {
        try {
            return JSON.writeValueAsString(o);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** One batch of the source into the build, checked against what the source declared. */
    private static void append(DesktopSource source, ArrowIpcWriter.Batches b, List<DesktopSource.Column> columns, DesktopSource.Batch batch) {
        if (batch == null || batch.rows() <= 0 || batch.rows() > DesktopSource.MAX_BATCH_ROWS || batch.columns().size() != columns.size()) {
            throw wrong(source, "a batch of " + (batch == null ? 0 : batch.rows()) + " rows and " + (batch == null ? 0 : batch.columns().size())
                    + " columns (1 to 65 536 rows, " + columns.size() + " columns asked)");
        }
        b.begin(batch.rows());
        try {
            for (int c = 0; c < columns.size(); c++) {
                DesktopSource.Column col = columns.get(c);
                DesktopSource.Values v = batch.columns().get(c);
                switch (col.type()) {
                    case FLOAT64 -> {
                        if (!(v instanceof DesktopSource.Values.Float64 f)) {
                            throw wrong(source, col.name() + " as " + kind(v) + "; it declares float64");
                        }
                        b.float64(c, f.values(), f.nulls());
                    }
                    case INT64 -> {
                        if (!(v instanceof DesktopSource.Values.Int64 f)) {
                            throw wrong(source, col.name() + " as " + kind(v) + "; it declares int64");
                        }
                        b.int64(c, f.values(), f.nulls());
                    }
                    case BOOLEAN -> {
                        if (!(v instanceof DesktopSource.Values.Bool f)) {
                            throw wrong(source, col.name() + " as " + kind(v) + "; it declares boolean");
                        }
                        b.bool(c, f.values(), f.nulls());
                    }
                    case TEXT -> {
                        if (!(v instanceof DesktopSource.Values.Text f)) {
                            throw wrong(source, col.name() + " as " + kind(v) + "; it declares text");
                        }
                        b.text(c, f.values());
                    }
                    case FLOAT64_VECTOR -> {
                        if (!(v instanceof DesktopSource.Values.Float64Vector f) || f.width() != col.width()) {
                            throw wrong(source, col.name() + " as " + kind(v) + "; it declares a float64 vector of " + col.width());
                        }
                        b.float64Vector(c, f.values(), f.nulls());
                    }
                }
            }
            b.end();
        } catch (IllegalArgumentException e) {
            try {
                b.end();
            } catch (RuntimeException ignored) {
                // the open batch is closed by end's own check
            }
            throw wrong(source, e.getMessage());
        } catch (DesktopRefusal r) {
            try {
                b.end();
            } catch (RuntimeException ignored) {
                // as above
            }
            throw r;
        }
    }

    private static String kind(DesktopSource.Values v) {
        return v == null ? "nothing" : v.getClass().getSimpleName().toLowerCase(java.util.Locale.ROOT);
    }

    private static DesktopRefusal wrong(DesktopSource source, String what) {
        return new DesktopRefusal(502, DesktopRefusal.SOURCE, "The desktop source " + source.id() + " wrote " + what + "; nothing was sent");
    }

    /** After each batch: the rows and bytes caps, and the distinct values of each text column that is not the row key. */
    private DesktopRefusal check(ArrowIpcWriter.Batches b, List<DesktopSource.Column> columns) {
        if (b.rows() > settings.maxRows() || b.bodyBytes() > settings.maxGrantBytes()) {
            return tooBig(b.rows(), b.bodyBytes(), true);
        }
        for (int c = 0; c < columns.size(); c++) {
            if (columns.get(c).type() == DesktopSource.Type.TEXT && !columns.get(c).rowKey() && b.distinct(c) > MAX_DISTINCT) {
                return new DesktopRefusal(422, DesktopRefusal.DISTINCT, columns.get(c).name() + String.format(" has more than %,d distinct values: ",
                        MAX_DISTINCT) + "it is an identifier list, not a dimension; leave it out");
            }
        }
        return null;
    }

    /**
     * Checks 6 to 10 of a grant whose checks 1 to 5 passed: the limits, busy protection, the memory-only rule, the build, the audit lines
     * (before any byte), then the stream with its headers.
     */
    public void grant(Principal p, DesktopSource source, DesktopSource.Ask ask, List<DesktopSource.Column> columns, HttpServletResponse res)
            throws IOException {
        admitLimits(p);
        try {
            AdmissionGate g = gate.get();
            if (g != null) {
                g.admit(Work.DOWNLOAD, p.user(), "Desktop grant " + source.id());
            }
            RetentionHolder.current().require(com.ash.drishtiplatform.lake.memory.Retention.Sink.DOWNLOAD, List.copyOf(DesktopPolicy.allKinds(source)), "This desktop grant");
            boolean memoryOnly = !RetentionHolder.current().memoryOnly(List.copyOf(DesktopPolicy.allKinds(source))).isEmpty();
            try (Built built = build(p, source, ask, columns)) {
                String scope = memoryOnly ? ask.scope().size() + " key(s)" : ask.scope().isEmpty() ? "all" : json(ask.scope());
                try {
                    audit.desktopViewed(p, List.copyOf(DesktopPolicy.allKinds(source)), ViewAudit.desktopQuery(built.id, source.id(), scope, ask.columns()), built.rows(),
                            built.streamBytes, built.asOf);
                } catch (IllegalStateException e) {
                    throw new DesktopRefusal(503, DesktopRefusal.AUDIT, "The desktop grant was refused: its audit line could not be written; "
                            + "nothing was sent");
                }
                res.setStatus(200);
                res.setContentType(ArrowIpcWriter.ARROW);
                res.setContentLengthLong(built.streamBytes);
                headers(res);
                res.setHeader("Content-Encoding", "identity");
                built.write(res.getOutputStream());                     // the writer's run never closes the servlet's stream
                res.flushBuffer();
            }
        } finally {
            release(p);
        }
    }

    /** The headers of every desktop answer: never stored, never sniffed, same origin only. */
    static void headers(HttpServletResponse res) {
        res.setHeader("Cache-Control", "no-store");
        res.setHeader("X-Content-Type-Options", "nosniff");
        res.setHeader("Cross-Origin-Resource-Policy", "same-origin");
    }
}
