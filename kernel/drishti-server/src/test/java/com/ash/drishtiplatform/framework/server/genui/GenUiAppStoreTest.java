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
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * The application artifact: the folder is read and refused by rule (shape, rows never, limits, layers), versions are named by their
 * content, the lock pins what was checked, the lifecycle draft → proposed → approved → retired holds its rules (author only drafts, stale base
 * refused at propose and approve, four eyes, code approver for the code layer), the capability diff is data, and no row is stored.
 */
@Tag("kernel")
class GenUiAppStoreTest {

    @TempDir static java.nio.file.Path dbDir;
    private static HikariDataSource pool;
    private static int seq;

    private final AtomicLong now = new AtomicLong(1_800_000_000_000L);
    private final List<String> layerWords = new ArrayList<>(List.of("sutra"));
    private final AtomicBoolean sandboxUp = new AtomicBoolean(false);
    private boolean signIn = true;

    static final Principal ANA = new Principal("ana", List.of("author"));
    static final Principal BEN = new Principal("ben", List.of("checker"));
    static final Principal CAL = new Principal("cal", List.of("author", "checker"));
    static final Principal RAE = new Principal("rae", List.of("reader"));
    static final Principal COD = new Principal("cod", List.of("checker", "code-approver"));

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
        @Override public boolean signInOn() { return signIn; }
        @Override public boolean mayAuthor(Principal p) { return p.roles().contains("author"); }
        @Override public boolean mayApprove(Principal p) { return p.roles().contains("checker"); }
        @Override public boolean holds(Principal p, String permission) {
            return switch (permission) {
                case "limits.read" -> true;
                case "limits.admin" -> !p.user().equals("rae");
                case GenUiApps.CODE_AUTHOR -> p.user().equals("cal") || p.user().equals("ana");
                case GenUiApps.CODE_APPROVER -> p.roles().contains("code-approver");
                default -> false;
            };
        }
    };

    GenUiAppCheck checker() {
        GenUiLayers layers = new GenUiLayers(layerWords, () -> sandboxUp.get() ? new GenUiLayers.Sandbox(true, null) : new GenUiLayers.Sandbox(false, "the sandbox site answers 503"), () -> signIn);
        return new GenUiAppCheck(p -> p.user().equals("rae") ? Set.of() : Set.of("limit_use", "limits"),
                p -> p.user().equals("rae") ? Map.of() : Map.of("limits.approve", Map.of("module", "banking", "contract", "c1"),
                        "limits.propose", Map.of("module", "banking", "contract", "c2")),
                () -> Map.of("bi.report", "k1"), layers, language, GenUiAppFolder.Limits.defaults()).storable(GenUiAppStoreTest.SITE_ROLES);
    }

    /** The permission names this test site's roles can store (the app check refuses any other). */
    static final java.util.function.Predicate<String> SITE_ROLES = n -> n.startsWith("limits.");

    /** What the compiler says of a folder; a stub: Rachana's own rules are proven in Rachana. */
    final List<GenUiAppFolder.Problem> compileSays = new ArrayList<>();
    GenUiAppCheck.Language language = new GenUiAppCheck.Language() {
        @Override public boolean available() { return true; }
        @Override public List<GenUiAppFolder.Problem> check(Principal who, Map<String, String> files) { return List.copyOf(compileSays); }
    };

    GenUiApps apps() {
        return new GenUiApps(db(), now::incrementAndGet, rights, checker());
    }

    /** A unique application name per test (the database is shared by the tests of this class). */
    static synchronized String name() {
        return "limits-" + (++seq);
    }

    static Map<String, String> folder(String name, String pageBody) {
        Map<String, String> f = new TreeMap<>();
        f.put(name + ".app.yaml", "rachana: 1.10\napp: " + name + "\ntitle: Limits\nrequires: [ limits.read ]\nstart: list\npages:\n"
                + "  list: { sutra: " + name + "-list@1, title: Limits }\n  detail: { sutra: " + name + "-detail@1, requires: limits.admin }\n"
                + "actions: [ limits.propose ]\n");
        f.put("pages/" + name + "-list.sutra.yaml", "rachana: 1.10\nsutra: " + name + "-list\nversion: 1\napp: " + name + "\n" + pageBody);
        f.put("pages/" + name + "-detail.sutra.yaml", "rachana: 1.10\nsutra: " + name + "-detail\nversion: 1\napp: " + name
                + "\ndata:\n  use: { table: limit_use }\npanels:\n  - { id: t, kind: table, rows: $.use }\n");
        f.put("tests/smoke.scenario.yaml", "scenario: smoke\nsteps:\n  - { open: list }\n  - { expect: { panel: t, state: ready } }\n");
        return f;
    }

    static final String PLAIN = "data:\n  lim: { table: limits }\npanels:\n  - { id: t, kind: table, rows: $.lim }\n";

    GenUiAppCheck.Result ok(Principal who, Map<String, String> files) {
        GenUiAppCheck.Result r = checker().check(who, files, Map.of("model", "test"));
        assertThat(r.problems()).as("problems").isEmpty();
        assertThat(r.ok()).isTrue();
        return r;
    }

    static List<String> codes(GenUiAppCheck.Result r) {
        return r.problems().stream().map(GenUiAppFolder.Problem::code).toList();
    }

    // ---- the folder ----------------------------------------------------------------------------------------------------------

    @Test
    void aFolderIsNamedByItsContentAndItsLockPinsWhatWasChecked() {
        String n = name();
        GenUiAppCheck.Result a = ok(ANA, folder(n, PLAIN));
        GenUiAppCheck.Result b = ok(CAL, folder(n, PLAIN));
        assertThat(a.hash()).as("same folder, same server: same version").isEqualTo(b.hash()).matches("[0-9a-f]{64}");
        assertThat(a.lock()).isEqualTo(b.lock()).contains("\"limits.propose\"").contains("\"banking\"").contains("\"c2\"")
                .contains("\"pages/" + n + "-list.sutra.yaml\" : \"1.10\"").doesNotContain("limits.approve").doesNotContain("ana");
        GenUiAppCheck.Result c = ok(ANA, folder(n, PLAIN.replace("id: t", "id: u")));
        assertThat(c.hash()).as("one character more or less is another version").isNotEqualTo(a.hash());
        Map<String, String> withLock = new TreeMap<>(folder(n, PLAIN));
        withLock.put("app.lock", "{\"forged\": true}");
        assertThat(ok(ANA, withLock).hash()).as("a sent lock is dropped: the server writes it").isEqualTo(a.hash());
        GenUiAppFolder.Capability cap = a.folder().capability();
        assertThat(cap.pages()).extracting(GenUiAppFolder.Page::id).containsExactly("list", "detail");
        assertThat(cap.tables()).containsExactly("limit_use", "limits");
        assertThat(cap.actions()).containsExactly("limits.propose");
        assertThat(cap.layers()).containsExactly("sutra");
        assertThat(GenUiAppFolder.Capability.fromJson(cap.toJson())).isEqualTo(cap);
    }

    @Test
    void aPageMayBeSentUnderItsVersionedName() {
        String n = name();
        Map<String, String> f = folder(n, PLAIN);
        String plain = "pages/" + n + "-list.sutra.yaml";
        f.put("pages/" + n + "-list.v1.sutra.yaml", f.remove(plain));
        GenUiAppCheck.Result r = ok(ANA, f);
        assertThat(r.folder().files()).containsKey(plain);
        assertThat(r.hash()).as("the same application under either name").isEqualTo(ok(ANA, folder(n, PLAIN)).hash());

        Map<String, String> wrong = folder(n, PLAIN);
        wrong.put("pages/" + n + "-list.v2.sutra.yaml", wrong.remove(plain));
        GenUiAppCheck.Result refused = checker().check(ANA, wrong, Map.of());
        assertThat(codes(refused)).containsExactly("RGK-202");
        assertThat(refused.problems().get(0).message()).contains("version 2").contains("version 1");

        Map<String, String> twice = folder(n, PLAIN);
        twice.put("pages/" + n + "-list.v1.sutra.yaml", twice.get(plain));
        assertThat(codes(checker().check(ANA, twice, Map.of()))).containsExactly("RGK-202");
    }

    @Test
    void theBuildDocumentsAreCarriedAndNothingElseIs() {
        String n = name();
        Map<String, String> f = folder(n, PLAIN);
        f.put("brief.yaml", "brief: 3\n");
        f.put("plan.yaml", "app-plan: 1\n");
        f.put("README.md", "# Limits\n\nText, not a mapping.\n");
        GenUiAppCheck.Result r = ok(ANA, f);
        assertThat(r.folder().files()).containsKeys("brief.yaml", "plan.yaml", "README.md");
        assertThat(r.folder().roots()).doesNotContainKeys("brief.yaml", "plan.yaml", "README.md");
        assertThat(r.folder().capability().pages()).hasSize(2);

        f.put("notes.md", "x\n");
        assertThat(codes(checker().check(ANA, f, Map.of()))).containsExactly("RGK-202");
    }

    @Test
    void rowsNeverEnterAnApplication() {
        String n = name();
        for (String body : List.of("data:\n  x: { rows: [ { a: 1 } ] }\npanels: []\n", "data:\n  x: { record: { a: 1 } }\npanels: []\n",
                "data:\n  x: { url: \"https://elsewhere.example/x\" }\npanels: []\n", "data:\n  x: somewhere\npanels: []\n")) {
            assertThat(codes(checker().check(ANA, folder(n, body), Map.of()))).as(body).contains("RGK-110");
        }
        Map<String, String> f = folder(n, PLAIN);
        f.put("tests/smoke.scenario.yaml", "scenario: smoke\ngiven:\n  limits:\n    rows: [ { LIMIT: 5 } ]\n");
        assertThat(codes(checker().check(ANA, f, Map.of()))).as("a scenario's data is made by the server").containsExactly("RGK-110");
        f.put("tests/smoke.scenario.yaml", "scenario: smoke\nsteps:\n  - { open: home, expect: { rows: filtered by app.state.owner } }\n");
        assertThat(codes(checker().check(ANA, f, Map.of()))).as("expect rows is an assertion (GenUiScenario.EXPECT), not held data").doesNotContain("RGK-110");
    }

    @Test
    void aFolderThatCannotStandIsRefusedByRule() {
        String n = name();
        Map<String, String> f = folder(n, PLAIN);
        f.remove("pages/" + n + "-detail.sutra.yaml");
        assertThat(codes(checker().check(ANA, f, Map.of()))).containsExactly("RCH-2141");
        f = folder(n, PLAIN);
        f.put("pages/stray.sutra.yaml", "rachana: 1.10\nsutra: stray\napp: " + n + "\npanels: []\n");
        assertThat(codes(checker().check(ANA, f, Map.of()))).as("a page file no page names").containsExactly("RCH-2141");
        f = folder(n, PLAIN);
        f.put("pages/" + n + "-list.sutra.yaml", "rachana: 1.10\nsutra: " + n + "-list\nversion: 1\napp: other\n" + PLAIN);
        assertThat(codes(checker().check(ANA, f, Map.of()))).as("a page of another application").containsExactly("RCH-2141");
        f = folder(n, PLAIN);
        f.put("../etc/passwd", "x");
        assertThat(codes(checker().check(ANA, f, Map.of()))).containsExactly("RGK-202");
        f = folder(n, PLAIN);
        f.put("tests/bin.scenario.yaml", "scenario: x\u0000");
        assertThat(codes(checker().check(ANA, f, Map.of()))).as("text only").containsExactly("RGK-202");
        f = folder(n, PLAIN);
        f.put(n + ".app.yaml", f.get(n + ".app.yaml").replace("rachana: 1.10", "rachana: 1.9"));
        assertThat(codes(checker().check(ANA, f, Map.of()))).containsExactly("RCH-2008");
        f = folder(n, PLAIN);
        f.put(n + ".app.yaml", f.get(n + ".app.yaml") + "panels: []\n");
        assertThat(codes(checker().check(ANA, f, Map.of()))).containsExactly("RCH-2140");
        StringBuilder pages = new StringBuilder("rachana: 1.10\napp: " + n + "\npages:\n");
        Map<String, String> many = new TreeMap<>();
        for (int i = 0; i < 13; i++) {
            pages.append("  p").append(i).append(": { sutra: p").append(i).append("@1 }\n");
            many.put("pages/p" + i + ".sutra.yaml", "rachana: 1.10\nsutra: p" + i + "\napp: " + n + "\npanels: []\n");
        }
        many.put(n + ".app.yaml", pages.toString());
        assertThat(codes(checker().check(ANA, many, Map.of()))).as("13 pages over the limit of 12").containsExactly("RGK-202");
        StringBuilder panels = new StringBuilder("panels:\n");
        for (int i = 0; i < 61; i++) {
            panels.append("  - { id: m").append(i).append(", kind: markdown, text: hi }\n");
        }
        assertThat(codes(checker().check(ANA, folder(n, panels.toString()), Map.of()))).containsExactly("RGK-202");
        assertThat(codes(checker().check(ANA, Map.of(), Map.of()))).containsExactly("RCH-2140");
    }

    @Test
    void tablesAndActionsMustBeOfferedToTheCaller() {
        String n = name();
        assertThat(codes(checker().check(RAE, folder(n, PLAIN), Map.of()))).containsExactly("RGK-111", "RGK-111", "RGK-203");
    }

    // ---- layers --------------------------------------------------------------------------------------------------------------

    static final String ELEMENTS = "panels:\n  - { id: w, kind: el.wizard, alt: Wizard }\n";
    static final String CODE = "profiles: [ code ]\npanels:\n  - { id: curve, kind: code, bundle: \"curve@5f1c\", why: \"drag points on a curve\", alt: Curve }\n";

    @Test
    void aLayerThatIsOffIsRefusedWithItsReason() {
        String n = name();
        GenUiAppCheck.Result r = checker().check(ANA, folder(n, ELEMENTS), Map.of());
        assertThat(codes(r)).containsExactly("RGK-214");
        assertThat(r.problems().get(0).message()).contains("elements layer is off").contains("drishti.genui.layers");
        layerWords.add("elements");
        assertThat(ok(ANA, folder(n, ELEMENTS)).folder().capability().layers()).containsExactly("sutra", "elements");
        assertThat(codes(checker().check(ANA, folder(n, "profiles: [ elements ]\npanels: []\n"), Map.of()))).as("a claim alone counts").isEmpty();

        assertThat(codes(checker().check(ANA, folder(n, CODE), Map.of()))).containsExactly("RGK-214");
        layerWords.add("code");
        GenUiAppCheck.Result down = checker().check(ANA, folder(n, CODE), Map.of());
        assertThat(down.problems().get(0).message()).as("on by the word, but the sandbox is down").contains("needs its sandbox").contains("503");
        sandboxUp.set(true);
        signIn = false;
        GenUiAppCheck.Result noSignIn = checker().check(ANA, folder(n, CODE), Map.of());
        assertThat(codes(noSignIn)).as("sign-in off: four eyes would compare header names only").containsExactly("RGK-214");
        assertThat(noSignIn.problems().get(0).message()).contains("needs sign-in");
        signIn = true;
        GenUiAppCheck.Result up = ok(ANA, folder(n, CODE));
        assertThat(up.folder().capability().code()).singleElement().satisfies(c -> {
            assertThat(c.bundle()).isEqualTo("curve@5f1c");
            assertThat(c.why()).isEqualTo("drag points on a curve");
        });
        assertThat(up.lock()).as("the lock pins the bundle").contains("curve@5f1c");
        assertThat(codes(checker().check(ANA, folder(n, CODE.replace("why: \"drag points on a curve\", ", "")), Map.of()))).as("no why").containsExactly("RGK-213");
        String four = "profiles: [ code ]\npanels:\n" + "  - { id: c1, kind: code, bundle: b@1, why: w, alt: A }\n".repeat(1)
                + "  - { id: c2, kind: code, bundle: b@1, why: w, alt: A }\n  - { id: c3, kind: code, bundle: b@1, why: w, alt: A }\n  - { id: c4, kind: code, bundle: b@1, why: w, alt: A }\n";
        assertThat(codes(checker().check(ANA, folder(n, four), Map.of()))).as("four code panels on a page").containsExactly("RGK-202");
        assertThat(GenUiLayers.used(Map.of("panels", List.of(Map.of("kind", "group", "panels", List.of(Map.of("kind", "code"))))))).as("nested").contains("code");
        assertThatThrownBy(() -> new GenUiLayers(List.of("sutra", "scripts"))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("scripts");
        assertThat(new GenUiLayers(List.of()).on()).as("sutra is always on").containsExactly("sutra");
        assertThat(new GenUiLayers(List.of("code")).usable()).as("code without a sandbox is not usable").containsExactly("sutra");
    }

    // ---- the lifecycle -------------------------------------------------------------------------------------------------------

    @Test
    void draftsAreTheAuthorsAndApprovalTakesASecondPerson() {
        GenUiApps apps = apps();
        String n = name();
        GenUiApps.Version v1 = apps.store(ANA, ok(ANA, folder(n, PLAIN)), null, "first");
        assertThat(v1.state()).isEqualTo("draft");
        assertThat(apps.get(BEN, n, v1.hash())).as("another person's draft is unknown, even to an approver").isEmpty();
        assertThat(apps.versions(BEN, n)).isEmpty();
        assertThat(apps.list(BEN)).doesNotContainKey(n);
        assertThat(apps.store(ANA, ok(ANA, folder(n, PLAIN)), null, "again")).as("storing the same again: the version that exists")
                .satisfies(v -> assertThat(v.hash()).isEqualTo(v1.hash()));
        GenUiApps.Version calDraft = apps.store(CAL, ok(CAL, folder(n, PLAIN.replace("id: t", "id: z"))), null, "");
        assertThat(calDraft.author()).as("an unseen draft does not squat the name: CAL stores their own").isEqualTo("cal");
        assertThat(apps.get(ANA, n, calDraft.hash())).as("and each sees only their own draft").isEmpty();
        assertThatThrownBy(() -> apps.store(RAE, ok(ANA, folder(name(), PLAIN)), null, "")).hasMessageContaining("not an author");

        assertThatThrownBy(() -> apps.propose(CAL, n, v1.hash(), null)).as("CAL does not see ANA's draft").hasMessageContaining("not found");
        GenUiApps.Version p = apps.propose(ANA, n, v1.hash(), "please review");
        assertThat(p.state()).isEqualTo("proposed");
        assertThat(p.proposedBy()).isEqualTo("ana");
        assertThat(apps.get(BEN, n, v1.hash())).as("the approvers see a proposal").isPresent();
        assertThat(apps.approved(RAE, n)).as("nothing is served before approval").isEmpty();

        assertThatThrownBy(() -> apps.approve(ANA, n, v1.hash(), "")).as("not an approver").hasMessageContaining("may not approve");
        Principal anaChecker = new Principal("ANA ", List.of("author", "checker"));
        assertThatThrownBy(() -> apps.approve(anaChecker, n, v1.hash(), "")).as("four eyes, however the name is spelled")
                .isInstanceOf(GenUiException.class).hasMessageContaining("four eyes");
        GenUiApps.Version a = apps.approve(BEN, n, v1.hash(), "fine");
        assertThat(a.state()).isEqualTo("approved");
        assertThat(a.decidedBy()).isEqualTo("ben");
        assertThat(apps.approvedHash(n)).isEqualTo(v1.hash());
        Principal reader = new Principal("rex", List.of("reader"));
        assertThat(apps.approved(reader, n)).as("rex holds limits.read: the application is served").isPresent();
        assertThat(apps.files(a)).containsOnlyKeys(folder(n, PLAIN).keySet().toArray(String[]::new));
    }

    @Test
    void aStaleBaseIsRefusedAtProposeAndAtApprove() {
        GenUiApps apps = apps();
        String n = name();
        GenUiApps.Version v1 = apps.store(ANA, ok(ANA, folder(n, PLAIN)), null, "");
        apps.propose(ANA, n, v1.hash(), null);
        apps.approve(BEN, n, v1.hash(), "");
        GenUiApps.Version x = apps.store(ANA, ok(ANA, folder(n, PLAIN.replace("id: t", "id: x"))), v1.hash(), "");
        GenUiApps.Version y = apps.store(CAL, ok(CAL, folder(n, PLAIN.replace("id: t", "id: y"))), v1.hash(), "");
        apps.propose(ANA, n, x.hash(), null);
        apps.propose(CAL, n, y.hash(), null);
        apps.approve(BEN, n, x.hash(), "x first");
        assertThat(apps.get(BEN, n, v1.hash()).orElseThrow().state()).as("the version it replaces is retired").isEqualTo("retired");
        assertThatThrownBy(() -> apps.approve(BEN, n, y.hash(), "")).as("y was made from v1, which is no longer the approved version")
                .isInstanceOf(GenUiException.class).hasMessageContaining("stale base");
        GenUiApps.Version z = apps.store(CAL, ok(CAL, folder(n, PLAIN.replace("id: t", "id: zz"))), v1.hash(), "");
        assertThatThrownBy(() -> apps.propose(CAL, n, z.hash(), null)).as("a proposal on a stale base").hasMessageContaining("stale base");
        assertThatThrownBy(() -> apps.store(CAL, ok(CAL, folder(n, PLAIN.replace("id: t", "id: q"))), x.hash().replace('a', 'b').replace('0', '1'), ""))
                .as("a base nobody sees").hasMessageContaining("not found");
    }

    @Test
    void noLifecycleDeadEnds() {
        GenUiApps apps = apps();
        String n = name();
        GenUiApps.Version v1 = apps.store(ANA, ok(ANA, folder(n, PLAIN)), null, "");
        GenUiApps.Version v2 = apps.store(ANA, ok(ANA, folder(n, PLAIN.replace("id: t", "id: v2"))), v1.hash(), "");
        GenUiApps.Version v3 = apps.store(ANA, ok(ANA, folder(n, PLAIN.replace("id: t", "id: v3"))), null, "");
        assertThat(apps.propose(ANA, n, v2.hash(), null).state()).as("a second draft made from the first, before any approval").isEqualTo("proposed");
        assertThat(apps.propose(ANA, n, v3.hash(), null).state()).as("a second draft with no base, before any approval").isEqualTo("proposed");
        assertThat(apps.approve(BEN, n, v2.hash(), "").state()).isEqualTo("approved");
        assertThatThrownBy(() -> apps.approve(BEN, n, v3.hash(), "")).as("once one is approved, the other is stale").hasMessageContaining("stale base");
        assertThatThrownBy(() -> apps.store(ANA, ok(ANA, folder(n, PLAIN.replace("id: t", "id: v4"))), null, ""))
                .as("with an approved version a new one names its base").hasMessageContaining("base");

        apps.retire(BEN, n, "gone");
        GenUiApps.Version fromRetired = apps.store(ANA, ok(ANA, folder(n, PLAIN.replace("id: t", "id: r1"))), v2.hash(), "");
        GenUiApps.Version fresh = apps.store(CAL, ok(CAL, folder(n, PLAIN.replace("id: t", "id: r2"))), null, "");
        assertThat(apps.propose(ANA, n, fromRetired.hash(), null).state()).as("a retired name: a draft made from the retired version").isEqualTo("proposed");
        assertThat(apps.propose(CAL, n, fresh.hash(), null).state()).as("a retired name: a draft from nothing").isEqualTo("proposed");
        assertThat(apps.approve(BEN, n, fresh.hash(), "").state()).isEqualTo("approved");
        assertThat(apps.approvedHash(n)).isEqualTo(fresh.hash());
    }

    @Test
    void aDraftSentAgainFromTheNewlyApprovedBaseTakesThatBase() {
        GenUiApps apps = apps();                                       // no stale draft for ever
        String n = name();
        GenUiApps.Version a = apps.store(ANA, ok(ANA, folder(n, PLAIN)), null, "");
        GenUiApps.Version b = apps.store(ANA, ok(ANA, folder(n, PLAIN.replace("id: t", "id: b"))), null, "");
        apps.propose(ANA, n, a.hash(), null);
        apps.approve(BEN, n, a.hash(), "");
        assertThatThrownBy(() -> apps.propose(ANA, n, b.hash(), null)).as("b was made from nothing").hasMessageContaining("stale base");
        assertThatThrownBy(() -> apps.store(ANA, ok(ANA, folder(n, PLAIN.replace("id: t", "id: b"))), "f".repeat(64), ""))
                .as("a base the author cannot see").hasMessageContaining("not found");
        GenUiApps.Version again = apps.store(ANA, ok(ANA, folder(n, PLAIN.replace("id: t", "id: b"))), a.hash(), "");
        assertThat(again.hash()).isEqualTo(b.hash());
        assertThat(again.base()).as("the same content, now made from the approved version").isEqualTo(a.hash());
        assertThat(apps.propose(ANA, n, b.hash(), null).state()).isEqualTo("proposed");
    }

    @Test
    void compiledIsTrueOnlyWhenTheCompilerRan() {
        String n = name();
        GenUiAppCheck.Result refused = checker().check(RAE, folder(n, PLAIN), Map.of());
        assertThat(refused.ok()).isFalse();
        assertThat(refused.compiled()).as("the host's checks failed first: the compile never ran").isFalse();
        assertThat(refused.toMap()).containsEntry("compiled", false);
        assertThat(String.valueOf(refused.toMap().get("compiled_note"))).contains("not compiled");
        GenUiAppCheck.Result ran = checker().check(ANA, folder(n, PLAIN), Map.of());
        assertThat(ran.compiled()).isTrue();
        assertThat(ran.toMap()).containsEntry("compiled", true).doesNotContainKey("compiled_note");
        language = GenUiAppCheck.Language.NONE;
        assertThat(String.valueOf(checker().check(ANA, folder(n, PLAIN), Map.of()).toMap().get("compiled_note"))).contains("no compiler");
    }

    @Test
    void applicationPagesHoldTheGeneratedPathsTextLinkAndKindRules() {
        String n = name();                                             // RGK-130/134/135 on application pages, as the kit
        String page = "pages/" + n + "-list.sutra.yaml";
        assertThat(codes(checker().check(ANA, folder(n, "title: { id: \"'<script>x</script>'\" }\n" + PLAIN), Map.of()))).contains("RGK-130");
        assertThat(checker().check(ANA, folder(n, PLAIN.replace("kind: table, rows: $.lim", "kind: table, rows: $.lim, link: { kind: trade, id: '@.ID' }")),
                Map.of()).problems()).anyMatch(p -> p.code().equals("RGK-135") && p.file().equals(page));
        assertThat(codes(checker().check(ANA, folder(n, PLAIN.replace("kind: table, rows: $.lim", "kind: table, rows: $.lim, link: { page: detail, args: { id: '@.ID' } }")),
                Map.of()))).as("an application's route to its own page is allowed").doesNotContain("RGK-135");
        assertThat(codes(checker().check(ANA, folder(n, PLAIN.replace("kind: table", "kind: bi.report")), Map.of())))
                .as("a host kind this server knows is placed and pinned, as the folder's capability says").doesNotContain("RGK-134");
    }

    @Test
    void theLadderRefusesAnElementCoreCoversAndAnElementNotOffered() {
        layerWords.add("elements");                                    // the ladder RGK-210 and RGK-211 on the server
        String n = name();
        String grid = "data:\n  lim: { table: limits }\npanels:\n  - id: g\n    kind: el.grid\n    props: { columns: [ { field: LIMIT } ], title: Limits }\n"
                + "    data: { rows: lim }\n    alt: Limits\n";
        assertThat(checker().check(ANA, folder(n, grid), Map.of()).problems()).anyMatch(p -> p.code().equals("RGK-210") && p.message().contains("kind: grid"));
        String bound = grid.replace("    alt: Limits\n", "    alt: Limits\n    bind: { selection: picked }\n");
        assertThat(codes(checker().check(ANA, folder(n, bound), Map.of()))).as("a bind climbs past Core").doesNotContain("RGK-210");
        assertThat(GenUiAppPageRules.covered("el.chart", Map.of("props", Map.of("spec", Map.of("kind", "line", "x", "D"))))).isEqualTo("line");
        assertThat(GenUiAppPageRules.covered("el.chart", Map.of("props", Map.of("spec", Map.of("kind", "sankey"))))).isNull();
        assertThat(GenUiAppPageRules.covered("el.form", Map.of("props", Map.of("steps", List.of())))).isEqualTo("flow");
        GenUiLayers layers = new GenUiLayers(layerWords, () -> new GenUiLayers.Sandbox(false, "none"), () -> signIn);
        GenUiElementsSource source = GenUiElementsSource.read(GenUiElementsSourceTest.MANIFEST.toString(), List.of("el.test-dial"));
        GenUiAppCheck withSource = new GenUiAppCheck(p -> Set.of("limit_use", "limits"), p -> Map.of("limits.propose", Map.of("module", "banking", "contract", "c2")),
                () -> Map.of(), layers, language, GenUiAppFolder.Limits.defaults(), source).storable(GenUiAppStoreTest.SITE_ROLES);
        assertThat(codes(withSource.check(ANA, folder(n, ELEMENTS), Map.of()))).as("el.wizard is not offered here").contains("RGK-211");
        layerWords.remove("elements");
        assertThat(codes(checker().check(ANA, folder(n, grid), Map.of()))).as("layer off: RGK-214 says it, no element rule").contains("RGK-214")
                .doesNotContain("RGK-210", "RGK-211");
    }

    @Test
    void aPageVersionIsAWholeNumber() {
        String n = name();                                             // version is taken as an integer only
        Map<String, String> f = folder(n, PLAIN);
        f.put("pages/" + n + "-list.sutra.yaml", f.get("pages/" + n + "-list.sutra.yaml").replace("version: 1", "version: \"1\""));
        assertThat(codes(checker().check(ANA, f, Map.of()))).as("a quoted version names none").contains("RCH-2141");
        f.put("pages/" + n + "-list.sutra.yaml", f.get("pages/" + n + "-list.sutra.yaml").replace("version: \"1\"", "version: 1.0"));
        assertThat(codes(checker().check(ANA, f, Map.of()))).as("a decimal version names none").contains("RCH-2141");
    }

    @Test
    void aRequiresThatIsNotTextNeverOpensThePageForAll() {
        String n = name();                                             // a list was dropped and the page opened for all
        Map<String, String> f = folder(n, PLAIN);
        String app = n + ".app.yaml";
        f.put(app, f.get(app).replace("requires: limits.admin }", "requires: [ limits.admin ] }"));
        GenUiAppCheck.Result r = checker().check(ANA, f, Map.of());
        assertThat(r.ok()).isFalse();
        assertThat(r.problems()).anySatisfy(p -> {
            assertThat(p.code()).isEqualTo("RCH-2141");
            assertThat(p.path()).isEqualTo("/pages/detail/requires");
        });
        f = folder(n, PLAIN);
        f.put(app, f.get(app).replace("requires: [ limits.read ]", "requires: { any: limits.read }"));
        assertThat(codes(checker().check(ANA, f, Map.of()))).as("an application's requires as a mapping").contains("RCH-2140");
        assertThat(codes(checker().check(ANA, folder(n, PLAIN), Map.of()))).as("text, as written").doesNotContain("RCH-2140", "RCH-2141");
    }

    @Test
    void aRequiresNoRoleCanStoreIsRefused() {
        String n = name();                                             // a gate nobody can be given
        GenUiAppCheck real = checker().storable(null);                 // the role catalogue's own rule (RoleDefinition.isPermission)
        GenUiAppCheck.Result r = real.check(ANA, folder(n, PLAIN), Map.of());
        assertThat(r.problems()).filteredOn(p -> p.code().startsWith("RCH-214")).extracting(GenUiAppFolder.Problem::path)
                .containsExactlyInAnyOrder("/requires", "/pages/detail/requires");
        Map<String, String> f = folder(n, PLAIN);
        String app = n + ".app.yaml";
        f.put(app, f.get(app).replace("requires: [ limits.read ]", "requires: [ quality:run ]").replace("requires: limits.admin }", "requires: issues:manage }"));
        assertThat(codes(real.check(ANA, f, Map.of()))).as("names a role can store").doesNotContain("RCH-2140", "RCH-2141");
    }

    @Test
    void rejectWithdrawRetireAndDelete() {
        GenUiApps apps = apps();
        String n = name();
        GenUiApps.Version v1 = apps.store(ANA, ok(ANA, folder(n, PLAIN)), null, "");
        apps.propose(ANA, n, v1.hash(), null);
        assertThatThrownBy(() -> apps.reject(BEN, n, v1.hash(), " ")).hasMessageContaining("say why");
        GenUiApps.Version r = apps.reject(BEN, n, v1.hash(), "name the desk");
        assertThat(r.state()).isEqualTo("draft");
        assertThat(r.decision()).isEqualTo("name the desk");
        apps.propose(ANA, n, v1.hash(), null);
        assertThatThrownBy(() -> apps.withdraw(CAL, n, v1.hash())).as("CAL sees it as an approver, but is not its author").hasMessageContaining("only its author");
        assertThat(apps.withdraw(ANA, n, v1.hash()).state()).isEqualTo("draft");
        assertThat(apps.deleteDraft(CAL, n, v1.hash())).as("only the author deletes a draft").isFalse();
        apps.propose(ANA, n, v1.hash(), null);
        assertThat(apps.deleteDraft(ANA, n, v1.hash())).as("a proposal is not deleted").isFalse();
        apps.approve(BEN, n, v1.hash(), "");
        GenUiApps.Version gone = apps.retire(BEN, n, "replaced by the desk screen");
        assertThat(gone.state()).isEqualTo("retired");
        assertThat(apps.approved(BEN, n)).isEmpty();
        assertThatThrownBy(() -> apps.retire(BEN, n, "")).hasMessageContaining("not found");

        String m = name();
        GenUiApps.Version d = apps.store(ANA, ok(ANA, folder(m, PLAIN)), null, "");
        assertThat(apps.deleteDraft(ANA, m, d.hash())).isTrue();
        assertThat(apps.approvedHash(m)).isNull();
        assertThat(apps.store(CAL, ok(CAL, folder(m, PLAIN)), null, "").author()).as("the name is free again").isEqualTo("cal");
    }

    @Test
    void theCodeLayerNeedsItsAuthorPermissionACodeApproverAndAlwaysFourEyes() {
        layerWords.add("code");
        sandboxUp.set(true);
        GenUiApps apps = apps();
        String n = name();
        Principal dan = new Principal("dan", List.of("author"));
        assertThatThrownBy(() -> apps.store(dan, ok(dan, folder(n, CODE)), null, "")).hasMessageContaining(GenUiApps.CODE_AUTHOR);
        GenUiApps.Version v = apps.store(CAL, ok(CAL, folder(n, CODE)), null, "");
        assertThat(v.usesCode()).isTrue();
        apps.propose(CAL, n, v.hash(), null);
        assertThatThrownBy(() -> apps.approve(BEN, n, v.hash(), "")).as("an approver without the code-approver permission")
                .hasMessageContaining(GenUiApps.CODE_APPROVER);
        Principal calCoder = new Principal("cal", List.of("author", "checker", "code-approver"));
        assertThatThrownBy(() -> apps.approve(calCoder, n, v.hash(), "")).hasMessageContaining("four eyes");
        sandboxUp.set(false);
        assertThatThrownBy(() -> apps.approve(COD, n, v.hash(), "")).as("the sandbox went down after the proposal: judged again at the decision")
                .isInstanceOf(GenUiException.class).hasMessageContaining("sandbox");
        sandboxUp.set(true);
        compileSays.add(new GenUiAppFolder.Problem("RCH-2188", "a tainted name reaches a code panel's state", "pages/" + n + "-list.sutra.yaml", "/panels/0"));
        assertThatThrownBy(() -> apps.approve(COD, n, v.hash(), "")).as("X1: compiled again at the decision, and refused")
                .isInstanceOf(GenUiException.class).hasMessageContaining("tainted")
                .satisfies(e -> assertThat(((GenUiException) e).code()).isEqualTo("RCH-2188"));
        compileSays.clear();
        GenUiAppCheck.Language was = language;
        language = GenUiAppCheck.Language.NONE;
        assertThatThrownBy(() -> apps().approve(COD, n, v.hash(), "")).as("X1: no compiler, no approval of the code layer")
                .isInstanceOf(GenUiException.class).hasMessageContaining("no compiler of applications");
        language = was;
        sandboxUp.set(false);
        signIn = false;
        assertThatThrownBy(() -> apps.approve(COD, n, v.hash(), "")).as("sign-in went off after the proposal: the code layer is refused at the decision")
                .isInstanceOf(GenUiException.class).hasMessageContaining("needs sign-in");
        signIn = true;
        sandboxUp.set(true);
        assertThat(apps.approve(COD, n, v.hash(), "").state()).isEqualTo("approved");
    }

    @Test
    void withSignInOffASutraOnlyApplicationMayBeApprovedByTheOnePerson() {
        signIn = false;
        GenUiApps apps = apps();
        String n = name();
        GenUiApps.Version v = apps.store(CAL, ok(CAL, folder(n, PLAIN)), null, "");
        apps.propose(CAL, n, v.hash(), null);
        assertThat(apps.approve(CAL, n, v.hash(), "").state()).as("as Sutra approvals: without sign-in there are no two people").isEqualTo("approved");
    }

    // ---- the diff and rows-never in storage ------------------------------------------------------------------------------------

    @Test
    void theCapabilityDiffIsData() {
        GenUiApps apps = apps();
        String n = name();
        GenUiApps.Version v1 = apps.store(ANA, ok(ANA, folder(n, PLAIN)), null, "");
        Map<String, String> f2 = folder(n, PLAIN);
        f2.put(n + ".app.yaml", f2.get(n + ".app.yaml").replace("actions: [ limits.propose ]", "actions: [ limits.propose, limits.approve ]"));
        f2.put("pages/" + n + "-list.sutra.yaml", f2.get("pages/" + n + "-list.sutra.yaml").replace("table: limits", "table: limit_use"));
        GenUiApps.Version v2 = apps.store(ANA, ok(ANA, f2), v1.hash(), "");
        Map<String, Object> d = GenUiAppFolder.diff(apps.files(v1), v1.capability(), apps.files(v2), v2.capability());
        assertThat(d.get("widens")).isEqualTo(true);
        assertThat(d.toString()).contains("actions={added=[limits.approve], removed=[]}").contains("tables={added=[], removed=[limits]}")
                .contains("layers={added=[], removed=[]}");
        @SuppressWarnings("unchecked")
        Map<String, Object> files = (Map<String, Object>) d.get("files");
        assertThat((List<?>) files.get("changed")).hasSize(2);
        Map<String, Object> first = GenUiAppFolder.diff(null, null, apps.files(v1), v1.capability());
        assertThat(first.toString()).as("a first version: everything is added").contains("added=[limits.propose]");
    }

    @Test
    void noRowIsStoredOnlyTheFolderAndItsLock() throws Exception {
        GenUiApps apps = apps();
        String n = name();
        Map<String, String> sent = folder(n, PLAIN);
        GenUiApps.Version v = apps.store(ANA, ok(ANA, sent), null, "");
        Map<String, String> stored = new LinkedHashMap<>();
        try (Connection c = db().getConnection(); Statement s = c.createStatement();
                ResultSet r = s.executeQuery("SELECT path, body FROM drishti_genui_app_file WHERE app_name = '" + n + "'")) {
            while (r.next()) {
                stored.put(r.getString(1), r.getString(2));
            }
        }
        Map<String, String> expected = new TreeMap<>(sent);
        expected.put("app.lock", apps.lock(v));
        assertThat(stored).as("exactly the sent text and the lock").isEqualTo(expected);
        assertThat(v.capability().toJson()).as("names only").doesNotContain("rows\":").doesNotContain("LIMIT");
        assertThat(apps.lock(v)).doesNotContain("rows").doesNotContain("$.");
    }

    @Test
    void twoPeopleAtOnceSeeOnlyTheirOwn() throws Exception {
        GenUiApps apps = apps();
        String a = name();
        String c = name();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<Boolean>> runs = new ArrayList<>();
            GenUiApps.Version va = apps.store(ANA, ok(ANA, folder(a, PLAIN)), null, "");
            GenUiApps.Version vc = apps.store(CAL, ok(CAL, folder(c, PLAIN)), null, "");
            for (int i = 0; i < 40; i++) {
                Callable<Boolean> mine = () -> apps.get(ANA, a, va.hash()).isPresent() && apps.get(ANA, c, vc.hash()).isEmpty() && !apps.list(ANA).containsKey(c);
                Callable<Boolean> theirs = () -> apps.get(CAL, c, vc.hash()).isPresent() && apps.get(CAL, a, va.hash()).isEmpty() && !apps.list(CAL).containsKey(a);
                runs.add(pool.submit(mine));
                runs.add(pool.submit(theirs));
            }
            for (Future<Boolean> f : runs) {
                assertThat(f.get()).isTrue();
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
