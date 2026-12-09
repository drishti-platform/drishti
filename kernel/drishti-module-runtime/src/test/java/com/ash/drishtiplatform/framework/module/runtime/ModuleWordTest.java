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
package com.ash.drishtiplatform.framework.module.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** MM12: the word MODULE in each of its forms and each refusal sentence; the landing's address; the command catalogue. */
@Tag("kernel")
class ModuleWordTest {

    private final List<String> stored = new ArrayList<>();
    private boolean self = true;

    private ModuleWord.Directory dir(ModuleWord.Entry... entries) {
        return new ModuleWord.Directory() {
            public List<ModuleWord.Entry> entitled() {
                return List.of(entries);
            }

            public Map<String, Object> commands(String id) {
                return Map.of("module", id);
            }

            public boolean selfService() {
                return self;
            }

            public void activate(List<String> ids, boolean on) {
                ids.forEach(i -> stored.add((on ? "+" : "-") + i));
            }
        };
    }

    private static ModuleWord.Entry e(String id, boolean active, boolean pinned, String... requires) {
        return new ModuleWord.Entry(id, id.toUpperCase(), "/home/" + id, active, pinned, List.of(requires));
    }

    private ModuleWord.Result run(String text, ModuleWord.Entry... entries) {
        return ModuleWord.run(text, dir(entries)).orElseThrow();
    }

    @Test
    void onlyTheWordIsHandled() {
        assertThat(ModuleWord.run("GEOC CA", dir())).isEmpty();
        assertThat(ModuleWord.isWord("  module geography")).isTrue();
        assertThat(ModuleWord.isWord("MODULES")).isFalse();
    }

    @Test
    void moduleAloneOpensMyModules() {
        ModuleWord.Result r = run("MODULE", e("geo", true, false));
        assertThat(r.kind()).isEqualTo(ModuleWord.Kind.MINE);
        assertThat(r.address()).isEqualTo("/modules");
        assertThat(r.data()).isEqualTo(List.of("geo"));
    }

    @Test
    void moduleIdOpensTheLandingWithTheActivateBarWhenInactive() {
        ModuleWord.Result on = run("module geo", e("geo", true, false));
        assertThat(on.kind()).isEqualTo(ModuleWord.Kind.LANDING);
        assertThat(on.address()).isEqualTo("/home/geo");
        assertThat(on.bar()).isFalse();
        assertThat(run("MODULE GEO", e("geo", false, false)).bar()).isTrue();
    }

    @Test
    void unknownOrNotEntitledIsOneSentence() {
        ModuleWord.Result r = run("MODULE nothing", e("geo", true, false));
        assertThat(r.kind()).isEqualTo(ModuleWord.Kind.REFUSED);
        assertThat(r.text()).isEqualTo("There is no module \"nothing\" for you");
        assertThat(run("MODULE nothing COMMANDS").text()).isEqualTo(r.text());
        assertThat(run("MODULE nothing OFF").text()).isEqualTo(r.text());
    }

    @Test
    void commandsShowTheCatalogue() {
        ModuleWord.Result r = run("MODULE geo COMMANDS", e("geo", true, false));
        assertThat(r.kind()).isEqualTo(ModuleWord.Kind.COMMANDS);
        assertThat(r.data()).isEqualTo(Map.of("module", "geo"));
    }

    @Test
    void onActivatesWhatItRequiresAndOffRefusesWhatOthersNeed() {
        ModuleWord.Entry base = e("base", false, false);
        ModuleWord.Entry top = e("top", false, false, "base");
        assertThat(run("MODULE top ON", base, top).kind()).isEqualTo(ModuleWord.Kind.CHANGED);
        assertThat(stored).containsExactly("+top", "+base");
        stored.clear();
        ModuleWord.Result r = run("MODULE base OFF", e("base", true, false), e("top", true, false, "base"));
        assertThat(r.kind()).isEqualTo(ModuleWord.Kind.REFUSED);
        assertThat(r.text()).isEqualTo("BASE is needed by TOP: turn those off first");
        assertThat(stored).isEmpty();
        assertThat(run("MODULE top OFF", e("base", true, false), e("top", true, false, "base")).kind()).isEqualTo(ModuleWord.Kind.CHANGED);
        assertThat(stored).containsExactly("-top");
    }

    @Test
    void aPinnedModuleStaysOnAndSelfServiceCanBeOff() {
        assertThat(run("MODULE core OFF", e("core", true, true)).text()).isEqualTo("CORE is part of this application and cannot be turned off.");
        self = false;
        assertThat(run("MODULE geo ON", e("geo", false, false)).text()).contains("turned off on this installation");
        assertThat(run("MODULE geo", e("geo", false, false)).kind()).isEqualTo(ModuleWord.Kind.LANDING);
    }

    @Test
    void alreadyInThatStateAndBadFormsAreSaidInWords() {
        assertThat(run("MODULE geo ON", e("geo", true, false)).text()).isEqualTo("GEO is already in your installation");
        assertThat(run("MODULE geo OFF", e("geo", false, false)).text()).isEqualTo("GEO is already out of your installation");
        assertThat(run("MODULE geo SIDEWAYS", e("geo", true, false)).text()).isEqualTo("MODULE [<id> [COMMANDS | ON | OFF]]");
        assertThat(run("MODULE geo ON now", e("geo", true, false)).kind()).isEqualTo(ModuleWord.Kind.REFUSED);
        assertThat(stored).isEmpty();
    }

    @Test
    void theWordIsReservedAndLandingsResolve() {
        assertThat(KernelFacts.RESERVED_WORDS).contains("MODULE");
        DmodManifest m = DmodManifest.read(new java.io.ByteArrayInputStream(("""
                format: 1
                id: land
                version: 1.0.0
                title: T
                about: A
                domain: d
                publisher: {name: P, id: p}
                licence: {feature: f}
                kernel: ">=0.1 <1.0"
                rachana: ">=1.0"
                contracts: ">=1.0"
                plugin-api: ">=2.0"
                elements: ">=2.4 <4"
                landing: "home:land"
                """).getBytes(java.nio.charset.StandardCharsets.UTF_8)), "t");
        assertThat(ModuleLanding.address(m, List.of())).contains("/home/land");
        RouteTable.Route route = new RouteTable.Route("land", "1.0.0", "main", "/m/land/main", null, null, null, null, null, null);
        DmodManifest r = DmodManifest.read(new java.io.ByteArrayInputStream(("""
                format: 1
                id: land
                version: 1.0.0
                title: T
                about: A
                domain: d
                publisher: {name: P, id: p}
                licence: {feature: f}
                kernel: ">=0.1 <1.0"
                rachana: ">=1.0"
                contracts: ">=1.0"
                plugin-api: ">=2.0"
                elements: ">=2.4 <4"
                landing: "route:main"
                """).getBytes(java.nio.charset.StandardCharsets.UTF_8)), "t");
        assertThat(ModuleLanding.address(r, List.of(route))).contains("/m/land/main");
        assertThat(ModuleLanding.address(r, List.of())).isEmpty();
    }

    @Test
    void theCatalogueListsEverySection(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) {
        Dmod.write(dir.resolve("functions.yaml"), "functions:\n  - {word: HI, about: Hello}\ncalc:\n  - {name: f, worked: \"f(1) = 1\"}\n");
        DmodManifest m = DmodManifest.read(new java.io.ByteArrayInputStream(("""
                format: 1
                id: cat
                version: 1.0.0
                title: Cat
                about: A
                domain: d
                publisher: {name: P, id: p}
                licence: {feature: f}
                kernel: ">=0.1 <1.0"
                rachana: ">=1.0"
                contracts: ">=1.0"
                plugin-api: ">=2.0"
                elements: ">=2.4 <4"
                functions: functions.yaml
                """).getBytes(java.nio.charset.StandardCharsets.UTF_8)), "t");
        Map<String, Object> c = ModuleCommands.catalogue(new ModuleCandidate(m, dir, null));
        assertThat(c).containsKeys("functions", "pivot-words", "cli", "api", "calc", "engines", "tools");
        assertThat((List<?>) c.get("functions")).hasSize(1);
        assertThat((List<?>) c.get("calc")).hasSize(1);
        assertThat((List<?>) c.get("tools")).isEmpty();
    }
}
