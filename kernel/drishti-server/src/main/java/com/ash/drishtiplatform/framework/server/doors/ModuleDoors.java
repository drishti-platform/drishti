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

import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.kernel.home.HomeDefinition;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.module.runtime.DeclaredDoors;
import com.ash.drishtiplatform.framework.module.runtime.DmodManifest;
import com.ash.drishtiplatform.framework.module.runtime.ModuleCandidate;
import com.ash.drishtiplatform.framework.module.runtime.ModuleRefusedException;
import com.ash.drishtiplatform.framework.server.home.HomeController;
import com.ash.drishtiplatform.framework.server.modules.ModuleNode;
import com.ash.drishtiplatform.framework.server.modules.ModuleWordController;
import com.ash.drishtiplatform.framework.server.security.CommandSwitches;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * The doors table (S15 module doors, design D2 and D3): every way into every module that is on, for one person, with its state. The doors are
 * what each package declares ({@link DeclaredDoors}: landing, Home, lens, menu entry, card, word, playground) plus the Homes offered to the person
 * (the View as row); nothing here composes a module address from a name, and the console draws every module link from this table.
 *
 * <p>A door's state: {@code open} (the link), {@code no-data} (the link, and the page shows the first-use panel: the module has no rows yet),
 * {@code not-for-you} (not drawn: the module is not the person's, they switched it off, or the Home or word is not theirs) or {@code missing}
 * (drawn disabled with the reason: the file and key at fault, listed in Admin, Modules). A menu entry or card that says {@code open: first|latest}
 * gets the address {@link #OPEN}: the record is picked when it is clicked, as the person, so no id of any record is in the table.
 */
@Component
public class ModuleDoors {

    /** The address of a door whose record the server picks when it is opened ({@code ?module=&kind=&id=}). */
    public static final String OPEN = "/doors/open";
    /** The first-use panel of a module ({@code /modules/<id>/first-use}). */
    public static final String FIRST_USE = "/modules/%s/first-use";
    /** How long the rows of a kind are taken as known (whether it has any; its first and latest id). */
    static final long KIND_TTL_MILLIS = 60_000;
    private static final Duration SEARCH_BUDGET = Duration.ofSeconds(3);
    private static final int SEARCH_LIMIT = 500;

    /** One door as one person sees it. */
    public record Row(String module, String kind, String id, String title, String address, String state, String reason, String fix) {

        /** The row as the API answers it. */
        public Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("module", module);
            m.put("kind", kind);
            m.put("id", id);
            m.put("title", title);
            m.put("address", address);
            m.put("state", state);
            m.put("reason", reason);
            m.put("fix", fix);
            return m;
        }
    }

    /** A kind's ids as last listed (first and latest; none when empty) and when. */
    private record Known(List<String> ids, long at) {
    }

    private final ModuleNode node;
    private final ModuleWordController words;
    private final HomeController homes;
    private final ObjectProvider<CommandSwitches> switches;
    private final ObjectProvider<SourceRouter> sources;
    private final Map<String, List<DeclaredDoors.Door>> declared = new ConcurrentHashMap<>();
    private final Map<String, Known> kinds = new ConcurrentHashMap<>();

    public ModuleDoors(ModuleNode node, ModuleWordController words, HomeController homes, ObjectProvider<CommandSwitches> switches,
            ObjectProvider<SourceRouter> sources) {
        this.node = node;
        this.words = words;
        this.homes = homes;
        this.switches = switches;
        this.sources = sources;
    }

    private List<com.ash.drishtiplatform.framework.identity.DoorGate> gates = List.of();

    /** The door gates (the BI pages, the live tables): an open door under an address one closes to the person is not-for-you, with its words. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void doorGates(List<com.ash.drishtiplatform.framework.identity.DoorGate> all) {
        this.gates = List.copyOf(all);
    }

    // ---- the table ---------------------------------------------------------------------------------------------------------------

    /** Every door of every module that is on, as {@code p} sees it, then the Homes offered to {@code p} that no module declares. */
    public List<Row> of(Principal p) {
        Map<String, Boolean> mine = new LinkedHashMap<>();         // module -> active for this person
        Object rows = words.mineOf(p).get("mine");
        if (rows instanceof List<?> l) {
            for (Object o : l) {
                Map<String, Object> r = map(o);
                mine.put(String.valueOf(r.get("id")), Boolean.TRUE.equals(r.get("active")));
            }
        }
        Set<String> offered = new LinkedHashSet<>();
        Map<String, HomeDefinition> byName = new LinkedHashMap<>();
        for (HomeDefinition d : homes.offeredTo(p)) {
            offered.add(d.name());
            byName.put(d.name(), d);
        }
        CommandSwitches sw = switches.getIfAvailable();
        Map<String, List<String>> measures = measures();
        List<Row> out = new ArrayList<>();
        Set<String> moduleHomes = new LinkedHashSet<>();
        for (String mid : on()) {
            Boolean active = mine.get(mid);
            boolean empty = active != null && active && noData(mid);
            for (DeclaredDoors.Door d : doors(mid)) {
                if (d.kind().equals("home") && d.id() != null) {
                    moduleHomes.add(d.id());
                }
                out.add(row(d, active, empty, offered, sw, measures));
            }
        }
        for (HomeDefinition d : byName.values()) {                  // the View as row: every Home offered, the module's own ones already listed
            if (!moduleHomes.contains(d.name())) {
                String owner = d.modules().size() == 1 ? d.modules().get(0) : "core";
                out.add(new Row(owner, "home", d.name(), d.title(), "/home/" + d.name(), "open", null, null));
            }
        }
        return gated(out, com.ash.drishtiplatform.framework.identity.DoorGate.all(gates, p));
    }

    /** The open doors whose address a gate closes to the person: not-for-you, with the gate's words (a disabled entry, never a live 403). */
    static List<Row> gated(List<Row> rows, List<com.ash.drishtiplatform.framework.identity.DoorGate.Closed> closed) {
        if (closed.isEmpty()) {
            return rows;
        }
        List<Row> out = new ArrayList<>(rows.size());
        for (Row r : rows) {
            var hit = "open".equals(r.state()) ? com.ash.drishtiplatform.framework.identity.DoorGate.find(closed, r.address()) : java.util.Optional.<com.ash.drishtiplatform.framework.identity.DoorGate.Closed>empty();
            out.add(hit.map(c -> new Row(r.module(), r.kind(), r.id(), r.title(), r.address(), "not-for-you", c.reason(), null)).orElse(r));
        }
        return out;
    }

    /** Every door of every module that is on, as nobody in particular: the address and open, no-data or missing (Admin, Modules; the console's menus). */
    public List<Row> site() {
        Map<String, List<String>> measures = measures();
        List<Row> out = new ArrayList<>();
        for (String mid : on()) {
            for (DeclaredDoors.Door d : doors(mid)) {
                out.add(row(d, Boolean.TRUE, false, null, null, measures));
            }
        }
        return out;
    }

    /**
     * Where a door that picks its record opens, for {@code p}: the record's address, the first-use panel when the kind has no rows, or empty when
     * the door is not theirs or not one of the table.
     */
    public Optional<String> open(Principal p, String module, String kind, String id) {
        for (Row r : of(p)) {
            if (r.module().equals(module) && r.kind().equals(kind) && r.id().equals(id)) {
                if (!r.state().equals("open") && !r.state().equals("no-data")) {
                    return Optional.empty();
                }
                DeclaredDoors.Door d = doors(module).stream().filter(x -> x.kind().equals(kind) && x.id().equals(id)).findFirst().orElse(null);
                if (d == null || d.open() == null) {
                    return Optional.of(r.address());
                }
                List<String> ids = ids(d.record());
                return Optional.of(ids.isEmpty() ? FIRST_USE.formatted(module)
                        : DeclaredDoors.fill(d.address(), d.open().equals("first") ? ids.get(0) : ids.get(ids.size() - 1)));
            }
        }
        return Optional.empty();
    }

    /**
     * The first-use panel's facts for a module ({@code data/needs.yaml}): each kind it needs, whether it has rows, and how to load it: the
     * commands of {@code needs.yaml} {@code load:} (else the module's CLI group: {@code drishti.py <module> build}), the guide to read.
     */
    public Map<String, Object> firstUse(String module) {
        ModuleCandidate c = node.runtime().candidate(module).orElse(null);
        if (c == null) {
            return Map.of();
        }
        DmodManifest m = c.manifest();
        Map<String, Object> needs;
        try {
            needs = c.yaml(str(map(m.section("data")).get("needs")), "V1");
        } catch (ModuleRefusedException e) {
            needs = Map.of();
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (String kind : needed(c, needs)) {
            Map<String, Object> k = new LinkedHashMap<>();
            k.put("kind", kind);
            k.put("rows", !ids(domainOf(c, kind) + "/" + kind).isEmpty());
            rows.add(k);
        }
        Map<String, Object> load = map(needs.get("load"));
        List<String> commands = new ArrayList<>();
        if (load.get("commands") instanceof List<?> l) {
            l.forEach(x -> commands.add(String.valueOf(x)));
        } else if (m.section("cli") != null) {
            commands.add("python tools/drishti.py " + module + " build");
            commands.add("python tools/drishti.py " + module + " verify");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("module", module);
        out.put("title", m.title());
        out.put("kinds", rows);
        out.put("commands", commands);
        out.put("sample", str(load.get("sample")));
        Object guides = map(m.section("docs")).get("guides");
        String guide = null;
        if (guides instanceof List<?> g) {
            guide = g.stream().map(String::valueOf).filter(x -> x.endsWith("DATA_GUIDE.md")).findFirst().orElse(null);
        }
        out.put("guide", guide);
        out.put("empty", rows.stream().noneMatch(r -> Boolean.TRUE.equals(r.get("rows"))));
        return out;
    }

    /** Forgets what was read of the packages and the kinds (a module was added, removed or changed; tests). */
    public void forget() {
        declared.clear();
        kinds.clear();
    }

    // ---- the parts -----------------------------------------------------------------------------------------------------------------

    private List<String> on() {
        return node.entries().stream().filter(e -> e.state() == ModuleNode.State.ACTIVE).map(ModuleNode.Entry::id).sorted().toList();
    }

    private List<DeclaredDoors.Door> doors(String mid) {
        String version = node.entry(mid).map(ModuleNode.Entry::version).orElse("");
        return declared.computeIfAbsent(mid + "@" + version, k -> node.runtime().candidate(mid).map(DeclaredDoors::of).orElse(List.of()));
    }

    /** measure -> the modules whose package names it as a playground: two modules for one measure leave PLAY ambiguous, a fault of both. */
    private Map<String, List<String>> measures() {
        Map<String, List<String>> out = new TreeMap<>();
        for (String mid : on()) {
            doors(mid).stream().filter(d -> d.kind().equals("playground") && !d.missing()).forEach(d -> out.computeIfAbsent(d.id(), k -> new ArrayList<>()).add(mid));
        }
        return out;
    }

    private Row row(DeclaredDoors.Door d, Boolean active, boolean empty, Set<String> offered, CommandSwitches sw, Map<String, List<String>> measures) {
        String address = d.open() != null ? OPEN + "?module=" + enc(d.module()) + "&kind=" + d.kind() + "&id=" + enc(d.id()) : d.address();
        if (d.missing()) {
            return new Row(d.module(), d.kind(), d.id(), d.title(), null, "missing", d.problem(), d.fix());
        }
        List<String> claim = d.kind().equals("playground") ? measures.getOrDefault(d.id(), List.of()) : List.of();
        if (claim.size() > 1) {
            return new Row(d.module(), d.kind(), d.id(), d.title(), null, "missing", "two modules name the playground " + d.id() + ": " + String.join(", ", claim)
                    + "; PLAY " + d.id() + " cannot tell which", "rename the measure in one module's console/plugin.yaml `playground:`");
        }
        if (active == null) {
            return new Row(d.module(), d.kind(), d.id(), d.title(), address, "not-for-you", "the module " + d.module() + " is not yours: an administrator grants it", null);
        }
        if (!active) {
            return new Row(d.module(), d.kind(), d.id(), d.title(), address, "not-for-you", "you switched the module " + d.module() + " off: MODULE " + d.module()
                    + " ON", null);
        }
        if (offered != null && d.kind().equals("home") && !offered.contains(d.id())) {
            return new Row(d.module(), d.kind(), d.id(), d.title(), address, "not-for-you", "the Home " + d.id() + " is not offered to you", null);
        }
        if (sw != null && d.kind().equals("word") && !sw.commandOn(d.id())) {
            return new Row(d.module(), d.kind(), d.id(), d.title(), address, "not-for-you", "an administrator switched the word " + d.id() + " off", null);
        }
        if (empty && (d.kind().equals("landing") || d.kind().equals("home") || d.open() != null)) {
            return new Row(d.module(), d.kind(), d.id(), d.title(), address, "no-data", "the module " + d.module() + " has no data loaded yet: its first-use panel says how",
                    FIRST_USE.formatted(d.module()));
        }
        return new Row(d.module(), d.kind(), d.id(), d.title(), address, "open", null, null);
    }

    /** Whether none of the kinds the module needs ({@code data/needs.yaml}, else {@code provides.kinds}) has a row. */
    private boolean noData(String mid) {
        ModuleCandidate c = node.runtime().candidate(mid).orElse(null);
        if (c == null || sources.getIfAvailable() == null) {
            return false;
        }
        Map<String, Object> needs;
        try {
            needs = c.yaml(str(map(c.manifest().section("data")).get("needs")), "V1");
        } catch (ModuleRefusedException e) {
            needs = Map.of();
        }
        List<String> kindsNeeded = needed(c, needs);
        return !kindsNeeded.isEmpty() && kindsNeeded.stream().allMatch(k -> ids(domainOf(c, k) + "/" + k).isEmpty());
    }

    private static List<String> needed(ModuleCandidate c, Map<String, Object> needs) {
        List<String> out = new ArrayList<>();
        if (needs.get("needs") instanceof List<?> l) {
            l.forEach(x -> {
                String k = str(map(x).get("kind"));
                if (k != null) {
                    out.add(k);
                }
            });
        }
        if (out.isEmpty()) {
            c.manifest().kinds().values().forEach(out::addAll);
        }
        return out;
    }

    private static String domainOf(ModuleCandidate c, String kind) {
        return c.manifest().kinds().entrySet().stream().filter(e -> e.getValue().contains(kind)).map(Map.Entry::getKey).findFirst().orElse(c.manifest().domain());
    }

    /** The ids of a record kind ({@code <domain>/<kind>}, as a Sutra route names it), sorted; empty when it has none. Kept a minute. */
    List<String> ids(String record) {
        if (record == null) {
            return List.of();
        }
        long now = System.currentTimeMillis();
        Known k = kinds.get(record);
        if (k != null && now - k.at() < KIND_TTL_MILLIS) {
            return k.ids();
        }
        SourceRouter router = sources.getIfAvailable();
        List<String> ids = new ArrayList<>();
        if (router != null) {
            String bare = record.substring(record.indexOf('/') + 1);
            for (String name : bare.equals(record) ? List.of(record) : List.of(bare, record)) {
                try {
                    for (EntityHit h : router.search(name, "", SEARCH_LIMIT, SEARCH_BUDGET)) {
                        ids.add(h.ref().id());
                    }
                } catch (RuntimeException e) {
                    // a source that cannot answer lists nothing
                }
                if (!ids.isEmpty()) {
                    break;
                }
            }
        }
        List<String> sorted = ids.stream().distinct().sorted().toList();
        kinds.put(record, new Known(sorted, now));
        return sorted;
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    private static String str(Object o) {
        return o == null || String.valueOf(o).isBlank() ? null : String.valueOf(o).strip();
    }
}
