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
package com.ash.drishtiplatform.framework.registry;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.common.resolution.SwitchSnapshot;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The decision of the i9f module model, sections 3.1 and 3.2, as a table: a person is entitled to a module when it is on and loaded, no role
 * of theirs is denied, and a role of theirs (or {@code role:*}) is granted or they are an administrator; with no role row the setting decides.
 */
@Tag("kernel")
class ModuleEntitlementTest {

    @TempDir
    Path dir;

    List<SwitchSnapshot.Entry> rows = new ArrayList<>();
    String dflt = "open";
    final Clock clock = Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneOffset.UTC);
    Path modules;
    Path jar;

    static final Subject ANALYST = new Subject("ann", Set.of(), Set.of("analyst"), false);
    static final Subject CONTRACTOR = new Subject("carl", Set.of(), Set.of("contractor"), false);
    static final Subject BOTH = new Subject("bo", Set.of(), Set.of("analyst", "contractor"), false);
    static final Subject ADMIN = new Subject("root", Set.of(), Set.of("admin"), true);
    static final Subject STRANGER = new Subject("sam", Set.of(), Set.of("other"), false);

    @BeforeEach
    void setUp() throws IOException {
        jar = dir.resolve("jar");
        modules = dir.resolve("config/modules");
        AccessRegistryTest.write(jar.resolve(YamlAccessStore.MANIFEST), """
                module:
                  id: sample
                  domain: sample
                  contributes:
                    packages: [com.example.sample]
                    api: [/api/v1/risk]
                    functions:
                      - {word: VAR, api: [/api/v1/risk/var]}
                """);
        AccessRegistryTest.write(jar.resolve(YamlAccessStore.LENSES), """
                lenses:
                  - {id: risk, title: Risk, modules: [sample], home: /home/risk}
                  - {id: world, title: World, modules: [economy]}
                """);
        AccessRegistryTest.write(modules.resolve("economy.yaml"), "id: economy\ndomain: economy\ncode: false\ncontributes:\n  packs: [world-economy]\n");
        AccessRegistryTest.write(modules.resolve("aml.yaml"), "id: aml\ndomain: aml\ncode: false\nrequires: [sample, economy]\n");
    }

    EmbeddedAccessRegistry registry() throws IOException {
        ClassLoader cl = new URLClassLoader(new URL[] {jar.toUri().toURL()}, null);
        EmbeddedAccessRegistry r = new EmbeddedAccessRegistry(new YamlAccessStore(modules, dir.resolve("config/access"), cl), id -> null, clock);
        r.liveGrants(() -> {
            synchronized (rows) {
                return List.copyOf(rows);
            }
        });
        r.entitlementDefault(() -> dflt);
        return r;
    }

    static SwitchSnapshot.Entry row(String module, String grantee, boolean on) {
        return new SwitchSnapshot.Entry("module", module, grantee, on, "test", "root", 1, "n-1", null);
    }

    EmbeddedAccessRegistry with(SwitchSnapshot.Entry... r) throws IOException {
        rows.addAll(List.of(r));
        return registry();
    }

    @Test
    void noRowAndOpenIsTodaysBehaviour() throws IOException {
        EmbeddedAccessRegistry r = registry();
        for (Subject s : List.of(ANALYST, CONTRACTOR, STRANGER, ADMIN)) {
            assertThat(r.moduleAllowed(s, "sample")).as(s.user()).isTrue();
            assertThat(r.moduleAllowed(s, "economy")).isTrue();
            assertThat(r.moduleAllowed(s, "core")).isTrue();
        }
        assertThat(r.moduleAllowed(null, "sample")).isFalse();
        assertThat(r.moduleAllowed(ANALYST, "nothing")).as("a module not known here").isFalse();
        assertThat(r.modulesFor(ANALYST)).containsExactlyInAnyOrder("core", "sample", "economy", "aml");
    }

    @Test
    void aRequiredModuleIsEntitledForEveryoneWhateverADenyOrTheClosedDefaultSays() throws IOException {
        dflt = "closed";
        rows.add(row("sample", "role:analyst", false));
        EmbeddedAccessRegistry r = registry();
        r.requiredModules(() -> Set.of("sample"));
        for (Subject s : List.of(ANALYST, CONTRACTOR, BOTH, STRANGER, ADMIN)) {
            assertThat(r.moduleAllowed(s, "sample")).as(s.user()).isTrue();
        }
        assertThat(r.moduleAllowed(ANALYST, "economy")).as("not required: closed still closes it").isFalse();
        assertThat(r.modulesFor(STRANGER)).containsExactlyInAnyOrder("core", "sample");
        assertThat(r.moduleAllowed(null, "sample")).isFalse();
        r.requiredModules(Set::of);
        assertThat(r.moduleAllowed(ANALYST, "sample")).as("no longer required: the deny counts").isFalse();
    }

    @Test
    void anEveryoneOffLedgerRowOfARequiredModuleIsIgnoredAtRead() throws IOException {
        EmbeddedAccessRegistry r = registry();
        r.liveLedger(id -> "sample".equals(id) ? row("sample", SwitchSnapshot.EVERYONE, false) : null);
        r.refresh();
        assertThat(r.moduleOn("sample")).as("not required: the row switches it off").isFalse();
        r.requiredModules(() -> Set.of("sample"));
        assertThat(r.moduleOn("sample")).as("required: always active, the old row is ignored (G-BC S9)").isTrue();
        r.requiredModules(Set::of);
        assertThat(r.moduleOn("sample")).isFalse();
    }

    @Test
    void noRowAndClosedIsAdministratorsOnly() throws IOException {
        dflt = "closed";
        EmbeddedAccessRegistry r = registry();
        assertThat(r.moduleAllowed(ANALYST, "sample")).isFalse();
        assertThat(r.moduleAllowed(ADMIN, "sample")).isTrue();
        assertThat(r.moduleAllowed(ANALYST, "core")).as("the core is everyone's").isTrue();
        assertThat(r.modulesFor(STRANGER)).containsExactly("core");
        assertThat(r.modulesFor(ADMIN)).containsExactlyInAnyOrder("core", "sample", "economy", "aml");
    }

    @Test
    void aGrantEntitlesTheRoleAndOnlyThatRoleAndTheAdministrator() throws IOException {
        EmbeddedAccessRegistry r = with(row("sample", "role:analyst", true));
        assertThat(r.moduleAllowed(ANALYST, "sample")).isTrue();
        assertThat(r.moduleAllowed(CONTRACTOR, "sample")).isFalse();
        assertThat(r.moduleAllowed(STRANGER, "sample")).isFalse();
        assertThat(r.moduleAllowed(ADMIN, "sample")).isTrue();
        assertThat(r.moduleAllowed(CONTRACTOR, "economy")).as("a row of one module changes no other").isTrue();
    }

    @Test
    void aRowMakesTheDefaultIrrelevantForThatModule() throws IOException {
        dflt = "closed";
        EmbeddedAccessRegistry r = with(row("sample", "role:analyst", true));
        assertThat(r.moduleAllowed(ANALYST, "sample")).isTrue();
        assertThat(r.moduleAllowed(ANALYST, "economy")).as("no row: closed").isFalse();
    }

    @Test
    void aDenyBeatsEveryGrant() throws IOException {
        EmbeddedAccessRegistry r = with(row("sample", "role:analyst", true), row("sample", "role:contractor", false), row("economy", "role:*", true),
                row("economy", "role:contractor", false));
        assertThat(r.moduleAllowed(BOTH, "sample")).as("analyst grants, contractor denies").isFalse();
        assertThat(r.moduleAllowed(CONTRACTOR, "sample")).isFalse();
        assertThat(r.moduleAllowed(ANALYST, "sample")).isTrue();
        assertThat(r.moduleAllowed(BOTH, "economy")).as("role:* grants, contractor denies").isFalse();
        assertThat(r.moduleAllowed(STRANGER, "economy")).isTrue();
        Subject adminAndContractor = new Subject("x", Set.of(), Set.of("contractor"), true);
        assertThat(r.moduleAllowed(adminAndContractor, "sample")).as("the administrator is exempt from denies").isTrue();
    }

    @Test
    void roleStarGrantsEveryoneAndSwitchedOffWithdrawsOnlyThatGrant() throws IOException {
        EmbeddedAccessRegistry r = with(row("sample", "role:*", true));
        assertThat(r.moduleAllowed(STRANGER, "sample")).isTrue();
        rows.clear();
        rows.add(row("sample", "role:*", false));
        rows.add(row("sample", "role:analyst", true));
        r.refresh();
        assertThat(r.moduleAllowed(STRANGER, "sample")).as("role:* off is not a deny and not a grant").isFalse();
        assertThat(r.moduleAllowed(ANALYST, "sample")).isTrue();
        assertThat(r.moduleAllowed(ADMIN, "sample")).isTrue();
    }

    @Test
    void twoRolesOneGrantIsEnough() throws IOException {
        EmbeddedAccessRegistry r = with(row("sample", "role:analyst", true));
        Subject two = new Subject("t", Set.of(), Set.of("other", "analyst"), false);
        assertThat(r.moduleAllowed(two, "sample")).isTrue();
    }

    @Test
    void signInOffHoldsEverything() throws IOException {
        dflt = "closed";
        EmbeddedAccessRegistry r = with(row("sample", "role:analyst", true));
        assertThat(r.moduleAllowed(new Subject("anonymous", Set.of(), Set.of("*"), false), "sample")).isTrue();
    }

    @Test
    void aRuntimeAddIsAdministratorsOnlyUntilGranted() throws IOException {
        // the add writes the one row role:* = off, before any node loads the module: the module has a row, so the default does not open it
        EmbeddedAccessRegistry r = with(row("sample", "role:*", false));
        assertThat(r.moduleAllowed(ANALYST, "sample")).isFalse();
        assertThat(r.moduleAllowed(ADMIN, "sample")).isTrue();
        rows.clear();
        rows.add(row("sample", "role:*", true));                      // granting everyone later flips the same row
        r.refresh();
        assertThat(r.moduleAllowed(ANALYST, "sample")).isTrue();
    }

    @Test
    void aModuleThatIsOffOrNotLoadedIsNobodysAndAGrantDoesNotChangeThat() throws IOException {
        AccessRegistryTest.write(modules.resolve("economy.yaml"), "id: economy\ndomain: economy\ncode: false\nenabled: false\n");
        EmbeddedAccessRegistry r = with(row("economy", "role:*", true), row("sample", "role:*", true));
        assertThat(r.moduleAllowed(ADMIN, "economy")).as("off").isFalse();
        assertThat(r.moduleAllowed(ANALYST, "aml")).as("its requirement is off").isFalse();
        r.loaded(id -> !"sample".equals(id));
        assertThat(r.moduleAllowed(ADMIN, "sample")).as("not loaded here").isFalse();
        assertThat(r.modulesFor(ADMIN)).doesNotContain("economy", "sample");
    }

    @Test
    void grantingAModuleWritesRowsForWhatItRequires() throws IOException {
        EmbeddedAccessRegistry r = registry();
        assertThat(r.grantClosure("aml")).containsExactly("aml", "sample", "economy");
        assertThat(r.grantClosure("sample")).containsExactly("sample");
        assertThat(r.grantClosure("core")).isEmpty();
        assertThat(r.grantClosure("AML")).as("an id is read as the registry reads it").containsExactly("aml", "sample", "economy");
    }

    @Test
    void functionsAndLensesFollowTheModule() throws IOException {
        EmbeddedAccessRegistry r = with(row("sample", "role:analyst", true));
        assertThat(r.functionAllowed(ANALYST, "VAR")).isTrue();
        assertThat(r.functionAllowed(CONTRACTOR, "VAR")).isFalse();
        assertThat(r.functionAllowed(CONTRACTOR, "TRD")).as("a word no module declares is the core's").isTrue();
        assertThat(r.lensesFor(ANALYST)).extracting(Lens::id).containsExactly("risk", "world");
        assertThat(r.lensesFor(CONTRACTOR)).extracting(Lens::id).containsExactly("world");
        assertThat(r.allowed(CONTRACTOR, "risk", "view")).isFalse();
        assertThat(r.allowed(ANALYST, "risk", "view")).isTrue();
    }

    @Test
    void theVersionMovesOnEveryChangeOfRowsOrDefault() throws IOException {
        EmbeddedAccessRegistry r = registry();
        long v0 = r.version();
        int[] told = {0};
        r.onChange(() -> told[0]++);
        rows.add(row("sample", "role:analyst", true));
        r.refresh();
        long v1 = r.version();
        assertThat(v1).isNotEqualTo(v0);
        assertThat(told[0]).isEqualTo(1);
        rows.add(row("sample", "role:contractor", false));
        r.refresh();
        assertThat(r.version()).isNotEqualTo(v1);
        long v2 = r.version();
        dflt = "closed";
        r.refresh();
        assertThat(r.version()).isNotEqualTo(v2);
        r.refresh();
        assertThat(told[0]).as("no change, no call").isEqualTo(3);
    }

    @Test
    void aSettingThatIsNeitherOpenNorClosedIsClosedWithAWarningAndNotSetIsOpenSilently() throws IOException {
        dflt = "clsoed";
        EmbeddedAccessRegistry r = registry();
        assertThat(r.moduleAllowed(STRANGER, "sample")).as("a typo must not open every module").isFalse();
        assertThat(r.moduleAllowed(ADMIN, "sample")).isTrue();
        assertThat(r.warnings()).anyMatch(w -> w.contains("drishti.modules.entitlement.default") && w.contains("clsoed"));
        dflt = null;
        r.refresh();
        assertThat(r.moduleAllowed(STRANGER, "sample")).isTrue();
        assertThat(r.warnings()).noneMatch(w -> w.contains("entitlement.default"));
        dflt = "  ";
        r.refresh();
        assertThat(r.warnings()).noneMatch(w -> w.contains("entitlement.default"));
    }

    @Test
    void loadingAModuleAtRunTimeMovesTheVersionAndTellsTheListeners() throws IOException {
        EmbeddedAccessRegistry r = registry();
        long v0 = r.version();
        int[] told = {0};
        r.onChange(() -> told[0]++);
        r.loaded(id -> !"sample".equals(id));
        assertThat(r.version()).isNotEqualTo(v0);
        assertThat(told[0]).isEqualTo(1);
        assertThat(r.moduleAllowed(ADMIN, "sample")).isFalse();
        r.loaded(id -> true);
        assertThat(r.version()).isEqualTo(v0);
        assertThat(r.moduleAllowed(ADMIN, "sample")).isTrue();
    }

    @Test
    void overlappingRefreshesNeverInstallAnOlderAnswerLast() throws Exception {
        EmbeddedAccessRegistry r = registry();
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<?>> fs = new ArrayList<>();
            for (int i = 0; i < 200; i++) {
                final int n = i;
                fs.add(pool.submit(() -> {
                    synchronized (rows) {
                        rows.clear();
                        rows.add(row("sample", "role:analyst", n % 2 == 0));
                    }
                    r.refresh();
                }));
            }
            for (Future<?> f : fs) {
                f.get();
            }
            r.refresh();                                          // the last word is the rows as they are now
            boolean granted = rows.get(0).on();
            assertThat(r.moduleAllowed(ANALYST, "sample")).isEqualTo(granted);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void twoPeopleAtOnceNeverSeeEachOthersSet() throws Exception {
        EmbeddedAccessRegistry r = with(row("sample", "role:analyst", true), row("economy", "role:contractor", true), row("aml", "role:admin", true));
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<Boolean>> out = new ArrayList<>();
            for (int i = 0; i < 400; i++) {
                final boolean analyst = i % 2 == 0;
                Callable<Boolean> c = () -> {
                    List<String> set = r.modulesFor(analyst ? ANALYST : CONTRACTOR);
                    return Set.copyOf(set).equals(analyst ? Set.of("core", "sample") : Set.of("core", "economy"));
                };
                out.add(pool.submit(c));
            }
            for (Future<Boolean> f : out) {
                assertThat(f.get()).isTrue();
            }
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * L5 of i9f MM07: a module a set document installs, with no role row, is for administrators only whatever the default says (a cluster node
     * may load it before the access rows written with it arrive); once a row is there, the row decides.
     */
    @Test
    void aModuleASetDocumentInstallsWithNoRoleRowIsAdministratorsOnlyUntilARowDecides() throws IOException {
        EmbeddedAccessRegistry r = registry();
        r.documentedModules(() -> Set.of("sample"));
        assertThat(r.moduleAllowed(ANALYST, "sample")).as("no row yet: administrators only, though the default is open").isFalse();
        assertThat(r.moduleAllowed(ADMIN, "sample")).isTrue();
        assertThat(r.moduleAllowed(ANALYST, "economy")).as("a module no document installs: the default decides").isTrue();
        synchronized (rows) {
            rows.add(row("sample", "role:analyst", true));
        }
        r.refresh();
        assertThat(r.moduleAllowed(ANALYST, "sample")).as("the row decides").isTrue();
        assertThat(r.moduleAllowed(CONTRACTOR, "sample")).isFalse();
        synchronized (rows) {
            rows.add(row("sample", "role:*", true));
        }
        r.refresh();
        assertThat(r.moduleAllowed(STRANGER, "sample")).as("everyone, by its row").isTrue();
    }
}
