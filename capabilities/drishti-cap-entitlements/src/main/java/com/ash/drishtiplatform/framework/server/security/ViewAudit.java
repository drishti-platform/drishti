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
package com.ash.drishtiplatform.framework.server.security;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The view audit of a data contract's {@code audit: every-view} (ARCHITECTURE.md section 18, View audit): every read a person makes of a
 * kind whose contract says so writes one line to the audit trail, {@code data.view}, with who, the kind, what was read (the record id, or the
 * query of a list), the surface, the row count, the business date and the channel. One line per request, never one per row; never a value.
 *
 * <p>The one reader of {@code audit:} and the one writer of view lines: the read paths (the access recorder, the grid, the pivot) only tell
 * it what they answered. A kind without the attribute costs a volatile read and one map lookup; the contracts are read again only when the
 * loaded packs change ({@link PackRegistry#version()}). Lines are written in the background, all that wait together in one go
 * ({@link AuditLog#recordAll}), so a read does not wait on the audit store; when {@link #QUEUE} lines wait already, a read writes its own line and
 * waits for it. A line has the time of the read. A crash, or a shutdown that takes longer than {@link #CLOSE_MILLIS}, loses the lines still queued.
 * Nothing per person is kept here.
 */
public final class ViewAudit implements AutoCloseable {

    /** The audit action of a view line. */
    public static final String ACTION = "data.view";
    /** The contract value that asks for it ({@code audit: every-view}). */
    public static final String EVERY_VIEW = "every-view";
    /** Request attribute a read path sets to the rows it answered (a {@link Long}); the line says {@code rows=N}. */
    public static final String ROWS = "drishti.view-audit.rows";
    /** The longest query text kept in a line. */
    static final int QUERY_CHARS = 300;
    /** The most characters of a desktop grant's scope (the person's own ask) in its line. */
    static final int SCOPE_CHARS = 100;
    /** Lines waiting for the writer before a read writes its own line inline. */
    static final int QUEUE = 10_000;
    /** The most lines handed to the audit trail at once (what it writes as one group). */
    static final int TOGETHER = 500;
    /** How long a shutdown waits for the lines still queued. */
    static final long CLOSE_MILLIS = 10_000;

    private static final Logger LOG = LoggerFactory.getLogger(ViewAudit.class);
    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    /**
     * One answered read.
     *
     * @param surface where it was read: {@code record}, {@code live}, {@code raw}, {@code history}, {@code search}, {@code export},
     *        {@code grid}, {@code pivot}, {@code ask} ...
     * @param kind the kind, or a mnemonic of it
     * @param id the record read, or null for a list
     * @param query what a list asked for (a search, a filter), or null
     * @param rows the rows (records) answered, or null when the path does not know
     * @param date the business date asked for, or null for the current one
     * @param through the channel ({@link #through}), or null to leave it out
     */
    public record View(String surface, String kind, String id, String query, Long rows, String date, String through) {}

    private record Known(long version, Map<String, String> kinds) {}

    private final Supplier<List<Pack>> packs;
    private final Supplier<Long> version;
    private final AuditLog audit;
    private final AtomicLong scans = new AtomicLong();
    private final AtomicLong pending = new AtomicLong();
    private final BlockingQueue<AuditLog.Event> waiting = new ArrayBlockingQueue<>(QUEUE);
    /** One drain of {@link #waiting} at a time is running or about to. */
    private final AtomicBoolean draining = new AtomicBoolean();
    private final ExecutorService writer;
    private volatile Known known;

    public ViewAudit(PackRegistry registry, AuditLog audit) {
        this(registry::packs, registry::version, audit);
    }

    ViewAudit(Supplier<List<Pack>> packs, Supplier<Long> version, AuditLog audit) {
        this.packs = packs;
        this.version = version;
        this.audit = audit;
        this.writer = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(),
                Thread.ofVirtual().name("drishti-view-audit").factory(), (drain, shut) -> drain.run());   // shut down: the read writes what waits
        this.known = scan(version.get());
    }

    private static final ViewAudit OFF = new ViewAudit(List::of, () -> 0L, null);

    /** Audits nothing (a test or a harness that makes a controller itself): one shared instance. */
    public static ViewAudit off() {
        return OFF;
    }

    /** The kind a word names when its contract says {@code audit: every-view} (the kind or its mnemonic, any case), else null. */
    public String auditedKind(String word) {
        if (word == null || word.isEmpty()) {
            return null;
        }
        Known k = known;
        long v = version.get();
        if (k.version() != v) {
            k = refresh(v);
        }
        Map<String, String> kinds = k.kinds();
        if (kinds.isEmpty()) {
            return null;
        }
        String kind = kinds.get(word);
        return kind != null ? kind : kinds.get(word.toUpperCase(Locale.ROOT));
    }

    /** Whether reads of the kind (or mnemonic) are audited. */
    public boolean audited(String word) {
        return auditedKind(word) != null;
    }

    /**
     * Records the read when its kind is audited; nothing otherwise. Never throws, and waits for the audit store only when {@link #QUEUE} lines wait already.
     *
     * @return whether a line was written (or queued)
     */
    public boolean viewed(Principal who, View v) {
        String kind = v == null ? null : auditedKind(v.kind());
        if (kind == null || audit == null) {
            return false;
        }
        String actor = who == null ? "anonymous" : who.user();
        String detail = detail(v);
        AuditLog.Event line = new AuditLog.Event(Instant.now(), actor, ACTION, kind, detail);   // when it was read, however long it waits
        pending.incrementAndGet();
        if (waiting.offer(line)) {
            drainSoon();
        } else {
            write(List.of(line));                                           // full: this read waits for the store, so the queue never grows past its size
        }
        return true;
    }

    /** The surface of a desktop grant's lines (browser analytics). */
    public static final String DESKTOP = "desktop";

    /**
     * The lines of one desktop grant (browser analytics), whatever the kinds' contracts say about {@code audit:}: one {@code data.view} line
     * per stored kind read, surface {@code desktop}, with the exact rows and the bytes sent, written <em>now</em> and in one write, before the
     * first byte of the grant leaves. Never a value. No site setting turns them off.
     *
     * @param who     the person
     * @param kinds   every stored kind the grant read
     * @param query   {@code grant=<id> source=<id> scope=<…>} (the columns are added by {@link #desktopQuery})
     * @param rows    the rows sent
     * @param bytes   the bytes sent
     * @param date    the business date, or null for the current one
     * @throws IllegalStateException when there is no audit store or it refused the lines: the grant must then be refused
     */
    public void desktopViewed(Principal who, List<String> kinds, String query, long rows, long bytes, String date) {
        if (audit == null) {
            throw new IllegalStateException("no audit trail on this server");
        }
        String actor = who == null ? "anonymous" : who.user();
        Instant at = Instant.now();
        List<AuditLog.Event> lines = new ArrayList<>();
        for (String kind : kinds) {
            String detail = detail(new View(DESKTOP, kind, null, query, rows, date, "console"));
            int d = detail.lastIndexOf("; date=");                       // the line's new field, after rows: bytes=N
            lines.add(new AuditLog.Event(at, actor, ACTION, kind, detail.substring(0, d) + "; bytes=" + bytes + detail.substring(d)));
        }
        try {
            audit.recordAllOrThrow(lines);
        } catch (RuntimeException e) {
            throw new IllegalStateException("the audit trail refused the lines: " + e.getMessage(), e);
        }
    }

    /**
     * A desktop line's query: {@code grant=<id> source=<id> scope=<scope> columns=a,b,c}, within {@link #QUERY_CHARS}: when it is longer the
     * columns go first, their count kept ({@code columns=12: a,b,…}).
     */
    public static String desktopQuery(String grant, String source, String scope, List<String> columns) {
        // the scope is the person's own words: cut so the columns always keep their room, no ';' so it can never pose as a field of the line,
        // and no line breaks of any kind (NEL, LS, PS too) so the line stays one
        String said = scope == null || scope.isBlank() ? "all" : oneLine(scope.replaceAll("[\\u0085\\u2028\\u2029]+", " "), SCOPE_CHARS).replace(';', ',');
        String head = "grant=" + grant + " source=" + source + " scope=" + said;
        String all = head + " columns=" + String.join(",", columns);
        if (all.length() <= QUERY_CHARS) {
            return all;
        }
        StringBuilder b = new StringBuilder(head).append(" columns=").append(columns.size()).append(':');
        String sep = " ";
        for (String c : columns) {
            if (b.length() + sep.length() + c.length() + 1 > QUERY_CHARS) {
                b.append(sep).append('…');
                break;
            }
            b.append(sep).append(c);
            sep = ",";
        }
        return b.length() <= QUERY_CHARS ? b.toString() : head.substring(0, Math.min(head.length(), QUERY_CHARS - 12)) + "… columns=" + columns.size();
    }

    private void drainSoon() {
        if (draining.compareAndSet(false, true)) {
            writer.execute(this::drain);
        }
    }

    /** Writes everything waiting, at most {@link #TOGETHER} lines at a time. */
    private void drain() {
        try {
            List<AuditLog.Event> lines = new ArrayList<>();
            while (waiting.drainTo(lines, TOGETHER) > 0) {
                write(lines);
                lines = new ArrayList<>();
            }
        } finally {
            draining.set(false);
        }
        if (!waiting.isEmpty()) {                                           // a line that came after the last look and before the flag
            drainSoon();
        }
    }

    private void write(List<AuditLog.Event> lines) {
        try {
            audit.recordAll(lines);
        } catch (RuntimeException e) {
            LOG.error("view audit: could not write {} line(s)", lines.size(), e);
        } finally {
            pending.addAndGet(-lines.size());
        }
    }

    /** The line's detail: {@code surface=..; id=..} or {@code query=..}{@code ; rows=N; date=..; through=..}. Values never appear. */
    static String detail(View v) {
        StringBuilder b = new StringBuilder("surface=").append(v.surface() == null ? "unknown" : v.surface());
        if (v.id() != null && !v.id().isBlank()) {
            b.append("; id=").append(oneLine(v.id(), 200));
        }
        if (v.query() != null && !v.query().isBlank()) {
            b.append("; query=").append(oneLine(v.query(), QUERY_CHARS));
        }
        if (v.rows() != null) {
            b.append("; rows=").append(v.rows());
        }
        b.append("; date=").append(v.date() == null || v.date().isBlank() ? "current" : oneLine(v.date(), 40));
        if (v.through() != null && !v.through().isBlank()) {
            b.append("; through=").append(oneLine(v.through(), 120));
        }
        return b.toString();
    }

    private static String oneLine(String s, int max) {
        String t = s.replaceAll("[\\r\\n\\t]+", " ").strip();
        return t.length() <= max ? t : t.substring(0, max - 1) + "…";
    }

    /**
     * The channel a request came through: {@code embed <app>} (a host application's embed token), {@code net from <node>} (a read
     * another node forwarded), {@code token <id>} (a personal API token, an AI tool's or a script's), else {@code session} (a console
     * sign-in or a signed service token).
     */
    public static String through(HttpServletRequest request, Principal who) {
        if (who != null && who.embedApp() != null) {
            return "embed " + who.embedApp();
        }
        if (request == null) {
            return "module";
        }
        if (request.getAttribute(TokenFilter.NET_PEER_ATTRIBUTE) instanceof String peer) {
            return "net from " + peer;
        }
        if (request.getAttribute(TokenFilter.GRANT_ATTRIBUTE) instanceof TokenFilter.Grant g) {
            return "token " + g.tokenId();
        }
        return "session";
    }

    /** {@link #through(HttpServletRequest, Principal)} of the current request ({@code module} outside one: a kernel call). */
    public static String through(Principal who) {
        return through(org.springframework.web.context.request.RequestContextHolder.getRequestAttributes()
                instanceof org.springframework.web.context.request.ServletRequestAttributes a ? a.getRequest() : null, who);
    }

    /**
     * Tells the view audit how many rows the read of the current request answered (read back by the access recorder after the response);
     * nothing outside a request (a scheduled report, a test that calls a controller itself).
     */
    public static void rows(long rows) {
        if (org.springframework.web.context.request.RequestContextHolder.getRequestAttributes() instanceof org.springframework.web.context.request.ServletRequestAttributes a) {
            a.getRequest().setAttribute(ROWS, rows);
        }
    }

    /** Waits until every queued line is written, at most {@code millis} (tests, shutdown). */
    public void flush(long millis) {
        long until = System.currentTimeMillis() + millis;
        while (pending.get() > 0 && System.currentTimeMillis() < until) {
            try {
                Thread.sleep(2);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /** How many times the contracts were read (once at start and once per change of the loaded packs): the guard that plain reads cost nothing. */
    public long scans() {
        return scans.get();
    }

    /** The audited kinds now, by kind (tests, Admin). */
    public java.util.Set<String> kinds() {
        auditedKind("-");
        return java.util.Set.copyOf(known.kinds().values());
    }

    private synchronized Known refresh(long v) {
        Known k = known;
        if (k.version() == v) {
            return k;
        }
        Known fresh = scan(v);
        known = fresh;
        return fresh;
    }

    /** The kinds (and their mnemonics, upper case) whose contract in a loaded pack says {@code audit: every-view}. */
    private Known scan(long v) {
        scans.incrementAndGet();
        Map<String, String> out = new HashMap<>();
        for (Pack p : packs.get()) {
            Path dir = p.dir() == null ? null : p.dir().resolve("contracts");
            if (dir == null || !Files.isDirectory(dir)) {
                continue;
            }
            try (Stream<Path> files = Files.list(dir)) {
                files.filter(f -> f.getFileName().toString().endsWith(".yaml") && Files.isRegularFile(f)).sorted().forEach(f -> read(f, out));
            } catch (IOException e) {
                LOG.warn("view audit: cannot list the contracts of pack {}: {}", p.name(), e.toString());
            }
        }
        if (!out.isEmpty()) {
            LOG.info("view audit: every read of {} is audited", new java.util.TreeSet<>(out.values()));
        }
        return new Known(v, Map.copyOf(out));
    }

    private static void read(Path f, Map<String, String> out) {
        try {
            String text = Files.readString(f, StandardCharsets.UTF_8);
            if (!text.contains(EVERY_VIEW)) {                     // most contracts: no parse at all
                return;
            }
            JsonNode c = YAML.readTree(text);
            if (c == null || !EVERY_VIEW.equals(c.path("audit").asText(""))) {
                return;
            }
            String name = f.getFileName().toString();
            String stem = name.endsWith(".contract.yaml") ? name.substring(0, name.length() - ".contract.yaml".length())
                    : name.substring(0, name.length() - ".yaml".length());
            String kind = c.path("kind").asText(stem);
            out.put(kind, kind);
            String mnemonic = c.path("mnemonic").asText("");
            if (!mnemonic.isBlank()) {
                out.put(mnemonic.toUpperCase(Locale.ROOT), kind);
            }
        } catch (IOException | RuntimeException e) {
            LOG.warn("view audit: cannot read the contract {}: {}", f, e.toString());
        }
    }

    @Override
    public void close() {
        close(CLOSE_MILLIS);
    }

    void close(long millis) {
        writer.shutdown();
        try {
            writer.awaitTermination(millis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        long left = pending.get();
        if (left > 0) {
            LOG.warn("view audit: {} line(s) not written at shutdown", left);
        }
    }
}
