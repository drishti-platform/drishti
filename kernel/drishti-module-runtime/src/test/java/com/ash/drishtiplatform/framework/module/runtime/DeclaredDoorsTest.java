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

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The doors a module package declares (S15 module doors, D2 and D6): each with its address, or the file and key at fault. */
@Tag("kernel")
class DeclaredDoorsTest {

    /** A plugin with a record route, a page route, menus and cards of every form. */
    static final String PLUGIN = """
            format: 2
            routes:
              - {id: greet, path: "/greet/{name}", page: greet.html, function: HELLO}
              - {id: rec, path: "/rec/{id}", sutra: testing/greeting, function: HELLO, title: A greeting}
              - {id: play, path: /play, page: play.html, function: GRTPLAY}
              - {id: play2, path: /play2, page: play.html, playground: [VAR, PNL]}
            menus:
              - {menu: m, label: First greeting, route: rec, open: first}
              - {menu: m, label: Latest greeting, route: rec, open: latest}
              - {menu: m, label: One greeting, route: rec, params: {id: G-1}}
              - {menu: m, label: Sample greeting, route: rec, params: {id: G-1}, sample: true}
              - {menu: m, label: Gone, route: nothing}
              - {menu: m, label: No id, route: rec}
              - {menu: m, label: Bad open, route: rec, open: middle}
              - {menu: m, label: Nowhere}
            home:
              cards:
                - {title: Hello Bob, route: greet, params: {name: Bob}}
                - {title: Typed, cmd: "HELLO X"}
            """;

    @TempDir
    Path tmp;

    private int n;

    private List<DeclaredDoors.Door> doors(TestModule t) {
        Path work = tmp.resolve("w" + n++);
        Path dir = t.install(work, work.resolve("modules"));
        return DeclaredDoors.of(new ModuleCandidate(ModuleFolder.manifest(dir), dir, null));
    }

    private static Map<String, DeclaredDoors.Door> byId(List<DeclaredDoors.Door> ds) {
        return ds.stream().collect(Collectors.toMap(d -> d.kind() + ":" + d.id(), d -> d, (a, b) -> a, java.util.LinkedHashMap::new));
    }

    @Test
    void everyDeclaredDoorHasItsAddressOrItsFault() {
        TestModule t = new TestModule("doors");
        t.extraFiles.put("console/plugin.yaml", PLUGIN);
        Map<String, DeclaredDoors.Door> d = byId(doors(t));
        assertThat(d.get("menu:First greeting").address()).isEqualTo("/m/doors/rec/{id}");
        assertThat(d.get("menu:First greeting").open()).isEqualTo("first");
        assertThat(d.get("menu:First greeting").record()).isEqualTo("testing/greeting");
        assertThat(d.get("menu:Latest greeting").open()).isEqualTo("latest");
        assertThat(d.get("menu:One greeting").address()).isEqualTo("/m/doors/rec/G-1");
        assertThat(d.get("menu:One greeting").literal()).isEqualTo("G-1");
        assertThat(d.get("menu:Sample greeting").sample()).isTrue();
        assertThat(d.get("menu:Gone").problem()).contains("names the route nothing", "console/plugin.yaml");
        assertThat(d.get("menu:Gone").fix()).contains("greet", "rec");
        assertThat(d.get("menu:No id").problem()).contains("needs [id]");
        assertThat(d.get("menu:No id").fix()).contains("open: first");
        assertThat(d.get("menu:Bad open").problem()).contains("first or latest");
        assertThat(d.get("menu:Nowhere").problem()).contains("names no route, href or cmd");
        assertThat(d.get("card:Hello Bob").address()).isEqualTo("/m/doors/greet/Bob");
        assertThat(d.get("card:Hello Bob").literal()).isNull();                       // a page route's parameter is not a record id
        assertThat(d.get("card:Typed").address()).isEqualTo("/go?q=HELLO%20X%20%3CGO%3E");
        assertThat(d.get("word:HELLO").address()).isEqualTo("/go?q=HELLO%20%3CGO%3E");
        assertThat(d.get("playground:GRT")).isNull();                         // the module declares `playground:` (play2): no inference from GRTPLAY
        assertThat(d.get("playground:VAR").title()).isEqualTo("PLAY VAR");
        assertThat(d.get("playground:PNL")).isNotNull();
    }

    @Test
    void aLandingAndAHomeTheModuleDoesNotShipAreMissing() {
        TestModule t = new TestModule("doorh");
        t.extraManifest = "landing: \"home:doorh\"\nhome: {home: doorh, file: homes/doorh.home.yaml}\n";
        Map<String, DeclaredDoors.Door> d = byId(doors(t));
        assertThat(d.get("landing:home:doorh").problem()).contains("has no Home doorh");
        assertThat(d.get("home:doorh").problem()).contains("no such file");

        TestModule ok = new TestModule("doorok");
        ok.extraManifest = "landing: \"home:doorok\"\nhome: {home: doorok, file: homes/doorok.home.yaml}\n";
        ok.extraFiles.put("homes/doorok.home.yaml", "home: doorok\n");
        Map<String, DeclaredDoors.Door> e = byId(doors(ok));
        assertThat(e.get("landing:home:doorok").address()).isEqualTo("/home/doorok");
        assertThat(e.get("home:doorok").address()).isEqualTo("/home/doorok");

        TestModule lens = new TestModule("doorl");
        lens.extraManifest = "lenses: lenses/doorl.yaml\n";
        lens.extraFiles.put("lenses/doorl.yaml", "edition: doorl\ntitle: L\n");
        assertThat(byId(doors(lens)).get("lens:doorl").address()).isEqualTo("/lens/doorl");     // a lens file is one lens: its edition

        TestModule route = new TestModule("doorr");
        route.extraManifest = "landing: \"route:absent\"\n";
        assertThat(byId(doors(route)).get("landing:route:absent").problem()).contains("has no route absent");
    }

    @Test
    void twoMeasuresOnOneModuleAreOneDoorEach() {
        TestModule t = new TestModule("doorp");
        t.extraFiles.put("console/plugin.yaml", """
                format: 2
                routes:
                  - {id: a, path: /a, page: a.html, playground: VAR}
                  - {id: b, path: /b, page: b.html, playground: [var, "x y"]}
                """);
        List<DeclaredDoors.Door> ps = doors(t).stream().filter(x -> x.kind().equals("playground")).toList();
        assertThat(ps).extracting(DeclaredDoors.Door::problem).satisfiesExactly(
                p -> assertThat(p).isNull(), p -> assertThat(p).contains("two routes"), p -> assertThat(p).contains("not a measure"));
    }

    @Test
    void aPythonModuleAndAJavaModuleDeclaringTheSameHaveTheSameDoors() {
        TestModule java = new TestModule("twin");
        java.extraFiles.put("console/plugin.yaml", PLUGIN);
        TestModule python = new TestModule("twin");
        python.java = false;
        python.extraFiles.put("console/plugin.yaml", PLUGIN);
        assertThat(doors(python)).isEqualTo(doors(java));
    }

    @Test
    void twoEntriesWithOneLabelEachOpenKeyedByTheirTargetAndAnExternalLinkMustBeHttps() {
        TestModule t = new TestModule("doord");
        t.extraFiles.put("console/plugin.yaml", """
                format: 2
                routes:
                  - {id: a, path: /a, page: a.html, function: DA}
                  - {id: b, path: "/b/{x}", page: b.html}
                menus:
                  - {menu: m, label: Same, route: a}
                  - {menu: m, label: Same, cmd: "DA"}
                  - {menu: m, label: Docs, href: "https://example.org/guide"}
                  - {menu: m, label: Plain, href: "http://example.org/guide"}
                home:
                  cards:
                    - {title: Twice, route: a}
                    - {title: Twice, route: a}
                admin-pages:
                  - {id: da-settings, label: Settings, route: a}
                  - {id: da-old, href: /admin/da-old}
                  - {id: da-plain}
                  - {id: da-param, route: b}
                  - {id: da-gone, route: none}
                """);
        List<DeclaredDoors.Door> all = doors(t);
        Map<String, DeclaredDoors.Door> d = byId(all);
        assertThat(d).doesNotContainKeys("menu:Same", "card:Twice");          // a shared label is no door of its own: each entry keyed by its target
        assertThat(d.get("menu:Same@a").address()).isEqualTo("/m/doord/a");
        assertThat(d.get("menu:Same@a").title()).isEqualTo("Same");
        assertThat(d.get("menu:Same@DA").address()).isEqualTo("/go?q=DA%20%3CGO%3E");
        assertThat(all.stream().filter(x -> x.kind().equals("card") && x.title().equals("Twice"))).singleElement()
                .satisfies(x -> assertThat(x.id()).isEqualTo("Twice@a"));
        assertThat(d.get("menu:Docs").address()).isEqualTo("https://example.org/guide");
        assertThat(DeclaredDoors.external(d.get("menu:Docs").address())).isTrue();
        assertThat(d.get("menu:Plain").problem()).contains("neither a console path nor an https: address");
        assertThat(d.get("admin:da-settings").address()).isEqualTo("/m/doord/a");
        assertThat(d.get("admin:da-settings").title()).isEqualTo("Settings");
        assertThat(d.get("admin:da-old").address()).isEqualTo("/admin/da-old");
        assertThat(d.get("admin:da-plain").address()).isEqualTo("/admin/da-plain");
        assertThat(d.get("admin:da-param").problem()).contains("needs parameters");
        assertThat(d.get("admin:da-gone").problem()).contains("names the route none");
        assertThat(DeclaredDoors.KINDS).contains("admin");
    }

    @Test
    void aModuleDeclaringNoPlaygroundKeepsTheOlderWordForOneReleaseAndAWordlessHookRouteHasItsDoor() {
        TestModule t = new TestModule("sa_ccr_old");                         // as the released sa_ccr_py 0.1.1: CCRPLAY, no `playground:`
        t.extraFiles.put("console/plugin.yaml", """
                format: 2
                routes:
                  - {id: capital, path: /capital, page: c.html, function: CCRPLAY}
                  - {id: item, path: "/item/{name}", page: i.html}
                type-ahead:
                  - {pattern: '^\\s*it(?:\\s+(.*))?$', title: "Item {text}", route: item, param: name}
                  - {pattern: '^\\s*no$', title: "No", route: absent}
                """);
        Map<String, DeclaredDoors.Door> d = byId(doors(t));
        assertThat(d.get("playground:CCR").address()).isEqualTo("/go?q=PLAY%20CCR%20%3CGO%3E");
        assertThat(d.get("hook:item").address()).isEqualTo("/m/sa_ccr_old/item/{name}");
        assertThat(DeclaredDoors.fill(d.get("hook:item").address(), "box 7")).isEqualTo("/m/sa_ccr_old/item/box%207");
        assertThat(d.get("hook:absent").problem()).contains("names the route absent");
        assertThat(DeclaredDoors.inferredPlaygrounds(List.of(Map.of("id", "c", "page", "c.html", "function", "CCRPLAY")))).containsExactly("CCR");
        assertThat(DeclaredDoors.inferredPlaygrounds(List.of(Map.of("id", "c", "page", "c.html", "function", "CCRPLAY"),
                Map.of("id", "p", "page", "p.html", "playground", "PNL")))).isEmpty();
    }

    @Test
    void aReleasedPackageWithTwoEntriesOfOneLabelKeepsBothOpenAndIsNamedForTheWarningAndC19() {
        TestModule t = new TestModule("le_old");                              // as the released large_exposures_py 0.1.1
        t.extraFiles.put("console/plugin.yaml", """
                format: 2
                routes:
                  - {id: concentration, path: /concentration, page: c.html}
                  - {id: lecp, path: /lecp, page: p.html}
                  - {id: lex, path: /lex, page: x.html}
                menus:
                  - {menu: le_old, label: Large exposures, route: concentration, icon: shield}
                  - {menu: le_old, label: Large exposure counterparties, route: lecp}
                  - {menu: le_old, label: Large exposures, route: lex}
                """);
        Path work = tmp.resolve("w" + n++);
        Path dir = t.install(work, work.resolve("modules"));
        ModuleCandidate c = new ModuleCandidate(ModuleFolder.manifest(dir), dir, null);
        Map<String, DeclaredDoors.Door> d = byId(DeclaredDoors.of(c));
        assertThat(d.get("menu:Large exposures@concentration").address()).isEqualTo("/m/le_old/concentration");
        assertThat(d.get("menu:Large exposures@lex").address()).isEqualTo("/m/le_old/lex");
        assertThat(d.get("menu:Large exposure counterparties").address()).isEqualTo("/m/le_old/lecp");
        assertThat(d.values()).noneMatch(DeclaredDoors.Door::missing);
        assertThat(DeclaredDoors.sharedLabels(c)).singleElement().asString()
                .startsWith("menu Large exposures: console/plugin.yaml: 2 menu entries are labelled 'Large exposures'");
    }
}
