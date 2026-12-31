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
package com.ash.drishtiplatform.framework.server.genui.sandbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AccessLog;
import com.ash.drishtiplatform.framework.server.genui.GenUiActions;
import com.ash.drishtiplatform.framework.server.genui.GenUiAppCheck;
import com.ash.drishtiplatform.framework.server.genui.GenUiAppCompiler;
import com.ash.drishtiplatform.framework.server.genui.GenUiApps;
import com.ash.drishtiplatform.framework.server.genui.GenUiData;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.ash.drishtiplatform.framework.server.tables.TablesService;
import com.ash.drishtiplatform.framework.tables.catalog.PersonalTables;
import com.ash.drishtiplatform.framework.tables.yaml.TableYaml;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * A code panel's reads on the real server, over HTTP ({@code POST /api/v1/genui/sandbox/bridge}), through the one data service a Core panel
 * uses (SandboxConfiguration's data port over the real TablesService; only the sandbox files are this test's, as the vendored Elements
 * release has none). An approved application's page has Core table panels and a code panel over T1 (a table rule by role, a masked column,
 * a column hidden for that role), T2 (no rule) and T3 (no rule, {@code rows: open}), all over the kind task. Each person reads their own rows and total, also one right after
 * another inside the 30 s the staged table is kept; the code panel's rows are the Core panel's rows; a person with a row rule on the kind
 * reads no rows of T2 (a table with no rules of its own) on every path (the bridge, the Core panel, the pivot, Drishti SQL) and every row of
 * T3 (which declares rows: open) on every path; a closed kind, an undeclared read, a table over a kind not theirs or one that is not there, another person's personal table (no
 * page can name one, and the data port refuses it), a command switched off and a
 * role taken away are refused; no answer holds a hidden row's key or a masked value. An action over the kind is refused alike for a hidden and
 * a shown record to a person with a row rule on it, at the request and at the confirm.
 */
@Tag("kernel")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {"drishti.rachana.hot-reload=false",
        "drishti.sources.plugins.demo.settings.ticking=false", "drishti.packs.enabled=workplan",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.identity.iterations=1000",
        "drishti.genui.enabled=true", "drishti.genui.layers=sutra,code", "drishti.genui.sandbox.origin=https://sbx.example.test",
        "drishti.genui.sandbox.console.origin=https://console.example.test", "drishti.genui.code.bridge.reads-per-minute=100000",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/genui-bridge-rules-${random.uuid}.db",
        "drishti.security.roles.r1.kinds[0]=task", "drishti.security.roles.r1.raw=false",
        "drishti.security.roles.all.kinds[0]=task", "drishti.security.roles.all.raw=true",
        "drishti.security.roles.ruled.kinds[0]=task", "drishti.security.roles.ruled.raw=true", "drishti.security.roles.ruled.bi[0]=*",
        "drishti.security.roles.ruled.rows.task=VENDOR = 'VND-ACME'",
        "drishti.security.roles.closed.kinds[0]=vendor", "drishti.security.roles.closed.raw=true",
        "drishti.security.roles.maker.kinds[0]=*", "drishti.security.roles.maker.raw=true", "drishti.security.roles.maker.author=true",
        "drishti.security.roles.code-checker.kinds[0]=*", "drishti.security.roles.code-checker.approve=true",
        "drishti.edit.file=${user.dir}/../../config/edit/edit.yaml", "DRISHTI_EDIT_ENABLED=true",
        "drishti.security.roles.planner.kinds[0]=*", "drishti.security.roles.planner.raw=true", "drishti.security.roles.planner.edit=true",
        "drishti.security.roles.ruled-planner.kinds[0]=*", "drishti.security.roles.ruled-planner.raw=true", "drishti.security.roles.ruled-planner.edit=true",
        "drishti.security.roles.ruled-planner.rows.task=VENDOR = 'VND-ACME'",
        "drishti.security.roles.checker.kinds[0]=*", "drishti.security.roles.checker.raw=true", "drishti.security.roles.checker.approve=true"})
class GenUiSandboxBridgeRulesTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static final String SCRIPT = "drishti.render(drishti.h('div', {}, 'rows'));\n";
    /** The vendor T1's rule lets r1 see; the hidden rows are every other vendor's. */
    static final String SHOWN_VENDOR = "VND-ACME";
    static final Path ROOT;

    static {
        try {
            ROOT = Files.createTempDirectory("drishti-genui-bridge-rules-test");
            Files.createDirectories(ROOT.resolve("plan"));
            Files.writeString(ROOT.resolve("plan/t1.table.yaml"), """
                    rachana: 3
                    table: plan.t1
                    from: { kind: task }
                    columns:
                      TASK:     { path: $.TASK_ID, type: string }
                      VENDOR:   { path: $.VENDOR, type: string }
                      ESTIMATE: { path: $.ESTIMATE, type: decimal, masked: true }
                      OWNER:    { path: $.OWNER_NAME, type: string, hidden-for: [ r1 ] }
                    rules:
                      - { role: r1, where: "$.VENDOR == 'VND-ACME'" }
                      - { role: all, where: "true" }
                      - { role: maker, where: "true" }
                    """);
            Files.writeString(ROOT.resolve("plan/t2.table.yaml"), """
                    rachana: 3
                    table: plan.t2
                    from: { kind: task }
                    columns:
                      TASK:   { path: $.TASK_ID, type: string }
                      VENDOR: { path: $.VENDOR, type: string }
                    """);
            Files.writeString(ROOT.resolve("plan/t3.table.yaml"), """
                    rachana: 3
                    table: plan.t3
                    from: { kind: task }
                    rows: open
                    columns:
                      TASK:   { path: $.TASK_ID, type: string }
                      VENDOR: { path: $.VENDOR, type: string }
                    """);
            Files.writeString(ROOT.resolve("plan/vendors.table.yaml"), """
                    rachana: 3
                    table: plan.vendors
                    from: { kind: vendor }
                    columns:
                      VENDOR: { path: $.VENDOR_ID, type: string }
                    """);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @AfterAll
    static void clean() throws IOException {
        try (java.util.stream.Stream<Path> walk = Files.walk(ROOT)) {
            for (Path f : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(f);
            }
        }
    }

    @DynamicPropertySource
    static void tables(DynamicPropertyRegistry r) {
        r.add("drishti.tables.root", ROOT::toString);
    }

    /** The application's author owns a personal table; this test's sandbox files stand in for the Elements release's. */
    @TestConfiguration
    static class Wiring {
        @Bean
        @Primary
        PersonalTables rulesPersonalTables() {
            return owner -> "ana".equals(owner) ? List.of(TableYaml.read("""
                    rachana: 3
                    table: personal:sales
                    from: { table: plan.t2 }
                    columns:
                      TASK: { expr: "$.TASK", type: string }
                    """).table()) : List.of();
        }

        /** The server's actions with one declared over the kind task (the test pack declares none): its own rights and front door. */
        @Bean
        @Primary
        GenUiActions rulesActions(com.ash.drishtiplatform.framework.server.edit.EditService edits,
                com.ash.drishtiplatform.framework.server.edit.EditableFields fields, Entitlements entitlements, com.ash.drishtiplatform.framework.server.genui.GenUiAudit audit) {
            com.ash.drishtiplatform.api.kernel.preview.ActionContract reestimate = com.ash.drishtiplatform.api.kernel.preview.ActionContract.listOf(List.of(Map.of(
                    "id", "task.re-estimate", "title", "Re-estimate a task", "kind", "task", "form", "project-desk#trades", "input", List.of("estimate"),
                    "requires", List.of("planner", "ruled-planner"), "confirm", "Change the task's estimate", "approval", "one")), "workplan test").get(0);
            return com.ash.drishtiplatform.framework.server.genui.GenUiConfiguration.actions(() -> List.of(new GenUiActions.Declared("workplan", reestimate)),
                    (p, module) -> true, entitlements, edits, fields, audit, java.time.LocalDate::now);    // the server's own wiring; the test pack is no module
        }

        @Bean
        @Primary
        SandboxService rulesSandbox(SandboxSettings settings, FrameToken tokens, GenUiApps apps, GenUiActions actions, GenUiData tablesOffered,
                TablesService tables, Entitlements entitlements, com.zaxxer.hikari.HikariDataSource identityDataSource, AccessLog accessLog,
                GenUiAppCompiler compiler, BundleStore bundleStore) {
            Map<String, byte[]> files = elementsFiles();
            return new SandboxService(settings, SandboxFiles.load(files::get, settings.harness()), tokens, new CodePanels(apps, compiler::declarations, compiler::stamp),
                    bundleStore, new MountLedger(identityDataSource),
                    SandboxConfiguration.data(tablesOffered, tables, entitlements, new SandboxReads(16, 30_000L, 20_000, 100_000, System::currentTimeMillis)),
                    actions, apps, CodeCheck.NONE, user -> Optional.empty(), accessLog::record, System::currentTimeMillis);
        }
    }

    @LocalServerPort int port;
    @Autowired TokenVerifier tokens;
    @Autowired GenUiApps apps;
    @Autowired GenUiAppCheck check;
    @Autowired GenUiData tablesOffered;
    @Autowired TablesService tables;
    @Autowired Entitlements entitlements;
    final HttpClient http = HttpClient.newHttpClient();
    String app;
    String version;

    /** The author and the code approver: the code layer's permissions are a stored role's or an administrator's, never a configured role's. */
    static final Principal ANA = new Principal("ana", List.of("admin", "maker", "planner"));
    static final Principal COD = new Principal("cod", List.of("admin", "code-checker"));
    static int seq;

    static String page(String name, String bundle) {
        return "rachana: 1.12\nsutra: " + name + "-list\nversion: 1\napp: " + name + "\n"
                + "state: { desk: { type: text }, picked: { type: text } }\n"
                + "data:\n  t1: { table: plan.t1 }\n  t2: { table: plan.t2 }\n  t3: { table: plan.t3 }\n  ghost: { table: plan.vendors }\n"
                + "panels:\n"
                + "  - { id: core1, kind: table, title: T1, source: { table: plan.t1, limit: 200 }, rows: $src, columns: [ { label: Task, bind: \"@.TASK\" }, { label: Estimate, bind: \"@.ESTIMATE\" } ] }\n"
                + "  - { id: core2, kind: table, title: T2, source: { table: plan.t2, limit: 200 }, rows: $src, columns: [ { label: Task, bind: \"@.TASK\" } ] }\n"
                + "  - { id: core3, kind: table, title: T3, source: { table: plan.t3, limit: 200 }, rows: $src, columns: [ { label: Task, bind: \"@.TASK\" } ] }\n"
                + "  - id: code\n    kind: code\n    bundle: \"" + bundle + "\"\n    why: \"reads the tables as the person\"\n    alt: \"The tables\"\n"
                + "    reads: { one: t1, two: t2, three: t3, ghost: ghost }\n    state: { in: [ desk ], out: [ picked ] }\n";
    }

    @BeforeEach
    void approved() {
        synchronized (GenUiSandboxBridgeRulesTest.class) {
            app = "bridge-rules-" + (++seq);
        }
        Map<String, String> f = new TreeMap<>();
        f.put(app + ".app.yaml", "rachana: 1.12\napp: " + app + "\ntitle: Rules\nstart: list\npages:\n  list: { sutra: " + app + "-list@1, title: Rules }\n");
        f.put("pages/" + app + "-list.sutra.yaml", page(app, BundleStore.name(SCRIPT)));
        GenUiAppCheck.Result r = check.check(ANA, f, Map.of("model", "test"));
        assertThat(r.problems()).as("problems").isEmpty();
        GenUiApps.Version d = apps.store(ANA, r, null, "first");
        apps.propose(ANA, d.app(), d.hash(), "please");
        version = apps.approve(COD, d.app(), d.hash(), "ok").hash().substring(0, 32);
    }

    String bearer(String user, String... roles) {
        return "Bearer " + tokens.mint(user, List.of(roles), 300);
    }

    HttpResponse<String> send(HttpRequest.Builder b) throws Exception {
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    /** One bridge read of the code panel's declared read {@code name}: the whole answer, its status checked. */
    JsonNode read(String bearer, String name) throws Exception {
        ObjectNode o = JSON.createObjectNode();
        o.put("app", app);
        o.put("version", version);
        o.put("page", "list");
        o.put("panel", "code");
        o.put("mid", "AAAAAAAAAAAAAAAAAAAAAA");
        o.put("call", "read");
        o.put("name", name);
        o.set("window", JSON.valueToTree(Map.of("start", 0, "size", 500)));
        o.set("bind", JSON.createObjectNode());
        HttpResponse<String> r = send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/genui/sandbox/bridge")).header("Authorization", bearer)
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(o.toString())));
        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        return JSON.readTree(r.body());
    }

    /** One bridge request of the action for {@code entity}: the whole answer, its status checked. */
    JsonNode request(String bearer, String application, String ver, String entity) throws Exception {
        ObjectNode o = JSON.createObjectNode();
        o.put("app", application);
        o.put("version", ver);
        o.put("page", "list");
        o.put("panel", "code");
        o.put("mid", "AAAAAAAAAAAAAAAAAAAAAA");
        o.put("call", "request");
        o.put("action", "task.re-estimate");
        o.set("input", JSON.valueToTree(Map.of("entity", entity, "input", Map.of("estimate", 21_000), "reason", "re-scoped")));
        return post(bearer, "/api/v1/genui/sandbox/bridge", o.toString());
    }

    JsonNode post(String bearer, String path, String body) throws Exception {
        HttpResponse<String> r = send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).header("Authorization", bearer)
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)));
        assertThat(r.statusCode()).as(path + " " + r.body()).isEqualTo(200);
        return JSON.readTree(r.body());
    }

    /** The page as a Core panel draws it for the person: each table panel's column {@code col}, row by row. */
    List<String> core(String bearer, String panel, int col) throws Exception {
        HttpResponse<String> r = send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/genui/apps/" + app + "/pages/list/view"))
                .header("Authorization", bearer).GET());
        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        for (JsonNode p : JSON.readTree(r.body()).path("panels")) {
            if (panel.equals(p.path("id").asText())) {
                List<String> out = new ArrayList<>();
                p.path("data").path("rows").forEach(row -> out.add(text(row.path("cells").path(col))));
                return out;
            }
        }
        throw new AssertionError("no panel " + panel + " in " + r.body());
    }

    static String text(JsonNode cell) {
        return cell.path("text").isMissingNode() || cell.path("text").isNull() ? cell.path("value").asText() : cell.path("text").asText();
    }

    static List<String> column(JsonNode answer, String col) {
        List<String> out = new ArrayList<>();
        answer.path("rows").forEach(r -> out.add(r.path(col).isNull() || r.path(col).isMissingNode() ? "" : r.path(col).asText()));
        return out;
    }

    /** Every task and its vendor, as a person who sees every row reads T2 (the fixture's own truth). */
    Map<String, String> vendors() throws Exception {
        Map<String, String> out = new TreeMap<>();
        JsonNode all = read(bearer("ben", "all"), "two");
        all.path("rows").forEach(r -> out.put(r.path("TASK").asText(), r.path("VENDOR").asText()));
        return out;
    }

    @Test
    void eachPersonReadsTheirOwnRowsAndTotalAsTheCorePanelDrawsThem() throws Exception {
        Map<String, String> vendors = vendors();
        List<String> shown = vendors.entrySet().stream().filter(e -> SHOWN_VENDOR.equals(e.getValue())).map(Map.Entry::getKey).toList();
        List<String> hidden = vendors.entrySet().stream().filter(e -> !SHOWN_VENDOR.equals(e.getValue())).map(Map.Entry::getKey).toList();
        assertThat(shown).as("the fixture has rows the rule shows").isNotEmpty();
        assertThat(hidden).as("and rows it hides").isNotEmpty();
        String amy = bearer("amy", "r1");
        String ben = bearer("ben", "all");

        JsonNode a = read(amy, "one");
        assertThat(a.path("ok").asBoolean()).as(a.toString()).isTrue();
        assertThat(new TreeSet<>(column(a, "TASK"))).as("r1 reads the rows its rule shows").isEqualTo(new TreeSet<>(shown));
        assertThat(a.path("total").asLong()).as("and their own total").isEqualTo(shown.size());
        a.path("rows").forEach(r -> assertThat(r.has("OWNER")).as("the column hidden for r1 is left out").isFalse());
        assertThat(column(a, "ESTIMATE")).as("the masked column holds no value for r1").allMatch(v -> v.isEmpty() || !v.matches("-?[0-9.]+"));
        hidden.forEach(k -> assertThat(a.toString()).as("no hidden row's key").doesNotContain("\"" + k + "\""));

        JsonNode b = read(ben, "one");
        assertThat(new TreeSet<>(column(b, "TASK"))).isEqualTo(vendors.keySet());
        assertThat(b.path("total").asLong()).isEqualTo(vendors.size());
        assertThat(column(b, "ESTIMATE")).as("raw: the values").anyMatch(v -> v.matches("-?[0-9.]+"));

        // one right after another, inside the 30 s the staged table is kept: each their own rows and total, both ways round
        for (int i = 0; i < 2; i++) {
            JsonNode first = read(i == 0 ? ben : amy, "one");
            JsonNode second = read(i == 0 ? amy : ben, "one");
            JsonNode amys = i == 0 ? second : first;
            JsonNode bens = i == 0 ? first : second;
            assertThat(new TreeSet<>(column(amys, "TASK"))).isEqualTo(new TreeSet<>(shown));
            assertThat(amys.path("total").asLong()).isEqualTo(shown.size());
            assertThat(amys.toString()).doesNotContain("OWNER");
            assertThat(new TreeSet<>(column(bens, "TASK"))).isEqualTo(vendors.keySet());
            assertThat(bens.path("total").asLong()).isEqualTo(vendors.size());
        }

        // the code panel's rows are the Core panel's rows, person by person
        for (String who : List.of(amy, ben)) {
            assertThat(new TreeSet<>(column(read(who, "one"), "TASK"))).as("T1").isEqualTo(new TreeSet<>(core(who, "core1", 0)));
            assertThat(new TreeSet<>(column(read(who, "two"), "TASK"))).as("T2").isEqualTo(new TreeSet<>(core(who, "core2", 0)));
        }
        List<String> amysCoreEstimates = core(amy, "core1", 1);
        assertThat(amysCoreEstimates).as("the Core panel masks it too").noneMatch(v -> v.matches("-?[0-9.,]+") && !v.isBlank());
    }

    @Test
    void aRowRuleOnTheKindAClosedKindAndWhatIsNotTheirsAreRefused() throws Exception {
        Map<String, String> vendors = vendors();
        String cat = bearer("cat", "ruled");
        String dan = bearer("dan", "closed");
        String amy = bearer("amy", "r1");

        JsonNode catT1 = read(cat, "one");
        assertThat(catT1.path("code").asText()).as("a row rule on the kind and no role of T1's rules: " + catT1).isEqualTo("BR-403");
        JsonNode catT2 = read(cat, "two");
        // A table with no rules of its own and no rows: open shows a person whose row rule limits them on its kind no rows, the same on every
        // path: the code panel's bridge, the Core panel, the pivot and Drishti SQL (KERNEL_AND_MODULES.md section 19.10)
        assertThat(catT2.path("ok").asBoolean()).as(catT2.toString()).isTrue();
        assertThat(vendors).as("the fixture's T2 has rows").isNotEmpty();
        assertThat(column(catT2, "TASK")).as("T2 through the bridge: no rows").isEmpty();
        assertThat(catT2.path("total").asLong()).isZero();
        assertThat(core(cat, "core2", 0)).as("T2 as the Core panel draws it: no rows").isEmpty();
        assertThat(pivot(cat, "plan.t2")).as("T2 through the pivot: no rows").isEmpty();
        assertThat(sql(cat, "plan.t2", "t2")).as("T2 through Drishti SQL: no rows").isEmpty();
        assertThat(pivot(bearer("ben", "all"), "plan.t2")).as("a person with no row rule is unaffected").isNotEmpty();

        JsonNode danT1 = read(dan, "one");
        JsonNode danT2 = read(dan, "two");
        JsonNode notThere = read(amy, "ghost");                        // a table over a kind amy may not open: the same words
        assertThat(danT1.path("code").asText()).isEqualTo("BR-403");
        assertThat(danT1.toString()).contains("the table is not yours").isEqualTo(danT2.toString()).isEqualTo(notThere.toString());
        assertThat(read(amy, "nosuch").path("code").asText()).as("a read the panel does not declare").isEqualTo("BR-403");
        SandboxData port = SandboxConfiguration.data(tablesOffered, tables, entitlements, new SandboxReads(16, 30_000L, 20_000, 100_000, System::currentTimeMillis));
        try {                                                           // a table that does not exist: no page can name one (the check), and the port
            port.read(new Principal("amy", List.of("r1")), Map.of("table", "plan.nosuch"), Map.of(), 0, 10);
            throw new AssertionError("a table that does not exist was read");
        } catch (SandboxData.Refused r) {
            assertThat(r.code()).isEqualTo("BR-403");
            assertThat(danT1.path("error").asText()).as("the same words as for a table that is not there: " + danT1)
                    .isEqualTo(r.getMessage());
        }
        for (JsonNode n : List.of(catT1, danT1, danT2, notThere)) {
            assertThat(n.toString()).doesNotContain("\"TASK\"");
        }
        assertThat(vendors).isNotEmpty();
    }

    @Test
    void aTableThatDeclaresRowsOpenShowsAPersonWithARowRuleEveryRowOnEveryPath() throws Exception {
        Map<String, String> vendors = vendors();
        String cat = bearer("cat", "ruled");
        String ben = bearer("ben", "all");
        JsonNode catT3 = read(cat, "three");
        assertThat(catT3.path("ok").asBoolean()).as(catT3.toString()).isTrue();
        assertThat(new TreeSet<>(column(catT3, "TASK"))).as("T3 through the bridge: every row").isEqualTo(vendors.keySet());
        assertThat(catT3.path("total").asLong()).isEqualTo(vendors.size());
        assertThat(new TreeSet<>(core(cat, "core3", 0))).as("T3 as the Core panel draws it").isEqualTo(vendors.keySet());
        assertThat(sql(cat, "plan.t3", "t3")).as("T3 through Drishti SQL").isEqualTo(vendors.keySet());
        Set<String> pivoted = pivot(cat, "plan.t3");
        assertThat(pivoted).as("T3 through the pivot, as for a person with no row rule").isNotEmpty().isEqualTo(pivot(ben, "plan.t3"));
        assertThat(pivoted).containsAll(vendors.keySet());
    }

    @Test
    void aRoleThatGainsARowRuleWhileTheServerRunsReopensARuleLessTableClosed() {
        // the same person, roles and attributes; only their role's row rule on the kind comes at runtime (as with a pack's roles reloaded)
        com.ash.drishtiplatform.framework.engine.ViewerContext free = entitlements.viewer(new Principal("eve", List.of("all")));
        com.ash.drishtiplatform.framework.engine.ViewerContext gained = new com.ash.drishtiplatform.framework.engine.ViewerContext(free.user(), free.roles(),
                free.attributes(), free.raw(), free.redact(), k -> !"task".equals(k) && free.mayOpen(k), free.mayView(), free.refusal()).limited("task"::equals);
        String before = tables.version(free, "plan.t2", null);
        String after = tables.version(gained, "plan.t2", null);
        assertThat(before).as("the table has a version the pivot keeps it by").isNotNull();
        assertThat(after).as("the pivot's kept table is keyed by the decision: a reopened pivot does not reuse the open one").isNotNull().isNotEqualTo(before);
        assertThat(tables.read(tables.reads(free), free, "plan.t2", null, null, null).rows()).isNotEmpty();
        assertThat(tables.read(tables.reads(gained), gained, "plan.t2", null, null, null).rows()).as("reopened after the rule came: no rows").isEmpty();
        assertThat(tables.read(tables.reads(gained), gained, "plan.t3", null, null, null).rows()).as("the open table stays open").isNotEmpty();
    }

    /** The TASK values of a pivot over the table, grouped by TASK. */
    Set<String> pivot(String bearer, String table) throws Exception {
        HttpResponse<String> r = send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/pivot/query")).header("Authorization", bearer)
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(Map.of("source", "table:" + table,
                        "rows", List.of("TASK"), "values", List.of(Map.of("measure", "count()", "as", "N")))))));
        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        Set<String> out = new TreeSet<>();
        JSON.readTree(r.body()).path("cells").fieldNames().forEachRemaining(k -> {
            if (k.startsWith("TASK=")) {
                String v = k.substring("TASK=".length());
                out.add(v.contains("|") ? v.substring(0, v.indexOf('|')) : v);             // a cell key: TASK=<value>|<column key>
            }
        });
        return out;
    }

    /** The TASK values Drishti SQL answers over the table's own model. */
    Set<String> sql(String bearer, String table, String alias) throws Exception {
        HttpResponse<String> r = send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/bi/sql")).header("Authorization", bearer)
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(Map.of("model", "table:" + table,
                        "sql", "SELECT TASK FROM " + alias)))));
        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        Set<String> out = new TreeSet<>();
        JSON.readTree(r.body()).path("rows").forEach(row -> out.add(row.isArray() ? row.path(0).asText() : row.path("TASK").asText()));
        return out;
    }

    @Test
    void anotherPersonsPersonalTableIsNeverReadThroughAPage() throws Exception {
        Map<String, String> f = new TreeMap<>();
        f.put(app + "x.app.yaml", "rachana: 1.12\napp: " + app + "x\ntitle: Rules\nstart: list\npages:\n  list: { sutra: " + app + "x-list@1, title: Rules }\n");
        f.put("pages/" + app + "x-list.sutra.yaml", page(app + "x", BundleStore.name(SCRIPT)).replace("ghost: { table: plan.vendors }", "mine: { table: \"personal:sales\" }")
                .replace("ghost: ghost", "theirs: mine"));
        assertThat(check.check(ANA, f, Map.of("model", "test")).problems()).as("a page names no personal table, not even its author's")
                .anySatisfy(p -> assertThat(p.code()).isEqualTo("RCH-2073"));
        SandboxData port = SandboxConfiguration.data(tablesOffered, tables, entitlements, new SandboxReads(16, 30_000L, 20_000, 100_000, System::currentTimeMillis));
        Map<String, Object> entry = Map.of("table", "personal:sales");
        assertThat(tables.visible(entitlements.viewer(ANA))).as("the fixture: the author owns it").containsKey("personal:sales");
        for (Principal who : List.of(new Principal("amy", List.of("r1")), new Principal("ben", List.of("all")))) {
            try {
                port.read(who, entry, Map.of(), 0, 10);
                throw new AssertionError(who.user() + " read the author's personal table");
            } catch (SandboxData.Refused r) {
                assertThat(r.code()).isIn("BR-403", "BR-422");
            }
        }
    }

    /** A task the row rule of {@code ruled-planner} hides (its vendor is not VND-ACME), and one it shows. */
    static final String HIDDEN = "TSK-1002";
    static final String SHOWN = "TSK-1005";

    /**
     * A person with a row rule on the action's kind: the action's dry-run and submit routes, and a bridge request, are refused alike for a record the rule hides and one it shows (the dry run as
     * the person), and a confirmation asked before the rule came to them is refused alike at the confirm (the submit as the person now);
     * nothing reaches the changes.
     */
    @Test
    void aRowRuleOnTheActionsKindRefusesTheRequestAndTheConfirmAlikeForAHiddenAndAShownRecord() throws Exception {
        String name = app + "-act";
        Map<String, String> f = new TreeMap<>();
        f.put(name + ".app.yaml", "rachana: 1.12\napp: " + name + "\ntitle: Rules\nstart: list\npages:\n  list: { sutra: " + name
                + "-list@1, title: Rules }\nactions: [ task.re-estimate ]\n");
        f.put("pages/" + name + "-list.sutra.yaml", page(name, BundleStore.name(SCRIPT)) + "    actions: [ task.re-estimate ]\n");
        GenUiAppCheck.Result r = check.check(ANA, f, Map.of("model", "test"));
        assertThat(r.problems()).as("problems").isEmpty();
        GenUiApps.Version d = apps.store(ANA, r, null, "first");
        apps.propose(ANA, d.app(), d.hash(), "please");
        String ver = apps.approve(COD, d.app(), d.hash(), "ok").hash().substring(0, 32);

        String ruled = bearer("pam", "ruled-planner");
        JsonNode hiddenAsked = request(ruled, name, ver, HIDDEN);
        JsonNode shownAsked = request(ruled, name, ver, SHOWN);
        assertThat(hiddenAsked.path("code").asText()).as(hiddenAsked.toString()).isEqualTo("BR-422");
        assertThat(hiddenAsked).as("the same refusal for a hidden record and a shown one").isEqualTo(shownAsked);

        Map<String, JsonNode> dry = new TreeMap<>();
        Map<String, JsonNode> sent = new TreeMap<>();
        for (String entity : List.of(HIDDEN, SHOWN)) {                  // the action's own routes, as the person
            String body = JSON.writeValueAsString(Map.of("entity", entity, "input", Map.of("estimate", 21_000), "reason", "re-scoped"));
            HttpResponse<String> dr = send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/genui/actions/task.re-estimate/dry-run"))
                    .header("Authorization", ruled).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)));
            assertThat(dr.statusCode()).as(dr.body()).isEqualTo(200);
            dry.put(entity, JSON.readTree(dr.body()));
            HttpResponse<String> s2 = send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/genui/actions/task.re-estimate"))
                    .header("Authorization", ruled).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)));
            assertThat(s2.statusCode()).as("refused, nothing submitted: " + s2.body()).isEqualTo(422);
            sent.put(entity, JSON.readTree(s2.body()));
        }
        assertThat(dry.get(HIDDEN).path("ok").asBoolean(true)).isFalse();
        assertThat(dry.get(HIDDEN).path("changes")).isEmpty();
        assertThat(dry.get(SHOWN).path("changes")).isEmpty();
        assertThat(dry.get(HIDDEN).path("problems")).as("dry-run: the same words for a hidden record and a shown one").isEqualTo(dry.get(SHOWN).path("problems"));
        assertThat(sent.get(HIDDEN).path("changes")).isEmpty();
        assertThat(sent.get(HIDDEN).path("answer").path("outcome").asText()).isEqualTo("refused");
        assertThat(sent.get(HIDDEN).path("answer")).as("submit: the same answer for a hidden record and a shown one").isEqualTo(sent.get(SHOWN).path("answer"));

        List<JsonNode> confirmed = new ArrayList<>();
        for (String entity : List.of(HIDDEN, SHOWN)) {
            JsonNode asked = request(bearer("pam", "planner"), name, ver, entity);          // asked while every row was theirs
            String token = asked.path("confirm").path("token").asText();
            assertThat(token).as(asked.toString()).isNotBlank();
            confirmed.add(post(ruled, "/api/v1/genui/sandbox/confirm", JSON.writeValueAsString(Map.of("token", token, "decision", "approve"))));
        }
        assertThat(confirmed.get(0).path("code").asText()).as(confirmed.get(0).toString()).isIn("BR-403", "BR-422");
        assertThat(confirmed.get(0)).as("the same refusal at the confirm").isEqualTo(confirmed.get(1));
        HttpResponse<String> changes = send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/changes"))
                .header("Authorization", bearer("kim", "checker")).GET());
        assertThat(changes.statusCode()).isEqualTo(200);
        assertThat(changes.body()).as("nothing reached the changes").doesNotContain("\"pam\"").doesNotContain("21000");
    }

    @Test
    void aCommandSwitchedOffOrARoleTakenAwayIsRefusedAtTheNextRead() throws Exception {
        String amy = bearer("amy", "r1");
        assertThat(read(amy, "one").path("ok").asBoolean()).isTrue();
        assertThat(read(bearer("amy"), "one").path("code").asText()).as("r1 taken away: the next read").isEqualTo("BR-403");
        String admin = bearer("drishti-dev-admin", "admin");
        HttpResponse<String> off = send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/admin/commands")).header("Authorization", admin)
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(
                        "{\"reason\":\"test\",\"changes\":[{\"scope\":\"command\",\"name\":\"TSK\",\"on\":false}]}")));
        assertThat(off.statusCode()).as(off.body()).isEqualTo(200);
        try {
            JsonNode a = read(amy, "one");
            assertThat(a.path("code").asText()).as("the kind's command is off: " + a).isEqualTo("BR-403");
            assertThat(read(bearer("ben", "all"), "two").path("code").asText()).isEqualTo("BR-403");
        } finally {
            send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/admin/commands")).header("Authorization", admin)
                    .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(
                            "{\"reason\":\"test\",\"changes\":[{\"scope\":\"command\",\"name\":\"TSK\",\"on\":true}]}")));
        }
        assertThat(read(amy, "one").path("ok").asBoolean()).as("on again").isTrue();
    }

    /** The test's sandbox files: the contract's vocabulary, a stand-in frame runtime, sheet and prelude, and their manifest. */
    static Map<String, byte[]> elementsFiles() {
        Map<String, byte[]> m = new LinkedHashMap<>();
        m.put(SandboxFiles.NODES_JS, "/* node builder */ (function(){ 'use strict'; })();".getBytes(StandardCharsets.UTF_8));
        m.put(SandboxFiles.FRAME_JS, "/* frame runtime */ (function(){ 'use strict'; })();".getBytes(StandardCharsets.UTF_8));
        m.put(SandboxFiles.FRAME_CSS, "#root{margin:0}".getBytes(StandardCharsets.UTF_8));
        m.put(SandboxFiles.PRELUDE, "/* prelude */ 'use strict';".getBytes(StandardCharsets.UTF_8));
        try (InputStream in = GenUiSandboxBridgeRulesTest.class.getClassLoader().getResourceAsStream("genui-l3-contract/render-vocabulary-1.json")) {
            m.put(SandboxFiles.VOCABULARY, in.readAllBytes());
        } catch (IOException | NullPointerException e) {
            throw new AssertionError("missing test resource genui-l3-contract/render-vocabulary-1.json", e);
        }
        ObjectNode files = JSON.createObjectNode();
        m.forEach((k, v) -> {
            try {
                files.put(k, HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(v)));
            } catch (java.security.NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        });
        ObjectNode manifest = JSON.createObjectNode();
        manifest.put("contract", "1.0");
        manifest.set("files", files);
        m.put(SandboxFiles.MANIFEST, manifest.toString().getBytes(StandardCharsets.UTF_8));
        return m;
    }
}
