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
package com.ash.drishtiplatform.framework.compute.functions;

import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.EngineException.Kind;
import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.api.engine.FunctionResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * {@code host/web-get@1}: the host's one way out to the web for module code (docs/guides/WORLD_DATA_GUIDE.md, "Live lookup"). A pack's
 * Python function asks it through {@code ctx.call} for ONE GET; the worker itself opens no socket. Everything that decides whether a
 * request leaves the site is here, in one place: the caller is a pack's own code ({@code pack:<pack>}, never a person), the address's host is
 * on the allow-list that pack's connector registered ({@link #register}), a redirect is followed only to a host on that list, the source is
 * under its limits per minute and per day on this node, a source that answered 429 or 403 is paused (Retry-After, else 15 minutes, doubling
 * to 2 hours) so nobody's request retries into it, the answer is at most its size, a GET takes at most 4 s (connect 2 s), and offline mode
 * refuses everything. The answer is the status, the content type and the body (base64), as one JSON text. No cookies, no keys, no sign-in;
 * the proxy is the JVM's ({@code https.proxyHost}), its credentials never leave the host. One audit line per GET: who (the pack), the source,
 * the host, the status and the bytes; never the body or the query.
 */
public final class WebGet implements FunctionSource {

    public static final String REF = "host/web-get@1";
    public static final String OWNER = "host";
    static final Duration CONNECT = Duration.ofSeconds(2);
    static final Duration REQUEST = Duration.ofSeconds(4);
    static final Duration FIRST_PAUSE = Duration.ofMinutes(15);
    static final Duration LONGEST_PAUSE = Duration.ofHours(2);
    /** The User-Agent of every call: the product's name as configured (drishti.branding), then "lookup (internal)". */
    static String userAgent() {
        return (com.ash.drishtiplatform.framework.common.Branding.name("") + " lookup (internal)").strip();
    }
    private static final ObjectMapper JSON = new ObjectMapper();

    /** One source a pack's connector may reach: its hosts, its limits on this node and the largest answer. */
    public record Source(String name, Set<String> hosts, int perMinute, int perDay, long maxBytes) {
        public Source {
            hosts = hosts.stream().map(h -> h.toLowerCase(Locale.ROOT)).collect(java.util.stream.Collectors.toUnmodifiableSet());
        }
    }

    /** Where an audit line goes. */
    public interface Audit {
        void record(String who, String action, String subject, String detail);
    }

    /** The bytes of one GET, or the reason it has none. */
    record Answer(int status, String type, byte[] body, String location, String retryAfter) {
    }

    /** One GET with no redirect followed; {@code maxBytes} bounds what is read. For tests, a stand-in that never leaves the machine. */
    interface Transport {
        Answer get(URI uri, String accept, long maxBytes) throws IOException, InterruptedException;
    }

    /** What the broker counts and remembers of one source, per pack. */
    static final class State {
        final ArrayDeque<Instant> minute = new ArrayDeque<>();
        LocalDate day;
        int today;
        Instant pausedUntil;
        Duration lastPause;
        String why;
        Instant lastOk;
        Instant lastFailure;
        String lastFailureWhy;
        long gets;
    }

    private final Map<String, Map<String, Source>> policies = new ConcurrentHashMap<>();
    private final Map<String, State> states = new ConcurrentHashMap<>();
    private final BooleanSupplier offline;
    private final Transport transport;
    private final Clock clock;
    private volatile Audit audit;

    /** The broker over the JVM's HTTP client and proxy; {@code offline} is read on every call. */
    public WebGet(BooleanSupplier offline) {
        this(offline, http(ProxySelector.getDefault()), Clock.systemUTC());
    }

    WebGet(BooleanSupplier offline, Transport transport, Clock clock) {
        this.offline = offline;
        this.transport = transport;
        this.clock = clock;
    }

    public void audit(Audit a) {
        this.audit = a;
    }

    /** A pack's connector names the sources its code may reach (replacing what it named before). */
    public void register(String pack, List<Source> sources) {
        Map<String, Source> m = new LinkedHashMap<>();
        sources.forEach(s -> m.put(s.name(), s));
        policies.put(pack, Map.copyOf(m));
    }

    /** The pack's connector stopped: its code reaches nothing. */
    public void withdraw(String pack) {
        policies.remove(pack);
    }

    /** The hosts a pack may reach, all its sources together (the doctor compares them with the sources' addresses). */
    public Set<String> hosts(String pack) {
        java.util.TreeSet<String> out = new java.util.TreeSet<>();
        policies.getOrDefault(pack, Map.of()).values().forEach(s -> out.addAll(s.hosts()));
        return out;
    }

    @Override
    public String kind() {
        return OWNER;
    }

    @Override
    public List<FunctionInfo> list() {
        boolean off = offline.getAsBoolean();
        return List.of(new FunctionInfo(REF, OWNER, "One GET for a pack's code", "One GET to a host on the allow-list of the calling pack's connector, "
                + "under its limits; the status, content type and body (base64) as JSON", Map.of(),
                Map.of("url", "utf8", "source", "utf8", "accept", "utf8", "max_bytes", "int64"), null, "String", false, false,
                off ? FunctionInfo.State.OFF : FunctionInfo.State.AVAILABLE, off ? "offline mode (DRISHTI_OFFLINE): nothing is fetched" : null));
    }

    @Override
    public FunctionResult call(FunctionCall c) throws EngineException {
        String who = c.viewer() == null ? "" : c.viewer().user();
        if (!who.startsWith("pack:")) {
            throw new EngineException("ENG-7020", Kind.NOT_PERMITTED, REF + " is for a pack's own code, never a person");
        }
        if (offline.getAsBoolean()) {
            throw new EngineException("ENG-7021", Kind.REFUSED, "this site runs offline (DRISHTI_OFFLINE): nothing is fetched");
        }
        String pack = who.substring("pack:".length());
        String sourceName = text(c.params().get("source"));
        Source source = policies.getOrDefault(pack, Map.of()).get(sourceName);
        if (source == null) {
            throw new EngineException("ENG-7022", Kind.REFUSED, "pack " + pack + " has no source '" + sourceName + "' to reach (its connector is off, or names none)");
        }
        URI uri = address(text(c.params().get("url")), source);
        long want = c.params().get("max_bytes") instanceof Number n ? n.longValue() : source.maxBytes();
        long max = Math.max(1, Math.min(want, source.maxBytes()));
        String accept = text(c.params().get("accept"));
        if (accept.length() > 200 || !accept.chars().allMatch(ch -> ch >= 0x20 && ch < 0x7f)) {
            throw new EngineException("ENG-7022", Kind.REFUSED, "the accept text is not a header value (printable ASCII, at most 200 characters)");
        }
        State st = states.computeIfAbsent(pack + "/" + sourceName, k -> new State());
        Answer a = get(pack, source, st, uri, accept.isBlank() ? "*/*" : accept, max, 0);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", a.status());
        out.put("type", a.type() == null ? "" : a.type());
        out.put("body", Base64.getEncoder().encodeToString(a.body()));
        out.put("bytes", a.body().length);
        if (a.retryAfter() != null) {
            out.put("retryAfter", a.retryAfter());
        }
        try {
            return FunctionResult.ofValue(JSON.writeValueAsString(out));
        } catch (IOException e) {
            throw new EngineException("ENG-9000", Kind.FAILED, "the answer could not be written");
        }
    }

    private Answer get(String pack, Source source, State st, URI uri, String accept, long max, int hops) throws EngineException {
        admit(source, st);
        Answer a;
        try {
            a = transport.get(uri, accept, max);
        } catch (HttpTimeoutException e) {
            failed(st, uri.getHost() + " did not answer within " + REQUEST.toSeconds() + " s");
            log(pack, source, uri, "timeout", 0);
            throw new EngineException("ENG-7024", Kind.TIMED_OUT, uri.getHost() + " did not answer within " + REQUEST.toSeconds() + " s");
        } catch (TooLarge e) {
            failed(st, e.getMessage());
            log(pack, source, uri, "too large", max);
            throw new EngineException("ENG-7025", Kind.LIMIT, "the answer from " + uri.getHost() + " is larger than " + max + " bytes");
        } catch (IOException e) {
            failed(st, e.getClass().getSimpleName() + ": " + e.getMessage());
            log(pack, source, uri, "failed", 0);
            throw new EngineException("ENG-7026", Kind.UNAVAILABLE, uri.getHost() + " could not be reached (" + e.getClass().getSimpleName() + ")");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EngineException("ENG-7026", Kind.CANCELLED, "the GET was cancelled");
        } catch (IllegalArgumentException e) {                    // the request could not be made (a header or address the client refuses)
            log(pack, source, uri, "refused", 0);
            throw new EngineException("ENG-7022", Kind.REFUSED, "the GET to " + uri.getHost() + " could not be made: " + e.getMessage());
        }
        log(pack, source, uri, String.valueOf(a.status()), a.body().length);
        if (a.status() / 100 == 3 && a.location() != null) {
            return get(pack, source, st, redirect(uri, a.location(), source, st, hops), accept, max, hops + 1);
        }
        if (a.status() == 429 || a.status() == 403) {
            pause(st, a.status(), a.retryAfter());
        } else if (a.status() / 100 == 5) {
            failed(st, "HTTP " + a.status());
        } else {
            synchronized (st) {
                st.lastOk = clock.instant();
                st.lastPause = null;
            }
        }
        return a;
    }

    /**
     * Where a redirect may go: through {@link #address} (http or https, a named host on the allow-list, no user part), never from https to
     * http, at most two hops; anything else is refused in words (a Location that is not an address too).
     */
    private URI redirect(URI from, String location, Source source, State st, int hops) throws EngineException {
        String where;
        URI next;
        try {
            next = from.resolve(location.strip());
            where = next.getHost() == null ? location.strip() : next.getHost();
        } catch (IllegalArgumentException e) {
            failed(st, "redirected to an address that is not one");
            throw new EngineException("ENG-7023", Kind.REFUSED, from.getHost() + " redirected to an address that is not one");
        }
        if (hops >= 2) {
            failed(st, "redirected more than twice");
            throw new EngineException("ENG-7023", Kind.REFUSED, from.getHost() + " redirected more than twice");
        }
        URI checked;
        try {
            checked = address(next.toString(), source);
        } catch (EngineException e) {
            failed(st, "redirected to " + where);
            throw new EngineException("ENG-7023", Kind.REFUSED, from.getHost() + " redirected to " + where + ", which is refused: " + e.getMessage());
        }
        if ("https".equalsIgnoreCase(from.getScheme()) && !"https".equalsIgnoreCase(checked.getScheme())) {
            failed(st, "redirected from https to " + checked.getScheme());
            throw new EngineException("ENG-7023", Kind.REFUSED, from.getHost() + " redirected from https to " + checked.getScheme() + ", which is refused");
        }
        return checked;
    }

    /** The source's limits and pause, before anything is sent. */
    private void admit(Source source, State st) throws EngineException {
        Instant now = clock.instant();
        synchronized (st) {
            if (st.pausedUntil != null && now.isBefore(st.pausedUntil)) {
                throw new EngineException("ENG-7027", Kind.LIMIT, "the " + source.name() + " service is paused until "
                        + st.pausedUntil.truncatedTo(java.time.temporal.ChronoUnit.MINUTES) + " (" + st.why + ")");
            }
            while (!st.minute.isEmpty() && st.minute.peekFirst().isBefore(now.minusSeconds(60))) {
                st.minute.pollFirst();
            }
            LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
            if (!today.equals(st.day)) {
                st.day = today;
                st.today = 0;
            }
            if (st.minute.size() >= source.perMinute()) {
                throw new EngineException("ENG-7028", Kind.LIMIT, "the " + source.name() + " service's limit on this node is reached ("
                        + source.perMinute() + " a minute): try again in a minute");
            }
            if (st.today >= source.perDay()) {
                throw new EngineException("ENG-7028", Kind.LIMIT, "the " + source.name() + " service's limit on this node is reached ("
                        + source.perDay() + " a day)");
            }
            st.minute.addLast(now);
            st.today++;
            st.gets++;
        }
    }

    private void pause(State st, int status, String retryAfter) {
        Instant now = clock.instant();
        synchronized (st) {
            Duration d = null;
            if (retryAfter != null && retryAfter.strip().matches("\\d{1,6}")) {
                d = Duration.ofSeconds(Long.parseLong(retryAfter.strip()));
            }
            if (d == null) {
                d = st.lastPause == null ? FIRST_PAUSE : st.lastPause.multipliedBy(2);
            }
            if (d.compareTo(LONGEST_PAUSE) > 0) {
                d = LONGEST_PAUSE;
            }
            st.lastPause = d;
            st.pausedUntil = now.plus(d);
            st.why = status + (retryAfter == null ? "" : ", Retry-After " + retryAfter.strip());
            st.lastFailure = now;
            st.lastFailureWhy = "HTTP " + status;
        }
    }

    private void failed(State st, String why) {
        synchronized (st) {
            st.lastFailure = clock.instant();
            st.lastFailureWhy = why;
        }
    }

    /** The URL, refused unless it is http(s) to a host on the source's allow-list, with no user part. */
    static URI address(String url, Source source) throws EngineException {
        URI u;
        try {
            u = new URI(url);
        } catch (java.net.URISyntaxException e) {
            throw new EngineException("ENG-7022", Kind.REFUSED, "not an address: " + e.getReason());
        }
        String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") && !scheme.equals("http") || u.getHost() == null || u.getRawUserInfo() != null) {
            throw new EngineException("ENG-7022", Kind.REFUSED, "only an http or https address to a named host is fetched");
        }
        if (!source.hosts().contains(u.getHost().toLowerCase(Locale.ROOT))) {
            throw new EngineException("ENG-7022", Kind.REFUSED, u.getHost() + " is not on the allow-list of the " + source.name() + " source ("
                    + String.join(", ", new java.util.TreeSet<>(source.hosts())) + ")");
        }
        return u;
    }

    private void log(String pack, Source source, URI uri, String status, long bytes) {
        Audit a = audit;
        if (a != null) {
            a.record("pack:" + pack, "web.get", source.name(), "host=" + uri.getHost() + "; status=" + status + "; bytes=" + bytes);
        }
    }

    /** Per source of every pack: GETs, this minute and today left, the pause, the last success and failure (health, Admin, the doctor). */
    public Map<String, Map<String, Object>> describe(String pack) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        Instant now = clock.instant();
        for (Source s : policies.getOrDefault(pack, Map.of()).values()) {
            State st = states.get(pack + "/" + s.name());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("hosts", new java.util.TreeSet<>(s.hosts()));
            if (st != null) {
                synchronized (st) {
                    long minute = st.minute.stream().filter(t -> t.isAfter(now.minusSeconds(60))).count();
                    m.put("gets", st.gets);
                    m.put("leftThisMinute", Math.max(0, s.perMinute() - minute));
                    m.put("leftToday", Math.max(0, s.perDay() - (LocalDate.ofInstant(now, ZoneOffset.UTC).equals(st.day) ? st.today : 0)));
                    if (st.pausedUntil != null && now.isBefore(st.pausedUntil)) {
                        m.put("pausedUntil", st.pausedUntil.toString());
                        m.put("pausedFor", st.why);
                    }
                    if (st.lastOk != null) {
                        m.put("lastSuccess", st.lastOk.toString());
                    }
                    if (st.lastFailure != null) {
                        m.put("lastFailure", st.lastFailure.toString());
                        m.put("lastFailureWhy", st.lastFailureWhy);
                    }
                }
            } else {
                m.put("gets", 0);
                m.put("leftThisMinute", s.perMinute());
                m.put("leftToday", s.perDay());
            }
            out.put(s.name(), m);
        }
        return out;
    }

    /** When the source is paused, until when and why; empty when it is not. */
    public java.util.Optional<String> paused(String pack, String source) {
        State st = states.get(pack + "/" + source);
        if (st == null) {
            return java.util.Optional.empty();
        }
        synchronized (st) {
            return st.pausedUntil != null && clock.instant().isBefore(st.pausedUntil)
                    ? java.util.Optional.of(st.why + ", paused until " + st.pausedUntil.truncatedTo(java.time.temporal.ChronoUnit.MINUTES))
                    : java.util.Optional.empty();
        }
    }

    private static String text(Object o) {
        return o == null ? "" : String.valueOf(o).strip();
    }

    /** The body was over its limit. */
    static final class TooLarge extends IOException {
        TooLarge(String m) {
            super(m);
        }
    }

    /** The JVM's HTTP client (started where every Drishti client is): no redirect followed, no cookie, the given proxy selector, the fixed time limits. */
    static Transport http(ProxySelector proxy) {
        HttpClient.Builder b = com.ash.drishtiplatform.api.pluginkit.DrishtiTools.httpBuilder((com.ash.drishtiplatform.tools.net.ProxySettings) null)
                .connectTimeout(CONNECT).followRedirects(HttpClient.Redirect.NEVER);
        if (proxy != null) {
            b.proxy(proxy);
        }
        HttpClient client = b.build();
        return (uri, accept, maxBytes) -> {
            HttpRequest req = HttpRequest.newBuilder(uri).timeout(REQUEST).header("User-Agent", userAgent()).header("Accept", accept).GET().build();
            HttpResponse<InputStream> r = client.send(req, HttpResponse.BodyHandlers.ofInputStream());
            byte[] body = readWithin(r.body(), maxBytes, REQUEST);
            if (body.length > maxBytes) {
                throw new TooLarge("larger than " + maxBytes + " bytes");
            }
            return new Answer(r.statusCode(), r.headers().firstValue("Content-Type").orElse(""), body,
                    r.headers().firstValue("Location").orElse(null), r.headers().firstValue("Retry-After").orElse(null));
        };
    }

    /**
     * At most {@code maxBytes + 1} bytes of a body, read within {@code limit} of its head: a site that sends the head and then trickles
     * (or stalls) is cut off, the stream closed and a time-out raised, so the fetch thread never waits past the call's time.
     */
    static byte[] readWithin(InputStream in, long maxBytes, Duration limit) throws IOException {
        java.util.concurrent.atomic.AtomicBoolean done = new java.util.concurrent.atomic.AtomicBoolean();
        java.util.concurrent.atomic.AtomicBoolean cut = new java.util.concurrent.atomic.AtomicBoolean();
        java.util.concurrent.CompletableFuture.delayedExecutor(limit.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS).execute(() -> {
            if (done.compareAndSet(false, true)) {
                cut.set(true);
                try {
                    in.close();
                } catch (IOException ignored) {
                    // closing is how the read is stopped; nothing more to do
                }
            }
        });
        try (in) {
            byte[] body = in.readNBytes((int) Math.min(Integer.MAX_VALUE - 1, maxBytes + 1));
            if (!done.compareAndSet(false, true) || cut.get()) {
                throw new java.net.http.HttpTimeoutException("the body did not arrive within " + limit.toSeconds() + " s of the head");
            }
            return body;
        } catch (IOException e) {
            if (cut.get()) {
                throw new java.net.http.HttpTimeoutException("the body did not arrive within " + limit.toSeconds() + " s of the head");
            }
            throw e;
        }
    }
}
