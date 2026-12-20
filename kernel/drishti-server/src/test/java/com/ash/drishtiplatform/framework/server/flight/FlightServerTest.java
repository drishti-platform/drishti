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
package com.ash.drishtiplatform.framework.server.flight;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.compute.arrow.ArrowMemory;
import com.ash.drishtiplatform.framework.flight.FlightRequest;
import com.ash.drishtiplatform.framework.flight.FlightService;
import com.ash.drishtiplatform.framework.identity.ApiTokenStore;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.tools.testkit.TlsFixture;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import org.apache.arrow.flight.CallOption;
import org.apache.arrow.flight.FlightClient;
import org.apache.arrow.flight.FlightDescriptor;
import org.apache.arrow.flight.FlightInfo;
import org.apache.arrow.flight.FlightRuntimeException;
import org.apache.arrow.flight.FlightStream;
import org.apache.arrow.flight.Location;
import org.apache.arrow.memory.BufferAllocator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Arrow Flight in the server (docs/guides/INTEGRATION_GUIDE.md): the engine on, TLS from a throw-away PKI, a person's API token with
 * {@code data:read}. A kind is read as the person (a masked column left out, the audit line {@code data.flight}), a token without the
 * scope and a domain it does not open are refused with their codes, an application acts on behalf of a person, and Admin → Data out lists
 * the read.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.rachana.hot-reload=false",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.security.roles.trades-only.kinds[0]=trade", "drishti.security.roles.swaps-only.kinds[0]=trade",
        "drishti.security.roles.swaps-only.rows.trade=productType = 'IRS'", "drishti.security.redact[0]=dv01",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db",
        "drishti.engines.flight.enabled=true", "drishti.engines.flight.port=0", "drishti.engines.flight.bind=127.0.0.1",
        "drishti.engines.flight.advertise=127.0.0.1"})
@AutoConfigureMockMvc
class FlightServerTest {

    static final TlsFixture TLS = new TlsFixture();

    @DynamicPropertySource
    static void tls(DynamicPropertyRegistry r) {
        r.add("drishti.engines.flight.tls.certificate", () -> TLS.path("server.pem").toString());
        r.add("drishti.engines.flight.tls.private-key", () -> TLS.path("server.key").toString());
    }

    @AfterAll
    static void cleanUp() {
        TLS.delete();
    }

    @Autowired FlightService service;
    @Autowired UserService users;
    @Autowired ApiTokenStore tokens;
    @Autowired AuditLog audit;
    @Autowired DataOutController dataOut;
    @Autowired org.springframework.test.web.servlet.MockMvc mvc;
    @Autowired com.ash.drishtiplatform.framework.server.security.TokenVerifier verifier;

    String token(String user, Set<String> roles, List<String> scopes) {
        if (users.find(user).isEmpty()) {
            users.create("test", user, new UserService.Profile(user, user + "@example.com", "", roles, true), "Passw0rd!Passw0rd!", false);
        }
        return tokens.create(user, "flight test", 1, scopes).secret();
    }

    FlightClient connect(BufferAllocator a) throws Exception {
        try (InputStream ca = Files.newInputStream(TLS.path("ca.pem"))) {
            return FlightClient.builder(a, Location.forGrpcTls("localhost", service.port())).trustedCertificates(ca).build();
        }
    }

    static byte[] kind(String kind, List<String> paths) {
        var o = JsonNodeFactory.instance.objectNode().put("kind", kind);
        var p = o.putArray("paths");
        paths.forEach(p::add);
        return new FlightRequest(FlightRequest.Form.KIND, o, -1, false, -1).toBytes();
    }

    @Test
    void aPersonReadsAKindAsTheirRolesAllowAndTheReadIsAudited() throws Exception {
        assertThat(service.running()).isTrue();
        String t = token("fiona", Set.of("trades-only"), List.of("data:read"));
        try (BufferAllocator a = ArrowMemory.child("flight-server-test", 0); FlightClient c = connect(a)) {
            CallOption auth = c.authenticateBasicToken("fiona", t).orElseThrow();
            FlightInfo info = c.getInfo(FlightDescriptor.command(kind("trade", List.of("tradeId", "productType"))), auth);
            assertThat(info.getEndpoints()).hasSize(1);
            // the real address, never a loopback one, even when the engine file names one (net real IP)
            assertThat(info.getEndpoints().get(0).getLocations().get(0).getUri().getHost()).isNotIn("127.0.0.1", "localhost", "0.0.0.0");
            long rows = 0;
            try (FlightStream s = c.getStream(info.getEndpoints().get(0).getTicket(), auth)) {
                assertThat(s.getSchema().getFields()).extracting(f -> f.getName()).containsExactly("tradeId", "productType");
                while (s.next()) {
                    rows += s.getRoot().getRowCount();
                }
            }
            assertThat(rows).isPositive();
            assertThatThrownBy(() -> c.getInfo(FlightDescriptor.command(kind("counterparty", List.of())), auth))
                    .isInstanceOf(FlightRuntimeException.class).hasMessageContaining("DRS-5602");
        }
        assertThat(audit.recent(50, "fiona")).anySatisfy(e -> assertThat(e.action()).isEqualTo("data.flight"));
        assertThat(audit.recent(50, "trade")).anySatisfy(e -> assertThat(e.action()).isEqualTo("data.flight"));
    }

    @Test
    void aRowRuleHoldsForAReadOverFlight() throws Exception {
        String all = token("otto", Set.of("trades-only"), List.of("data:read"));
        String ruled = token("petra", Set.of("swaps-only"), List.of("data:read"));
        byte[] ask = kind("trade", List.of("tradeId", "productType"));
        try (BufferAllocator a = ArrowMemory.child("flight-server-test", 0); FlightClient c = connect(a)) {
            assertThat(read(c, c.authenticateBasicToken("otto", all).orElseThrow(), ask).get("productType")).as("the control").contains("IRS", "FXSWAP");
            CallOption petra = c.authenticateBasicToken("petra", ruled).orElseThrow();
            assertThat(read(c, petra, ask).get("productType")).isNotEmpty().containsOnly("IRS");
            // a rule on a field the request does not name holds too
            assertThat(read(c, petra, kind("trade", List.of("tradeId"))).get("tradeId")).contains("IRS-48213").doesNotContain("FXS-20931");
        }
    }

    @Test
    void aTokenWithoutDataReadIsRefusedAtTheHandshake() throws Exception {
        String t = token("gina", Set.of("trades-only"), List.of());
        try (BufferAllocator a = ArrowMemory.child("flight-server-test", 0); FlightClient c = connect(a)) {
            assertThatThrownBy(() -> c.authenticateBasicToken("gina", t)).isInstanceOf(FlightRuntimeException.class)
                    .hasMessageContaining("DRS-5602");
        }
    }

    @Test
    void aDomainScopeOpensItsDomainOnly() throws Exception {
        String t = token("hana", Set.of("admin"), List.of("data:read:nothing-here"));
        try (BufferAllocator a = ArrowMemory.child("flight-server-test", 0); FlightClient c = connect(a)) {
            CallOption auth = c.authenticateBasicToken("hana", t).orElseThrow();
            assertThatThrownBy(() -> c.getInfo(FlightDescriptor.command(kind("trade", List.of("tradeId"))), auth))
                    .isInstanceOf(FlightRuntimeException.class).hasMessageContaining("DRS-5602").hasMessageContaining("data:read:");
        }
    }

    @Test
    void adminDataOutListsTheServiceAndItsNodes() {
        var d = dataOut.describe(new com.ash.drishtiplatform.api.kernel.security.Principal("root", List.of("admin")));
        assertThat(d).containsKeys("service", "nodes", "live", "recent", "limits", "tokens");
        assertThat(((java.util.Map<?, ?>) d.get("service")).get("running")).isEqualTo(true);
    }

    @Test
    void adminStopsALiveReadAndAnUnknownOrUnauthorisedStopIsRefused() throws Exception {
        String admin = "Bearer " + verifier.mint("root", List.of("admin"), 300);
        String trader = "Bearer " + verifier.mint("tia", List.of("trader"), 300);
        // a read under way: begun through the activity log as the Flight service does (the method is package-private in the engine)
        var begin = com.ash.drishtiplatform.framework.flight.FlightActivity.class.getDeclaredMethod("begin", com.ash.drishtiplatform.framework.flight.FlightBackend.Caller.class,
                FlightRequest.class, int.class);
        begin.setAccessible(true);
        var caller = new com.ash.drishtiplatform.framework.flight.FlightBackend.Caller("fiona", null, "tok", Set.of("trades-only"), Set.of("data:read"));
        var live = (com.ash.drishtiplatform.framework.flight.FlightActivity.Live) begin.invoke(service.activity(), caller,
                new FlightRequest(FlightRequest.Form.KIND, JsonNodeFactory.instance.objectNode().put("kind", "trade"), -1, false, -1), 0);
        String path = "/api/v1/admin/data-out/streams/" + live.id() + "/stop";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path).header("Authorization", trader))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        assertThat(live.stopped()).isFalse();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path).header("Authorization", admin))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.stopped").value(live.id()));
        assertThat(live.stopped()).isTrue();
        assertThat(live.stoppedBy()).isEqualTo("root");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/admin/data-out/streams/no-such-read/stop")
                .header("Authorization", admin)).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isNotFound());
    }

    // ---- i12 P1: the source contract's request fields (on, columns, ids, vectors, known_at) and hand-over tickets ----------------------

    static byte[] request(com.fasterxml.jackson.databind.node.ObjectNode o) {
        return new FlightRequest(FlightRequest.Form.KIND, o, -1, false, -1).toBytes();
    }

    /** The rows of a request as {@code column -> values}, read as the token's person. */
    java.util.Map<String, List<String>> read(FlightClient c, CallOption auth, byte[] command) throws Exception {
        FlightInfo info = c.getInfo(FlightDescriptor.command(command), auth);
        java.util.Map<String, List<String>> out = new java.util.LinkedHashMap<>();
        try (FlightStream s = c.getStream(info.getEndpoints().get(0).getTicket(), auth)) {
            s.getSchema().getFields().forEach(f -> out.put(f.getName(), new java.util.ArrayList<>()));
            while (s.next()) {
                var root = s.getRoot();
                for (int i = 0; i < root.getRowCount(); i++) {
                    for (var f : root.getSchema().getFields()) {
                        out.get(f.getName()).add(String.valueOf(root.getVector(f.getName()).getObject(i)));
                    }
                }
            }
        }
        return out;
    }

    @Test
    void kindFormProjectsColumnsAndTheOldRequestShapeIsUnchanged() throws Exception {
        String t = token("ivan", Set.of("trades-only"), List.of("data:read"));
        try (BufferAllocator a = ArrowMemory.child("flight-server-test", 0); FlightClient c = connect(a)) {
            CallOption auth = c.authenticateBasicToken("ivan", t).orElseThrow();
            var viaPaths = read(c, auth, kind("trade", List.of("tradeId", "productType")));
            var o = JsonNodeFactory.instance.objectNode().put("kind", "trade");
            o.putArray("columns").add("tradeId").add("productType");
            assertThat(read(c, auth, request(o))).isEqualTo(viaPaths);
            assertThat(viaPaths.keySet()).containsExactly("tradeId", "productType");
        }
    }

    @Test
    void kindFormRefusesIdsWithoutAKeyAndAnOnDateIsReadLikeADate() throws Exception {
        String t = token("jade", Set.of("trades-only"), List.of("data:read"));
        try (BufferAllocator a = ArrowMemory.child("flight-server-test", 0); FlightClient c = connect(a)) {
            CallOption auth = c.authenticateBasicToken("jade", t).orElseThrow();
            // trade has a composite key: ids are refused in words, never silently ignored
            var o = JsonNodeFactory.instance.objectNode().put("kind", "trade");
            o.putArray("columns").add("productType");
            o.putArray("ids").add("T1");
            assertThat(refusal(c, auth, request(o))).contains("no single key column");
            // the same words for a date that is no date, whether it comes as date or as on
            var viaOn = JsonNodeFactory.instance.objectNode().put("kind", "trade").put("on", "no-such-day");
            var viaDate = JsonNodeFactory.instance.objectNode().put("kind", "trade").put("date", "no-such-day");
            String on = refusal(c, auth, request(viaOn));
            assertThat(on).isEqualTo(refusal(c, auth, request(viaDate)));
        }
    }

    String refusal(FlightClient c, CallOption auth, byte[] command) {
        try {
            c.getInfo(FlightDescriptor.command(command), auth);
        } catch (FlightRuntimeException e) {
            return e.getMessage();
        }
        throw new AssertionError("the request was not refused");
    }

    @Test
    void kindFormMaskedColumnIsMaskedAndAMaskedVectorIsRefusedByName() throws Exception {
        String t = token("kara", Set.of("trades-only"), List.of("data:read"));
        try (BufferAllocator a = ArrowMemory.child("flight-server-test", 0); FlightClient c = connect(a)) {
            CallOption auth = c.authenticateBasicToken("kara", t).orElseThrow();
            var named = JsonNodeFactory.instance.objectNode().put("kind", "trade");
            named.putArray("columns").add("tradeId").add("dv01");
            assertThat(read(c, auth, request(named)).keySet()).doesNotContain("dv01");
            var vec = JsonNodeFactory.instance.objectNode().put("kind", "trade").put("vectors", "dv01");
            assertThat(refusal(c, auth, request(vec))).contains("dv01").contains("masked");
            var late = JsonNodeFactory.instance.objectNode().put("kind", "trade").put("known_at", "2026-01-01T00:00:00Z");
            // the test store is not dated: it holds only current rows, so a read as known at an instant gives them (the source contract);
            // a dated store without time travel is refused in words (SourceRouterHistoryTest), one with it answers as of the instant
            assertThat(read(c, auth, request(late))).isEqualTo(read(c, auth, request(JsonNodeFactory.instance.objectNode().put("kind", "trade"))));
            var bad = JsonNodeFactory.instance.objectNode().put("kind", "trade").put("known_at", "yesterday");
            assertThat(refusal(c, auth, request(bad))).contains("known_at").contains("not an instant");
        }
    }

    @Test
    void aHandoverTicketIsServedAsItsCallerOnceOnly() throws Exception {
        String mine = token("lena", Set.of("trades-only"), List.of("data:read"));
        String other = token("milo", Set.of("trades-only"), List.of("data:read"));
        var q = JsonNodeFactory.instance.objectNode().put("kind", "trade");
        q.putArray("columns").add("tradeId");
        var book = com.ash.drishtiplatform.api.HandoverTickets.shared();
        try (BufferAllocator a = ArrowMemory.child("flight-server-test", 0); FlightClient c = connect(a)) {
            CallOption lena = c.authenticateBasicToken("lena", mine).orElseThrow();
            CallOption milo = c.authenticateBasicToken("milo", other).orElseThrow();
            String ticket = book.issue("lena", q.toString(), null);
            var byTicket = JsonNodeFactory.instance.objectNode().put("ticket", ticket);
            assertThat(refusal(c, milo, request(byTicket))).contains("someone else");
            assertThat(read(c, lena, request(byTicket)).keySet()).containsExactly("tradeId");
            assertThat(refusal(c, lena, request(byTicket))).contains("already used");
        }
    }

    @Test
    void redeemingAMappedTicketThroughFlightEndsWithItsOwnCodeAndReleasesTheHold() throws Exception {
        String mine = token("lena", Set.of("trades-only"), List.of("data:read"));
        var q = JsonNodeFactory.instance.objectNode().put("kind", "mapped:trade");
        var book = com.ash.drishtiplatform.api.HandoverTickets.shared();
        try (BufferAllocator a = ArrowMemory.child("flight-server-test", 0); FlightClient c = connect(a)) {
            CallOption lena = c.authenticateBasicToken("lena", mine).orElseThrow();
            java.util.concurrent.atomic.AtomicInteger released = new java.util.concurrent.atomic.AtomicInteger();
            String ticket = book.issue("lena", q.toString(), released::incrementAndGet);
            var byTicket = JsonNodeFactory.instance.objectNode().put("ticket", ticket);
            String words = refusal(c, lena, request(byTicket));
            assertThat(words).contains("DRS-5611").doesNotContain("DRS-5603");
            assertThat(released.get()).as("the host's hold was released").isEqualTo(1);
        }
    }

    @Test
    void kindFormSendsVectorsAsFixedSizeList() {
        var rows = List.<java.util.Map<String, Object>>of(java.util.Map.of("id", "a", "pnl", List.of(1.0, 2.0, 3.0)),
                java.util.Map.of("id", "b", "pnl", new double[] {4.0, 5.0, 6.0}), java.util.Map.of("id", "c", "pnl", List.of(1.0)));
        var table = PushedBatches.table(List.of("id", "pnl"), List.of(com.ash.drishtiplatform.framework.compute.arrow.ArrowTable.Type.UTF8,
                com.ash.drishtiplatform.framework.compute.arrow.ArrowTable.Type.FLOAT64_VECTOR), java.util.Map.of("pnl", 3), rows);
        var schema = com.ash.drishtiplatform.framework.compute.arrow.ArrowIpc.schema(table);
        assertThat(schema.findField("pnl").getType()).isEqualTo(new org.apache.arrow.vector.types.pojo.ArrowType.FixedSizeList(3));
        assertThat(table.rows()).isEqualTo(3);
    }
}
