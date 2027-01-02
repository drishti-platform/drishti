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
package com.ash.drishtiplatform.framework.server.genui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AccessLog;
import com.ash.drishtiplatform.framework.server.genui.sandbox.BundleStore;
import com.ash.drishtiplatform.framework.server.genui.sandbox.CodeCheck;
import com.ash.drishtiplatform.framework.server.genui.sandbox.CodePanels;
import com.ash.drishtiplatform.framework.server.genui.sandbox.FrameToken;
import com.ash.drishtiplatform.framework.server.genui.sandbox.MountLedger;
import com.ash.drishtiplatform.framework.server.genui.sandbox.SandboxData;
import com.ash.drishtiplatform.framework.server.genui.sandbox.SandboxFiles;
import com.ash.drishtiplatform.framework.server.genui.sandbox.SandboxService;
import com.ash.drishtiplatform.framework.server.genui.sandbox.SandboxSettings;
import com.ash.drishtiplatform.tools.codec.Hashes;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * The server side of GenUI code panels (L3 contract 1.0, sections 4.2–4.5 and 9.1, invariants I12–I18): every decision is taken from the
 * <b>stored</b> application version, page and code panel intersected with the caller's rights, never from the message (a forged declaration
 * in a body changes nothing); a draft exists for its author only; two people with different rights get different answers to the same body;
 * a change is only ever a confirmation, approved once by its own person, and then goes through the one write front door; rates per person
 * and panel; the frame token is signed, short-lived and single-use; every row of the frame table refuses as written; the frame document and
 * its policy are exactly the contract's; the audit holds no row, no input value and no whole token.
 */
@Tag("kernel")
class GenUiSandboxBridgeTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static final String SANDBOX = "https://sbx.example.test";
    static final String CONSOLE = "https://console.example.test";
    static final String SECRET_INPUT = "Desk hedged late; flat by noon";
    static final String ROW_VALUE = "LIMIT-SECRET-ROW-7";
    static final String SCRIPT = "drishti.render(drishti.h('div', {}, 'hi'));\n";
    static final String FRAME_JS = "/* frame runtime */ (function(){ 'use strict'; })();";
    static final String NODES_JS = "/* node builder */ (function(){ 'use strict'; })();";
    static final String FRAME_CSS = "#root{margin:0}";
    static final String PRELUDE = "/* prelude */ 'use strict';";

    static final Principal ANA = new Principal("ana", List.of("author"));
    static final Principal COD = new Principal("cod", List.of("checker", "code-approver"));
    static final Principal RIA = new Principal("ria", List.of("risk-manager"));
    static final Principal RAE = new Principal("rae", List.of("reader"));

    @TempDir static java.nio.file.Path dbDir;
    private static HikariDataSource pool;
    private static int seq;

    final AtomicLong now = new AtomicLong(1_800_000_000_000L);
    final AtomicLong appClock = new AtomicLong(1_700_000_000_000L);
    final List<AccessLog.Event> events = new CopyOnWriteArrayList<>();
    final GenUiActionsTest.Fake fake = new GenUiActionsTest.Fake();
    final GenUiActions actions = new GenUiActions(() -> List.of(new GenUiActions.Declared("banking", GenUiActionsTest.explain()),
            new GenUiActions.Declared("banking", GenUiActionsTest.increase())), fake, fake, new GenUiAudit(events::add, events::add, () -> Instant.EPOCH),
            () -> GenUiActionsTest.TODAY);
    final List<Object[]> reads = new CopyOnWriteArrayList<>();
    final Set<String> standing = new java.util.HashSet<>(Set.of("ana", "cod", "ria", "rae"));
    final AtomicBoolean checkOk = new AtomicBoolean(true);
    FrameToken tokens;
    GenUiApps apps;
    SandboxService sandbox;
    String app;
    String version;

    private static synchronized HikariDataSource db() {
        if (pool == null) {
            pool = new HikariDataSource();
            pool.setJdbcUrl("jdbc:sqlite:" + dbDir.resolve("identity.db"));
            pool.setMaximumPoolSize(8);
            pool.addDataSourceProperty("journal_mode", "WAL");
            pool.addDataSourceProperty("busy_timeout", "10000");
            pool.addDataSourceProperty("transaction_mode", "IMMEDIATE");
            new ResourceDatabasePopulator(new ClassPathResource("db/schema-sqlite.sql")).execute(pool);
        }
        return pool;
    }

    @AfterAll
    static void close() {
        if (pool != null) {
            pool.close();
        }
    }

    final GenUiApps.Rights rights = new GenUiApps.Rights() {
        @Override public boolean signInOn() { return true; }
        @Override public boolean mayAuthor(Principal p) { return p.roles().contains("author"); }
        @Override public boolean mayApprove(Principal p) { return p.roles().contains("checker"); }
        @Override public boolean holds(Principal p, String permission) {
            return switch (permission) {
                case "limits.read" -> true;
                case GenUiApps.CODE_AUTHOR -> p.user().equals("ana");
                case GenUiApps.CODE_APPROVER -> p.roles().contains("code-approver");
                default -> false;
            };
        }
    };

    /** A compiler that accepts every folder (propose and approve need one; Rachana's rules are proven in Rachana). */
    static final GenUiAppCheck.Language COMPILES = new GenUiAppCheck.Language() {
        @Override public boolean available() { return true; }
        @Override public List<GenUiAppFolder.Problem> check(Principal who, Map<String, String> files) { return List.of(); }
    };

    GenUiAppCheck checker() {
        GenUiLayers layers = new GenUiLayers(List.of("sutra", "code"), () -> new GenUiLayers.Sandbox(true, null), () -> true);
        Map<String, Map<String, String>> pins = Map.of("var-limit.explain-breach", Map.of("module", "banking", "contract", "c1"),
                "var-limit.request-increase", Map.of("module", "banking", "contract", "c2"));
        return new GenUiAppCheck(p -> Set.of("limits"), p -> pins, Map::of, layers, COMPILES, GenUiAppFolder.Limits.defaults()).storable(GenUiAppStoreTest.SITE_ROLES);
    }

    static String bundleName(String script) {
        return BundleStore.name(script);
    }

    static String page(String name, String panel) {
        return "rachana: 1.10\nsutra: " + name + "-list\nversion: 1\napp: " + name + "\nprofiles: [ code ]\n"
                + "state: { desk: { type: text }, picked: { type: text }, count: { type: number }, day: { type: date } }\n"
                + "data:\n  lim: { table: limits }\n  big: { table: limits }\n  keyed: { table: limits, key: [ LIMIT_ID, DESK ] }\npanels:\n  - { id: intro, kind: markdown, text: hi }\n" + panel;
    }

    static String codePanel(String bundle) {
        return "  - id: curve\n    kind: code\n    bundle: \"" + bundle + "\"\n    why: \"drag points on a curve to set the limit\"\n    alt: \"Limit curve\"\n"
                + "    reads: { rows: lim, many: big, ided: keyed }\n    state: { in: [ desk ], out: [ picked ] }\n    emits: { pick: { name: text } }\n"
                + "    actions: [ var-limit.explain-breach, var-limit.request-increase ]\n";
    }

    static Map<String, String> folder(String name, String panel) {
        Map<String, String> f = new TreeMap<>();
        f.put(name + ".app.yaml", "rachana: 1.10\napp: " + name + "\ntitle: Limits\nrequires: [ limits.read ]\nstart: list\npages:\n  list: { sutra: " + name
                + "-list@1, title: Limits }\nactions: [ var-limit.explain-breach, var-limit.request-increase ]\n");
        f.put("pages/" + name + "-list.sutra.yaml", page(name, panel));
        return f;
    }

    static synchronized String name() {
        return "code-limits-" + (++seq);
    }

    /** The test's Elements files: the contract's vocabulary, a stand-in frame runtime, sheet and prelude, and their manifest. */
    static Map<String, byte[]> elementsFiles() {
        Map<String, byte[]> m = new LinkedHashMap<>();
        m.put(SandboxFiles.NODES_JS, NODES_JS.getBytes(StandardCharsets.UTF_8));
        m.put(SandboxFiles.FRAME_JS, FRAME_JS.getBytes(StandardCharsets.UTF_8));
        m.put(SandboxFiles.FRAME_CSS, FRAME_CSS.getBytes(StandardCharsets.UTF_8));
        m.put(SandboxFiles.PRELUDE, PRELUDE.getBytes(StandardCharsets.UTF_8));
        m.put(SandboxFiles.VOCABULARY, resource("genui-l3-contract/render-vocabulary-1.json"));
        ObjectNode files = JSON.createObjectNode();
        m.forEach((k, v) -> files.put(k, hex(v)));
        ObjectNode manifest = JSON.createObjectNode();
        manifest.put("contract", "1.0");
        manifest.set("files", files);
        m.put(SandboxFiles.MANIFEST, manifest.toString().getBytes(StandardCharsets.UTF_8));
        return m;
    }

    static byte[] resource(String path) {
        try (InputStream in = GenUiSandboxBridgeTest.class.getClassLoader().getResourceAsStream(path)) {
            return in.readAllBytes();
        } catch (IOException | NullPointerException e) {
            throw new AssertionError("missing test resource " + path, e);
        }
    }

    static String hex(byte[] b) {
        return Hashes.sha256Hex(b);
    }

    SandboxData data() {
        return (who, entry, bind, start, size) -> {
            SandboxData.table(entry);                                      // the real port's entry rule, applied first
            reads.add(new Object[] {who.user(), entry, bind, start, size});
            if (!who.user().equals("ria") && !who.user().equals("ana")) {
                throw new SandboxData.Refused("BR-403", "the table is not yours");
            }
            if (start == 7) {
                return new SandboxData.Rows(List.of(Map.of("NOTE", "x".repeat(1_100_000))), 1);
            }
            List<Map<String, Object>> rows = new ArrayList<>();
            for (int i = start; i < Math.min(3, start + size); i++) {
                rows.add(Map.of("LIMIT_ID", ROW_VALUE + i, "AMOUNT", 5 + i));
            }
            return new SandboxData.Rows(rows, 3);
        };
    }

    SandboxService service(SandboxSettings settings, Function<String, byte[]> files) {
        return service(settings, files, null);
    }

    SandboxService service(SandboxSettings settings, Function<String, byte[]> files, CodeCheck installed) {
        CodeCheck check = installed != null ? installed : new CodeCheck() {
            @Override public Result check(String scriptText, Map<String, Object> codePanel) {
                return new Result(checkOk.get(), BundleStore.name(scriptText), checkOk.get() ? List.of() : List.of(new Problem("RCH-2191", 1, 1, "eval")));
            }

            @Override public String version() { return "test-1"; }
        };
        Map<String, Principal> people = Map.of("ana", ANA, "cod", COD, "ria", RIA, "rae", RAE);
        return new SandboxService(settings, SandboxFiles.load(files, settings.harness()), tokens, new CodePanels(apps, GenUiSandboxBridgeTest::compiled), new BundleStore(db(), now::get),
                new MountLedger(db()), data(), actions, apps, check, user -> standing.contains(user) ? Optional.ofNullable(people.get(user)) : Optional.empty(),
                events::add, now::get);
    }

    /**
     * The compile's stored forms as Rachana's one writer makes them (CodeDeclarations.stored), for this test's level-1.10 fixtures; the
     * server takes them from GenUiAppCompiler, proven end to end with the Rachana build that holds level 1.12.
     */
    @SuppressWarnings("unchecked")
    static Map<String, Map<String, Object>> compiled(Map<String, String> files, String pageFile) {
        Object root = new org.yaml.snakeyaml.Yaml().load(files.get(pageFile));
        if (!(root instanceof Map<?, ?> page) || !(page.get("panels") instanceof List<?> panels)) {
            return null;
        }
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        for (Object o : panels) {
            if (o instanceof Map<?, ?> p && "code".equals(p.get("kind"))) {
                for (Object k : p.keySet()) {
                    if (!com.ash.drishtiplatform.rachana.app.CodeDeclarations.KEYS.contains(String.valueOf(k)) && !Set.of("height", "title").contains(String.valueOf(k))) {
                        return null;                                       // as the compile: a key outside the form, the page does not compile
                    }
                }
                Map<String, Object> state = p.get("state") instanceof Map<?, ?> st ? (Map<String, Object>) st : Map.of();
                out.put(String.valueOf(p.get("id")), com.ash.drishtiplatform.rachana.app.CodeDeclarations.stored(String.valueOf(p.get("id")),
                        String.valueOf(p.get("bundle")), String.valueOf(p.get("why")), String.valueOf(p.get("alt")), (Map<String, ?>) p.get("reads"),
                        (List<String>) state.get("in"), (List<String>) state.get("out"), (Map<String, ?>) p.get("emits"), (List<String>) p.get("actions"),
                        (Map<String, ?>) p.get("on")));
            }
        }
        return out;
    }

    static SandboxSettings settings() {
        return SandboxSettings.defaults(List.of("sutra", "code"), SANDBOX, CONSOLE);
    }

    @BeforeEach
    void setUp() {
        tokens = new FrameToken("test-secret-that-is-at-least-32-bytes-long".getBytes(StandardCharsets.UTF_8));
        apps = new GenUiApps(db(), appClock::incrementAndGet, rights, checker());
        Map<String, byte[]> files = elementsFiles();
        sandbox = service(settings(), files::get);
        app = name();
        GenUiApps.Version v = approved(folder(app, codePanel(bundleName(SCRIPT))));
        version = v.hash().substring(0, 32);
        publish(SCRIPT, declaration(bundleName(SCRIPT)));
    }

    GenUiApps.Version approved(Map<String, String> files) {
        GenUiAppCheck.Result r = checker().check(ANA, files, Map.of("model", "test"));
        assertThat(r.problems()).as("problems").isEmpty();
        GenUiApps.Version d = apps.store(ANA, r, null, "first");
        apps.propose(ANA, d.app(), d.hash(), "please");
        return apps.approve(COD, d.app(), d.hash(), "ok");
    }

    static ObjectNode declaration(String bundle) {
        ObjectNode d = JSON.createObjectNode();
        d.put("id", "curve");
        d.put("kind", "code");
        d.put("bundle", bundle);
        d.put("why", "drag points on a curve to set the limit");
        d.put("alt", "Limit curve");
        d.set("reads", JSON.valueToTree(Map.of("rows", "lim", "many", "big", "ided", "keyed")));
        d.set("state", JSON.valueToTree(Map.of("in", List.of("desk"), "out", List.of("picked"))));
        d.set("emits", JSON.valueToTree(Map.of("pick", Map.of("name", "text"))));
        d.set("actions", JSON.valueToTree(List.of("var-limit.explain-breach", "var-limit.request-increase")));
        return d;
    }

    Map<String, Object> publish(String script, ObjectNode decl) {
        return sandbox.publish(ANA, script, decl);
    }

    ObjectNode names() {
        ObjectNode o = JSON.createObjectNode();
        o.put("app", app);
        o.put("version", version);
        o.put("page", "list");
        o.put("panel", "curve");
        return o;
    }

    ObjectNode read(String name, int start, int size, Map<String, Object> bind) {
        ObjectNode o = names();
        o.put("mid", "AAAAAAAAAAAAAAAAAAAAAA");
        o.put("call", "read");
        o.put("name", name);
        o.set("window", JSON.valueToTree(Map.of("start", start, "size", size)));
        o.set("bind", JSON.valueToTree(bind));
        return o;
    }

    ObjectNode request(String action, Map<String, Object> input) {
        ObjectNode o = names();
        o.put("mid", "AAAAAAAAAAAAAAAAAAAAAA");
        o.put("call", "request");
        o.put("action", action);
        o.set("input", JSON.valueToTree(input));
        return o;
    }

    static Map<String, Object> explainInput() {
        return Map.of("entity", "VL-1", "input", Map.of("explanation", SECRET_INPUT));
    }

    static String code(Runnable r) {
        try {
            r.run();
        } catch (SandboxService.Refusal e) {
            return e.code();
        } catch (SandboxData.Refused e) {
            return e.code();
        }
        return "ok";
    }

    Map<String, Object> mount(Principal who) {
        return sandbox.mount(who, names(), CONSOLE);
    }

    static String token(Map<String, Object> mounted) {
        String frame = (String) mounted.get("frame");
        assertThat(frame).startsWith(SANDBOX + "/frame/v1/");
        return frame.substring((SANDBOX + "/frame/v1/").length());
    }

    static SandboxService.FrameFacts good() {
        return new SandboxService.FrameFacts("cross-site", "iframe", "0", "0", false, false);
    }

    String allAudit() {
        StringBuilder b = new StringBuilder();
        events.forEach(e -> b.append(e.user()).append(' ').append(e.action()).append(' ').append(e.kind()).append(' ').append(e.entityId()).append(' ')
                .append(e.detail()).append('\n'));
        return b.toString();
    }

    // ---- 4.2 rule 1: the stored panel, never the message ----------------------------------------------------------------------------

    @Test
    void aForgedDeclarationInTheBodyChangesNothing() {
        ObjectNode forged = read("rows", 0, 10, Map.of());
        forged.set("panel_declaration", declaration("sha256:" + "0".repeat(64)));
        assertThat(code(() -> sandbox.bridge(RIA, forged))).as("a key outside the schema").isEqualTo("BR-400");
        ObjectNode mountForged = names();
        mountForged.set("reads", JSON.valueToTree(Map.of("secret", "other_table")));
        assertThat(code(() -> sandbox.mount(RIA, mountForged, CONSOLE))).isEqualTo("BR-400");
        assertThat(code(() -> sandbox.bridge(RIA, read("secret", 0, 10, Map.of())))).as("a read the stored panel does not declare").isEqualTo("BR-403");
        assertThat(reads).isEmpty();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) sandbox.bridge(RIA, read("rows", 0, 10, Map.of())).get("rows");
        assertThat(rows).hasSize(3);
        assertThat(reads).singleElement().satisfies(r -> assertThat(r[1]).as("the page's stored entry").isEqualTo(Map.of("table", "limits")));
    }

    @Test
    void aDraftExistsOnlyForItsAuthorAndARetiredOneForNobody() {
        String n = name();
        GenUiAppCheck.Result r = checker().check(ANA, folder(n, codePanel(bundleName(SCRIPT))), Map.of());
        GenUiApps.Version d = apps.store(ANA, r, null, "draft");
        ObjectNode body = read("rows", 0, 10, Map.of());
        body.put("app", n);
        body.put("version", d.hash().substring(0, 32));
        assertThat(code(() -> sandbox.bridge(RIA, body))).isEqualTo("BR-404");
        assertThat(code(() -> sandbox.bridge(COD, body))).as("an approver before the proposal").isEqualTo("BR-404");
        assertThat(code(() -> sandbox.bridge(ANA, body))).isEqualTo("ok");
        ObjectNode m = names();
        m.put("app", n);
        m.put("version", d.hash().substring(0, 32));
        assertThat(code(() -> sandbox.mount(RIA, m, CONSOLE))).isEqualTo("SBX-107");
        Map<String, Object> mine = sandbox.mount(ANA, m, CONSOLE);
        assertThat(mine).containsEntry("review", "not-reviewed");
        assertThat(code(() -> sandbox.bridge(RIA, read("rows", 0, 10, Map.of())))).as("the approved version is the reader's").isEqualTo("ok");
        apps.retire(COD, app, "gone");
        assertThat(code(() -> sandbox.bridge(RIA, read("rows", 0, 10, Map.of())))).isEqualTo("BR-404");
        assertThat(code(() -> sandbox.bridge(ANA, read("rows", 0, 10, Map.of())))).as("retired: nobody, the author neither").isEqualTo("BR-404");
    }

    @Test
    void aStoredPanelOutsideTheStoredFormIsNotOffered() {
        String n = name();
        approved(folder(n, codePanel(bundleName(SCRIPT)) + "    colour: red\n"));
        ObjectNode m = names();
        m.put("app", n);
        m.put("version", apps.approvedHash(n).substring(0, 32));
        assertThat(code(() -> sandbox.mount(RIA, m, CONSOLE))).as("a page the compile refuses offers no panel").isEqualTo("SBX-107");
        assertThat(code(() -> sandbox.mount(RIA, names(), CONSOLE))).isEqualTo("ok");
        ObjectNode shortVer = names();
        shortVer.put("version", version.substring(0, 12));
        assertThat(code(() -> sandbox.mount(RIA, shortVer, CONSOLE))).as("a prefix under 16 characters names nothing").isEqualTo("SBX-107");
    }

    // ---- 4.2 rule 2: reads, as the caller ----------------------------------------------------------------------------------------

    @Test
    void twoPeopleWithDifferentRightsGetDifferentAnswersToTheSameBody() {
        ObjectNode body = read("rows", 0, 10, Map.of("desk", "rates"));
        Map<String, Object> mine = sandbox.bridge(RIA, body);
        assertThat(mine).containsEntry("ok", true).containsEntry("total", 3L);
        assertThat(code(() -> sandbox.bridge(RAE, body))).as("the same body, a person who may not read the table").isEqualTo("BR-403");
        assertThat(reads).extracting(r -> r[0]).containsExactly("ria", "rae");
        assertThat(sandbox.bridge(RIA, body)).as("asked again: nothing kept from the other person").isEqualTo(mine);
    }

    @Test
    void theWindowAndTheBindAreHeldToTheirTypes() {
        assertThat(code(() -> sandbox.bridge(RIA, read("rows", 0, 501, Map.of())))).isEqualTo("BR-400");
        assertThat(code(() -> sandbox.bridge(RIA, read("rows", -1, 5, Map.of())))).isEqualTo("BR-400");
        assertThat(code(() -> sandbox.bridge(RIA, read("rows", 0, 5, Map.of("desk", 7))))).as("text expected").isEqualTo("BR-422");
        assertThat(code(() -> sandbox.bridge(RIA, read("rows", 0, 5, Map.of("day", "29/12/2026"))))).isEqualTo("BR-422");
        assertThat(code(() -> sandbox.bridge(RIA, read("rows", 0, 5, Map.of("nobody", "x"))))).as("a state the page does not declare").isEqualTo("BR-422");
        Map<String, Object> nul = new LinkedHashMap<>();
        nul.put("desk", null);
        nul.put("count", 3);
        nul.put("day", "2026-12-29");
        assertThat(code(() -> sandbox.bridge(RIA, read("rows", 0, 5, nul)))).isEqualTo("ok");
        assertThat(code(() -> sandbox.bridge(RIA, read("rows", 7, 5, Map.of())))).as("an answer over 1 MB").isEqualTo("BR-413");
    }

    /** A data entry is {@code {table}} with an optional {@code key} (Rachana 1.12): read whole as the caller; anything more is refused. */
    @Test
    void anEntryWithAKeyIsReadAndAnyOtherKeyIsRefused() {
        assertThat(code(() -> sandbox.bridge(RIA, read("ided", 0, 10, Map.of())))).isEqualTo("ok");
        assertThat(reads).singleElement().satisfies(r -> assertThat(r[1]).isEqualTo(Map.of("table", "limits", "key", List.of("LIMIT_ID", "DESK"))));
        assertThat(SandboxData.table(Map.of("table", "limits"))).isEqualTo("limits");
        assertThat(SandboxData.table(Map.of("table", "limits", "key", "LIMIT_ID"))).isEqualTo("limits");
        assertThat(SandboxData.table(Map.of("table", "limits", "key", List.of("LIMIT_ID", "DESK")))).isEqualTo("limits");
        Map<String, Object> nullKey = new LinkedHashMap<>();
        nullKey.put("table", "limits");
        nullKey.put("key", null);
        for (Map<String, Object> bad : List.<Map<String, Object>>of(Map.of("table", "limits", "where", "DESK = 'x'"), Map.of("table", "limits", "limit", 5),
                Map.of("table", "limits", "key", "LIMIT_ID", "as", "other"), Map.of("table", "limits", "args", Map.of("d", 1)), Map.of("key", "LIMIT_ID"),
                Map.of("table", 7), Map.of("table", " "), Map.of("table", "limits", "key", 7), Map.of("table", "limits", "key", List.of()),
                Map.of("table", "limits", "key", List.of("A", 3)), nullKey)) {
            assertThat(code(() -> SandboxData.table(bad))).as(bad.toString()).isEqualTo("BR-422");
        }
        assertThat(code(() -> SandboxData.table(null))).isEqualTo("BR-422");
    }

    // ---- 4.2 rules 3 and 4: requests and confirmations ---------------------------------------------------------------------------

    @Test
    void aRequestIsOnlyEverAConfirmationOfADeclaredActionThePersonMayDo() {
        assertThat(code(() -> sandbox.bridge(RIA, request("var-limit.sign-off", Map.of())))).as("not declared by the panel").isEqualTo("BR-403");
        assertThat(code(() -> sandbox.bridge(RAE, request("var-limit.explain-breach", explainInput())))).as("not the reader's to do").isEqualTo("BR-403");
        assertThat(code(() -> sandbox.bridge(RIA, request("var-limit.explain-breach", Map.of("entity", "VL-1", "input", Map.of("explanation", "x".repeat(201)))))))
                .as("input outside the contract").isEqualTo("BR-422");
        Map<String, Object> asked = sandbox.bridge(RIA, request("var-limit.explain-breach", explainInput()));
        @SuppressWarnings("unchecked")
        Map<String, Object> c = (Map<String, Object>) asked.get("confirm");
        String token = (String) c.get("token");
        assertThat(token).matches("[A-Za-z0-9_-]{43}");
        assertThat(Base64.getUrlDecoder().decode(token)).as("at least 192 random bits").hasSizeGreaterThanOrEqualTo(24);
        assertThat(c).containsEntry("action", "var-limit.explain-breach").containsEntry("label", "Record a breach explanation").containsEntry("expires", 60)
                .containsEntry("summary", "Record this explanation on the limit's record");
        assertThat(fake.submitted).as("nothing written by a request").isEmpty();
        assertThat(code(() -> sandbox.bridge(RIA, request("var-limit.explain-breach", explainInput())))).as("one open confirmation a person and panel").isEqualTo("BR-409");
        assertThat(code(() -> sandbox.bridge(ANA, request("var-limit.explain-breach", explainInput())))).as("another person's own panel state")
                .isEqualTo("BR-403");
    }

    @Test
    void aConfirmationIsItsPersonsAloneOnceAndInTime() {
        String t1 = confirmToken(RIA, "var-limit.explain-breach", explainInput());
        assertThat(code(() -> sandbox.confirm(ANA, confirm(t1, "approve")))).as("another person's").isEqualTo("BR-410");
        assertThat(code(() -> sandbox.confirm(RIA, confirm("x".repeat(43), "approve")))).as("unknown").isEqualTo("BR-410");
        assertThat(sandbox.confirm(RIA, confirm(t1, "cancel"))).containsEntry("done", false).containsEntry("status", "cancelled");
        assertThat(code(() -> sandbox.confirm(RIA, confirm(t1, "approve")))).as("used").isEqualTo("BR-410");
        String t2 = confirmToken(RIA, "var-limit.explain-breach", explainInput());
        now.addAndGet(61_000);
        assertThat(code(() -> sandbox.confirm(RIA, confirm(t2, "approve")))).as("expired").isEqualTo("BR-410");
        assertThat(fake.submitted).isEmpty();
        String t3 = confirmToken(RIA, "var-limit.explain-breach", explainInput());
        assertThat(sandbox.confirm(RIA, confirm(t3, "approve"))).containsEntry("ok", true).containsEntry("done", true).containsEntry("status", "done");
        assertThat(fake.submitted).as("through the one front door, as the person").hasSize(1);
        assertThat(fake.submitted.get(0).path("entity").asText()).isEqualTo("VL-1");
        String t4 = confirmToken(RIA, "var-limit.request-increase", Map.of("entity", "VL-1", "input", Map.of("temp_limit", 10, "until", "2027-01-02"), "reason", "desk"));
        assertThat(sandbox.confirm(RIA, confirm(t4, "approve"))).containsEntry("done", false).containsEntry("status", "pending-approval");
        assertThat(code(() -> sandbox.confirm(RIA, JSON.valueToTree(Map.of("token", t4, "decision", "maybe"))))).isEqualTo("BR-400");
    }

    @Test
    void anApprovalChecksTheRightsAgainAtTheFrontDoor() {
        String t = confirmToken(RIA, "var-limit.explain-breach", explainInput());
        fake.editors.clear();                                                // the person lost the edit power after the request
        assertThat(code(() -> sandbox.confirm(RIA, confirm(t, "approve")))).isEqualTo("BR-403");
        assertThat(fake.submitted).isEmpty();
    }

    String confirmToken(Principal who, String action, Map<String, Object> input) {
        @SuppressWarnings("unchecked")
        Map<String, Object> c = (Map<String, Object>) sandbox.bridge(who, request(action, input)).get("confirm");
        return (String) c.get("token");
    }

    static JsonNode confirm(String token, String decision) {
        return JSON.valueToTree(Map.of("token", token, "decision", decision));
    }

    // ---- 4.2 rule 5: rates -------------------------------------------------------------------------------------------------------

    @Test
    void ratesArePerPersonApplicationVersionAndPanel() {
        for (int i = 0; i < 120; i++) {
            sandbox.bridge(RIA, read("rows", 0, 1, Map.of()));
        }
        SandboxService.Refusal r = (SandboxService.Refusal) org.assertj.core.api.Assertions.catchThrowable(() -> sandbox.bridge(RIA, read("rows", 0, 1, Map.of())));
        assertThat(r.code()).isEqualTo("BR-429");
        assertThat(r.status()).isEqualTo(429);
        assertThat(code(() -> sandbox.bridge(ANA, read("rows", 0, 1, Map.of())))).as("another person's count is their own").isEqualTo("ok");
        now.addAndGet(60_001);
        assertThat(code(() -> sandbox.bridge(RIA, read("rows", 0, 1, Map.of())))).isEqualTo("ok");
        for (int i = 0; i < 6; i++) {
            String t = confirmToken(RIA, "var-limit.explain-breach", explainInput());
            sandbox.confirm(RIA, confirm(t, "cancel"));
        }
        assertThat(code(() -> sandbox.bridge(RIA, request("var-limit.explain-breach", explainInput())))).isEqualTo("BR-429");
    }

    // ---- 4.2 rule 6 / I17: audit without values ----------------------------------------------------------------------------------

    @Test
    void theAuditHoldsNoRowNoInputValueAndNoWholeToken() {
        Map<String, Object> m = mount(RIA);
        String frameToken = token(m);
        sandbox.frame(frameToken, good());
        sandbox.frame(frameToken, good());
        sandbox.bridge(RIA, read("rows", 0, 10, Map.of("desk", "rates-desk-secret")));
        code(() -> sandbox.bridge(RIA, read("secret", 0, 10, Map.of())));
        String t = confirmToken(RIA, "var-limit.explain-breach", explainInput());
        sandbox.confirm(RIA, confirm(t, "approve"));
        String all = allAudit();
        assertThat(all).contains("genui.code.mount", "genui.code.frame", "genui.code.bridge", "genui.code.request", "genui.code.decision")
                .contains("mid=" + m.get("mid")).contains("bundle=" + bundleName(SCRIPT)).contains("code=FRAME-409").contains("code=BR-403");
        assertThat(all).doesNotContain(ROW_VALUE).doesNotContain(SECRET_INPUT).doesNotContain("rates-desk-secret").doesNotContain(frameToken)
                .doesNotContain(frameToken.substring(0, frameToken.indexOf('.'))).doesNotContain(t);
    }

    // ---- 4.3 / 4.4 / I13: the frame token and the frame table --------------------------------------------------------------------

    @Test
    void aFrameIsServedOnceToAGoodTokenWithExactlyTheContractsHeaders() {
        Map<String, Object> m = mount(RIA);
        assertThat(m).containsEntry("ok", true).containsEntry("contract", "1.0").containsEntry("review", "approved");
        assertThat((String) m.get("mid")).matches("[A-Za-z0-9_-]{22}");
        String t = token(m);
        assertThat(t.length()).isLessThanOrEqualTo(1024);
        SandboxService.FrameAnswer a = sandbox.frame(t, good());
        assertThat(a.status()).isEqualTo(200);
        assertThat(a.headers()).containsOnlyKeys("Content-Type", "Cache-Control", "Referrer-Policy", "X-Content-Type-Options", "Cross-Origin-Opener-Policy",
                "Permissions-Policy", "Content-Security-Policy");
        assertThat(a.headers()).containsEntry("Content-Type", "text/html; charset=utf-8").containsEntry("Cache-Control", "no-store")
                .containsEntry("Referrer-Policy", "no-referrer").containsEntry("X-Content-Type-Options", "nosniff").containsEntry("Cross-Origin-Opener-Policy", "same-origin")
                .containsEntry("Permissions-Policy", "camera=(), microphone=(), geolocation=(), usb=(), serial=(), hid=(), bluetooth=(), payment=(), clipboard-read=(), "
                        + "clipboard-write=(), display-capture=(), fullscreen=(), publickey-credentials-get=()");
        assertThat(sandbox.frame(t, good()).body()).as("replayed").isEqualTo("FRAME-409");
        assertThat(a.body()).doesNotContain(ROW_VALUE).doesNotContain("test-secret");
    }

    /** I15: the policy equals the contract's text byte for byte apart from the hashes and {@code anc}. */
    @Test
    void thePolicyIsTheContractsTextByteForByte() throws Exception {
        SandboxService.FrameAnswer a = sandbox.frame(token(mount(RIA)), good());
        String contract = "default-src 'none'; script-src 'sha256-{nodes.js}' 'sha256-{frame.js}'; worker-src blob:; style-src 'sha256-{frame.css}'; "
                + "img-src 'none'; font-src 'none'; connect-src 'none'; media-src 'none'; object-src 'none'; frame-src 'none'; child-src 'none'; "
                + "manifest-src 'none'; form-action 'none'; base-uri 'none'; frame-ancestors {anc}; sandbox allow-scripts; "
                + "require-trusted-types-for 'script'; trusted-types drishti-boot; webrtc 'block'";
        String expected = contract.replace("{nodes.js}", b64sha(NODES_JS)).replace("{frame.js}", b64sha(FRAME_JS)).replace("{frame.css}", b64sha(FRAME_CSS)).replace("{anc}", CONSOLE);
        assertThat(a.headers().get("Content-Security-Policy")).isEqualTo(expected);
        for (String never : List.of("unsafe-inline", "unsafe-eval", "wasm-unsafe-eval", "strict-dynamic", "report-uri", "report-to")) {
            assertThat(a.headers().get("Content-Security-Policy")).doesNotContain(never);
        }
    }

    static String b64sha(String s) {
        return Base64.getEncoder().encodeToString(Hashes.of(Hashes.SHA_256, s));
    }

    @Test
    void everyRowOfTheFrameTableRefusesAsWritten() {
        String t = token(mount(RIA));
        for (SandboxService.FrameFacts f : List.of(new SandboxService.FrameFacts("same-site", "iframe", "0", "0", false, false),
                new SandboxService.FrameFacts(null, "iframe", "0", "0", false, false), new SandboxService.FrameFacts("cross-site", "document", "0", "0", false, false),
                new SandboxService.FrameFacts("cross-site", "iframe", "1", "0", false, false), new SandboxService.FrameFacts("cross-site", "iframe", "0", "1", false, false),
                new SandboxService.FrameFacts("cross-site", "iframe", "0", "0", true, false), new SandboxService.FrameFacts("cross-site", "iframe", "0", "0", false, true))) {
            SandboxService.FrameAnswer a = sandbox.frame(t, f);
            assertThat(a.status()).as(f.toString()).isEqualTo(403);
            assertThat(a.body()).isEqualTo("FRAME-403");
            assertThat(a.headers()).containsEntry("Content-Type", "text/plain; charset=utf-8").doesNotContainKey("Set-Cookie");
        }
        assertThat(sandbox.status().get("reason")).as("health turns red: a sibling host").isEqualTo("last frame refused: not cross-site");
        assertThat(sandbox.frame(t, good()).status()).as("the refusals did not use the token").isEqualTo(200);
        assertThat(sandbox.status()).doesNotContainKey("reason");

        String dot = t.substring(0, t.indexOf('.'));
        assertThat(frame(dot + "." + "A".repeat(43))).as("tampered signature").isEqualTo("403 FRAME-401");
        assertThat(frame(t.substring(0, t.length() - 3))).as("truncated").isEqualTo("403 FRAME-401");
        assertThat(frame(dot)).as("one part").isEqualTo("403 FRAME-401");
        assertThat(frame("x".repeat(1025))).isEqualTo("403 FRAME-401");
        FrameToken other = new FrameToken("another-secret-that-is-at-least-32-bytes".getBytes(StandardCharsets.UTF_8));
        Map<String, Object> m2 = mount(RIA);
        String t2 = token(m2);
        FrameToken.Payload p2 = tokens.verify(t2, now.get() / 1000);
        assertThat(frame(other.mint(p2))).as("signed with another key").isEqualTo("403 FRAME-401");
        String body = new String(Base64.getUrlDecoder().decode(t2.substring(0, t2.indexOf('.'))), StandardCharsets.UTF_8);
        String swapped = Base64.getUrlEncoder().withoutPadding().encodeToString(body.replace("\"panel\":\"curve\"", "\"panel\":\"other\"").getBytes(StandardCharsets.UTF_8));
        assertThat(frame(swapped + t2.substring(t2.indexOf('.')))).as("tampered payload").isEqualTo("403 FRAME-401");

        now.addAndGet(60_000);
        assertThat(frame(t2)).as("expired: exp is iat + token.ttl").isEqualTo("410 FRAME-410");
        now.addAndGet(-60_000);

        Map<String, Object> m3 = mount(RIA);
        standing.remove("ria");
        assertThat(frame(token(m3))).as("the user was disabled").isEqualTo("403 FRAME-423");
        standing.add("ria");

        Map<String, Object> m4 = mount(RIA);
        FrameToken.Payload p4 = tokens.verify(token(m4), now.get() / 1000);
        FrameToken.Payload forgedUser = new FrameToken.Payload(1, p4.mid(), FrameToken.id16("cod"), "", p4.app(), p4.ver(), p4.page(), p4.panel(), p4.bundle(),
                p4.anc(), p4.iat(), p4.exp());
        assertThat(frame(tokens.mint(forgedUser))).as("a mount of another person").isEqualTo("403 FRAME-423");
        FrameToken.Payload unknown = new FrameToken.Payload(1, FrameToken.mid(), p4.sub(), "", p4.app(), p4.ver(), p4.page(), p4.panel(), p4.bundle(), p4.anc(), p4.iat(),
                p4.exp());
        assertThat(frame(tokens.mint(unknown))).as("a mount nobody made").isEqualTo("403 FRAME-423");

        Map<String, Object> m5 = mount(RIA);
        FrameToken.Payload p5 = tokens.verify(token(m5), now.get() / 1000);
        FrameToken.Payload otherAnc = new FrameToken.Payload(1, p5.mid(), p5.sub(), "", p5.app(), p5.ver(), p5.page(), p5.panel(), p5.bundle(), "https://evil.example",
                p5.iat(), p5.exp());
        assertThat(frame(tokens.mint(otherAnc))).as("anc not listed").isEqualTo("409 FRAME-412");
    }

    String frame(String token) {
        SandboxService.FrameAnswer a = sandbox.frame(token, good());
        return a.status() + " " + a.body();
    }

    @Test
    void aBundleIsServedOnlyWhenItsCheckPassedForThatDeclaration() {
        String n = name();
        String script = "drishti.render(drishti.h('span', {}, 'two'));\n";
        approved(folder(n, codePanel(bundleName(script))));
        ObjectNode m = names();
        m.put("app", n);
        m.put("version", apps.approvedHash(n).substring(0, 32));
        String t = token(sandbox.mount(RIA, m, CONSOLE));
        assertThat(frame(t)).as("not in the store").isEqualTo("409 FRAME-412");
        checkOk.set(false);
        assertThat(publish(script, declaration(bundleName(script)))).containsEntry("ok", false);
        checkOk.set(true);
        ObjectNode otherDecl = declaration(bundleName(script));
        otherDecl.put("why", "a declaration other than the stored one");
        assertThat(publish(script, otherDecl)).containsEntry("ok", true);
        assertThat(frame(token(sandbox.mount(RIA, m, CONSOLE)))).as("passed for another declaration only").isEqualTo("409 FRAME-412");
        assertThat(publish(script, declaration(bundleName(script)))).containsEntry("ok", true);
        assertThat(frame(token(sandbox.mount(RIA, m, CONSOLE)))).startsWith("200 ");
        assertThatThrownBy(() -> sandbox.publish(RIA, script, declaration(bundleName(script)))).as("genui:code").isInstanceOf(GenUiException.class);
        assertThatThrownBy(() -> sandbox.publish(ANA, script + " ", declaration(bundleName(script)))).as("the declaration names another bundle")
                .isInstanceOf(GenUiException.class);
    }

    /** The installed checker is Rachana's check_code: a good bundle is stored, a hostile one is refused with each problem's place. */
    @Test
    void theInstalledCheckerIsRachanasCheckCode() {
        CodeCheck installed = new com.ash.drishtiplatform.framework.server.genui.codecheck.CodeCheckConfiguration().codeCheck(settings());
        assertThat(installed).isInstanceOf(com.ash.drishtiplatform.framework.server.genui.codecheck.RachanaCodeCheck.class);
        assertThat(installed.version()).startsWith("rachana-check-code/");
        SandboxService real = service(settings(), elementsFiles()::get, installed);
        String good = "(function () {\n  drishti.read(\"rows\").then((r) => drishti.render(drishti.h(\"span\", { class: \"dr-num\" }, String(r.total))));\n"
                + "  drishti.ready();\n})();\n";
        assertThat(real.publish(ANA, good, declaration(bundleName(good)))).containsEntry("ok", true).containsKey("facts");
        @SuppressWarnings("unchecked")
        Map<String, Object> goodDecl = JSON.convertValue(declaration(bundleName(good)), Map.class);
        assertThat(new BundleStore(db(), now::get).facts(bundleName(good), CodePanels.hash(goodDecl))).as("A3: the facts are recorded with the pass")
                .hasValueSatisfying(f -> assertThat(f).startsWith("{").contains("inputEvents"));
        String hostile = "(function () {\n  drishti.read(\"positions\");\n  fetch(\"https://example.org/\");\n})();\n";
        Map<String, Object> out = real.publish(ANA, hostile, declaration(bundleName(hostile)));
        assertThat(out).containsEntry("ok", false);
        assertThat(out.get("problems").toString()).contains("RCH-2193").contains("RCH-2191").contains("line=2").contains("line=3");
        String bom = "\uFEFF(function () { drishti.ready(); })();";
        assertThatThrownBy(() -> real.publish(ANA, bom, declaration(bundleName(bom)))).isInstanceOf(GenUiException.class).hasMessageContaining("byte-order mark");
    }

    /**
     * RGK-212: the application check reads the ladder from Rachana's check_code report of the panel's stored
     * bundle; a bundle that draws without interaction is refused, one that hears an input event passes, one not stored is never judged.
     */
    @Test
    void theLadderIsReadFromCheckCodesReport() {
        CodeCheck installed = new com.ash.drishtiplatform.framework.server.genui.codecheck.CodeCheckConfiguration().codeCheck(settings());
        SandboxService real = service(settings(), elementsFiles()::get, installed);
        String still = "(function () {\n  drishti.read(\"rows\").then((r) => drishti.render(drishti.h(\"span\", {}, String(r.total))));\n  drishti.ready();\n})();\n";
        String live = "(function () {\n  drishti.render(drishti.h(\"button\", { on: { click: () => drishti.emit(\"pick\", { name: \"a\" }) } }, \"pick\"));\n"
                + "  drishti.ready();\n})();\n";
        assertThat(real.publish(ANA, still, declaration(bundleName(still)))).containsEntry("ok", true);
        assertThat(real.publish(ANA, live, declaration(bundleName(live)))).containsEntry("ok", true);
        @SuppressWarnings("unchecked")
        Map<String, Object> stillDecl = JSON.convertValue(declaration(bundleName(still)), Map.class);
        CodeCheck.Result report = installed.check(still, stillDecl);
        assertThat(report.ladder()).as("the adapter keeps the report's ladder and facts").isNotNull();
        assertThat(report.facts()).containsKeys("inputEvents", "capture", "canvas", "measure", "interactive");
        assertThat(report.declaration()).startsWith("sha256:");
        GenUiAppCheck check = checker().ladder(GenUiConfiguration.ladder(GenUiSandboxBridgeTest::compiled, () -> installed, () -> new BundleStore(db(), now::get)));

        GenUiAppCheck.Result refused = check.check(ANA, folder(name(), codePanel(bundleName(still))), Map.of());
        assertThat(refused.ok()).isFalse();
        assertThat(refused.problems()).singleElement().satisfies(p -> {
            assertThat(p.code()).isEqualTo("RGK-212");
            assertThat(p.message()).isEqualTo("code panel 'curve': " + report.ladder());
        });
        assertThat(check.check(ANA, folder(name(), codePanel(bundleName(live))), Map.of()).problems()).as("it hears a click").isEmpty();
        assertThat(check.check(ANA, folder(name(), codePanel(bundleName("(function(){})();"))), Map.of()).problems()).as("not stored: not judged").isEmpty();
    }

    /** The store's declaration hash is Rachana's one canonical form, whatever order the keys and the order-free lists come in. */
    @Test
    void theDeclarationHashIsRachanasCanonicalForm() {
        @SuppressWarnings("unchecked")
        Map<String, Object> d = JSON.convertValue(declaration(bundleName(SCRIPT)), Map.class);
        Map<String, Object> reordered = new TreeMap<>(java.util.Comparator.reverseOrder());
        reordered.putAll(d);
        reordered.put("actions", List.of("var-limit.request-increase", "var-limit.explain-breach"));
        assertThat(CodePanels.hash(reordered)).isEqualTo(CodePanels.hash(d)).matches("[0-9a-f]{64}");
        assertThat("sha256:" + CodePanels.hash(d)).isEqualTo(com.ash.drishtiplatform.rachana.code.CheckCode.declarationHash(d));
    }

    @Test
    void noCheckerInstalledAcceptsNoBundle() {
        assertThat(CodeCheck.NONE.check(SCRIPT, Map.of()).ok()).isFalse();
    }

    /** I16: a bundle holding {@code </script>}, {@code <!--} or U+2028 does not end its element. */
    @Test
    void theDataBlocksCannotEndTheirElements() {
        String n = name();
        String script = "var a = '</script><script>alert(1)</script><!-- \u2028 \u2029 & <b>';\ndrishti.ready();\n";
        approved(folder(n, codePanel(bundleName(script))));
        publish(script, declaration(bundleName(script)));
        ObjectNode m = names();
        m.put("app", n);
        m.put("version", apps.approvedHash(n).substring(0, 32));
        String html = sandbox.frame(token(sandbox.mount(RIA, m, CONSOLE)), good()).body();
        assertThat(html.split("</script>", -1)).as("config, vocabulary, bundle, the node builder and the frame runtime: five elements").hasSize(6);
        assertThat(html).doesNotContain("<!--").doesNotContain("\u2028").doesNotContain("\u2029").doesNotContain("<b>");
        int at = html.indexOf("id=\"drishti-bundle\" data-sha256=\"") + "id=\"drishti-bundle\" data-sha256=\"".length();
        String worker = PRELUDE + "\n;\n" + script;
        assertThat(html.substring(at, at + 64)).isEqualTo(hex(worker.getBytes(StandardCharsets.UTF_8)));
        String block = html.substring(html.indexOf('>', at) + 1, html.indexOf("</script>", at));
        try {
            assertThat(JSON.readTree(block).textValue()).as("the block decodes to the worker text exactly").isEqualTo(worker);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        assertThat(html).startsWith("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"utf-8\"><title>Limit curve</title><style>" + FRAME_CSS + "</style></head>");
        assertThat(html).as("the node builder, then the frame runtime: the last two scripts").endsWith("<script>" + NODES_JS + "</script><script>" + FRAME_JS + "</script></body></html>");
        assertThat(html.indexOf(NODES_JS)).isLessThan(html.indexOf(FRAME_JS)).isGreaterThan(html.indexOf("id=\"drishti-bundle\""));
        assertThat(html).contains("<script type=\"application/json\" id=\"drishti-vocabulary\">").doesNotContain("\"never\"").doesNotContain("specialKinds");
    }

    // ---- 4.5: status, health, settings -------------------------------------------------------------------------------------------

    @Test
    void statusSaysWhyTheSandboxIsOrIsNotAvailable() {
        assertThat(sandbox.status()).containsEntry("ok", true).containsEntry("origin", SANDBOX).containsEntry("contract", "1.0");
        assertThat(sandbox.now(SANDBOX).ok()).isTrue();
        Map<String, byte[]> files = elementsFiles();
        assertThat(service(SandboxSettings.defaults(List.of("sutra"), SANDBOX, CONSOLE), files::get).status()).containsEntry("code", "SBX-100");
        assertThat(service(SandboxSettings.defaults(List.of("sutra", "code"), "", CONSOLE), files::get).status()).containsEntry("code", "SBX-101");
        assertThat(service(SandboxSettings.defaults(List.of("sutra", "code"), SANDBOX, ""), files::get).status()).containsEntry("code", "SBX-105");
        for (String bad : List.of("https://console.example.test", "https://a.console.example.test", "http://sbx.example.test", "https://sbx.example.test/frame")) {
            SandboxService s = service(SandboxSettings.defaults(List.of("sutra", "code"), bad, CONSOLE), files::get);
            assertThat(s.status()).as(bad).containsEntry("ok", false).containsEntry("code", "SBX-102");
        }
        assertThat(service(SandboxSettings.defaults(List.of("sutra", "code"), "http://127.0.0.1:19611", "http://localhost:19610"), files::get).status())
                .as("http on a loopback address, development only").containsEntry("ok", true);
        Map<String, byte[]> tampered = elementsFiles();
        tampered.put(SandboxFiles.FRAME_JS, "/* changed */".getBytes(StandardCharsets.UTF_8));
        SandboxService broken = service(settings(), tampered::get);
        assertThat(broken.status()).containsEntry("ok", false).containsEntry("code", "BR-503");
        assertThat(broken.healthWords()).contains("does not match");
        assertThat(broken.now(SANDBOX).ok()).isFalse();
        assertThat(service(settings(), x -> null).status()).containsEntry("code", "BR-503");
        Map<String, byte[]> noNodes = elementsFiles();                         // the split frame: a release without the node builder serves no frame
        noNodes.remove(SandboxFiles.NODES_JS);
        SandboxService withoutNodes = service(settings(), noNodes::get);
        assertThat(withoutNodes.status()).containsEntry("ok", false).containsEntry("code", "BR-503");
        assertThat(withoutNodes.healthWords()).contains(SandboxFiles.NODES_JS).contains("missing");
        Map<String, byte[]> badNodes = elementsFiles();
        badNodes.put(SandboxFiles.NODES_JS, "/* another builder */".getBytes(StandardCharsets.UTF_8));
        assertThat(service(settings(), badNodes::get).healthWords()).as("checked against its manifest entry").contains(SandboxFiles.NODES_JS).contains("does not match");
        assertThat(broken.frame("x.y", good()).body()).isEqualTo("FRAME-503");
        assertThat(code(() -> broken.bridge(RIA, read("rows", 0, 1, Map.of())))).isEqualTo("BR-503");
        SandboxSettings prod = SandboxSettings.of(List.of("sutra", "code"), SANDBOX, CONSOLE, 60, 60, true, true, "chromium>=156", 3, 262_144, 5000, 3000, 480, 120, 6);
        assertThat(prod.problems()).contains("harness mode is on and the site is marked production");
        GenUiLayers layers = new GenUiLayers(List.of("sutra", "code"), () -> broken.now(SANDBOX), () -> true);
        assertThat(layers.why("code")).contains("does not match");
    }

    @Test
    void mountIsRefusedToAConsoleOriginThatIsNotListed() {
        assertThat(code(() -> sandbox.mount(RIA, names(), "https://other.example.test"))).isEqualTo("SBX-105");
        assertThat(code(() -> sandbox.mount(RIA, names(), null))).isEqualTo("SBX-105");
        Map<String, Object> m = mount(RIA);
        @SuppressWarnings("unchecked")
        Map<String, Object> panel = (Map<String, Object>) m.get("panel");
        assertThat(panel).containsEntry("id", "curve").containsEntry("alt", "Limit curve").containsEntry("bundle", bundleName(SCRIPT)).containsEntry("height", 240)
                .containsKey("reads");
        assertThat(panel.get("reads")).asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST).containsExactlyInAnyOrder("rows", "many", "ided");
        assertThat(panel.get("state")).isEqualTo(Map.of("in", Map.of("desk", "text"), "out", Map.of("picked", "text")));
        assertThat(panel.get("actions")).isEqualTo(List.of(Map.of("name", "var-limit.explain-breach", "label", "Record a breach explanation"),
                Map.of("name", "var-limit.request-increase", "label", "Request a temporary limit increase")));
        assertThat(m.toString()).doesNotContain(ROW_VALUE);
        @SuppressWarnings("unchecked")
        Map<String, Object> raeMount = (Map<String, Object>) mount(RAE).get("panel");
        assertThat(raeMount.get("actions")).as("actions the reader may not do are not offered").isEqualTo(List.of());
    }

    @Test
    void theTokenIsMintedForTheCallerOnlyAndNeverHoldsAName() throws Exception {
        String t = token(mount(RIA));
        String payload = new String(Base64.getUrlDecoder().decode(t.substring(0, t.indexOf('.'))), StandardCharsets.UTF_8);
        assertThat(payload).doesNotContain("ria").contains("\"sub\":\"" + FrameToken.id16("ria") + "\"").contains("\"sid\":\"\"");
        assertThat(JSON.readTree(payload).fieldNames()).toIterable().containsExactly("v", "mid", "sub", "sid", "app", "ver", "page", "panel", "bundle", "anc", "iat", "exp");
        JsonNode p = JSON.readTree(payload);
        assertThat(p.get("exp").asLong() - p.get("iat").asLong()).isEqualTo(60);
    }

    /** The contract's machine files are held here byte for byte (contract section 11): a drift fails the build. */
    @Test
    void theContractFilesAreTheFrozenOnes() {
        assertThat(hex(resource("genui-l3-contract/declaration-1.schema.json"))).isEqualTo("27fdc9e43a1c8b3e085c8bbbfcfa7475991e09dbc2002842681c29065e8cb6d7");
        assertThat(hex(resource("genui-l3-contract/http-1.schema.json"))).isEqualTo("1e828a5651b3588ca5c2047c0be16cbdc6afda077056fa24f14360045902eb4b");
        assertThat(hex(resource("genui-l3-contract/messages-1.schema.json"))).isEqualTo("134a79769372b748db1bbff27be803bde6811fb163e6821cd39bb297ff2c057f");
        assertThat(hex(resource("genui-l3-contract/render-vocabulary-1.json"))).isEqualTo("7bb7da52743f97de357865c88ae663f42fb370e771289e5294488db9f030810d");
    }

    @Test
    void theCompiledFormIsKeptUnderTheCompilesStampAndANullIsNeverKept() {
        java.util.concurrent.atomic.AtomicInteger asked = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicReference<String> stamp = new java.util.concurrent.atomic.AtomicReference<>("modules-1");
        java.util.concurrent.atomic.AtomicBoolean compiles = new java.util.concurrent.atomic.AtomicBoolean(true);
        CodePanels panels = new CodePanels(apps, (files, page) -> {
            asked.incrementAndGet();
            return compiles.get() ? compiled(files, page) : null;
        }, stamp::get);
        assertThat(panels.find(ANA, app, version, "list", "curve")).isPresent();
        assertThat(panels.find(ANA, app, version, "list", "curve")).isPresent();
        assertThat(asked.get()).as("one compile while nothing it depends on changed").isEqualTo(1);
        stamp.set("modules-2");                                                // a module or its contracts changed: compiled again
        assertThat(panels.find(ANA, app, version, "list", "curve")).isPresent();
        assertThat(asked.get()).isEqualTo(2);
        stamp.set("modules-3");
        compiles.set(false);
        assertThat(panels.find(ANA, app, version, "list", "curve")).as("the page does not compile under this grammar").isEmpty();
        assertThat(panels.find(ANA, app, version, "list", "curve")).isEmpty();
        assertThat(asked.get()).as("a null is asked again, never kept").isEqualTo(4);
        compiles.set(true);
        assertThat(panels.find(ANA, app, version, "list", "curve")).as("once it compiles again it is served").isPresent();
    }

    @Test
    void theRealStampHoldsStillWhileNothingChangesSoTheCacheHits() {
        // the host builds a new ActionContracts at each call; the stamp is its content, so two calls give one stamp
        GenUiAppCompiler real = GenUiAppCompiler.drishti(actions::rachanaContracts, GenUiElementsSource.none());
        assertThat(actions.rachanaContracts()).isNotSameAs(actions.rachanaContracts());
        assertThat(actions.rachanaContracts().names()).isNotEmpty();
        assertThat(real.stamp()).isEqualTo(real.stamp()).matches("[0-9a-f]{64}");
        assertThat(real.stamp()).as("the contracts are in it").isNotEqualTo(GenUiAppCompiler.drishti(com.ash.drishtiplatform.rachana.app.ActionContracts::empty,
                GenUiElementsSource.none()).stamp());
        java.util.concurrent.atomic.AtomicInteger asked = new java.util.concurrent.atomic.AtomicInteger();
        CodePanels panels = new CodePanels(apps, (files, page) -> {
            asked.incrementAndGet();
            return compiled(files, page);
        }, real::stamp);
        for (int i = 0; i < 3; i++) {
            assertThat(panels.find(ANA, app, version, "list", "curve")).isPresent();
        }
        assertThat(asked.get()).as("one compile under the real stamp").isEqualTo(1);
    }

    // ---- harness mode (the containment suite): one route, one mount field, one serve-path lock ------------------------------------

    static final String AUDIT_JS = "/* containment audit */ window.__drishtiAudit = function () { return { ok: true }; };";

    static SandboxSettings harnessSettings(boolean production) {
        return SandboxSettings.of(List.of("sutra", "code"), SANDBOX, CONSOLE, 60, 60, true, production, "chromium>=156", 3, 262_144, 5000, 3000, 480, 120, 6);
    }

    /** The Elements files as a release ships them since the audit script joined the frame files. */
    static Map<String, byte[]> elementsFilesWithAudit() {
        Map<String, byte[]> m = elementsFiles();
        m.remove(SandboxFiles.MANIFEST);
        m.put(SandboxFiles.AUDIT, AUDIT_JS.getBytes(StandardCharsets.UTF_8));
        ObjectNode files = JSON.createObjectNode();
        m.forEach((k, v) -> files.put(k, hex(v)));
        ObjectNode manifest = JSON.createObjectNode();
        manifest.put("contract", "1.0");
        manifest.set("files", files);
        m.put(SandboxFiles.MANIFEST, manifest.toString().getBytes(StandardCharsets.UTF_8));
        return m;
    }

    @Test
    void harnessModeIsRefusedExactlyWhenTheSiteIsProduction() {
        assertThat(harnessSettings(true).problems()).containsExactly("harness mode is on and the site is marked production");
        assertThat(harnessSettings(false).problems()).isEmpty();
        assertThat(SandboxSettings.of(List.of("sutra", "code"), SANDBOX, CONSOLE, 60, 60, false, true, "chromium>=156", 3, 262_144, 5000, 3000, 480, 120, 6).problems())
                .as("production without harness mode").isEmpty();
        Map<String, byte[]> files = elementsFilesWithAudit();
        SandboxService prod = service(harnessSettings(true), files::get);
        assertThat(code(() -> prod.mount(RIA, names(), CONSOLE))).as("the code layer answers no request").isNotEqualTo("ok");
    }

    @Test
    void theMountAnswerSaysHarnessOnlyInHarnessModeAndIsAbsentOtherwise() {
        assertThat(mount(RIA)).containsEntry("ok", true).doesNotContainKey("harness");
        Map<String, byte[]> files = elementsFilesWithAudit();
        assertThat(service(settings(), files::get).mount(RIA, names(), CONSOLE)).as("a release's files alone change nothing").doesNotContainKey("harness");
        assertThat(service(harnessSettings(false), files::get).mount(RIA, names(), CONSOLE)).containsEntry("harness", true);
    }

    @Test
    void aFrameDocumentBuiltWithHarnessOffNeverHoldsTheAuditScript() {
        Map<String, byte[]> files = elementsFilesWithAudit();
        SandboxService off = service(settings(), files::get);
        assertThat(off.healthWords()).isEqualTo("ok");
        SandboxService.FrameAnswer a = off.frame(token(off.mount(RIA, names(), CONSOLE)), good());
        assertThat(a.status()).isEqualTo(200);
        assertThat(a.body()).doesNotContain(AUDIT_JS).doesNotContain("__drishtiAudit").doesNotContain("containment audit");
        assertThat(a.headers().get("Content-Security-Policy")).doesNotContain(b64sha(AUDIT_JS));
        SandboxService on = service(harnessSettings(false), files::get);
        assertThat(on.healthWords()).isEqualTo("ok (harness mode: test builds only)");
        SandboxService.FrameAnswer h = on.frame(token(on.mount(RIA, names(), CONSOLE)), good());
        assertThat(h.status()).isEqualTo(200);
        assertThat(h.body()).contains("<script>" + AUDIT_JS + "</script>");
    }

    @Test
    void anUncheckedBundleIsStoredOnlyInHarnessModeAndServedOnlyWhileItLasts() {
        String n = name();
        String hostile = "drishti.render(drishti.h('span', {}, 'unchecked'));\n";
        approved(folder(n, codePanel(bundleName(hostile))));
        ObjectNode m = names();
        m.put("app", n);
        m.put("version", apps.approvedHash(n).substring(0, 32));
        checkOk.set(false);                                                    // the checker would refuse it
        assertThatThrownBy(() -> sandbox.publishUnchecked(ANA, hostile, declaration(bundleName(hostile)))).as("harness mode off")
                .isInstanceOf(GenUiException.class).satisfies(e -> assertThat(((GenUiException) e).status()).isEqualTo(404));
        assertThat(frame(token(sandbox.mount(RIA, m, CONSOLE)))).isEqualTo("409 FRAME-412");

        Map<String, byte[]> files = elementsFilesWithAudit();
        SandboxService on = service(harnessSettings(false), files::get);
        assertThatThrownBy(() -> on.publishUnchecked(RIA, hostile, declaration(bundleName(hostile)))).as("genui:code still").isInstanceOf(GenUiException.class);
        assertThat(on.publishUnchecked(ANA, hostile, declaration(bundleName(hostile)))).containsEntry("ok", true).containsEntry("bundle", bundleName(hostile));
        String declHash = allAudit().replaceAll("(?s).*harness-bundle [^\\n]* declaration=(\\S+) .*", "$1");
        assertThat(new BundleStore(db(), now::get).checker(bundleName(hostile), declHash)).contains(BundleStore.HARNESS);
        assertThat(new BundleStore(db(), now::get).checker(bundleName(hostile), "sha256:" + "0".repeat(64))).isEmpty();
        assertThat(allAudit()).contains("ana genui.code.harness-bundle genui-code - bundle=" + bundleName(hostile)).contains("checker=harness code=ok");
        assertThat(on.frame(token(on.mount(RIA, m, CONSOLE)), good()).status()).as("served in harness mode").isEqualTo(200);

        events.clear();
        SandboxService.FrameAnswer after = sandbox.frame(token(sandbox.mount(RIA, m, CONSOLE)), good());
        assertThat(after.status() + " " + after.body()).as("the same database after the switch went off").isEqualTo("409 FRAME-412");
        assertThat(allAudit()).contains("genui.code.frame genui-code " + n).contains("checker=harness code=FRAME-412");
        checkOk.set(true);
    }

    /** The settings exactly as the configuration builds them from a site's environment. */
    static SandboxSettings configured(org.springframework.core.env.Environment env) {
        return new com.ash.drishtiplatform.framework.server.genui.sandbox.SandboxConfiguration().sandboxSettings(List.of("sutra", "code"), SANDBOX, CONSOLE, 60, 60,
                true, env, "chromium>=156", 3, 262_144, 5000, 3000, 480, 120, 6);
    }

    @Test
    void harnessModeOnAProdSiteAnswersNoHarnessFieldNoAuditScriptAndNoUncheckedStore() {
        org.springframework.mock.env.MockEnvironment alias = new org.springframework.mock.env.MockEnvironment().withProperty("drishti.profile", "prod");
        org.springframework.mock.env.MockEnvironment spring = new org.springframework.mock.env.MockEnvironment();
        spring.setActiveProfiles("production");
        org.springframework.mock.env.MockEnvironment springProd = new org.springframework.mock.env.MockEnvironment();
        springProd.setActiveProfiles("prod");
        assertThat(configured(new org.springframework.mock.env.MockEnvironment()).production()).as("development").isFalse();
        Map<String, byte[]> files = elementsFilesWithAudit();
        String hostile = "drishti.render(drishti.h('span', {}, 'unchecked'));\n";
        for (org.springframework.mock.env.MockEnvironment env : List.of(alias, spring, springProd)) {
            SandboxSettings s = configured(env);
            assertThat(s.production()).as("production for " + env).isTrue();
            assertThat(s.problems()).contains("harness mode is on and the site is marked production");
            SandboxService prod = service(s, files::get);
            Map<String, Object>[] answer = new Map[1];
            assertThat(code(() -> answer[0] = prod.mount(RIA, names(), CONSOLE))).as("the code layer answers no mount").isNotEqualTo("ok");
            assertThat(answer[0]).as("no mount answer, so no harness field").isNull();
            SandboxService.FrameAnswer f = prod.frame(token(mount(RIA)), good());
            assertThat(f.status() + " " + f.body()).startsWith("503").contains("FRAME-503");
            assertThat(f.body()).doesNotContain(AUDIT_JS).doesNotContain("__drishtiAudit");
            assertThat(String.valueOf(f.headers().get("Content-Security-Policy"))).doesNotContain(b64sha(AUDIT_JS));
            assertThatThrownBy(() -> prod.publishUnchecked(ANA, hostile, declaration(bundleName(hostile)))).as("no unchecked store on production")
                    .isInstanceOf(GenUiException.class).satisfies(e -> assertThat(((GenUiException) e).status()).isEqualTo(404));
        }
    }

    @Test
    void theUncheckedStoreIsRefusedWhileTheSandboxIsDown() {
        String hostile = "drishti.render(drishti.h('span', {}, 'unchecked'));\n";
        SandboxService broken = service(harnessSettings(false), elementsFiles()::get);   // a release without the audit file: broken files
        assertThat(broken.healthWords()).isNotEqualTo("ok (harness mode: test builds only)");
        assertThatThrownBy(() -> broken.publishUnchecked(ANA, hostile, declaration(bundleName(hostile)))).isInstanceOf(GenUiException.class)
                .satisfies(e -> assertThat(((GenUiException) e).status()).isEqualTo(404));
    }

    @Test
    void theHarnessRouteExistsOnlyWithTheSwitchOn() {
        org.springframework.boot.test.context.runner.ApplicationContextRunner runner = new org.springframework.boot.test.context.runner.ApplicationContextRunner()
                .withBean(SandboxService.class, () -> sandbox)
                .withUserConfiguration(com.ash.drishtiplatform.framework.server.genui.sandbox.SandboxHarnessController.class);
        runner.run(c -> assertThat(c).doesNotHaveBean(com.ash.drishtiplatform.framework.server.genui.sandbox.SandboxHarnessController.class));
        runner.withPropertyValues("drishti.genui.enabled=true").run(c -> assertThat(c)
                .doesNotHaveBean(com.ash.drishtiplatform.framework.server.genui.sandbox.SandboxHarnessController.class));
        runner.withPropertyValues("drishti.genui.enabled=true", "drishti.genui.sandbox.harness=false").run(c -> assertThat(c)
                .doesNotHaveBean(com.ash.drishtiplatform.framework.server.genui.sandbox.SandboxHarnessController.class));
        runner.withPropertyValues("drishti.genui.enabled=true", "drishti.genui.sandbox.harness=true").run(c -> assertThat(c)
                .hasSingleBean(com.ash.drishtiplatform.framework.server.genui.sandbox.SandboxHarnessController.class));
    }
}
