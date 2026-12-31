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
            """;

    @TempDir
    Path tmp;

    private final Principal ana = new Principal("ana", List.of("analyst"));
    private final List<String> ids = new ArrayList<>();

    @SuppressWarnings("unchecked")
    private ModuleDoors doors(Map<String, Object> mine, List<HomeDefinition> offered, String... modules) {
        ModuleNode node = mock(ModuleNode.class);
        ModuleRuntime rt = mock(ModuleRuntime.class);
        when(node.runtime()).thenReturn(rt);
        List<ModuleNode.Entry> entries = new ArrayList<>();
        for (String id : modules) {
            Path work = tmp.resolve("w-" + id);
            Path dmod = new TestModule(id).file("console/plugin.yaml", PLUGIN)
                    .manifestLines("landing: \"home:" + id + "\"\nhome: {home: " + id + ", file: homes/" + id + ".home.yaml}\n")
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
        SourceRouter router = mock(SourceRouter.class);
        when(router.search(anyString(), anyString(), anyInt(), any(Duration.class))).thenAnswer(i ->
                i.getArgument(0).equals("greeting") ? ids.stream().map(x -> new EntityHit(EntityRef.of("greeting", x), x, "")).toList() : List.of());
        ObjectProvider<SourceRouter> sources = mock(ObjectProvider.class);
        when(sources.getIfAvailable()).thenReturn(router);
        ObjectProvider<CommandSwitches> switches = mock(ObjectProvider.class);
        return new ModuleDoors(node, words, homes, switches, sources);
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

    @Test
    void aModuleWithNoRowsOpensItsFirstUsePanel() {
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
}
