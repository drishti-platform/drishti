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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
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
 * loaded packs change ({@link PackRegistry#version()}). Lines are written by one background thread through {@link AuditLog#record}, so a read
 * never waits on the audit store; a full queue writes in the caller instead (a line is never dropped). Nothing per person is kept here.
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
    /** Lines waiting for the writer before a read writes its own line inline. */
    static final int QUEUE = 10_000;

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
    private final ExecutorService writer;
    private volatile Known known;

    public ViewAudit(PackRegistry registry, AuditLog audit) {
        this(registry::packs, registry::version, audit);
    }

    ViewAudit(Supplier<List<Pack>> packs, Supplier<Long> version, AuditLog audit) {
        this.packs = packs;
        this.version = version;
        this.audit = audit;
        this.writer = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(QUEUE),
                Thread.ofVirtual().name("drishti-view-audit").factory(), (line, full) -> line.run());   // full or shut down: written here, never dropped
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
     * Records the read when its kind is audited; nothing otherwise. Never blocks on the audit store and never throws.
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
        pending.incrementAndGet();
        writer.execute(() -> {
            try {
                audit.record(actor, ACTION, kind, detail);
            } catch (RuntimeException e) {
                LOG.error("view audit: could not write the line for {} {}", actor, kind, e);
            } finally {
                pending.decrementAndGet();
            }
        });
        return true;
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
        writer.shutdown();
        try {
            if (!writer.awaitTermination(10, TimeUnit.SECONDS)) {
                LOG.warn("view audit: {} line(s) not written at shutdown", pending.get());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
