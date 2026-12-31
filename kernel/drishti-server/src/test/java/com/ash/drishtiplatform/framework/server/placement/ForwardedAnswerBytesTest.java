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
package com.ash.drishtiplatform.framework.server.placement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.module.runtime.placement.ModuleParts;
import com.ash.drishtiplatform.framework.module.runtime.placement.PartClass;
import com.ash.drishtiplatform.framework.net.member.Member;
import com.ash.drishtiplatform.framework.net.member.MemberState;
import com.ash.drishtiplatform.framework.net.member.MemberTable;
import com.ash.drishtiplatform.framework.net.transport.PeerHttp;
import com.ash.drishtiplatform.framework.server.analytics.host.runs.RunId;
import com.ash.drishtiplatform.framework.server.analytics.host.runs.RunService;
import com.ash.drishtiplatform.framework.server.analytics.items.runs.RunForwardFilter;
import com.ash.drishtiplatform.framework.server.data.ArrowIpcWriter;
import com.ash.drishtiplatform.framework.server.net.ForwardLog;
import com.ash.drishtiplatform.framework.server.net.NetService;
import com.ash.drishtiplatform.framework.server.net.PeerCalls;
import com.ash.drishtiplatform.framework.server.net.RunCluster;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Forwarded answers are byte-safe (data-transport design 3.2, 7): a forwarded answer is passed back byte for byte, with its content type and content encoding. An
 * Arrow stream (binary, starting with the 0xFFFFFFFF continuation marker) answered by the placed node and forwarded by the guard
 * ({@link PlacementGuardFilter}) or by a run's forwarding ({@link RunForwardFilter}) equals the direct answer; and the peer is asked with the
 * caller's own {@code Accept}, so a caller that asked for Arrow gets Arrow and never a JSON answer relabelled. The two-node proof over real
 * HTTP is in {@link PlacementClusterTest}.
 */
@Tag("kernel")
class ForwardedAnswerBytesTest {

    static final String ARROW = ArrowIpcWriter.ARROW;
    static final Principal READER = new Principal("reader", List.of("risk"));

    /** A real Arrow stream with bytes that are not UTF-8 (the continuation marker, little-endian lengths, doubles). */
    static byte[] arrowAnswer() {
        return ArrowIpcWriter.write(List.of(
                new ArrowIpcWriter.Column("desk", ArrowIpcWriter.Kind.TEXT, new Object[] {"FX", "RATES", null}),
                new ArrowIpcWriter.Column("pnl", ArrowIpcWriter.Kind.FLOAT64, new Object[] {-1.0e9, Double.MIN_VALUE, 255.5})), 3);
    }

    /** A member of a running cluster whose peer {@code node-b} answers every data call with {@code answer}; the headers sent are kept. */
    static NetService net(PeerHttp.Answer answer, AtomicReference<Map<String, String>> sent) throws Exception {
        NetService n = mock(NetService.class, RETURNS_DEEP_STUBS);
        NetService.Node node = mock(NetService.Node.class, RETURNS_DEEP_STUBS);
        Member b = mock(Member.class);
        when(b.url()).thenReturn("http://node-b.test:1");
        when(b.nodeId()).thenReturn("node-b");
        when(b.state()).thenReturn(MemberState.ALIVE);
        MemberTable.Known kb = new MemberTable.Known(b, 0, 0, 0, 0);
        when(n.running()).thenReturn(true);
        when(n.nodeId()).thenReturn("node-a");
        when(n.node()).thenReturn(Optional.of(node));
        when(node.table().known("node-b")).thenReturn(Optional.of(kb));
        when(node.table().others()).thenReturn(List.of(kb));
        when(node.table().alive()).thenReturn(List.of(b));
        PeerHttp http = mock(PeerHttp.class);
        when(http.send(eq("http://node-b.test:1"), any(), any(), anyMap(), any(), any())).thenAnswer(i -> {
            sent.set(i.getArgument(3));
            return answer;
        });
        when(n.http()).thenReturn(http);
        return n;
    }

    static PeerHttp.Answer peerAnswer(byte[] body, String type, String encoding) {
        Map<String, List<String>> h = new java.util.LinkedHashMap<>();
        h.put("content-type", List.of(type));
        if (encoding != null) {
            h.put("content-encoding", List.of(encoding));
        }
        h.put("x-drishti-trace", List.of("from-b"));
        h.put("vary", List.of("Accept"));
        h.put("cache-control", List.of("no-store"));
        h.put("content-disposition", List.of("attachment; filename=\"t.arrow\""));
        h.put("retry-after", List.of("5"));
        h.put("transfer-encoding", List.of("chunked"));
        h.put("x-drishti-net-node", List.of("node-b"));
        return new PeerHttp.Answer(200, h, body);
    }

    static MockHttpServletRequest arrowRequest(String path) {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", path);
        req.setServletPath(path);
        req.addHeader("Accept", ARROW);
        req.setAttribute(Principal.ATTRIBUTE, READER);
        return req;
    }

    @Test
    void theGuardPassesAnArrowAnswerBackByteForByteWithItsContentType() throws Exception {
        byte[] direct = arrowAnswer();
        assertThat(direct[0]).as("the continuation marker: not text").isEqualTo((byte) 0xFF);
        AtomicReference<Map<String, String>> sent = new AtomicReference<>();
        PeerCalls peers = new PeerCalls(() -> {
            try {
                return net(peerAnswer(direct, ARROW, null), sent);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        PlacementService placement = mock(PlacementService.class);
        ModuleParts sample = ModuleParts.of("sample", "1.0.0", "sample", List.of(new ModuleParts.Part("api", PartClass.LIGHT, 0, List.of()),
                new ModuleParts.Part("compute", PartClass.HEAVY, 1024, List.of("compute"))));
        when(placement.byPrefix("sample")).thenReturn(Optional.of(sample));
        when(placement.route(eq("sample"), any())).thenReturn(new PlacementService.Route(false, "node-b", "placed on node-b"));
        when(placement.self()).thenReturn("node-a");

        MockHttpServletResponse res = new MockHttpServletResponse();
        new PlacementGuardFilter(placement, peers).doFilter(arrowRequest("/api/v1/sample/compute/1"), res, new MockFilterChain());

        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getContentAsByteArray()).as("forwarded bytes equal the direct answer").isEqualTo(direct);
        assertThat(res.getContentType()).isEqualTo(ARROW);
        assertThat(res.getHeader(PlacementGuardFilter.HEADER)).isEqualTo("node-b");
        assertThat(sent.get()).as("the peer is asked as the caller asked").containsEntry("Accept", ARROW);
        // one header copier: the answer's headers pass, the connection's do not
        assertThat(res.getHeader("Vary")).isEqualTo("Accept");
        assertThat(res.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(res.getHeader("Content-Disposition")).contains("t.arrow");
        assertThat(res.getHeader("Retry-After")).isEqualTo("5");
        assertThat(res.getHeader("X-Drishti-Trace")).isEqualTo("from-b");
        assertThat(res.getHeader("Transfer-Encoding")).isNull();
        assertThat(res.getHeader("X-Drishti-Net-Node")).isNull();
        assertThat(res.getContentLength()).isEqualTo(direct.length);
    }

    @Test
    void theGuardKeepsAnEncodedAnswerEncoded() throws Exception {
        byte[] gz = gzip(arrowAnswer());
        AtomicReference<Map<String, String>> sent = new AtomicReference<>();
        NetService n = net(peerAnswer(gz, ARROW, "gzip"), sent);
        PlacementService placement = mock(PlacementService.class);
        when(placement.byPrefix("sample")).thenReturn(Optional.of(ModuleParts.of("sample", "1.0.0", "sample",
                List.of(new ModuleParts.Part("compute", PartClass.HEAVY, 1024, List.of("compute"))))));
        when(placement.route(eq("sample"), any())).thenReturn(new PlacementService.Route(false, "node-b", "placed on node-b"));
        MockHttpServletResponse res = new MockHttpServletResponse();
        new PlacementGuardFilter(placement, new PeerCalls(() -> n)).doFilter(arrowRequest("/api/v1/sample/compute/2"), res, new MockFilterChain());
        assertThat(res.getContentAsByteArray()).isEqualTo(gz);
        assertThat(res.getHeader("Content-Encoding")).isEqualTo("gzip");
        assertThat(res.getContentType()).isEqualTo(ARROW);
    }

    @Test
    void aRunsForwardingPassesAnArrowAnswerBackByteForByteAskedWithTheCallersAccept() throws Exception {
        byte[] direct = arrowAnswer();
        AtomicReference<Map<String, String>> sent = new AtomicReference<>();
        NetService n = net(peerAnswer(direct, ARROW, null), sent);
        String id = RunId.next("node-b", Instant.parse("2026-12-29T12:00:00Z"), new Random(7));
        RunService runs = mock(RunService.class);
        when(runs.get(id)).thenReturn(Optional.empty());
        RunForwardFilter f = new RunForwardFilter(new RunCluster(n), runs, new ForwardLog(new SimpleMeterRegistry()));

        MockHttpServletResponse res = new MockHttpServletResponse();
        f.doFilter(arrowRequest("/api/v1/bi/runs/" + id + "/result"), res, new MockFilterChain());

        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getContentAsByteArray()).isEqualTo(direct);
        assertThat(res.getContentType()).isEqualTo(ARROW);
        assertThat(sent.get()).containsEntry("Accept", ARROW);
    }

    @Test
    void aPeerCallKeepsTheAnswersBytesAndTheirKind() {
        byte[] direct = arrowAnswer();
        PeerCalls.Answer a = PeerCalls.Answer.of("node-b", peerAnswer(direct, ARROW, "gzip"));
        assertThat(a.bytes()).isEqualTo(direct);
        assertThat(a.contentType()).isEqualTo(ARROW);
        assertThat(a.contentEncoding()).isEqualTo("gzip");
        PeerCalls.Answer text = new PeerCalls.Answer("node-c", 0, "no answer: refused");
        assertThat(text.body()).isEqualTo("no answer: refused");
        assertThat(text.toMap()).containsEntry("answer", "no answer: refused").containsEntry("status", 0);
    }

    static byte[] gzip(byte[] in) throws java.io.IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        try (java.util.zip.GZIPOutputStream z = new java.util.zip.GZIPOutputStream(out)) {
            z.write(in);
        }
        return out.toByteArray();
    }
}
