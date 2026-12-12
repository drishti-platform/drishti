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

import com.ash.drishtiplatform.api.analytics.preview.Viewer;
import com.ash.drishtiplatform.api.kernel.data.TableScope;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.engines.analytics.sql.TabularSource;
import com.ash.drishtiplatform.framework.common.sources.SourceRoots;
import com.ash.drishtiplatform.framework.flight.FlightBackend;
import com.ash.drishtiplatform.framework.flight.FlightRequest;
import com.ash.drishtiplatform.framework.identity.ApiTokenStore;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.identity.content.ContentStore;
import com.ash.drishtiplatform.framework.server.pivot.PivotController;
import com.ash.drishtiplatform.framework.server.pivot.TableSources;
import com.ash.drishtiplatform.framework.server.sources.ColumnarLayer;
import com.ash.drishtiplatform.framework.server.sources.DeclaredTables;
import com.ash.drishtiplatform.framework.server.tables.TablesService;
import com.ash.drishtiplatform.tools.testkit.TlsFixture;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.arrow.memory.BufferAllocator;
import org.apache.arrow.vector.VectorSchemaRoot;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Declared tables read in place (k4) through the server's one query path and Arrow Flight, for two people: alice's {@code personal:sales} (a CSV, read
 * through its Parquet layer) and bob's {@code personal:sales} (a Parquet file with other figures) share an id and nothing else; carol has none. The
 * pivot's catalogue, its open, a pivot query and a Flight read of the same pivot view each answer every person with their own table only; the
 * version every cache keys on leads with the reader's scope. A hand-written {@code from: {lake: files, table: ...}} in a shared table file is never
 * read by the columnar branch: only a declared entry is.
 *
 * <p>The people are administrators here: a role cannot be given {@code sources:declare:<root>} yet (the role catalogue keeps only its fixed list of
 * module permissions), so only an administrator holds a root's permission today.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.rachana.hot-reload=false",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.security.roles.declarer.kinds[0]=trade", "drishti.security.roles.declarer.admin=true",
        "drishti.security.roles.declarer.bi[0]=bi",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db",
        "drishti.engines.flight.enabled=true", "drishti.engines.flight.port=0", "drishti.engines.flight.bind=127.0.0.1",
        "drishti.engines.flight.advertise=127.0.0.1"})
class DeclaredTablesQueryFlightTest {

    static final TlsFixture TLS = new TlsFixture();
    static final Path BASE;
    static final Path LAKES;
    static final Path DATA;

    static {
        try {
            BASE = Files.createTempDirectory("drishti-k4-test");
            LAKES = Files.createDirectories(BASE.resolve("lakes"));
            DATA = Files.createDirectories(BASE.resolve("data"));
            Files.writeString(LAKES.resolve("files.yaml"), "lake: files\nmanaged: false\nroot: " + DATA + "\n");
            Files.writeString(DATA.resolve("alice.csv"), "desk,qty\nA,1\nB,2\nA,3\n");
            try (var c = java.sql.DriverManager.getConnection("jdbc:duckdb:"); var s = c.createStatement()) {
                s.execute("COPY (SELECT * FROM (VALUES ('A', 100), ('C', 7)) t(desk, qty)) TO '" + DATA.resolve("bob.parquet") + "' (FORMAT PARQUET)");
            }
            Path tables = Files.createDirectories(BASE.resolve("tables/trading"));
            Files.writeString(tables.resolve("sneaky.table.yaml"), """
                    rachana: 3
                    table: trading.sneaky
                    from: { lake: files, table: alice.csv }
                    columns:
                      desk: { path: $.desk, type: string }
                    """);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("drishti.engines.flight.tls.certificate", () -> TLS.path("server.pem").toString());
        r.add("drishti.engines.flight.tls.private-key", () -> TLS.path("server.key").toString());
        r.add("drishti.tables.root", () -> BASE.resolve("tables").toString());
    }

    @AfterAll
    static void clean() throws Exception {
        TLS.delete();
        try (var walk = Files.walk(BASE)) {
            for (Path f : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(f);
            }
        }
    }

    /** The declared-entry store and its columnar layer over this test's source root. */
    @TestConfiguration
    static class Roots {
        @Bean
        @Primary
        DeclaredTables k4DeclaredTables(ContentStore content) {
            return new DeclaredTables(content, () -> SourceRoots.read(LAKES, k -> null), Clock.systemUTC(), 0, 0);
        }

        @Bean
        @Primary
        ColumnarLayer k4ColumnarLayer(DeclaredTables k4DeclaredTables) {
            return new ColumnarLayer(k4DeclaredTables, () -> SourceRoots.read(LAKES, k -> null), BASE.resolve("cache"), 0);
        }
    }

    @Autowired DeclaredTables declared;
    @Autowired com.ash.drishtiplatform.framework.server.sources.DeclaredTablesController declaredEndpoints;
    @Autowired TablesService tables;
    @Autowired TableSources pivotTables;
    @Autowired PivotController pivot;
    @Autowired ServerFlightBackend flight;
    @Autowired com.ash.drishtiplatform.framework.server.sources.ColumnarLayer layer;
    @Autowired UserService users;
    @Autowired ApiTokenStore tokens;

    static final SourceRoots.Access MAY = SourceRoots.access(false, "sources:declare:files"::equals);

    static Principal person(String user) {
        return new Principal(user, List.of("declarer"));
    }

    void declareBoth() {
        if (declared.list("alice", TableScope.personal("alice")).isEmpty()) {
            declared.declare(MAY, "alice", TableScope.personal("alice"), "sales", "files", "alice.csv", Map.of(), "alice's", false);
            declared.declare(MAY, "bob", TableScope.personal("bob"), "sales", "files", "bob.parquet", Map.of(), "bob's", false);
        }
    }

    String token(String user) {
        if (users.find(user).isEmpty()) {
            users.create("test", user, new UserService.Profile(user, user + "@example.com", "", Set.of("declarer"), true), "Passw0rd!Passw0rd!", false);
        }
        return tokens.create(user, "k4 test", 1, List.of("data:read")).secret();
    }

    static Map<String, Object> view() {
        return Map.of("source", "table:personal:sales", "rows", List.of("desk"), "values", List.of(Map.of("measure", "sum(qty)", "as", "S")));
    }

    @SuppressWarnings("unchecked")
    static Map<String, Double> sums(Map<String, Object> answer) {
        Map<String, Double> out = new java.util.TreeMap<>();
        ((Map<String, Map<String, Object>>) answer.get("cells")).forEach((k, cell) -> {
            if (k.startsWith("desk=") && k.endsWith("|*")) {
                out.put(k.substring(5, k.length() - 2), ((Number) ((Map<String, Object>) cell.get("values")).get("S")).doubleValue());
            }
        });
        return out;
    }

    /** The u2 endpoints end to end: a CSV declared through the controller is queried through the pivot, as its owner only. */
    @Test
    @SuppressWarnings("unchecked")
    void aCsvDeclaredOverTheEndpointsIsQueriedThroughThePivot() throws Exception {
        Files.writeString(DATA.resolve("dave.csv"), "desk,qty\nX,5\nY,6\nX,7\n");
        Map<String, Object> made = declaredEndpoints.declare(new java.util.HashMap<>(Map.of("name", "sales", "root", "files", "path", "dave.csv")), person("dave"));
        assertThat(made.get("id")).isEqualTo("personal:sales");
        assertThat(sums(pivot.query(person("dave"), new java.util.HashMap<>(view())))).containsExactly(Map.entry("X", 12.0), Map.entry("Y", 6.0));
        declaredEndpoints.delete("sales", null, person("dave"));
        assertThatThrownBy(() -> pivot.query(person("dave"), new java.util.HashMap<>(view()))).isInstanceOf(RuntimeException.class);
    }

    @Test
    void eachPersonQueriesTheirOwnDeclaredTableInPlace() {
        declareBoth();
        Viewer alice = new Viewer("alice", person("alice"));
        Viewer bob = new Viewer("bob", person("bob"));
        Viewer carol = new Viewer("carol", person("carol"));
        assertThat(pivotTables.sources(alice)).containsKey("table:personal:sales");
        assertThat(pivotTables.sources(carol)).doesNotContainKey("table:personal:sales");
        TabularSource a = pivotTables.open(alice, "table:personal:sales", null);
        TabularSource b = pivotTables.open(bob, "table:personal:sales", null);
        assertThat(a.version()).startsWith(TableScope.personal("alice").key() + "|");
        assertThat(b.version()).startsWith(TableScope.personal("bob").key() + "|");
        assertThat(a.notes().get("route").toString()).contains("Parquet layer");
        assertThat(b.notes().get("route").toString()).contains("read in place");
        assertThatThrownBy(() -> pivotTables.open(carol, "table:personal:sales", null)).isInstanceOf(RuntimeException.class);

        assertThat(sums(pivot.query(person("alice"), new java.util.HashMap<>(view())))).containsExactly(Map.entry("A", 4.0), Map.entry("B", 2.0));
        assertThat(sums(pivot.query(person("bob"), new java.util.HashMap<>(view())))).containsExactly(Map.entry("A", 100.0), Map.entry("C", 7.0));
        assertThat(sums(pivot.query(person("alice"), new java.util.HashMap<>(view())))).as("alice again, after bob: her own, never his cached answer")
                .containsExactly(Map.entry("A", 4.0), Map.entry("B", 2.0));
    }

    @Test
    void aHandWrittenLakeSourceInASharedFileIsNeverReadByTheColumnarBranch() {
        declareBoth();
        assertThat(tables.catalogue().table("trading.sneaky")).isPresent();
        assertThat(pivotTables.sources(new Viewer("alice", person("alice")))).doesNotContainKey("table:trading.sneaky");
        assertThatThrownBy(() -> pivotTables.open(new Viewer("alice", person("alice")), "table:trading.sneaky", null)).isInstanceOf(RuntimeException.class)
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain(DATA.toString()));
    }

    @Test
    void flightServesEachPersonTheirOwnTableFromTheSameTicket() throws Exception {
        declareBoth();
        byte[] ticket = new FlightRequest(FlightRequest.Form.PIVOT, new ObjectMapper().valueToTree(view()), -1, false, -1).toBytes();
        FlightRequest req = FlightRequest.parse(ticket);
        String aliceRows = read(flight.authenticate(token("alice"), null), req);
        String bobRows = read(flight.authenticate(token("bob"), null), req);
        assertThat(aliceRows).contains("4.0").doesNotContain("100.0");
        assertThat(bobRows).contains("100.0").doesNotContain("4.0");
    }

    @Test
    void anotherPersonsPersonalScopeIsRefusedOnEveryPathNotJustHidden() throws Exception {
        declareBoth();
        if (declared.list("alice", TableScope.personal("alice")).stream().noneMatch(e -> e.name().equals("secret"))) {
            declared.declare(MAY, "alice", TableScope.personal("alice"), "secret", "files", "alice.csv", Map.of(), "alice's own", false);
        }
        TableScope aliceScope = TableScope.personal("alice");
        // the checked read is the only read: a scope the client gave is compared with the requesting user
        assertThatThrownBy(() -> declared.get("bob", aliceScope, "secret")).isInstanceOf(com.ash.drishtiplatform.api.error.DrishtiException.class)
                .satisfies(e -> assertThat(((com.ash.drishtiplatform.api.error.DrishtiException) e).errorCode()).isEqualTo(com.ash.drishtiplatform.api.error.ErrorCode.FORBIDDEN));
        assertThat(java.util.Arrays.stream(com.ash.drishtiplatform.framework.server.sources.DeclaredTables.class.getMethods())
                .filter(m -> m.getName().equals("get") && m.getParameterCount() == 2)).as("no unchecked get(scope, name)").isEmpty();
        // the columnar layer asked for alice's scope on bob's behalf serves nothing
        assertThat(layer.scan(MAY, "bob", aliceScope, "personal:secret")).isEmpty();
        // the query path: bob names alice's table
        Viewer bob = new Viewer("bob", person("bob"));
        assertThat(pivotTables.sources(bob)).doesNotContainKey("table:personal:secret");
        assertThatThrownBy(() -> pivotTables.open(bob, "table:personal:secret", null)).isInstanceOf(RuntimeException.class)
                .satisfies(e -> assertThat(String.valueOf(e.getMessage())).doesNotContain("alice.csv").doesNotContain(DATA.toString()));
        java.util.Map<String, Object> v = new java.util.HashMap<>(view());
        v.put("source", "table:personal:secret");
        assertThatThrownBy(() -> pivot.query(person("bob"), v)).isInstanceOf(RuntimeException.class);
        // Flight: the same ticket for bob is refused
        byte[] ticket = new FlightRequest(FlightRequest.Form.PIVOT, new ObjectMapper().valueToTree(v), -1, false, -1).toBytes();
        FlightRequest req = FlightRequest.parse(ticket);
        assertThatThrownBy(() -> flight.plan(flight.authenticate(token("bob"), null), req)).isInstanceOf(RuntimeException.class);
    }

    String read(FlightBackend.Caller caller, FlightRequest req) throws Exception {
        FlightBackend.Plan plan = flight.plan(caller, req);
        assertThat(plan.rows()).isPositive();
        StringBuilder out = new StringBuilder();
        try (BufferAllocator alloc = com.ash.drishtiplatform.framework.compute.arrow.ArrowMemory.child("k4-flight-test", 0); FlightBackend.BatchSource src = flight.open(caller, req, 0);
                VectorSchemaRoot root = VectorSchemaRoot.create(src.schema(), alloc)) {
            while (src.next(root)) {
                out.append(root.contentToTSVString());
            }
        }
        return out.toString();
    }
}
