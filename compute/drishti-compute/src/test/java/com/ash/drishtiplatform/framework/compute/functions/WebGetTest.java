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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * host/web-get@1 on a loopback server, through the real HTTP client: the caller, the allow-list, a redirect, the size, the time, the limits,
 * the pause after a 429 or 403, offline mode and the audit line. A guard proxy selector refuses any address that is not this machine's
 * loopback, so the test never touches the network.
 */
class WebGetTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** The no-network guard: the client asks it for every URI; anything but loopback fails the test. */
    static final ProxySelector LOOPBACK_ONLY = new ProxySelector() {
        @Override
        public List<Proxy> select(URI uri) {
            String h = uri.getHost();
            if (!"127.0.0.1".equals(h) && !"localhost".equals(h)) {
                throw new AssertionError("a test asked for " + uri + ": tests never use the network");
            }
            return List.of(Proxy.NO_PROXY);
        }

        @Override
        public void connectFailed(URI uri, SocketAddress sa, IOException ioe) {
        }
    };

    static final class MovingClock extends Clock {
        Instant now = Instant.parse("2026-12-30T15:00:00Z");

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private HttpServer server;
    private String base;
    private final AtomicInteger hits = new AtomicInteger();
    private final MovingClock clock = new MovingClock();
    private final AtomicBoolean offline = new AtomicBoolean();
    private final List<String> audit = new ArrayList<>();
    private WebGet web;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            hits.incrementAndGet();
            String path = ex.getRequestURI().getPath();
            byte[] body = ("{\"path\":\"" + path + "\",\"ua\":\"" + ex.getRequestHeaders().getFirst("User-Agent") + "\"}").getBytes(StandardCharsets.UTF_8);
            int status = 200;
            switch (path) {
                case "/limited" -> {
                    status = 429;
                    ex.getResponseHeaders().add("Retry-After", "120");
                }
                case "/forbidden" -> status = 403;
                case "/busy" -> status = 503;
                case "/big" -> body = new byte[5000];
                case "/away" -> {
                    status = 302;
                    ex.getResponseHeaders().add("Location", "http://elsewhere.example/x");
                }
                case "/hop" -> {
                    status = 302;
                    ex.getResponseHeaders().add("Location", "/ok");
                }
                case "/slow" -> {
                    try {
                        Thread.sleep(WebGet.REQUEST.toMillis() + 1500);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                default -> {
                }
            }
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
            if (body.length > 0) {
                ex.getResponseBody().write(body);
            }
            ex.close();
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
        web = new WebGet(offline::get, WebGet.http(LOOPBACK_ONLY), clock);
        web.audit((who, action, subject, detail) -> audit.add(who + " " + action + " " + subject + " " + detail));
        web.register("news-and-markets", List.of(new WebGet.Source("quotes", java.util.Set.of("127.0.0.1"), 3, 5, 1000)));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private Map<String, Object> get(String path) throws Exception {
        return get("pack:news-and-markets", path, "quotes");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> get(String who, String path, String source) throws Exception {
        var r = web.call(new FunctionCall(WebGet.REF, Map.of(), Map.of("url", base + path, "source", source, "accept", "application/json", "max_bytes", 100_000L),
                new ComputeRequest.Viewer(who, List.of(), ""), null));
        return JSON.readValue((String) r.value(), Map.class);
    }

    private static String body(Map<String, Object> a) {
        return new String(Base64.getDecoder().decode((String) a.get("body")), StandardCharsets.UTF_8);
    }

    @Test
    void aPacksCodeGetsTheStatusTypeAndBodyWithAnHonestUserAgent() throws Exception {
        Map<String, Object> a = get("/ok?q=1");
        assertThat(a.get("status")).isEqualTo(200);
        assertThat(a.get("type")).isEqualTo("application/json");
        assertThat(body(a)).contains("\"path\":\"/ok\"").contains("Drishti lookup");
        assertThat(audit).singleElement().asString().contains("pack:news-and-markets web.get quotes host=127.0.0.1; status=200")
                .doesNotContain("q=1").doesNotContain("path");                // never the query or the body
    }

    @Test
    void aPersonNeverCallsItAndAnUnknownSourceOrHostIsRefused() {
        assertThatThrownBy(() -> get("alice", "/ok", "quotes")).isInstanceOf(EngineException.class).hasMessageContaining("never a person");
        assertThatThrownBy(() -> get("pack:other", "/ok", "quotes")).hasMessageContaining("has no source 'quotes'");
        web.register("news-and-markets", List.of(new WebGet.Source("quotes", java.util.Set.of("query1.finance.yahoo.com"), 3, 5, 1000)));
        assertThatThrownBy(() -> get("/ok")).hasMessageContaining("127.0.0.1 is not on the allow-list of the quotes source");
        assertThat(hits.get()).isZero();
        web.withdraw("news-and-markets");
        assertThatThrownBy(() -> get("/ok")).hasMessageContaining("has no source");
    }

    @Test
    void onlyHttpToANamedHostWithoutAUserPart() {
        WebGet.Source s = new WebGet.Source("quotes", java.util.Set.of("127.0.0.1"), 3, 5, 1000);
        assertThatThrownBy(() -> WebGet.address("file:///etc/passwd", s)).hasMessageContaining("only an http or https");
        assertThatThrownBy(() -> WebGet.address("http://me:pw@127.0.0.1/x", s)).hasMessageContaining("only an http or https");
    }

    @Test
    void aRedirectIsFollowedOnlyOnTheAllowList() throws Exception {
        assertThat(body(get("/hop"))).contains("\"path\":\"/ok\"");
        assertThatThrownBy(() -> get("/away")).hasMessageContaining("redirected to elsewhere.example, which is not on the allow-list");
    }

    @Test
    void theAnswerIsAtMostItsSize() {
        assertThatThrownBy(() -> get("/big")).isInstanceOf(EngineException.class).hasMessageContaining("larger than 1000 bytes");
    }

    @Test
    void aSlowSiteIsRefusedAfterTheRequestTime() {
        long t0 = System.nanoTime();
        assertThatThrownBy(() -> get("/slow")).isInstanceOf(EngineException.class).hasMessageContaining("did not answer within 4 s");
        assertThat(Duration.ofNanos(System.nanoTime() - t0)).isLessThan(WebGet.REQUEST.plusSeconds(1));
    }

    @Test
    void theLimitsPerMinuteAndPerDayHold() throws Exception {
        get("/ok");
        get("/ok");
        get("/ok");
        assertThatThrownBy(() -> get("/ok")).hasMessageContaining("3 a minute");
        clock.now = clock.now.plusSeconds(61);
        get("/ok");
        get("/ok");
        assertThatThrownBy(() -> get("/ok")).hasMessageContaining("5 a day");
        clock.now = clock.now.plus(Duration.ofDays(1));
        assertThat(get("/ok").get("status")).isEqualTo(200);
    }

    @Test
    void a429PausesTheSourceForItsRetryAfterAndNobodyRetriesIntoIt() throws Exception {
        assertThat(get("/limited").get("status")).isEqualTo(429);
        int before = hits.get();
        assertThatThrownBy(() -> get("/ok")).hasMessageContaining("paused until").hasMessageContaining("Retry-After 120");
        assertThat(hits.get()).isEqualTo(before);
        assertThat(web.paused("news-and-markets", "quotes")).isPresent();
        assertThat(web.describe("news-and-markets").get("quotes")).containsKey("pausedUntil");
        clock.now = clock.now.plusSeconds(121);
        assertThat(get("/ok").get("status")).isEqualTo(200);
        assertThat(web.paused("news-and-markets", "quotes")).isEmpty();
    }

    @Test
    void a403WithoutRetryAfterPauses15MinutesThenDoublingToTwoHours() throws Exception {
        web.register("news-and-markets", List.of(new WebGet.Source("quotes", java.util.Set.of("127.0.0.1"), 100, 100, 1000)));
        Instant t = clock.now;
        get("/forbidden");
        assertThat(web.describe("news-and-markets").get("quotes").get("pausedUntil")).isEqualTo(t.plus(Duration.ofMinutes(15)).toString());
        clock.now = clock.now.plus(Duration.ofMinutes(16));
        get("/forbidden");
        assertThat(web.describe("news-and-markets").get("quotes").get("pausedUntil")).isEqualTo(clock.now.plus(Duration.ofMinutes(30)).toString());
        for (int i = 0; i < 4; i++) {
            clock.now = clock.now.plus(Duration.ofHours(3));
            get("/forbidden");
        }
        assertThat(web.describe("news-and-markets").get("quotes").get("pausedUntil")).isEqualTo(clock.now.plus(Duration.ofHours(2)).toString());
    }

    @Test
    void a5xxIsAnAnswerAndPausesNothing() throws Exception {
        assertThat(get("/busy").get("status")).isEqualTo(503);
        assertThat(web.paused("news-and-markets", "quotes")).isEmpty();
    }

    @Test
    void offlineModeRefusesEverythingAndListsTheFunctionOff() {
        offline.set(true);
        assertThat(web.list()).singleElement().satisfies(f -> {
            assertThat(f.state()).isEqualTo(FunctionInfo.State.OFF);
            assertThat(f.reason()).contains("offline");
        });
        assertThatThrownBy(() -> get("/ok")).hasMessageContaining("runs offline");
        assertThat(hits.get()).isZero();
    }

    @Test
    void theGuardRefusesAnOutsideAddress() {
        assertThatThrownBy(() -> LOOPBACK_ONLY.select(URI.create("https://query1.finance.yahoo.com/"))).isInstanceOf(AssertionError.class);
    }
}
