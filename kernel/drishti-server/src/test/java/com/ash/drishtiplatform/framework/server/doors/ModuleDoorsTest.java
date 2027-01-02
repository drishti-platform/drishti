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
package com.ash.drishtiplatform.framework.server.doors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.kernel.home.HomeDefinition;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.module.runtime.Dmod;
import com.ash.drishtiplatform.framework.module.runtime.ModuleCandidate;
import com.ash.drishtiplatform.framework.module.runtime.ModuleFolder;
import com.ash.drishtiplatform.framework.module.runtime.ModuleRuntime;
import com.ash.drishtiplatform.framework.module.runtime.TestModule;
import com.ash.drishtiplatform.framework.server.home.HomeController;
import com.ash.drishtiplatform.framework.server.modules.ModuleNode;
import com.ash.drishtiplatform.framework.server.modules.ModuleWordController;
import com.ash.drishtiplatform.framework.server.security.CommandSwitches;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.ObjectProvider;

/** The doors table for a person (S15 module doors, D2-D4): states open, no-data, not-for-you and missing, records picked when opened. */
@Tag("kernel")
class ModuleDoorsTest {

    static final String PLUGIN = """
            format: 2
            routes:
              - {id: rec, path: "/rec/{id}", sutra: testing/greeting, function: HELLO}
              - {id: play, path: /play, page: play.html, playground: GRT}
            menus:
              - {menu: m, label: Latest, route: rec, open: latest}
              - {menu: m, label: Gone, route: absent}
            admin-pages:
              - {id: grt-tools, label: Tools}
            """;

    @TempDir
    Path tmp;

    private final Principal ana = new Principal("ana", List.of("analyst"));
    private final List<String> ids = new ArrayList<>();
    private final Map<String, String> plugins = new java.util.HashMap<>();   // a module's own plugin.yaml (default PLUGIN)
    private final Map<String, String> functions = new java.util.HashMap<>(); // a module's own functions (default [{word: HELLO}])
    private final Map<String, String> landings = new java.util.HashMap<>();  // a module's own landing (default home:<id>)
    private final Map<String, String> packLines = new java.util.HashMap<>(); // a module's own packs: line (default none)
    /** The search's failure for the next listing (a source that timed out), or null. */
    private String searchFails;
    /** The business date the search's records are dated, or null: a listing as of an earlier date does not hold them (AsOf.LATEST does). */
    private java.time.LocalDate searchDated;
    /** The store's answer for a kind the search does not hold: its rows' key values (null: the store has no such dataset). */
    private List<String> stored;
    /** A dated store (F10): its days, oldest first, and each day's rows ({greetingId, AT}); null: the undated store of {@link #stored}. */
    private java.util.TreeMap<java.time.LocalDate, List<Map<String, Object>>> days;
    private SourceRouter router;
    private com.ash.drishtiplatform.framework.server.security.Entitlements entitlements;

    @SuppressWarnings("unchecked")
    private ModuleDoors doors(Map<String, Object> mine, List<HomeDefinition> offered, String... modules) {
        ModuleNode node = mock(ModuleNode.class);
        ModuleRuntime rt = mock(ModuleRuntime.class);
        when(node.runtime()).thenReturn(rt);
        List<ModuleNode.Entry> entries = new ArrayList<>();
        for (String id : modules) {
            Path work = tmp.resolve("w-" + id);
            Path dmod = new TestModule(id).functions(functions.getOrDefault(id, "[{word: HELLO}]")).file("console/plugin.yaml", plugins.getOrDefault(id, PLUGIN))
                    .manifestLines("landing: \"" + landings.getOrDefault(id, "home:" + id) + "\"\nhome: {home: " + id + ", file: homes/" + id + ".home.yaml}\n"
                            + packLines.getOrDefault(id, ""))
                    .file("homes/" + id + ".home.yaml", "home: " + id + "\n").pack(work);
            Path dir = work.resolve("unpacked");
            Dmod.unpack(dmod, dir);
            ModuleCandidate c = new ModuleCandidate(ModuleFolder.manifest(dir), dir, null);
            when(rt.candidate(id)).thenReturn(Optional.of(c));
            ModuleNode.Entry e = new ModuleNode.Entry(id, "1.0.0", ModuleNode.State.ACTIVE, id, id, List.of(), List.of(), "");
            when(node.entry(id)).thenReturn(Optional.of(e));
            entries.add(e);
        }
        when(node.entries()).thenReturn(entries);
        ModuleWordController words = mock(ModuleWordController.class);
        when(words.mineOf(any())).thenReturn(mine);
        HomeController homes = mock(HomeController.class);
        when(homes.offeredTo(any())).thenReturn(offered);
        router = mock(SourceRouter.class);
        when(router.list(anyString(), anyString(), anyInt(), any(Duration.class), any(), any())).thenAnswer(i -> {
            if (searchFails != null) {
                ((com.ash.drishtiplatform.rachana.bind.SourceFailures) i.getArgument(5)).add("lake", searchFails);
                return new SourceRouter.Listing(List.of(), Map.of("lake", searchFails));
            }
            java.time.LocalDate asked = ((com.ash.drishtiplatform.api.AsOf) i.getArgument(4)).businessDate();
            boolean later = searchDated != null && asked != null && asked.isBefore(searchDated);
            return new SourceRouter.Listing(i.getArgument(0).equals("greeting") && !later ? ids.stream().map(x -> new EntityHit(EntityRef.of("greeting", x), x, "")).toList()
                    : List.of(), Map.of());
        });
        ObjectProvider<SourceRouter> sources = mock(ObjectProvider.class);
        when(sources.getIfAvailable()).thenReturn(router);
        ObjectProvider<CommandSwitches> switches = mock(ObjectProvider.class);
        ModuleDoors d = new ModuleDoors(node, words, homes, switches, sources);
        d.dataView(store());
        entitlements = mock(com.ash.drishtiplatform.framework.server.security.Entitlements.class);
        when(entitlements.mayOpenKind(any(), anyString())).thenReturn(true);
        d.entitlements(entitlements);
        return d;
    }

    /** A store that holds the kind greeting undated, with the key values {@link #stored} (none: an empty dataset; null: no dataset at all). */
    private com.ash.drishtiplatform.framework.server.data.DataViewService store() {
        var dv = mock(com.ash.drishtiplatform.framework.server.data.DataViewService.class);
        try {
            when(dv.dates(anyString())).thenAnswer(i -> days == null ? List.of() : List.copyOf(days.keySet()));
            when(dv.dataset(anyString())).thenAnswer(i -> {
                if (days != null) {
                    return new com.ash.drishtiplatform.framework.server.data.DataViewService.Dataset(i.getArgument(0), "p", "G", "Greeting", "", "", "",
                            "greetingId", "c", "jsonl", "t", true, false, List.of(new com.ash.drishtiplatform.framework.server.data.DataViewService.Column("greetingId", "text", ""),
                                    new com.ash.drishtiplatform.framework.server.data.DataViewService.Column("AT", "timestamp", "")));
                }
                if (stored == null) {
                    throw new com.ash.drishtiplatform.api.error.DrishtiException(com.ash.drishtiplatform.api.error.ErrorCode.NO_SOURCE_FOR_KIND, "no stored dataset");
                }
                return new com.ash.drishtiplatform.framework.server.data.DataViewService.Dataset(i.getArgument(0), "p", "G", "Greeting", "", "", "",
                        "greetingId", "c", "jsonl", "t", false, false, List.of());
            });
            when(dv.walk(any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean(), org.mockito.ArgumentMatchers.anyLong(), any())).thenAnswer(i -> {
                com.ash.drishtiplatform.framework.server.data.DataViewService.RowSink sink = i.getArgument(7);
                long n = 0;
                if (days != null) {
                    for (Map<String, Object> row : days.get((java.time.LocalDate) i.getArgument(1))) {
                        n++;
                        if (!sink.row(row)) {
                            break;
                        }
                    }
                    return new com.ash.drishtiplatform.framework.server.data.DataViewService.Walk(n, n, false, false, "scan");
                }
                for (String id : stored) {
                    n++;
                    if (!sink.row(Map.of("greetingId", id))) {
                        break;
                    }
                }
                return new com.ash.drishtiplatform.framework.server.data.DataViewService.Walk(n, n, false, false, "scan");
            });
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        return dv;
    }

    private static Map<String, Object> mine(String id, boolean active) {
        return Map.of("mine", List.of(Map.of("id", id, "active", active)));
    }

    private static HomeDefinition home(String name) {
        return new HomeDefinition(name, name, "", List.of(name), null, true, List.of(), null, null);
    }

    private static Map<String, ModuleDoors.Row> byId(List<ModuleDoors.Row> rows) {
        return rows.stream().collect(Collectors.toMap(r -> r.kind() + ":" + r.id(), r -> r, (a, b) -> a, java.util.LinkedHashMap::new));
    }

    @Test
    void aPersonSeesEachDoorWithItsState() {
        ids.addAll(List.of("G-1", "G-2"));
        ModuleDoors d = doors(mine("doors_a", true), List.of(home("doors_a"), home("trader")), "doors_a");
        Map<String, ModuleDoors.Row> r = byId(d.of(ana));
        assertThat(r.get("landing:home:doors_a").state()).isEqualTo("open");
        assertThat(r.get("home:doors_a").address()).isEqualTo("/home/doors_a");
        assertThat(r.get("menu:Latest").address()).isEqualTo("/doors/open?module=doors_a&kind=menu&id=Latest");
        assertThat(r.get("menu:Gone").state()).isEqualTo("missing");
        assertThat(r.get("menu:Gone").reason()).contains("names the route absent");
        assertThat(r.get("playground:GRT").state()).isEqualTo("open");
        assertThat(r.get("home:trader").module()).isEqualTo("trader");         // a Home offered that no module declares: the View as row
        assertThat(d.open(ana, "doors_a", "menu", "Latest")).contains("/m/doors_a/rec/G-2");
        assertThat(d.open(ana, "doors_a", "menu", "Gone")).isEmpty();
    }

    /** A module whose pack did not load (a clash with another pack): every door of it is drawn closed with that pack's reason, never a link to a 404. */
    @Test
    void theDoorsOfAModuleWhosePackDidNotLoadAreClosedWithItsReason() {
        ids.add("G-1");
        packLines.put("doors_p", "packs: {folder: packs, list: [doors_p]}\n");
        ModuleDoors d = doors(mine("doors_p", true), List.of(home("doors_p")), "doors_p");
        var registry = com.ash.drishtiplatform.framework.packs.PackRegistry.of(List.of());
        registry.problems().put("doors_p", "field COUNTRY is defined by both pack 'other' and pack 'doors_p'");
        d.packs(registry);
        List<ModuleDoors.Row> rows = d.of(ana).stream().filter(r -> r.module().equals("doors_p") && !r.id().equals("Gone")).toList();   // Gone is missing for its own reason
        assertThat(rows).isNotEmpty().allSatisfy(r -> {
            assertThat(r.state()).as(r.kind() + " " + r.id()).isEqualTo("missing");
            assertThat(r.address()).isNull();
            assertThat(r.reason()).contains("the pack doors_p of the module doors_p did not load").contains("field COUNTRY");
        });
    }

    /** A refused reload of a pack whose last good version keeps running is a problem of the pack, not a closed module: its doors stay open. */
    @Test
    void theDoorsOfAModuleWhosePackKeepsItsLastGoodVersionStayOpen() {
        ids.add("G-1");
        packLines.put("doors_k", "packs: {folder: packs, list: [doors_k]}\n");
        ModuleDoors d = doors(mine("doors_k", true), List.of(home("doors_k")), "doors_k");
        var running = new com.ash.drishtiplatform.framework.packs.Pack("doors_k", "1.0.0", "Doors k", "", tmp, Map.of());
        var registry = com.ash.drishtiplatform.framework.packs.PackRegistry.of(List.of(running));
        registry.problems().put("doors_k", "field COUNTRY is defined by both pack 'other' and pack 'doors_k' (the last good version keeps running)");
        d.packs(registry);
        assertThat(byId(d.of(ana)).get("home:doors_k").state()).isEqualTo("open");
    }

    @Test
    void aModuleWithNoRowsOpensItsFirstUsePanel() {
        stored = List.of();                                                   // the store holds the kind and it is empty
        ModuleDoors d = doors(mine("doors_b", true), List.of(home("doors_b")), "doors_b");
        Map<String, ModuleDoors.Row> r = byId(d.of(ana));
        assertThat(r.get("home:doors_b").state()).isEqualTo("no-data");
        assertThat(r.get("menu:Latest").state()).isEqualTo("no-data");
        assertThat(d.open(ana, "doors_b", "menu", "Latest")).contains("/modules/doors_b/first-use");
        Map<String, Object> panel = d.firstUse("doors_b");
        assertThat(panel.get("empty")).isEqualTo(true);
        assertThat(panel.get("kinds").toString()).contains("greeting");
    }

    @Test
    void aModuleThatIsNotTheirsOrSwitchedOffIsNotForThem() {
        assertThat(doors(Map.of("mine", List.of()), List.of(), "doors_c").of(ana)).allMatch(r -> r.state().equals("not-for-you") || r.state().equals("missing"));
        ModuleDoors off = doors(mine("doors_d", false), List.of(), "doors_d");
        assertThat(byId(off.of(ana)).get("home:doors_d").reason()).contains("MODULE doors_d ON");
        ModuleDoors noHome = doors(mine("doors_e", true), List.of(), "doors_e");
        ids.add("G-1");
        assertThat(byId(noHome.of(ana)).get("home:doors_e").state()).isEqualTo("not-for-you");
    }

    @Test
    void twoModulesNamingOneMeasureLeavePlayAmbiguous() {
        ids.add("G-1");
        Map<String, Object> both = Map.of("mine", List.of(Map.of("id", "doors_f", "active", true), Map.of("id", "doors_g", "active", true)));
        List<ModuleDoors.Row> rows = doors(both, List.of(), "doors_f", "doors_g").of(ana);
        assertThat(rows.stream().filter(r -> r.kind().equals("playground"))).hasSize(2).allMatch(r -> r.state().equals("missing") && r.reason().contains("two modules"));
    }

    @Test
    void aDoorUnderAnAddressAGateClosesIsNotForYouWithTheGatesWordsNeverALive403() {
        var closed = java.util.List.of(new com.ash.drishtiplatform.framework.identity.DoorGate.Closed("/live/trade", false, "you may not read trades"),
                new com.ash.drishtiplatform.framework.identity.DoorGate.Closed("/bi/", true, "needs the bi power"));
        var rows = java.util.List.of(
                new ModuleDoors.Row("trading_systems", "menu", "Trade blotter", "Trade blotter", "/live/trade", "open", null, null),
                new ModuleDoors.Row("trading_systems", "menu", "Positions", "Positions", "/live/trades", "open", null, null),
                new ModuleDoors.Row("rupaka", "card", "Catalogue", "Catalogue", "/bi/catalogue?kind=report", "open", null, null),
                new ModuleDoors.Row("rupaka", "menu", "Off", "Off", null, "missing", "no route", "declare it"));
        var got = ModuleDoors.gated(rows, closed);
        assertThat(got.get(0).state()).isEqualTo("not-for-you");
        assertThat(got.get(0).reason()).isEqualTo("you may not read trades");
        assertThat(got.get(1).state()).isEqualTo("open");                     // an exact address closes that address only
        assertThat(got.get(2).state()).isEqualTo("not-for-you");              // a prefix closes everything under it, whatever the query
        assertThat(got.get(3).state()).isEqualTo("missing");                  // a missing door stays missing
        assertThat(ModuleDoors.gated(rows, java.util.List.of())).isSameAs(rows);
        assertThat(new com.ash.drishtiplatform.framework.identity.DoorGate.Closed("/bi/", true, "x").covers("/bi")).isTrue();
        assertThat(new com.ash.drishtiplatform.framework.identity.DoorGate.Closed("/bi/", true, "x").covers("/bin/x")).isFalse();
    }

    @Test
    void anOpenDoorOfAKindThePersonMayNotOpenIsNotForThemAndNamesNoRecord() {
        ids.addAll(List.of("G-1", "G-2"));
        ModuleDoors d = doors(mine("doors_h", true), List.of(home("doors_h")), "doors_h");
        when(entitlements.mayOpenKind(any(), org.mockito.ArgumentMatchers.eq("greeting"))).thenReturn(false);
        ModuleDoors.Row latest = byId(d.of(ana)).get("menu:Latest");
        assertThat(latest.state()).isEqualTo("not-for-you");
        assertThat(latest.reason()).contains("may not open greeting");
        assertThat(d.open(ana, "doors_h", "menu", "Latest")).isEmpty();      // no id of a record they may not open, in any address
        // the same door in the person's console answer (GET /api/v1/me/console closed), its exact address and the table's own words
        var gate = new ModuleDoors.TableGate(provider(d));
        assertThat(com.ash.drishtiplatform.framework.server.console.ConsoleClosedTest.closedOfAnswer(List.of(gate), ana)).asList()
                .contains(Map.of("address", latest.address(), "prefix", false, "reason", latest.reason()));
    }

    @Test
    void everyNotForYouRowWithAnAddressIsClosedByTheGatesForEachPerson() {
        ids.addAll(List.of("G-1", "G-2"));
        // doors_h: active, its Home not offered; doors_off: switched off by the person; doors_none: not granted (no row of theirs)
        Map<String, Object> mine = Map.of("mine", List.of(Map.of("id", "doors_h", "active", true), Map.of("id", "doors_off", "active", false)));
        ModuleDoors d = doors(mine, List.of(), "doors_h", "doors_off", "doors_none");
        when(entitlements.mayOpenKind(any(), org.mockito.ArgumentMatchers.eq("greeting"))).thenReturn(false);   // nor the kind
        when(entitlements.isAdmin(any())).thenAnswer(i -> ((Principal) i.getArgument(0)).roles().contains("admin"));
        var gate = new ModuleDoors.TableGate(provider(d));
        d.doorGates(List.of(gate, p -> List.of(new com.ash.drishtiplatform.framework.identity.DoorGate.Closed("/bi/", true, "needs the bi power"))));
        for (Principal p : List.of(ana, new Principal("nobody", List.of()), new Principal("root", List.of("admin")))) {
            var closed = com.ash.drishtiplatform.framework.identity.DoorGate.all(List.of(gate), p);
            List<ModuleDoors.Row> off = d.of(p).stream().filter(r -> r.state().equals("not-for-you") && r.address() != null).toList();
            assertThat(off).as("a person with something not theirs").isNotEmpty();
            assertThat(off).as("doors into a module switched off or not granted are in the table").extracting(ModuleDoors.Row::module)
                    .contains("doors_off", "doors_none");
            List<ModuleDoors.Row> all = d.of(p);
            int shared = 0;
            for (ModuleDoors.Row r : off) {
                boolean another = all.stream().anyMatch(o -> !o.state().equals("not-for-you") && !o.state().equals("missing") && r.address().equals(o.address())
                        && !o.module().equals(r.module()));
                if (another) {                                                                    // the same address is theirs by another module: open
                    shared++;
                    continue;
                }
                List<String> reasons = off.stream().filter(o -> o.address().equals(r.address())).map(ModuleDoors.Row::reason).toList();   // one address, one reason of its rows
                assertThat(com.ash.drishtiplatform.framework.identity.DoorGate.find(closed, r.address())).as(p.user() + ": " + r.module() + " " + r.kind() + " " + r.id())
                        .hasValueSatisfying(c -> assertThat(reasons).contains(c.reason()));
            }
            if (p.user().equals("nobody")) {
                assertThat(shared).as("the three modules share one plugin: a word of doors_h is also doors_none's").isPositive();
            }
            for (ModuleDoors.Row r : all) {                                                       // and nothing reachable is closed
                boolean ownClosed = off.stream().anyMatch(o -> o.module().equals(r.module()) && o.address().equals(r.address()));   // e.g. a landing onto a Home not offered
                if (!r.state().equals("not-for-you") && r.address() != null && !ownClosed) {
                    assertThat(com.ash.drishtiplatform.framework.identity.DoorGate.find(closed, r.address())).as(p.user() + " open: " + r.module() + " " + r.id()).isEmpty();
                }
            }
        }
    }

    @Test
    void aModuleThePersonDoesNotHaveClosesOnlyItsOwnAddresses() {
        plugins.put("doors_x", """
                format: 2
                routes:
                  - {id: board, path: /board, page: b.html}
                  - {id: list, path: /list, page: l.html}
                menus:
                  - {menu: m, label: Pivot, href: /pivot}
                  - {menu: m, label: Scopes, href: /admin/scopes}
                  - {menu: m, label: Board, route: board}
                  - {menu: m, label: List, route: list}
                """);
        plugins.put("doors_y", """
                format: 2
                menus:
                  - {menu: m, label: Their board, href: "/m/doors_x/board?tab=a"}
                """);
        ModuleDoors d = doors(Map.of("mine", List.of(Map.of("id", "doors_y", "active", true))), List.of(home("doors_y")), "doors_x", "doors_y");
        var closed = d.closedOf(ana);
        java.util.function.Function<String, Boolean> shut = a -> com.ash.drishtiplatform.framework.identity.DoorGate.find(closed, a).isPresent();
        assertThat(shut.apply("/m/doors_x/list")).as("its own route").isTrue();
        assertThat(shut.apply("/home/doors_x")).as("its own Home").isTrue();
        assertThat(shut.apply("/pivot")).as("a kernel page it links to").isFalse();
        assertThat(shut.apply("/admin/scopes")).as("a kernel Admin page it links to").isFalse();
        assertThat(shut.apply("/m/doors_x/board?tab=a")).as("its own prefix: another module's door onto it never reopens it").isTrue();
        assertThat(d.of(ana).stream().filter(r -> r.module().equals("doors_x") && r.address() != null).map(ModuleDoors.Row::state))
                .as("every door of the module is not theirs in the table").containsOnly("not-for-you");
    }

    @Test
    void aTwoWordCommandWithArgumentsOfAModuleThePersonLacksIsClosed() {
        functions.put("doors_x", "[{word: PLAY VAR}]");
        plugins.put("doors_x", """
                format: 2
                routes:
                  - {id: pv, path: "/pv/{id}", sutra: testing/greeting, function: PLAY VAR}
                menus:
                  - {menu: m, label: Play it, cmd: "PLAY VAR BANK"}
                  - {menu: m, label: Other, cmd: "PLAY BANK"}
                """);
        ModuleDoors d = doors(Map.of("mine", List.of(Map.of("id", "doors_y", "active", true))), List.of(home("doors_y")), "doors_x", "doors_y");
        var closed = d.closedOf(ana);
        java.util.function.Function<String, Boolean> shut = a -> com.ash.drishtiplatform.framework.identity.DoorGate.find(closed, a).isPresent();
        assertThat(shut.apply(com.ash.drishtiplatform.framework.module.runtime.DeclaredDoors.go("PLAY VAR BANK"))).as("its two words with an argument").isTrue();
        assertThat(shut.apply(com.ash.drishtiplatform.framework.module.runtime.DeclaredDoors.go("PLAY BANK"))).as("another command").isFalse();
    }

    @Test
    void aCommandEntryWithArgumentsOfAModuleThePersonLacksIsClosedAndOneToAnotherWordStaysOpen() {
        functions.put("doors_x", "[{word: XRAY}]");
        plugins.put("doors_x", """
                format: 2
                routes:
                  - {id: xr, path: "/xr/{id}", sutra: testing/greeting, function: XRAY}
                menus:
                  - {menu: m, label: Scan, cmd: "XRAY DESK-1"}
                  - {menu: m, label: Pivot it, cmd: "PIVOT DESK-1"}
                """);
        ModuleDoors d = doors(Map.of("mine", List.of(Map.of("id", "doors_y", "active", true))), List.of(home("doors_y")), "doors_x", "doors_y");
        var closed = d.closedOf(ana);
        java.util.function.Function<String, Boolean> shut = a -> com.ash.drishtiplatform.framework.identity.DoorGate.find(closed, a).isPresent();
        assertThat(shut.apply(com.ash.drishtiplatform.framework.module.runtime.DeclaredDoors.go("XRAY"))).as("its word").isTrue();
        assertThat(shut.apply(com.ash.drishtiplatform.framework.module.runtime.DeclaredDoors.go("XRAY DESK-1"))).as("its word with an argument").isTrue();
        assertThat(shut.apply(com.ash.drishtiplatform.framework.module.runtime.DeclaredDoors.go("PIVOT DESK-1"))).as("a word not its own").isFalse();
    }

    @Test
    void theFirstWordOfAGoLinkIsReadAsTheCommandLineReadsIt() {
        assertThat(ModuleDoors.goWord("/go?q=xray%20DESK-1%20%3CGO%3E")).isEqualTo("XRAY");
        assertThat(ModuleDoors.goWord("/go?q=XRAY%20%3CGO%3E")).isEqualTo("XRAY");
        assertThat(ModuleDoors.goWord("/go?q=XRAY+DESK")).isEqualTo("XRAY");
        assertThat(ModuleDoors.goWord("/go?q=%3CGO%3E")).isNull();
        assertThat(ModuleDoors.goWord("/m/doors_x/go?q=XRAY")).isNull();
        assertThat(ModuleDoors.goWord("/go?q=%zz")).isNull();
        // a command of two words is read whole when it is one, as the command line reads it; else the first word
        assertThat(ModuleDoors.goWord("/go?q=PLAY%20VAR%20BANK%20%3CGO%3E", Set.of("PLAY VAR", "PLAY"))).isEqualTo("PLAY VAR");
        assertThat(ModuleDoors.goWord("/go?q=play+var", Set.of("PLAY VAR"))).isEqualTo("PLAY VAR");
        assertThat(ModuleDoors.goWord("/go?q=PLAY%20BANK", Set.of("PLAY VAR", "PLAY"))).isEqualTo("PLAY");
        assertThat(ModuleDoors.goWord("/go?q=PLAY", Set.of("PLAY VAR"))).isEqualTo("PLAY");
        assertThat(ModuleDoors.goWord("/home/x", Set.of("PLAY VAR"))).isNull();
    }

    /** A door naming one record (a literal id, no {@code open:}) has the record kind's right, as an {@code open:} door does. */
    @Test
    void aDoorNamingOneRecordIsClosedToAPersonWhoLacksItsKindAndOpenToOneWhoHasIt() {
        ids.addAll(List.of("G-1", "G-2"));
        plugins.put("doors_h", PLUGIN.replace("menus:\n", "menus:\n  - {menu: m, label: Sample, route: rec, params: {id: G-1}, sample: true}\n"));
        ModuleDoors d = doors(mine("doors_h", true), List.of(home("doors_h")), "doors_h");
        ModuleDoors.Row sample = byId(d.of(ana)).get("menu:Sample");
        assertThat(sample.state()).as("has the kind").isEqualTo("open");
        assertThat(sample.address()).endsWith("/rec/G-1");
        when(entitlements.mayOpenKind(any(), org.mockito.ArgumentMatchers.eq("greeting"))).thenReturn(false);
        sample = byId(d.of(ana)).get("menu:Sample");
        assertThat(sample.state()).as("lacks the kind").isEqualTo("not-for-you");
        assertThat(sample.reason()).contains("may not open greeting");
        assertThat(com.ash.drishtiplatform.framework.identity.DoorGate.find(d.closedOf(ana), sample.address())).isPresent();
    }

    /** A sutra: landing of a module the person lacks is not the module's own address: the kind's right governs /view/<kind>, not the doors table. */
    @Test
    void aSutraLandingOfAModuleThePersonLacksStaysGovernedByTheKindRight() {
        landings.put("doors_s", "sutra:greeting");
        ModuleDoors d = doors(Map.of("mine", List.of(Map.of("id", "doors_y", "active", true))), List.of(home("doors_y")), "doors_s", "doors_y");
        ModuleDoors.Row landing = byId(d.of(ana)).get("landing:sutra:greeting");
        assertThat(landing.address()).isEqualTo("/view/greeting");
        assertThat(landing.state()).isEqualTo("not-for-you");
        assertThat(com.ash.drishtiplatform.framework.identity.DoorGate.find(d.closedOf(ana), "/view/greeting")).as("not closed by the module").isEmpty();
    }

    @Test
    void theSharedCasesOfAClosedAddressHoldOnTheServer() throws Exception {
        Path file = Path.of(com.ash.drishtiplatform.lake.tck.TestRoots.repo(), "kernel", "drishti-identity", "src", "test", "resources", "doors",
                "closed-address-vectors.json");
        var tree = new com.fasterxml.jackson.databind.ObjectMapper().readTree(file.toFile());
        for (var v : tree.get("vectors")) {
            var c = new com.ash.drishtiplatform.framework.identity.DoorGate.Closed(v.get("address").asText(), v.get("prefix").asBoolean(), "x");
            assertThat(c.covers(v.get("href").asText())).as(v.toString()).isEqualTo(v.get("covers").asBoolean());
        }
    }

    @SuppressWarnings("unchecked")
    private static ObjectProvider<ModuleDoors> provider(ModuleDoors d) {
        ObjectProvider<ModuleDoors> p = mock(ObjectProvider.class);
        when(p.getIfAvailable()).thenReturn(d);
        return p;
    }

    @Test
    void aPersonWithARowRuleOpensTheNewestRecordTheirRuleLetsThemSee() {
        ids.addAll(List.of("G-1", "G-2", "G-3"));
        ModuleDoors d = doors(mine("doors_i", true), List.of(home("doors_i")), "doors_i");
        when(entitlements.limited(any(), org.mockito.ArgumentMatchers.eq("greeting"))).thenReturn(true);
        when(router.fetchAll(any(), any(Duration.class), any())).thenAnswer(i -> {
            Map<EntityRef, com.ash.drishtiplatform.api.EntityDocument> out = new java.util.LinkedHashMap<>();
            for (Object o : (java.util.Collection<?>) i.getArgument(0)) {
                EntityRef ref = (EntityRef) o;
                out.put(ref, new com.ash.drishtiplatform.api.EntityDocument(ref, null, null, false));
            }
            return out;
        });
        when(entitlements.mayView(any(), anyString(), any())).thenReturn(false);
        assertThat(d.open(ana, "doors_i", "menu", "Latest")).isEmpty();      // none of the newest is theirs: nothing named
        // newest first: G-3 is outside their rule, G-2 inside: the door opens G-2, never G-3
        when(entitlements.mayView(any(), anyString(), any())).thenReturn(false, true);
        java.util.concurrent.atomic.AtomicInteger asked = new java.util.concurrent.atomic.AtomicInteger();
        when(router.fetchAll(any(), any(Duration.class), any())).thenAnswer(i -> {
            Map<EntityRef, com.ash.drishtiplatform.api.EntityDocument> out = new java.util.LinkedHashMap<>();
            for (Object o : (java.util.Collection<?>) i.getArgument(0)) {
                EntityRef ref = (EntityRef) o;
                asked.incrementAndGet();
                out.put(ref, new com.ash.drishtiplatform.api.EntityDocument(ref, null, null, false));
            }
            return out;
        });
        assertThat(d.open(ana, "doors_i", "menu", "Latest")).contains("/m/doors_i/rec/G-2");
        assertThat(asked.get()).isEqualTo(3);
    }

    @Test
    void aKindTheSearchDoesNotHoldIsAskedOfItsStore() {
        stored = List.of("G-7", "G-9");                                       // search has nothing; the store has rows
        ModuleDoors d = doors(mine("doors_j", true), List.of(home("doors_j")), "doors_j");
        Map<String, ModuleDoors.Row> r = byId(d.of(ana));
        assertThat(r.get("home:doors_j").state()).isEqualTo("open");           // loaded: never the first-use panel
        assertThat(d.open(ana, "doors_j", "menu", "Latest")).contains("/m/doors_j/rec/G-9");
        assertThat(d.firstUse("doors_j").get("empty")).isEqualTo(false);
    }

    @Test
    void aSearchThatFailsIsUnknownNeverNoDataAndIsNotKept() {
        ids.add("G-1");
        searchFails = "timed out after 3 s";
        ModuleDoors d = doors(mine("doors_k", true), List.of(home("doors_k")), "doors_k");
        ModuleDoors.Row home = byId(d.of(ana)).get("home:doors_k");
        assertThat(home.state()).isEqualTo("unknown");
        assertThat(home.reason()).contains("timed out");
        assertThat(d.firstUse("doors_k").get("empty")).isEqualTo(false);
        assertThat(d.open(ana, "doors_k", "menu", "Latest")).contains("/modules/doors_k/first-use");   // a page that says why, never a 404
        searchFails = null;                                                   // the source answers again: asked again at once, not 60 s later
        assertThat(byId(d.of(ana)).get("home:doors_k").state()).isEqualTo("open");
    }

    @Test
    void theFirstUseFactsAreOnlyForThePersonsOwnModuleEvenWithAMissingDoor() {
        ModuleDoors d = doors(Map.of("mine", List.of()), List.of(), "doors_l");   // not theirs; the module has a missing menu entry (Gone)
        assertThat(d.of(ana)).anyMatch(r -> r.state().equals("missing"));
        var c = new ModuleDoorsController(d, entitlements);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> c.firstUse(ana, "doors_l"))
                .isInstanceOf(com.ash.drishtiplatform.api.error.DrishtiException.class);
        ModuleDoors theirs = doors(mine("doors_m", true), List.of(), "doors_m");
        stored = List.of();
        assertThat(new ModuleDoorsController(theirs, entitlements).firstUse(ana, "doors_m")).containsEntry("module", "doors_m");
    }

    @Test
    void latestIsTheNewestByTheKindsDateNotTheLastInTextOrder() {
        java.time.LocalDate d1 = java.time.LocalDate.of(2026, 12, 1);
        java.time.LocalDate d2 = java.time.LocalDate.of(2026, 12, 30);
        days = new java.util.TreeMap<>(Map.of(
                d1, List.of(Map.of("greetingId", "Z-9", "AT", "2026-12-01T09:00:00Z"), Map.of("greetingId", "Y-1", "AT", "2026-12-01T08:00:00Z")),
                d2, List.of(Map.of("greetingId", "B-2", "AT", "2026-12-30T17:00:00Z"), Map.of("greetingId", "C-3", "AT", "2026-12-30T09:00:00Z"))));
        ModuleDoors d = doors(mine("doors_n", true), List.of(home("doors_n")), "doors_n");
        assertThat(d.open(ana, "doors_n", "menu", "Latest")).contains("/m/doors_n/rec/B-2");    // the newest day's latest row, though Z-9 sorts last
        assertThat(d.ids("testing/greeting")).containsExactly("Y-1", "Z-9", "C-3", "B-2");
        assertThat(ModuleDoors.byDate(null, "2026-12-01")).isNegative();
    }

    @Test
    void latestIsTheNewestDateARecordPageReadsNeverOneAfterBusinessToday() {
        java.time.LocalDate d1 = java.time.LocalDate.of(2026, 12, 1);
        java.time.LocalDate d2 = java.time.LocalDate.of(2026, 12, 30);
        days = new java.util.TreeMap<>(Map.of(
                d1, List.of(Map.of("greetingId", "Z-9", "AT", "2026-12-01T09:00:00Z"), Map.of("greetingId", "Y-1", "AT", "2026-12-01T08:00:00Z")),
                d2, List.of(Map.of("greetingId", "B-2", "AT", "2026-12-30T17:00:00Z"))));
        ModuleDoors d = doors(mine("doors_t", true), List.of(home("doors_t")), "doors_t");
        var today = mock(com.ash.drishtiplatform.framework.engine.time.BusinessDates.class);
        when(today.current()).thenReturn(java.time.LocalDate.of(2026, 12, 10));     // the store holds a later date than the pages read
        d.businessDates(today);
        assertThat(d.open(ana, "doors_t", "menu", "Latest")).contains("/m/doors_t/rec/Z-9");   // B-2 (the 30th) would not open as of the 10th
        when(today.current()).thenReturn(java.time.LocalDate.of(2026, 11, 30));
        ModuleDoors before = doors(mine("doors_u", true), List.of(home("doors_u")), "doors_u");
        before.businessDates(today);
        assertThat(before.open(ana, "doors_u", "menu", "Latest")).contains("/modules/doors_u/first-use");   // nothing on or before today: first use
    }

    @Test
    void theSearchListsOnlyWhatARecordPageReadsAsOfBusinessToday() {
        ids.add("P-1");                                                       // no store holds the kind: the search is asked
        searchDated = java.time.LocalDate.of(2026, 12, 6);                    // a Sunday's data, and business today is the Friday before
        var today = mock(com.ash.drishtiplatform.framework.engine.time.BusinessDates.class);
        var friday = java.time.LocalDate.of(2026, 12, 4);
        when(today.current()).thenReturn(friday);
        when(today.resolve(com.ash.drishtiplatform.api.AsOf.LATEST)).thenReturn(new com.ash.drishtiplatform.api.AsOf(friday, null, true));
        ModuleDoors d = doors(mine("doors_v", true), List.of(home("doors_v")), "doors_v");
        d.businessDates(today);
        assertThat(d.open(ana, "doors_v", "menu", "Latest")).contains("/modules/doors_v/first-use");   // its record page would answer 404
        var monday = java.time.LocalDate.of(2026, 12, 7);
        when(today.resolve(com.ash.drishtiplatform.api.AsOf.LATEST)).thenReturn(new com.ash.drishtiplatform.api.AsOf(monday, null, true));
        d.forget();
        assertThat(d.open(ana, "doors_v", "menu", "Latest")).contains("/m/doors_v/rec/P-1");
    }

    @Test
    void aRowRuleIsJudgedOnTheVersionThePageShowsNotOnALaterOne() {
        ids.addAll(List.of("G-1", "G-2"));
        var friday = java.time.LocalDate.of(2026, 12, 4);
        var shown = new com.ash.drishtiplatform.api.AsOf(friday, null, true);
        var today = mock(com.ash.drishtiplatform.framework.engine.time.BusinessDates.class);
        when(today.current()).thenReturn(friday);
        when(today.resolve(com.ash.drishtiplatform.api.AsOf.LATEST)).thenReturn(shown);
        ModuleDoors d = doors(mine("doors_w", true), List.of(home("doors_w")), "doors_w");
        d.businessDates(today);
        when(entitlements.limited(any(), org.mockito.ArgumentMatchers.eq("greeting"))).thenReturn(true);
        var theirs = com.ash.drishtiplatform.api.DataNode.of("theirs");
        var notTheirs = com.ash.drishtiplatform.api.DataNode.of("not theirs");
        when(entitlements.mayView(any(), anyString(), any())).thenAnswer(i -> i.getArgument(2) == theirs);
        // G-2 is outside their rule as the page shows it; only its version after business today is inside. G-1 is inside on both
        when(router.fetchAll(any(), any(Duration.class), any())).thenAnswer(i -> documents(i.getArgument(0),
                shown.equals(i.getArgument(2)) ? Map.of("G-1", theirs, "G-2", notTheirs) : Map.of("G-1", theirs, "G-2", theirs)));
        assertThat(d.open(ana, "doors_w", "menu", "Latest")).contains("/m/doors_w/rec/G-1");
    }

    private static Map<EntityRef, com.ash.drishtiplatform.api.EntityDocument> documents(java.util.Collection<?> refs,
            Map<String, com.ash.drishtiplatform.api.DataNode> data) {
        Map<EntityRef, com.ash.drishtiplatform.api.EntityDocument> out = new java.util.LinkedHashMap<>();
        for (Object o : refs) {
            EntityRef ref = (EntityRef) o;
            out.put(ref, new com.ash.drishtiplatform.api.EntityDocument(ref, data.get(ref.id()), null, false));
        }
        return out;
    }

    @Test
    void anAdminPageIsADoorForAdministratorsOnly() {
        ids.add("G-1");
        ModuleDoors d = doors(mine("doors_o", true), List.of(home("doors_o")), "doors_o");
        ModuleDoors.Row tools = byId(d.of(ana)).get("admin:grt-tools");
        assertThat(tools.state()).isEqualTo("not-for-you");
        assertThat(tools.address()).isEqualTo("/admin/grt-tools");
        when(entitlements.isAdmin(any())).thenReturn(true);
        assertThat(byId(d.of(ana)).get("admin:grt-tools").state()).isEqualTo("open");
    }

    @Test
    void aGateThatThrowsClosesNothingAndTheOthersStillAnswer() {
        ids.add("G-1");
        ModuleDoors d = doors(mine("doors_q", true), List.of(home("doors_q")), "doors_q");
        com.ash.drishtiplatform.framework.identity.DoorGate broken = p -> {
            throw new IllegalStateException("the live tables are restarting");
        };
        com.ash.drishtiplatform.framework.identity.DoorGate home = p -> List.of(new com.ash.drishtiplatform.framework.identity.DoorGate.Closed("/home/doors_q", false, "not today"));
        d.doorGates(List.of(broken, home));
        assertThat(byId(d.of(ana)).get("home:doors_q").reason()).isEqualTo("not today");
        assertThat(com.ash.drishtiplatform.framework.identity.DoorGate.all(List.of(broken, home), ana)).hasSize(1);
    }
}
