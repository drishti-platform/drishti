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

import com.ash.drishtiplatform.framework.common.resolution.SwitchSnapshot;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The access model's decisions over the YAML store (KERNEL_AND_MODULES.md sections 19.1 to 19.4): module, licence, lens, permission. */
@Tag("kernel")
class AccessRegistryTest {

    @TempDir
    Path dir;

    Path jar;
    Path modules;
    Path access;
    final Map<String, Boolean> overrides = new HashMap<>();
    final Clock clock = Clock.fixed(Instant.parse("2026-11-07T12:00:00Z"), ZoneOffset.UTC);

    @BeforeEach
    void setUp() throws IOException {
        jar = dir.resolve("jar");
        modules = dir.resolve("config/modules");
        access = dir.resolve("config/access");
        write(jar.resolve(YamlAccessStore.MANIFEST), """
                module:
                  id: sample
                  domain: sample
                  title: Sample and risk
                  contributes:
                    packages: [com.example.sample]
                    engines: [var, exposure]
                    packs: [sample-pack]
                    connectors: [var-engine]
                    api: [/api/v1/risk]
                    functions:
                      - {word: VAR, api: [/api/v1/risk/var]}
                      - {word: EXP, api: [/api/v1/risk/exposure]}
                      - {word: PREDEAL, api: [/api/v1/risk/exposure/predeal]}
                """);
        write(jar.resolve(YamlAccessStore.LENSES), """
                lenses:
                  - {id: risk, title: Risk, modules: [sample], functions: [VAR, EXP, TRD], home: /home/risk}
                  - {id: world, title: World, modules: [economy]}
                  - {id: cio, title: CIO, modules: []}
                """);
        write(modules.resolve("economy.yaml"), """
                id: economy
                domain: economy
                code: false
                contributes:
                  packs: [world-economy]
                """);
    }

    EmbeddedAccessRegistry registry() throws IOException {
        ClassLoader cl = new URLClassLoader(new URL[] {jar.toUri().toURL()}, null);
        return new EmbeddedAccessRegistry(new YamlAccessStore(modules, access, cl), overrides::get, clock);
    }

    @Test
    void developmentLicenceRunsEveryModuleAsShipped() throws IOException {
        EmbeddedAccessRegistry r = registry();
        assertThat(r.licence().development()).isTrue();
        assertThat(r.moduleOn("core")).isTrue();
        assertThat(r.moduleOn("sample")).isTrue();
        assertThat(r.moduleOn("economy")).isTrue();
        assertThat(r.modules()).extracting(ModuleState::id).containsExactly("core", "sample", "economy");
        assertThat(r.lenses()).extracting(Lens::id).containsExactly("risk", "world", "cio");
        assertThat(r.words()).containsExactlyInAnyOrder("VAR", "EXP", "PREDEAL");
        assertThat(r.warnings()).isEmpty();
    }

    @Test
    void moduleOffTakesItsClassesEnginesPacksConnectorsApiWordsAndLensesWithIt() throws IOException {
        write(modules.resolve("sample.yaml"), "enabled: false\n");
        EmbeddedAccessRegistry r = registry();
        assertThat(r.moduleOn("sample")).isFalse();
        assertThat(r.module("sample").orElseThrow().reason()).contains("switched off").contains("config/modules/sample.yaml");
        assertThat(r.classOn("com.example.sample.var.VarService")).isFalse();
        assertThat(r.classOn("com.example.core.Thing")).isTrue();
        assertThat(r.moduleOfEngine("var")).contains("sample");
        assertThat(r.moduleOfApi("/api/v1/risk/var/explorer")).contains("sample");
        assertThat(r.moduleOfApi("/api/v1/riskier")).isEmpty();
        assertThat(r.moduleOfConnector("var-engine")).contains("sample");
        assertThat(r.packOn("sample-pack", "sample")).isFalse();
        assertThat(r.packOn("trading", "sample")).isFalse();          // by its domain: no module of the domain is on
        assertThat(r.packOn("core", "")).isTrue();
        assertThat(r.packOn("world-economy", "economy")).isTrue();
        assertThat(r.packOn("own", "health")).isTrue();               // a domain no module declares loads as the core's
        assertThat(r.words()).isEmpty();
        assertThat(r.lenses()).extracting(Lens::id).containsExactly("world", "cio");
    }

    @Test
    void theSettingWinsOverTheSiteFile() throws IOException {
        write(modules.resolve("sample.yaml"), "enabled: false\n");
        overrides.put("sample", true);
        EmbeddedAccessRegistry r = registry();
        assertThat(r.moduleOn("sample")).isTrue();
        assertThat(r.module("sample").orElseThrow().switchSource()).isEqualTo("setting drishti.modules.sample.enabled");
    }

    @Test
    void aLicenceNamesItsModulesAndItsDates() throws IOException {
        write(access.resolve("licence.yaml"), """
                licence:
                  customer: A bank
                  modules: [economy]
                  valid-to: 2027-12-31
                """);
        EmbeddedAccessRegistry r = registry();
        assertThat(r.licence().development()).isFalse();
        assertThat(r.licence().signed()).isFalse();
        assertThat(r.moduleOn("sample")).isFalse();
        assertThat(r.module("sample").orElseThrow().reason()).contains("not licensed").contains("does not include the module 'sample'");
        assertThat(r.moduleOn("economy")).isTrue();

        write(access.resolve("licence.yaml"), "licence: {customer: A bank, modules: ['*'], valid-to: 2026-01-31}\n");
        r.refresh();
        assertThat(r.moduleOn("economy")).isFalse();
        assertThat(r.module("economy").orElseThrow().reason()).contains("ended on 2026-01-31");
        assertThat(r.moduleOn("core")).isTrue();
    }

    @Test
    void aModuleWhoseRequirementIsOffIsOff() throws IOException {
        write(modules.resolve("aml.yaml"), "id: aml\ncode: false\nrequires: [sample]\n");
        write(modules.resolve("sample.yaml"), "enabled: false\n");
        EmbeddedAccessRegistry r = registry();
        assertThat(r.moduleOn("aml")).isFalse();
        assertThat(r.module("aml").orElseThrow().reason()).contains("needs the module 'sample'");
    }

    @Test
    void aCodeModuleNamedWithoutItsJarIsNotInstalled() throws IOException {
        write(modules.resolve("gov.yaml"), "id: gov\ndomain: gov\ncontributes: {packs: [budget]}\n");
        EmbeddedAccessRegistry r = registry();
        assertThat(r.module("gov").orElseThrow().installed()).isFalse();
        assertThat(r.module("gov").orElseThrow().reason()).contains("not installed");
        assertThat(r.packOn("budget", "gov")).isFalse();
    }

    @Test
    void aSiteModuleFileNamesTheModuleAndTheJarStillWins() throws IOException {
        // config/modules/sample.yaml names the module: without its jar, sample is known and not installed (its domain's packs stay off);
        // with the jar (here the test manifest on the class path), the jar's manifest is the module and the file only switches it
        String shipped = "enabled: true\nmodule: { id: sample, domain: sample, title: Sample }\n";   // the file a site keeps for the module
        write(modules.resolve("sample.yaml"), shipped);
        EmbeddedAccessRegistry r = registry();
        assertThat(r.module("sample").orElseThrow().installed()).isTrue();
        assertThat(r.moduleOn("sample")).isTrue();
        write(modules.resolve("gov.yaml"), shipped.replace("id: sample, domain: sample", "id: gov, domain: gov"));
        r = registry();
        assertThat(r.module("gov").orElseThrow().reason()).contains("not installed");
        assertThat(r.packOn("budget", "gov")).isFalse();
    }

    @Test
    void rolesOpenLensesAndActions() throws IOException {
        write(access.resolve("roles.yaml"), """
                roles:
                  - {id: risk-analyst, lenses: [risk], actions: {risk: [view, edit]}}
                  - {id: viewer, lenses: ['*']}
                """);
        write(access.resolve("assignments.yaml"), """
                assignments:
                  - {subject: alice, roles: [risk-analyst], attributes: {desk: RATES}}
                  - {subject: 'group:econ', roles: [viewer]}
                """);
        EmbeddedAccessRegistry r = registry();
        Subject alice = new Subject("alice", Set.of(), Set.of(), false);
        Subject bob = new Subject("bob", Set.of("econ"), Set.of(), false);
        Subject carol = new Subject("carol", Set.of(), Set.of(), false);
        Subject admin = new Subject("root", Set.of(), Set.of(), true);
        assertThat(r.lensesFor(alice)).extracting(Lens::id).containsExactly("risk");
        assertThat(r.allowed(alice, "risk", "edit")).isTrue();
        assertThat(r.allowed(alice, "risk", "approve")).isFalse();
        assertThat(r.lensesFor(bob)).extracting(Lens::id).containsExactly("risk", "world", "cio");
        assertThat(r.allowed(bob, "world", "view")).isTrue();
        assertThat(r.allowed(bob, "world", "edit")).isFalse();
        assertThat(r.lensesFor(carol)).isEmpty();
        assertThat(r.lensesFor(admin)).hasSize(3);
    }

    @Test
    void withoutRolesEveryOfferedLensIsOpen() throws IOException {
        EmbeddedAccessRegistry r = registry();
        Subject anyone = new Subject("x", Set.of(), Set.of(), false);
        assertThat(r.lensesFor(anyone)).hasSize(3);
        assertThat(r.allowed(anyone, "risk", "view")).isTrue();
        assertThat(r.allowed(anyone, "nope", "view")).isFalse();
    }

    static SwitchSnapshot.Entry entry(String id, Boolean on) {
        return new SwitchSnapshot.Entry(SwitchSnapshot.MODULE, id, SwitchSnapshot.EVERYONE, on, "why", "admin", 1L, "n-0000000001",
                Instant.parse("2026-11-07T11:00:00Z"));
    }

    @Test
    void theSwitchLedgerDecidesBelowTheLaunchSettingAndAboveTheFilesAndNothingIsWritten() throws IOException {
        write(modules.resolve("sample.yaml"), "enabled: true\n");
        Map<String, SwitchSnapshot.Entry> ledger = new HashMap<>();
        EmbeddedAccessRegistry r = registry();
        r.liveLedger(ledger::get);
        AtomicInteger heard = new AtomicInteger();
        r.onChange(heard::incrementAndGet);
        assertThat(r.moduleOn("sample")).isTrue();
        assertThat(r.ledgerEntry("sample")).isEmpty();

        ledger.put("sample", entry("sample", false));                       // Admin recorded it off for the cluster
        r.refresh();
        assertThat(r.moduleOn("sample")).isFalse();
        assertThat(r.module("sample").orElseThrow().switchSource()).isEqualTo("switch ledger");
        assertThat(r.module("sample").orElseThrow().reason()).isEqualTo("switched off (switch ledger)");
        assertThat(r.ledgerEntry("sample")).hasValueSatisfying(e -> assertThat(e.on()).isFalse());
        assertThat(heard.get()).isEqualTo(1);
        assertThat(Files.readString(modules.resolve("sample.yaml"))).isEqualTo("enabled: true\n");   // the file is never written

        ledger.put("sample", entry("sample", null));                        // a reset has no opinion: the file decides again
        r.refresh();
        assertThat(r.moduleOn("sample")).isTrue();
        assertThat(r.module("sample").orElseThrow().switchSource()).isEqualTo("config/modules/sample.yaml");

        ledger.put("sample", entry("sample", false));
        overrides.put("sample", true);                                       // a launch setting wins over the ledger (decision O2)
        r.refresh();
        assertThat(r.moduleOn("sample")).isTrue();
        assertThat(r.module("sample").orElseThrow().switchSource()).isEqualTo("setting drishti.modules.sample.enabled");

        EmbeddedAccessRegistry fromFile = registry();                         // the same setting in a configuration file: below the ledger
        fromFile.startLedger(id -> false, ledger::get);
        assertThat(fromFile.moduleOn("sample")).isFalse();
        assertThat(fromFile.module("sample").orElseThrow().switchSource()).isEqualTo("switch ledger");
        fromFile.startLedger(id -> true, id -> null);                         // joined once: a second start's ledger changes nothing
        assertThat(fromFile.moduleOn("sample")).isFalse();
    }

    @Test
    void aHandEditOfAModulesFileUnderALedgerEntryIsNotApplied() throws IOException {
        write(modules.resolve("sample.yaml"), "enabled: true\n");
        EmbeddedAccessRegistry r = registry();
        r.liveLedger(id -> "sample".equals(id) ? entry("sample", true) : null);
        java.util.List<EmbeddedAccessRegistry.FileEdit> told = new java.util.ArrayList<>();
        r.onFileEditNotApplied(told::add);

        write(modules.resolve("sample.yaml"), "enabled: false\n");
        r.refresh();
        assertThat(r.moduleOn("sample")).isTrue();                           // the ledger's entry stays in force
        assertThat(told).singleElement().satisfies(e -> {
            assertThat(e.module()).isEqualTo("sample");
            assertThat(e.fileOn()).isFalse();
            assertThat(e.entry().on()).isTrue();
        });

        write(modules.resolve("sample.yaml"), "enabled: true\n");          // an edit that agrees with the entry: nothing to tell
        r.refresh();
        assertThat(told).hasSize(1);
    }

    @Test
    void aBadFileIsAWarningNeverFatal() throws IOException {
        write(modules.resolve("sample.yaml"), "enabled: [unclosed\n");
        write(access.resolve("lenses.yaml"), "lenses:\n  - {title: no id}\n");
        EmbeddedAccessRegistry r = registry();
        assertThat(r.moduleOn("sample")).isTrue();
        assertThat(r.warnings()).anyMatch(w -> w.contains("sample.yaml")).anyMatch(w -> w.contains("without an id"));
    }

    @Test
    void theSiteReplacesALensAndALensNeedingAnUnknownModuleIsNotOffered() throws IOException {
        write(access.resolve("lenses.yaml"), """
                lenses:
                  - {id: cio, title: Chief information officer, modules: []}
                  - {id: gov, modules: [gov]}
                """);
        EmbeddedAccessRegistry r = registry();
        assertThat(r.lenses()).extracting(Lens::title).contains("Chief information officer");
        assertThat(r.lensOffered("gov")).isFalse();
        assertThat(r.warnings()).anyMatch(w -> w.contains("the lens 'gov'"));
    }

    @Test
    void functionsBelongToOneModuleAndGoWithIt() throws IOException {
        EmbeddedAccessRegistry r = registry();
        Map<String, Boolean> ledger = new HashMap<>();
        r.functionSwitches(ledger::get);
        assertThat(r.moduleOfFunction("var")).contains("sample");
        assertThat(r.moduleOfFunction("BI")).isEmpty();                       // a word no module declares is the core's
        assertThat(r.functionOfApi("/api/v1/risk/var/explorer")).contains("VAR");
        assertThat(r.functionOfApi("/api/v1/risk/exposure.xlsx")).contains("EXP");
        assertThat(r.functionOfApi("/api/v1/risk/exposure/predeal")).contains("PREDEAL");   // the most specific function wins
        assertThat(r.functionOfApi("/api/v1/pivot/query")).isEmpty();
        assertThat(r.functionOn("VAR")).isTrue();
        assertThat(r.lenses().get(0).functions()).containsExactly("VAR", "EXP", "TRD");
        Subject anyone = new Subject("x", Set.of(), Set.of(), false);
        assertThat(r.functionAllowed(anyone, "VAR")).isTrue();               // everyone until per-person grants (2.9.11.i)

        ledger.put("VAR", false);                                              // the administrator's switch (the mnemonic switch)
        assertThat(r.functionOn("VAR")).isFalse();
        assertThat(r.functionOffReason("VAR")).get().asString().contains("switched it off");
        assertThat(r.functionAllowed(anyone, "VAR")).isFalse();
        assertThat(r.functionOn("EXP")).isTrue();

        write(modules.resolve("sample.yaml"), "enabled: false\n");
        r.refresh();
        assertThat(r.functionOn("EXP")).isFalse();
        assertThat(r.functionOffReason("EXP")).get().asString().contains("module 'sample' is off");
        assertThat(r.functionOn("BI")).isTrue();
    }

    @Test
    void aFunctionWaitingForDataSaysSoAndOnlyThen() throws IOException {
        EmbeddedAccessRegistry r = registry();
        Map<String, Boolean> ledger = new HashMap<>();
        r.functionSwitches(ledger::get);
        String need = "EXP needs data: exposure-path is not bound; ask your data administrator";
        r.dataGate(w -> "EXP".equals(w) ? java.util.Optional.of(need) : java.util.Optional.empty());
        assertThat(r.functionOn("EXP")).isFalse();
        assertThat(r.dataGateReason("exp")).contains(need);                   // here, waiting for data: explains itself (DRS-1035)
        assertThat(r.dataGateReason("VAR")).isEmpty();
        ledger.put("EXP", false);                                              // switched off by an administrator: that reason wins
        assertThat(r.dataGateReason("EXP")).isEmpty();
        ledger.remove("EXP");
        write(modules.resolve("sample.yaml"), "enabled: false\n");          // its module off: gone, not waiting
        r.refresh();
        assertThat(r.dataGateReason("EXP")).isEmpty();
    }

    @Test
    void theStoreStampFollowsTheFiles() throws IOException {
        YamlAccessStore s = new YamlAccessStore(modules, access, new URLClassLoader(new URL[] {jar.toUri().toURL()}, null));
        long before = s.stamp();
        write(access.resolve("licence.yaml"), "licence: {modules: ['*']}\n");
        assertThat(s.stamp()).isNotEqualTo(before);
    }

    @Test
    void aContentModuleIsReadFromItsOwnDmodManifest() throws IOException {
        Path manifests = modules.getParent().resolve("checkout").resolve("modules");
        write(manifests.resolve("capital-markets/module.yaml"), """
                format: 1
                id: capitalmarkets
                version: 1.0.0
                title: Capital markets
                domain: capitalmarkets
                licence: {feature: capitalmarkets}
                requires: {optional: {market_data: ">=1.0 <2"}}
                packs: {folder: packs, list: [us-equities, funds]}
                functions: [USEQ, FUND]
                """);
        write(manifests.resolve("hello/module.yaml"), "format: 1\nid: hello\nversion: 1.0.0\njava: {jars: [hello.jar]}\n");
        ClassLoader cl = new URLClassLoader(new URL[] {jar.toUri().toURL()}, null);
        EmbeddedAccessRegistry r = new EmbeddedAccessRegistry(new YamlAccessStore(modules, access, cl,
                () -> com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.source(manifests.getParent())), overrides::get, clock);
        // a code module whose jar is not here is known by its folder manifest: its content counts, its code is absent (section 18.1)
        assertThat(r.modules()).extracting(ModuleState::id).contains("capitalmarkets", "hello");
        assertThat(r.moduleOn("capitalmarkets")).isTrue();                     // the optional requirement does not switch it off
        assertThat(r.words()).contains("USEQ", "FUND");
    }

    static void write(Path f, String text) throws IOException {
        Files.createDirectories(f.getParent());
        Files.writeString(f, text, StandardCharsets.UTF_8);
    }
}
