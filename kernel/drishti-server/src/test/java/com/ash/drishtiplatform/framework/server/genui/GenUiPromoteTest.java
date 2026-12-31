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
import com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted;
import com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromotion;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * Promotion: an approved version is exported as the folder a module ships (deterministic, the lock and a review record, no row); a
 * request is a proposal and the export, by an approver only, closes it; the module's folder is read by the one artifact reader and served only
 * while it still stands: the files are those reviewed, the review approved this version, every action and kind is pinned as installed, every
 * layer usable; two modules with one name both have it refused; the reader's rights decide who opens it.
 */
@Tag("kernel")
class GenUiPromoteTest {

    @TempDir static Path dbDir;
    @TempDir Path modules;
    private static HikariDataSource pool;
    private static int seq;

    private final AtomicLong now = new AtomicLong(1_800_000_000_000L);
    private final List<String> layerWords = new ArrayList<>(List.of("sutra"));
    private final AtomicBoolean sandboxUp = new AtomicBoolean(false);
    private final Map<String, Map<String, String>> installedPins = new TreeMap<>(Map.of("limits.propose", Map.of("module", "banking", "contract", "c2"),
            "limits.approve", Map.of("module", "banking", "contract", "c1")));
    private final List<GenUiPromoted.Shipped> shipped = new ArrayList<>();
    private final AtomicLong snapshot = new AtomicLong(1);
    private final Set<String> modulesOpen = new java.util.HashSet<>(Set.of("acme", "other"));

    private static final Principal ANA = GenUiAppStoreTest.ANA;
    private static final Principal BEN = GenUiAppStoreTest.BEN;
    private static final Principal RAE = GenUiAppStoreTest.RAE;
    private static final Principal REX = new Principal("rex", List.of("reader"));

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

    static synchronized String name() {
        return "promo-" + (++seq);
    }

    final GenUiApps.Rights rights = new GenUiApps.Rights() {
        @Override public boolean signInOn() { return true; }
        @Override public boolean mayAuthor(Principal p) { return p.roles().contains("author"); }
        @Override public boolean mayApprove(Principal p) { return p.roles().contains("checker"); }
        @Override public boolean holds(Principal p, String permission) {
            return switch (permission) {
                case "limits.read" -> !p.user().equals("rae");
                case "limits.admin" -> p.user().equals("ben");
                case GenUiApps.CODE_AUTHOR -> p.user().equals("cal");
                case GenUiApps.CODE_APPROVER -> p.roles().contains("code-approver");
                default -> false;
            };
        }
    };

    GenUiLayers layers() {
        return new GenUiLayers(layerWords, () -> sandboxUp.get() ? new GenUiLayers.Sandbox(true, null) : new GenUiLayers.Sandbox(false, "the sandbox site answers 503"), () -> true);
    }

    /** A compiler that accepts every folder (propose and approve need one; Rachana's rules are proven in Rachana). */
    static final GenUiAppCheck.Language COMPILES = new GenUiAppCheck.Language() {
        @Override public boolean available() { return true; }
        @Override public List<GenUiAppFolder.Problem> check(Principal who, Map<String, String> files) { return List.of(); }
    };

    GenUiAppCheck checker() {
        return new GenUiAppCheck(p -> Set.of("limit_use", "limits"), p -> installedPins, () -> Map.of("bi.report", "k1"), layers(), COMPILES,
                GenUiAppFolder.Limits.defaults()).storable(GenUiAppStoreTest.SITE_ROLES);
    }

    GenUiApps apps() {
        return new GenUiApps(db(), now::incrementAndGet, rights, checker());
    }

    GenUiPromotion promotion() {
        return new GenUiPromotion(apps(), db(), now::incrementAndGet, GenUiPromotion.Bundles.NONE);
    }

    GenUiPromoted promoted() {
        GenUiPromoted.Installed installed = new GenUiPromoted.Installed() {
            @Override public List<GenUiPromoted.Shipped> modules() { return List.copyOf(shipped); }
            @Override public long version() { return snapshot.get(); }
        };
        return new GenUiPromoted(installed, () -> installedPins, () -> Map.of("bi.report", "k1"), layers(), GenUiAppFolder.Limits.defaults(),
                new GenUiPromoted.Access() {
                    @Override public boolean moduleOpen(Principal who, String module) { return modulesOpen.contains(module); }
                    @Override public boolean holds(Principal who, String permission) { return rights.holds(who, permission); }
                }, bundleVerdict);
    }

    /** This server's word on a shipped bundle; NONE unless a test installs one. */
    GenUiPromoted.BundleVerdict bundleVerdict = GenUiPromoted.BundleVerdict.NONE;

    @Test
    void aShippedBundleIsServedOnlyOnThisServersCheckNeverTheFoldersWord() throws Exception {
        layerWords.add("code");
        sandboxUp.set(true);
        String script = "drishti.render(drishti.h('svg', {}));\n";
        String bundle = com.ash.drishtiplatform.framework.server.genui.sandbox.BundleStore.name(script);
        Principal cal = new Principal("cal", List.of("author"));
        Principal cod = new Principal("cod", List.of("checker", "code-approver"));
        String n = name();
        GenUiApps apps = apps();
        Map<String, String> sent = GenUiAppStoreTest.folder(n, GenUiAppStoreTest.CODE.replace("\"curve@5f1c\"", "\"" + bundle + "\""));
        GenUiApps.Version v = apps.store(cal, checker().check(cal, sent, Map.of()), null, "");
        apps.propose(cal, n, v.hash(), "");
        apps.approve(cod, n, v.hash(), "ok");
        Map<String, String> folder = new GenUiPromotion(apps, db(), now::incrementAndGet, b -> b.equals(bundle) ? java.util.Optional.of(script) : java.util.Optional.empty())
                .export(cod, n, v.hash());
        assertThat(folder).containsKey("bundles/" + bundle.substring("sha256:".length()) + ".js");
        modulesOpen.add("coder");
        install("coder", n, folder);                               // a module of its own: the other tests' folders are not judged here
        shipped.removeIf(x -> !x.module().equals("coder"));
        assertThat(promoted().now().refused()).as("no checker here: never served on the folder's word").singleElement()
                .satisfies(r -> assertThat(r.reasons()).singleElement().satisfies(w -> assertThat(w).contains("no code checker")));
        List<String> asked = new ArrayList<>();
        bundleVerdict = (files, pageFile, panel, b, text) -> {
            asked.add(pageFile + "#" + panel + "=" + b);
            return text.equals(script) ? null : "check_code refuses it (RCH-2191)";
        };
        GenUiPromoted ok = promoted();
        assertThat(ok.now().refused()).isEmpty();
        assertThat(ok.app(n)).isPresent();
        assertThat(asked).as("checked once at load, not at each judgement").hasSize(1).first().asString().endsWith("=" + bundle);
        ok.now();
        assertThat(asked).hasSize(1);
        bundleVerdict = (files, pageFile, panel, b, text) -> "check_code refuses it (RCH-2191)";
        assertThat(promoted().now().refused()).singleElement().satisfies(r -> assertThat(r.reasons()).anyMatch(w -> w.contains("RCH-2191")));
    }

    @Test
    void theLockAndTheReviewEndEveryLineWithLineFeed() throws Exception {
        Map<String, Object> m = new TreeMap<>(Map.of("b", Map.of("c", 1, "a", List.of(1, 2)), "a", "x"));
        String lf = GenUiAppFolder.LF_JSON.writeValueAsString(m);
        assertThat(lf).doesNotContain("\r").contains("\n");
        String platform = new com.fasterxml.jackson.databind.ObjectMapper().enable(com.fasterxml.jackson.databind.SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                .enable(com.fasterxml.jackson.databind.SerializationFeature.INDENT_OUTPUT).writeValueAsString(m);
        assertThat(lf).as("the same text as before, with \\n for the system's separator").isEqualTo(platform.replace(System.lineSeparator(), "\n"));
    }

    /** An approved version of a new application. */
    GenUiApps.Version approved(String n) {
        GenUiApps apps = apps();
        GenUiAppCheck.Result r = checker().check(ANA, GenUiAppStoreTest.folder(n, GenUiAppStoreTest.PLAIN), Map.of("model", "test"));
        assertThat(r.problems()).isEmpty();
        GenUiApps.Version v = apps.store(ANA, r, null, "first");
        apps.propose(ANA, n, v.hash(), "please");
        return apps.approve(BEN, n, v.hash(), "fine");
    }

    /** The export written into module {@code module}'s folder, as {@code drishti.py module app-add} writes it. */
    Path install(String module, String n, Map<String, String> folder) throws Exception {
        Path dir = modules.resolve(module);
        for (Map.Entry<String, String> e : folder.entrySet()) {
            Path f = dir.resolve("apps").resolve(n).resolve(e.getKey());
            Files.createDirectories(f.getParent());
            Files.writeString(f, e.getValue(), StandardCharsets.UTF_8);
        }
        shipped.removeIf(s -> s.module().equals(module));
        List<String> names = new ArrayList<>();
        try (var s = Files.list(dir.resolve("apps"))) {
            s.forEach(p -> names.add(p.getFileName().toString()));
        }
        shipped.add(new GenUiPromoted.Shipped(module, dir, names));
        snapshot.incrementAndGet();
        return dir.resolve("apps").resolve(n);
    }

    @Test
    void anApprovedVersionIsExportedAsAFolderWithItsLockAndReviewAndNoRow() {
        String n = name();
        GenUiApps.Version v = approved(n);
        Map<String, String> folder = promotion().export(BEN, n, v.hash());
        assertThat(folder).containsKeys(n + ".app.yaml", "pages/" + n + "-list.sutra.yaml", "tests/smoke.scenario.yaml", "app.lock", "review.json");
        assertThat(folder.get("review.json")).contains("\"version\" : \"" + v.hash() + "\"").contains("\"decided_by\" : \"ben\"").contains("\"state\" : \"approved\"");
        Map<String, String> files = new TreeMap<>(folder);
        files.remove("app.lock");
        files.remove("review.json");
        assertThat(GenUiAppFolder.hash(files, folder.get("app.lock"))).as("the folder is the version").isEqualTo(v.hash());
        assertThat(promotion().export(BEN, n, v.hash())).as("deterministic: the same version, the same folder").isEqualTo(folder);
        assertThat(String.join("\n", folder.values())).doesNotContain("\"rows\"");
    }

    @Test
    void onlyAnApproverExportsAndOnlyTheApprovedVersion() {
        String n = name();
        GenUiApps apps = apps();
        GenUiApps.Version draft = apps.store(ANA, checker().check(ANA, GenUiAppStoreTest.folder(n, GenUiAppStoreTest.PLAIN), Map.of()), null, "");
        assertThatThrownBy(() -> promotion().export(ANA, n, draft.hash())).hasMessageContaining("only the approved version");
        apps.propose(ANA, n, draft.hash(), "");
        assertThatThrownBy(() -> promotion().export(BEN, n, draft.hash())).as("proposed, not approved").hasMessageContaining("only the approved version");
        apps.approve(BEN, n, draft.hash(), "ok");
        assertThatThrownBy(() -> promotion().export(ANA, n, draft.hash())).as("the author is not an approver").hasMessageContaining("may not approve");
        assertThatThrownBy(() -> promotion().export(RAE, n, draft.hash())).as("a version they cannot see is unknown").hasMessageContaining("not found");
        assertThat(promotion().export(BEN, n, draft.hash())).containsKey("app.lock");
    }

    @Test
    void aRequestIsAProposalThatTheExportCloses() {
        String n = name();
        GenUiApps.Version v = approved(n);
        GenUiPromotion p = promotion();
        assertThatThrownBy(() -> p.request(ANA, n, v.hash(), "", "")).as("names the module").hasMessageContaining("module");
        GenUiPromotion.Request r = p.request(ANA, n, v.hash(), "acme", "the desk uses it daily");
        assertThat(r.state()).isEqualTo(GenUiPromotion.REQUESTED);
        assertThat(p.requests(ANA)).extracting(GenUiPromotion.Request::id).contains(r.id());
        assertThat(p.requests(REX)).as("someone else's request is not theirs to see").extracting(GenUiPromotion.Request::id).doesNotContain(r.id());
        assertThat(p.requests(BEN)).as("an approver sees every request").extracting(GenUiPromotion.Request::id).contains(r.id());
        assertThatThrownBy(() -> p.decline(BEN, r.id(), " ")).hasMessageContaining("say why");
        assertThatThrownBy(() -> p.decline(ANA, r.id(), "no")).hasMessageContaining("may not approve");
        p.export(BEN, n, v.hash());
        assertThat(p.requests(BEN)).filteredOn(q -> q.id().equals(r.id())).singleElement().satisfies(q -> {
            assertThat(q.state()).isEqualTo(GenUiPromotion.EXPORTED);
            assertThat(q.decidedBy()).isEqualTo("ben");
        });
        assertThatThrownBy(() -> p.decline(BEN, r.id(), "late")).hasMessageContaining("exported already");
    }

    @Test
    void anInstalledFolderIsServedWhileItStandsAndOnlyToThoseItIsFor() throws Exception {
        String n = name();
        GenUiApps.Version v = approved(n);
        install("acme", n, promotion().export(BEN, n, v.hash()));
        GenUiPromoted p = promoted();
        assertThat(p.now().refused()).isEmpty();
        GenUiPromoted.App a = p.app(n).orElseThrow();
        assertThat(a.version()).isEqualTo(v.hash());
        assertThat(a.toMap()).containsEntry("source", "module acme").containsEntry("state", "approved");
        assertThat(p.open(REX, n)).as("rex holds limits.read").isPresent();
        assertThat(p.filesFor(REX, a)).as("a page whose requires rex lacks is left out").doesNotContainKey("pages/" + n + "-detail.sutra.yaml")
                .containsKey("pages/" + n + "-list.sutra.yaml");
        assertThat(p.open(RAE, n)).as("rae lacks limits.read").isEmpty();
        modulesOpen.remove("acme");
        assertThat(p.open(REX, n)).as("the module is not open to them").isEmpty();
    }

    @Test
    void aChangedFileOrRecordIsRefusedWithTheReason() throws Exception {
        String n = name();
        GenUiApps.Version v = approved(n);
        Path dir = install("acme", n, promotion().export(BEN, n, v.hash()));
        Path page = dir.resolve("pages/" + n + "-list.sutra.yaml");
        String text = Files.readString(page);
        Files.writeString(page, text.replace("id: t", "id: u"));
        snapshot.incrementAndGet();
        assertThat(promoted().now().refused()).singleElement().satisfies(r -> assertThat(r.reasons()).anyMatch(s -> s.contains("is not the file that was reviewed")));
        Files.writeString(page, text);
        Files.writeString(dir.resolve("pages/extra.sutra.yaml"), "rachana: 1.10\nsutra: extra\nversion: 1\napp: " + n + "\npanels: []\n");
        snapshot.incrementAndGet();
        assertThat(promoted().now().refused()).singleElement().satisfies(r -> assertThat(String.join("; ", r.reasons())).isNotEmpty());
        Files.delete(dir.resolve("pages/extra.sutra.yaml"));
        Path review = dir.resolve("review.json");
        Files.writeString(review, Files.readString(review).replace(v.hash(), "0".repeat(64)));
        snapshot.incrementAndGet();
        assertThat(promoted().now().refused()).singleElement().satisfies(r -> assertThat(r.reasons()).anyMatch(s -> s.contains("records the version")));
        Files.delete(review);
        snapshot.incrementAndGet();
        assertThat(promoted().now().refused()).singleElement().satisfies(r -> assertThat(r.reasons()).anyMatch(s -> s.contains("no readable review.json")));
    }

    @Test
    void aLockThatNoLongerMatchesTheInstalledContractsIsRefused() throws Exception {
        String n = name();
        GenUiApps.Version v = approved(n);
        install("acme", n, promotion().export(BEN, n, v.hash()));
        GenUiPromoted p = promoted();
        installedPins.put("limits.propose", Map.of("module", "banking", "contract", "c2-changed"));
        assertThat(p.now().refused()).singleElement().satisfies(r -> assertThat(r.reasons()).anyMatch(s -> s.contains("limits.propose changed since the review")));
        installedPins.remove("limits.propose");
        assertThat(p.now().refused()).singleElement().satisfies(r -> assertThat(r.reasons()).anyMatch(s -> s.contains("limits.propose is not installed here")));
        installedPins.put("limits.propose", Map.of("module", "banking", "contract", "c2"));
        assertThat(p.app(n)).as("judged at every call: the same contract again, served again").isPresent();
    }

    @Test
    void twoModulesWithOneNameHaveItRefused() throws Exception {
        String n = name();
        GenUiApps.Version v = approved(n);
        Map<String, String> folder = promotion().export(BEN, n, v.hash());
        install("acme", n, folder);
        install("other", n, folder);
        GenUiPromoted.State s = promoted().now();
        assertThat(s.apps()).doesNotContainKey(n);
        assertThat(s.refused()).hasSize(2).allSatisfy(r -> assertThat(r.reasons().get(0)).contains("each ship an application named " + n));
    }

    @Test
    void theCoresRowNamesItsApplicationsFolderItselfAndIsJudgedAsAModulesIs() throws Exception {
        String n = name();
        GenUiApps.Version v = approved(n);
        Map<String, String> folder = promotion().export(BEN, n, v.hash());
        Path core = modules.resolve("kernel-apps-" + n);
        for (Map.Entry<String, String> e : folder.entrySet()) {
            if (!e.getKey().equals("app.lock")) {                       // first without its lock: refused in words, never served
                Path f = core.resolve(n).resolve(e.getKey());
                Files.createDirectories(f.getParent());
                Files.writeString(f, e.getValue(), StandardCharsets.UTF_8);
            }
        }
        assertThat(GenUiConfiguration.kernelAppNames(core)).containsExactly(n);
        shipped.add(new GenUiPromoted.Shipped(com.ash.drishtiplatform.framework.registry.ModuleManifest.CORE, core, GenUiConfiguration.kernelAppNames(core)));
        modulesOpen.add(com.ash.drishtiplatform.framework.registry.ModuleManifest.CORE);
        snapshot.incrementAndGet();
        assertThat(promoted().now().refused()).singleElement().satisfies(r -> assertThat(r.reasons()).anyMatch(x -> x.contains("it has no app.lock")));
        Files.writeString(core.resolve(n).resolve("app.lock"), folder.get("app.lock"), StandardCharsets.UTF_8);
        snapshot.incrementAndGet();
        GenUiPromoted p = promoted();
        assertThat(p.now().refused()).isEmpty();
        assertThat(p.app(n).orElseThrow().toMap()).containsEntry("source", "module core");
        assertThat(p.open(REX, n)).isPresent();
        installedPins.put("limits.propose", Map.of("module", "banking", "contract", "c2-changed"));
        assertThat(p.now().refused()).as("a stale lock").singleElement()
                .satisfies(r -> assertThat(r.reasons()).anyMatch(x -> x.contains("limits.propose changed since the review")));
        installedPins.put("limits.propose", Map.of("module", "banking", "contract", "c2"));
        install("acme", n, folder);
        GenUiPromoted.State both = promoted().now();
        assertThat(both.apps()).as("a module shipping the core's name: both refused").doesNotContainKey(n);
        assertThat(both.refused()).hasSize(2).allSatisfy(r -> assertThat(r.reasons().get(0)).contains("each ship an application named " + n));
    }

    @Test
    void theCoresApplicationsFolderIsAnAbsoluteSettingAndItsNamesAreItsApplicationFolders() throws Exception {
        assertThat(GenUiConfiguration.kernelAppsDir(null)).isNull();
        assertThat(GenUiConfiguration.kernelAppsDir(" ")).isNull();
        assertThat(GenUiConfiguration.kernelAppsDir("kernel/apps")).as("never the folder the process starts in").isNull();
        Path dir = modules.resolve("kernel-apps-names");
        Files.createDirectories(dir.resolve("jobs"));
        Files.createDirectories(dir.resolve("Bad_Name"));
        Files.writeString(dir.resolve("jobs.brief.yaml"), "brief: 3\n");
        assertThat(GenUiConfiguration.kernelAppsDir(dir.toString())).isEqualTo(dir.normalize());
        assertThat(GenUiConfiguration.kernelAppNames(dir)).containsExactly("jobs");
        assertThat(GenUiConfiguration.kernelAppNames(dir.resolve("absent"))).isEmpty();
    }

    @Test
    void aFolderTheModuleNamesButDoesNotHoldIsRefused() {
        shipped.add(new GenUiPromoted.Shipped("acme", modules.resolve("acme"), List.of("ghost-app")));
        assertThat(promoted().now().refused()).singleElement().satisfies(r -> assertThat(r.reasons()).anyMatch(s -> s.contains("is not in the module")));
    }

    @Test
    void aNameIsMatchedBeforeAnyFolderIsWalked() throws Exception {
        java.nio.file.Path outside = modules.resolve("outside-app");
        java.nio.file.Files.createDirectories(outside);
        java.nio.file.Files.writeString(outside.resolve("x.app.yaml"), "name: x\n");
        shipped.add(new GenUiPromoted.Shipped("acme", modules.resolve("acme"), List.of("../../outside-app", "Bad", "../..")));
        assertThat(promoted().now().refused()).hasSize(3).allSatisfy(r -> assertThat(r.reasons()).singleElement()
                .satisfies(s -> assertThat(s).contains("is not an application name")));
        List<String> many = new java.util.ArrayList<>();
        for (int i = 0; i < GenUiPromoted.MAX_APPS + 1; i++) {
            many.add("app-" + i);
        }
        shipped.clear();
        shipped.add(new GenUiPromoted.Shipped("acme", modules.resolve("acme"), many));
        snapshot.incrementAndGet();
        assertThat(promoted().now().refused()).anySatisfy(r -> assertThat(r.reasons()).anyMatch(s -> s.contains("at most " + GenUiPromoted.MAX_APPS)));
    }
}
