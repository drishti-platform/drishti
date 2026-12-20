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
package com.ash.drishtiplatform.framework.server.live;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.live.api.ArrowFrameEncoder;
import com.ash.drishtiplatform.framework.server.live.api.FrameEncoder;
import com.ash.drishtiplatform.framework.server.live.api.JsonFrameEncoder;
import com.ash.drishtiplatform.rachana.data.ProtocolError;
import com.ash.drishtiplatform.rachana.data.ProtocolHost;
import com.ash.drishtiplatform.rachana.data.Subscription;
import com.ash.drishtiplatform.rachana.data.TableProvider;
import com.ash.drishtiplatform.rachana.live.LiveTables;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;

/**
 * The Data Protocol mount of Drishti's live tables (LIVE_TABLES 4 and 11 step 1): Rachana's {@link ProtocolHost} over {@link LiveTables}
 * at {@code /api/v1/rdp}, the signed-in {@link Principal} as the caller every provider call is made for. Routes are the protocol's:
 * {@code GET /} and {@code /tables}, {@code GET /tables/{name}} (the schema for this reader: masks, {@code write}, {@code live}),
 * {@code GET /tables/{name}/rows} and {@code POST /tables/{name}/query} (a page; a FORM's search is a query with a filter on its kind's
 * table), {@code POST /tables/{name}/write} (an edit, checked by the guard and handed to the write-back as the person),
 * {@code GET|POST /changes} (the minimal SSE stream, or Arrow frames by {@code Accept}; a windowed one starts with {@code subd}) and {@code POST /changes/{sub}/window}
 * (only the stream's own caller). A bare mnemonic's table ({@code kind-<kind>}) is declared from its contract on first use; a search
 * ({@code GET /searches?q=}: a FORM's result, the search page's) is opened as a query on a table ({@link FormResults}). A bare mnemonic's
 * table answer and a search's carry {@code asOfNotices} (the sources answering from an earlier date). A source's failure answers the
 * protocol's {@code 503 rdp.unavailable} with the source's own words added, made safe ({@link ReadFailures}).
 */
@RestController
@RequestMapping(LiveTablesController.BASE)
public class LiveTablesController {

    /** The Data Protocol base of this server. */
    public static final String BASE = "/api/v1/rdp";

    private final LiveTables tables;
    private volatile ProtocolHost host;
    private final ObjectMapper json;
    private final Map<String, Open> streams = new ConcurrentHashMap<>();

    private record Open(Subscription sub, String user) {}

    /** A stream quiet this long is sent a heartbeat (PROTOCOL 8.2; the Rachana reference host's interval), on either form. */
    static final long HEARTBEAT_MS = 15_000;
    /** One daemon thread for every stream's heartbeat check (a check is a clock read; a beat is one tiny write). */
    private static final java.util.concurrent.ScheduledExecutorService HEARTBEATS =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "rdp-heartbeat");
                t.setDaemon(true);
                return t;
            });
    private long heartbeatMs = HEARTBEAT_MS;

    /** A shorter quiet time (tests). */
    void heartbeatMs(long ms) {
        this.heartbeatMs = ms;
    }

    private final FormResults forms;

    private final com.ash.drishtiplatform.framework.engine.command.Mnemonics mnemonics;
    private final com.ash.drishtiplatform.framework.engine.source.SourceRouter router;
    private final ReadFailures failures;

    private final com.ash.drishtiplatform.framework.server.links.EntityLinks links;
    private volatile com.ash.drishtiplatform.framework.engine.source.SourceRegistry registry;

    /** The registry whose {@code staleSince} (the one rule the answers' marks use) the stream reports; none: the stream never says stale. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void staleSource(com.ash.drishtiplatform.framework.engine.source.SourceRegistry registry) {
        this.registry = registry;
    }

    private volatile int queueLimit = 10_000;
    private volatile com.ash.drishtiplatform.framework.engine.live.LiveStreamSlots slots;

    /** The caps on open live streams ({@code drishti.live.max-streams}, {@code max-streams-per-user}): each change stream holds one slot while it is open. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void streamSlots(com.ash.drishtiplatform.framework.engine.live.LiveStreamSlots slots) {
        this.slots = slots;
    }

    /** {@code drishti.live.changes-queue}: the frames one reader's stream may hold unsent before it is ended with a gap (the reader reads again). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void liveProperties(com.ash.drishtiplatform.framework.engine.live.LiveProperties live) {
        if (live != null) {
            this.queueLimit = live.changesQueue();
        }
    }

    /** A smaller queue (tests). */
    void queueLimit(int frames) {
        this.queueLimit = Math.max(1, frames);
    }

    public LiveTablesController(LiveTables tables, FormResults forms, com.ash.drishtiplatform.framework.engine.command.Mnemonics mnemonics,
            com.ash.drishtiplatform.framework.engine.source.SourceRouter router, KindBindings bindings, ObjectMapper json) {
        this(tables, forms, mnemonics, router, bindings, json, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public LiveTablesController(LiveTables tables, FormResults forms, com.ash.drishtiplatform.framework.engine.command.Mnemonics mnemonics,
            com.ash.drishtiplatform.framework.engine.source.SourceRouter router, KindBindings bindings, ObjectMapper json, com.ash.drishtiplatform.framework.server.links.EntityLinks links) {
        this.links = links;
        this.router = router;
        this.failures = bindings.failures();
        this.tables = tables;
        this.forms = forms;
        this.mnemonics = mnemonics;
        this.host = hostOver(tables);
        this.json = json;
    }

    /** The protocol host over a provider, with the link map when the host has one. */
    private ProtocolHost hostOver(TableProvider provider) {
        ProtocolHost h = new ProtocolHost(BASE, provider);
        if (links != null) {
            h.links(who -> {
                if (!links.ready()) {
                    throw ProtocolError.of("rdp.table.unknown", 404, "this host publishes no links: drishti.links.base names no real address");
                }
                return links.map(who);
            });
        }
        return h;
    }

    /**
     * Table steps (PROTOCOL 6.7, {@link FrameQuery}): with a frame query the protocol host reads through it, so each table says {@code can: frame} and a query
     * with {@code frame} is run for the caller; without one (compute off) the host is as it was and a query with {@code frame} is {@code rdp.query.unsupported}.
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void frameQuery(FrameQuery frames) {
        if (frames != null) {
            this.host = hostOver(frames.over(tables));
        }
    }

    /**
     * The link map (PROTOCOL 4.1, {@code GET {base}/links}): where a record of a kind opens, for THIS reader (the kinds the reader may open,
     * from {@code drishti.links.entity} over {@code drishti.links.base}). Its hash is the ETag; {@code private, max-age=300}; {@code 304} for a
     * matching {@code If-None-Match}. Never in a shared cache: the map differs per reader.
     */
    @GetMapping(path = "/links", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Object> linkMap(@RequestHeader(value = "If-None-Match", required = false) String have,
            @RequestAttribute(Principal.ATTRIBUTE) Principal principal) {
        Map<String, Object> doc = host.linkMap(principal);
        String tag = "\"" + doc.get("version") + "\"";
        boolean same = have != null && (have.trim().equals("*") || java.util.Arrays.stream(have.split(",")).anyMatch(t -> t.trim().equals(tag)));
        ResponseEntity.BodyBuilder b = ResponseEntity.status(same ? 304 : 200).eTag(tag).header("Cache-Control", "private, max-age=300");
        return same ? b.build() : b.body(doc);
    }

    /** Adds {@code ref: {kind, id?}} to the id columns of a table's schema that name a kind this reader may open; none for any other (never an unopenable kind). */
    @SuppressWarnings("unchecked")
    private void refs(Map<String, Object> doc, com.ash.drishtiplatform.rachana.table.LiveTableSpec spec, Principal who) {
        if (links == null || !links.ready() || !(doc.get("columns") instanceof List<?> cols)) {
            return;
        }
        String kind = DrishtiAuthoriser.kind(spec);
        List<Object> out = new java.util.ArrayList<>();
        for (Object c : cols) {
            if (c instanceof Map<?, ?> m && m.get("name") instanceof String name && !Boolean.TRUE.equals(m.get("masked"))) {
                Map<String, Object> col = new LinkedHashMap<>((Map<String, Object>) m);
                links.refOf(who, name, kind).ifPresent(r -> col.put("ref", r.id() == null ? Map.of("kind", r.kind()) : Map.of("kind", r.kind(), "id", r.id())));
                out.add(col);
            } else {
                out.add(c);
            }
        }
        doc.put("columns", out);
    }

    /**
     * The table of a kind (its own declaration of that name, else the kind's default one), declared on first use:
     * {@code {table, asOfNotices}}, the notices as a search's answer carries them (the table is the live day's).
     */
    @GetMapping("/kinds/{kind}")
    public Map<String, Object> kindTable(@PathVariable("kind") String word, @RequestAttribute(Principal.ATTRIBUTE) Principal principal) {
        // a mnemonic (POS) or a kind (position)
        String kind = mnemonics.of(word.toUpperCase(java.util.Locale.ROOT)).map(m -> m.kind()).orElse(word);
        String name = tables.has(kind) ? kind : DrishtiLiveTables.defaultTable(tables, kind).orElseThrow(() -> ProtocolError.of("rdp.table.unknown", 404,
                kind + " has no columns to list", "table", kind));
        tables.schemaDoc(name, principal);                    // a reader who may not read it is refused here
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("table", name);
        out.put("asOfNotices", forms.asOfNotices(kind, null));
        return out;
    }

    /** A refusal of the protocol answered as the protocol says: its status and {@code {error: {code, message, ...}}}. */
    @org.springframework.web.bind.annotation.ExceptionHandler(ProtocolError.class)
    public ResponseEntity<Object> refused(ProtocolError e) {
        return ResponseEntity.status(e.status()).contentType(MediaType.APPLICATION_JSON).body(explained(e.status(), e.body()));
    }

    /**
     * A {@code 503 rdp.unavailable} with the source's words added (the engine says only that the read failed): {@code message} ends with
     * what the source said and {@code source} holds it, made safe; a {@code 404} of a search's table that expired, in its own words
     * ({@link LiveSources#expiredError}); any other answer as it is.
     */
    @SuppressWarnings("unchecked")
    Object explained(int status, Object body) {
        if (status == 404 && body instanceof Map<?, ?> b404 && b404.get("error") instanceof Map<?, ?> e404 && "rdp.table.unknown".equals(e404.get("code"))
                && e404.get("table") instanceof String t404 && forms.expired(t404)) {
            return LiveSources.expiredError(t404).body();       // a search's table that expired says so: the grid runs the search again
        }
        if (status != 503 || failures == null || !(body instanceof Map<?, ?> b) || !(b.get("error") instanceof Map<?, ?> err)
                || !"rdp.unavailable".equals(err.get("code")) || !(err.get("table") instanceof String table)) {
            return body;
        }
        com.ash.drishtiplatform.rachana.table.LiveTableSpec spec = DrishtiLiveTables.spec(tables, table);
        String kind = spec == null ? table : DrishtiAuthoriser.kind(spec);
        return failures.of(kind).<Object>map(said -> {
            Map<String, Object> e = new LinkedHashMap<>((Map<String, Object>) err);
            e.put("message", e.get("message") + ": " + said);
            e.put("source", said);
            Map<String, Object> out = new LinkedHashMap<>((Map<String, Object>) b);
            out.put("error", e);
            return out;
        }).orElse(body);
    }

    /**
     * A search as a query on a table (a FORM's result, the search page's), on the person's business date:
     * {@code {table, query, live, page, search}} ({@link FormResults#answer}). The page's next ones and the changes are the protocol's.
     */
    @GetMapping("/searches")
    public ResponseEntity<Object> search(@RequestParam String q, com.ash.drishtiplatform.api.AsOf asOf, @RequestAttribute(Principal.ATTRIBUTE) Principal principal,
            HttpServletRequest request) {
        Map<String, Object> answer = forms.answer(q, asOf, principal);
        if (answer.get("table") instanceof String table) {
            audited(principal, request, table, q, answer.get("page"), asOf == null || asOf.businessDate() == null ? null : asOf.businessDate().toString());
        }
        return ResponseEntity.ok(answer);
    }

    private com.ash.drishtiplatform.framework.server.security.ViewAudit views = com.ash.drishtiplatform.framework.server.security.ViewAudit.off();

    /** The view audit (ARCHITECTURE.md section 18): a grid page of a kind whose contract says {@code audit: every-view} is one line. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void viewAudit(com.ash.drishtiplatform.framework.server.security.ViewAudit v) {
        if (v != null) {
            this.views = v;
        }
    }

    /** One grid page answered: the view audit's line when the table's kind is audited (nothing else is done for a plain kind). */
    private void audited(Principal principal, HttpServletRequest request, String table, Object query, Object page, String date) {
        com.ash.drishtiplatform.rachana.table.LiveTableSpec spec = DrishtiLiveTables.spec(tables, table);
        String kind = spec == null ? null : DrishtiAuthoriser.kind(spec);
        if (!views.audited(kind)) {
            return;
        }
        Long rows = page instanceof Map<?, ?> m ? (m.get("values") instanceof List<?> v ? Long.valueOf(v.size())
                : m.get("rows") instanceof List<?> r ? Long.valueOf(r.size()) : null) : null;
        String asked;
        try {
            asked = query instanceof String text ? text : json.writeValueAsString(query);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            asked = String.valueOf(query);
        }
        views.viewed(principal, new com.ash.drishtiplatform.framework.server.security.ViewAudit.View("grid", kind, null, "table " + table + " " + asked, rows, date,
                com.ash.drishtiplatform.framework.server.security.ViewAudit.through(request, principal)));
    }

    /**
     * The changes of a table: the minimal SSE form (PROTOCOL 8.2, 16), or, for a reader whose {@code Accept} ranks
     * {@code application/vnd.apache.arrow.stream} first, the same changes as Arrow frames ({@link ArrowFrameEncoder}). One path for both:
     * the subscription (filter, conflation, window, masks) is the same; only the last step, the {@link FrameEncoder}, differs.
     */
    @RequestMapping(path = "/changes", produces = {MediaType.TEXT_EVENT_STREAM_VALUE, ArrowFrameEncoder.MEDIA_TYPE})
    public Object changes(@RequestParam(required = false) String table, @RequestParam(required = false) String after,
            @RequestParam(required = false) Long everyMs, @RequestBody(required = false) Map<String, Object> body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal principal, HttpServletRequest request) {
        Map<String, Object> b = body == null ? Map.of() : body;
        String name = b.get("table") instanceof String t ? t : table;
        String from = b.get("after") instanceof String a ? a : after != null ? after : request.getHeader("Last-Event-ID");
        long every = b.get("conflate") instanceof Map<?, ?> c && c.get("everyMs") instanceof Number n ? n.longValue() : everyMs == null ? 0 : everyMs;
        List<List<Object>> window = null;
        boolean top = false;
        if (b.get("window") instanceof Map<?, ?> w) {
            window = ProtocolHost.keys(w.get("keys"));
            top = Boolean.TRUE.equals(w.get("top"));
        }
        com.ash.drishtiplatform.rachana.table.LiveTableSpec spec = name == null ? null : DrishtiLiveTables.spec(tables, name);
        FrameEncoder encoder = arrowFirst(request.getHeader("Accept")) ? new ArrowFrameEncoder(json, name, spec == null ? List.of() : spec.key())
                : new JsonFrameEncoder(json);
        com.ash.drishtiplatform.framework.engine.live.LiveStreamSlots caps = slots;
        com.ash.drishtiplatform.framework.engine.live.LiveStreamSlots.Slot slot = caps == null ? null : caps.tryAcquire(principal);   // before any work, atomically
        if (caps != null && slot == null) {
            throw new com.ash.drishtiplatform.api.error.DrishtiException(com.ash.drishtiplatform.api.error.ErrorCode.BAD_REQUEST, "too many live streams on this server");
        }
        ResponseBodyEmitter emitter = new ResponseBodyEmitter(0L);
        Stream stream = new Stream(emitter, encoder, queueLimit);
        String id = window == null ? null : UUID.randomUUID().toString();
        Subscription sub;
        try {
            sub = host.subscribe(name, new TableProvider.Subscribe(from, b.get("filter"), every, window, top), stream::send, principal);
        } catch (RuntimeException e) {
            stream.close();
            if (slot != null) {
                slot.release();
            }
            if (!(e instanceof ProtocolError)) {
                throw e;
            }
            return ResponseEntity.status(((ProtocolError) e).status()).contentType(MediaType.APPLICATION_JSON).body(explained(((ProtocolError) e).status(), ((ProtocolError) e).body()));
        }
        java.util.concurrent.atomic.AtomicReference<java.util.concurrent.ScheduledFuture<?>> beat = new java.util.concurrent.atomic.AtomicReference<>();
        Runnable done = () -> {
            java.util.concurrent.ScheduledFuture<?> beating = beat.getAndSet(null);
            if (beating != null) {
                beating.cancel(false);
            }
            sub.close();
            stream.close();
            if (slot != null) {
                slot.release();                                       // idempotent: the slot goes back however the stream ends
            }
            if (id != null) {
                streams.remove(id);
            }
        };
        emitter.onCompletion(done);
        emitter.onTimeout(done);
        emitter.onError(e -> done.run());
        stream.onEnd(done);
        stream.overflow(() -> host.changes(name, "-:0", principal).get(0));   // a reader too slow to follow is told the gap and reads again
        ResponseEntity<ResponseBodyEmitter> answer = ResponseEntity.ok().contentType(MediaType.parseMediaType(encoder.mediaType()))
                .body(emitter);
        if (!sub.recovered()) {
            stream.send(host.changes(name, "-:0", principal).get(0));   // the gap frame at the table's position
            stream.finish();
            return answer;
        }
        long quiet = heartbeatMs;
        String kind = spec == null ? name : DrishtiAuthoriser.kind(spec);
        java.util.concurrent.atomic.AtomicReference<Long> told = new java.util.concurrent.atomic.AtomicReference<>();
        Runnable staleMark = () -> tellStale(stream, kind, told);
        staleMark.run();                                              // a source already past its stale-after says so at once
        beat.set(HEARTBEATS.scheduleWithFixedDelay(() -> {
            staleMark.run();
            stream.beatIfQuiet(quiet);
        }, Math.max(1, quiet / 3), Math.max(1, quiet / 3), java.util.concurrent.TimeUnit.MILLISECONDS));
        if (id != null) {
            streams.put(id, new Open(sub, principal.user()));
            Map<String, Object> subd = new LinkedHashMap<>();
            subd.put("t", "subd");
            subd.put("sub", id);
            subd.put("table", name);
            stream.send(subd);
        }
        return answer;
    }

    /**
     * The stale mark of the stream: when the table's source is past its {@code stale-after} an event {@code stale} carries {@code staleSince}
     * (epoch ms, the same {@code SourceRegistry.staleSince} the answers' marks use); when it is fresh again, {@code staleSince: null}. Said only
     * when it changes, so a quiet healthy stream carries nothing.
     */
    private void tellStale(Stream stream, String kind, java.util.concurrent.atomic.AtomicReference<Long> told) {
        com.ash.drishtiplatform.framework.engine.source.SourceRegistry r = registry;
        if (r == null || kind == null) {
            return;
        }
        Long now = r.staleSince(kind).map(java.time.Instant::toEpochMilli).orElse(null);
        if (java.util.Objects.equals(now, told.get())) {
            return;
        }
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("t", "stale");
        f.put("staleSince", now);
        stream.send(f);
        told.set(now);
    }

    /**
     * Whether a reader's {@code Accept} ranks the Arrow stream above the event stream: it names {@link ArrowFrameEncoder#MEDIA_TYPE}
     * itself with a quality above zero, and above {@code text/event-stream} (by quality, then by order). A wildcard, no header or a header
     * that does not parse is the JSON form: JSON stays the default.
     */
    static boolean arrowFirst(String accept) {
        if (accept == null || accept.isBlank()) {
            return false;
        }
        List<MediaType> types;
        try {
            types = MediaType.parseMediaTypes(accept);
        } catch (RuntimeException e) {
            return false;
        }
        int a = -1;
        int s = -1;
        for (int i = 0; i < types.size(); i++) {
            MediaType t = types.get(i);
            if (a < 0 && t.isCompatibleWith(ARROW) && !t.isWildcardType() && !t.isWildcardSubtype()) {
                a = i;
            } else if (s < 0 && t.isCompatibleWith(MediaType.TEXT_EVENT_STREAM) && !t.isWildcardType() && !t.isWildcardSubtype()) {
                s = i;
            }
        }
        if (a < 0 || types.get(a).getQualityValue() <= 0) {
            return false;
        }
        double qa = types.get(a).getQualityValue();
        double qs = s < 0 ? -1 : types.get(s).getQualityValue();
        return qa > qs || qa == qs && a < s;
    }

    private static final MediaType ARROW = MediaType.parseMediaType(ArrowFrameEncoder.MEDIA_TYPE);

    /**
     * One reader's stream: its encoder and a bounded queue of the frames not yet written. {@link #send} only queues (it never waits for the
     * reader), and one virtual thread per stream writes each frame whole, in order, as one chunk to the emitter, so a reader that stops reading
     * holds up only itself and never the table's other readers. A queue past its limit is replaced by one gap frame and the stream ends after it
     * (the reader reads the table again: row changes are never dropped one by one). After {@link #close} nothing more is written and the encoder
     * has let go of its buffers.
     */
    private static final class Stream extends java.io.OutputStream {
        private static final Object HEARTBEAT = new Object();
        private static final Object GAP = new Object();
        private static final Object FINISH = new Object();
        private static final Object CLOSE = new Object();
        private final ResponseBodyEmitter emitter;
        private final FrameEncoder encoder;
        private final int limit;
        private final java.util.concurrent.LinkedBlockingDeque<Object> queue = new java.util.concurrent.LinkedBlockingDeque<>();
        private final java.util.concurrent.atomic.AtomicInteger waiting = new java.util.concurrent.atomic.AtomicInteger();
        private volatile boolean closed;
        private volatile boolean ending;
        private volatile Runnable onEnd = () -> { };
        private volatile java.util.function.Supplier<Map<String, Object>> gap;
        private volatile long wrote = System.nanoTime();

        Stream(ResponseBodyEmitter emitter, FrameEncoder encoder, int limit) {
            this.emitter = emitter;
            this.encoder = encoder;
            this.limit = limit;
            Thread.ofVirtual().name("rdp-changes-writer").start(this::drain);
        }

        /** What to do when the stream ends on its own (the reader has gone, or the gap was sent): release the subscription. */
        void onEnd(Runnable r) {
            this.onEnd = r;
        }

        /** The frame that ends a stream whose queue overflowed. */
        void overflow(java.util.function.Supplier<Map<String, Object>> gap) {
            this.gap = gap;
        }

        /** Queues a frame; never waits. A full queue is replaced by the gap frame, and the stream ends after it. */
        void send(Map<String, Object> f) {
            if (closed) {
                throw new IllegalStateException("the stream has ended");
            }
            if (ending) {
                return;
            }
            if (waiting.get() >= limit) {
                ending = true;
                queue.clear();
                waiting.set(0);
                queue.add(GAP);                                       // read by the writer thread: the table's position is asked there, not under the table's delivery
                queue.add(FINISH);
                return;
            }
            waiting.incrementAndGet();
            queue.add(f);
        }

        /** Ends the stream after the frames queued so far are written. */
        void finish() {
            queue.add(FINISH);
        }

        /** A heartbeat when nothing has been written for {@code quietMs} (and none is waiting); nothing after {@link #close}. */
        void beatIfQuiet(long quietMs) {
            if (closed || System.nanoTime() - wrote < quietMs * 1_000_000L || waiting.get() > 0 || !queue.isEmpty()) {
                return;
            }
            queue.add(HEARTBEAT);
        }

        private void drain() {
            try {
                while (true) {
                    Object o = queue.take();
                    if (o == CLOSE || closed) {
                        break;
                    }
                    if (o == FINISH) {
                        emitter.complete();
                        break;
                    }
                    if (o == HEARTBEAT) {
                        encoder.heartbeat(this);
                    } else if (o == GAP) {
                        java.util.function.Supplier<Map<String, Object>> g = gap;
                        if (g != null) {
                            encoder.write(g.get(), this);
                        }
                    } else {
                        waiting.decrementAndGet();
                        @SuppressWarnings("unchecked")
                        Map<String, Object> f = (Map<String, Object>) o;
                        encoder.write(f, this);
                    }
                    wrote = System.nanoTime();
                }
            } catch (IOException | RuntimeException e) {
                closed = true;                                        // the reader has gone
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                closed = true;
                encoder.close();
                onEnd.run();
            }
        }

        @Override
        public void write(byte[] bytes, int off, int len) throws IOException {
            emitter.send(java.util.Arrays.copyOfRange(bytes, off, off + len), MediaType.APPLICATION_OCTET_STREAM);
        }

        @Override
        public void write(int b) throws IOException {
            write(new byte[] {(byte) b}, 0, 1);
        }

        /** Stops the stream now (it does not wait for a write in progress); the writer thread lets go of the encoder. */
        @Override
        public void close() {
            if (!closed) {
                closed = true;
                queue.clear();
                queue.add(CLOSE);
            }
        }
    }

    /** The window of a windowed stream: {@code {keys, top?}}; only its own caller may change it. */
    @PostMapping("/changes/{sub}/window")
    public ResponseEntity<Object> window(@PathVariable String sub, @RequestBody Map<String, Object> body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal principal) {
        Open o = streams.get(sub);
        if (o == null || !Objects.equals(o.user(), principal.user()) || o.sub().closed() || !o.sub().windowed()) {
            return ResponseEntity.status(404).body(ProtocolError.of("rdp.table.unknown", 404, "no windowed stream '" + sub + "' of yours",
                    "operation", "window").body());
        }
        o.sub().window(ProtocolHost.keys(body.get("keys")), Boolean.TRUE.equals(body.get("top")));
        return ResponseEntity.noContent().build();
    }

    /** A page of a table's rows: {@code GET /tables/<name>/rows} or {@code POST /tables/<name>/query}. */
    private static final java.util.regex.Pattern PAGE = java.util.regex.Pattern.compile("/tables/([^/]+)/(rows|query)");

    /** Every other route of the protocol, answered by the host as the person (a write is handed to the write-back as them). */
    @RequestMapping(path = {"", "/", "/tables", "/tables/**"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Object> route(HttpServletRequest request, @RequestParam Map<String, String> params,
            @RequestBody(required = false) Object body, @RequestAttribute(Principal.ATTRIBUTE) Principal principal) {
        String rel = request.getRequestURI().substring(request.getContextPath().length() + BASE.length());
        rel = java.net.URLDecoder.decode(rel, java.nio.charset.StandardCharsets.UTF_8);
        Object parsed = body == null ? null : json.convertValue(body, Object.class);
        String path = rel;
        ProtocolHost.Answer a = DrishtiChangeSink.as(principal, () -> host.handle(principal, request.getMethod(), path, params, parsed));
        java.util.regex.Matcher page = PAGE.matcher(path);
        if (a.status() == 200 && page.matches() && ("GET".equals(request.getMethod()) ? "rows".equals(page.group(2)) : "query".equals(page.group(2)))
                && !(parsed instanceof Map<?, ?> doc && doc.get("frame") != null)) {          // a frame run writes its own audit line (frame-run)
            audited(principal, request, page.group(1), "GET".equals(request.getMethod()) ? params : parsed, a.body(), null);
        }
        if (a.status() == 200 && "GET".equals(request.getMethod()) && path.matches("/tables/[^/]+") && a.body() instanceof Map<?, ?> m) {
            // a table's schema carries Drishti's profile (its kind and links) and whether it has a tray: the grid's record panel reads them
            com.ash.drishtiplatform.rachana.table.LiveTableSpec spec = DrishtiLiveTables.spec(tables, path.substring("/tables/".length()));
            if (spec != null) {
                Map<String, Object> doc = new LinkedHashMap<>();
                m.forEach((k, v) -> doc.put(String.valueOf(k), v));
                refs(doc, spec, principal);
                doc.put("profile", spec.profile());
                doc.put("tray", spec.tray() && spec.edit() != null);
                java.util.Set<String> off = router.excluded(DrishtiAuthoriser.kind(spec));
                if (!off.isEmpty()) {                         // the trading systems switched off that feed the kind: the page says so
                    doc.put("excludes", new java.util.TreeSet<>(off));
                }
                if (!doc.containsKey("write")) {
                    doc.put("readOnly", DrishtiLiveTables.readOnly(tables, spec.name(), principal));
                }
                return ResponseEntity.ok(doc);
            }
        }
        return ResponseEntity.status(a.status()).body(explained(a.status(), a.body()));
    }
}
