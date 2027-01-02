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
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * The doors table (S15 module doors, design D2 and D3): every way into every module that is on, for one person, with its state. The doors are
 * what each package declares ({@link DeclaredDoors}: landing, Home, lens, menu entry, card, word, playground) plus the Homes offered to the person
 * (the View as row); nothing here composes a module address from a name, and the console draws every module link from this table.
 *
 * <p>A door's state: {@code open} (the link), {@code no-data} (the link, and the page shows the first-use panel: the module has no rows yet),
 * {@code not-for-you} (drawn disabled with the reason: the module is not the person's, they switched it off, the Home, word or kind is not
 * theirs, or a gate closes the address), {@code unknown} (the link; whether the module has data could not be told: a source failed or ran
 * out of time; said, never taken as no data, and a doors check counts it red) or {@code missing} (drawn disabled with the reason: the file and
 * key at fault, listed in Admin, Modules). A menu entry or card that says {@code open: first|latest} gets the address {@link #OPEN}: the record
 * is picked when it is clicked, within what the person may see (their roles, and their row rule record by record), so no id of any record is
 * in the table. Whether a kind has rows is asked of its store (which knows the kind's dates: first and latest are by date) and, for a kind no
 * store holds, of the search (text order).
 */
@Component
public class ModuleDoors {

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(ModuleDoors.class);

    /** The address of a door whose record the server picks when it is opened ({@code ?module=&kind=&id=}). */
    public static final String OPEN = DeclaredDoors.OPEN_ADDRESS;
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

    /** What is known of a record kind's rows: {@link #ROWS} (with up to 500 ids, oldest first by the kind's date when its store has one, else in
     *  text order), {@link #EMPTY}, {@link #UNKNOWN}
     *  (a source failed or ran out of time: never kept, never read as empty) or {@link #COMPUTED} (no store holds it: made on demand). */
    record Probe(String state, List<String> ids, String why) {
        static final String ROWS = "rows";
        static final String EMPTY = "empty";
        static final String UNKNOWN = "unknown";
        static final String COMPUTED = "computed";

        static Probe unknown(String why) {
            return new Probe(UNKNOWN, List.of(), why);
        }
    }

    /** A kind's probe as last made and when (only rows, empty or computed are kept). */
    private record Known(Probe probe, long at) {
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

    private com.ash.drishtiplatform.framework.packs.PackRegistry packs;

    /** The packs loaded and the ones that did not: a door of a module whose pack did not load is drawn closed with that pack's reason. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void packs(com.ash.drishtiplatform.framework.packs.PackRegistry r) {
        this.packs = r;
    }

    /** "the pack P of the module M did not load: why" for the first pack of the module that did not load, or null when all loaded. */
    private String packNotLoaded(String mid) {
        if (packs == null || mid == null || mid.isBlank() || packs.problems().isEmpty()) {
            return null;
        }
        ModuleCandidate c = node.runtime().candidate(mid).orElse(null);
        Object declared = c == null ? null : c.manifest().section("packs");
        if (declared instanceof Map<?, ?> p) {
            declared = p.get("list");                                       // packs: {folder: packs, list: [a, b]}
        }
        if (!(declared instanceof List<?> list)) {
            return null;
        }
        for (Object o : list) {
            String name = String.valueOf(o).trim();
            String why = packs.problems().get(name);
            if (why != null && packs.packs().stream().noneMatch(k -> k.name().equals(name))) {   // a refused reload keeps the last good one running: open
                return "the pack " + name + " of the module " + mid + " did not load: " + why;
            }
        }
        return null;
    }

    private com.ash.drishtiplatform.framework.server.security.Entitlements entitlements;
    private com.ash.drishtiplatform.framework.server.data.DataViewService data;
    private com.ash.drishtiplatform.framework.engine.time.BusinessDates businessDates;

    /** Business today: a door that picks its record picks it from the dates a record page reads (on or before it), never a later one. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void businessDates(com.ash.drishtiplatform.framework.engine.time.BusinessDates b) {
        this.businessDates = b;
    }

    /** Whether the person may open a record kind (their roles; a row rule limits which records): an open: door asks before it picks. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void entitlements(com.ash.drishtiplatform.framework.server.security.Entitlements e) {
        this.entitlements = e;
    }

    /** The stores' own datasets: a kind the search does not hold is asked here whether it has rows (and its newest ids). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void dataView(com.ash.drishtiplatform.framework.server.data.DataViewService d) {
        this.data = d;
    }

    /** The modules that are the person's and on for them (what the first-use facts and every door start from). */
    public Set<String> mine(Principal p) {
        Set<String> out = new LinkedHashSet<>();
        if (words.mineOf(p).get("mine") instanceof List<?> l) {
            for (Object o : l) {
                Map<String, Object> r = map(o);
                if (Boolean.TRUE.equals(r.get("active"))) {
                    out.add(String.valueOf(r.get("id")));
                }
            }
        }
        return out;
    }

    // ---- the table ---------------------------------------------------------------------------------------------------------------

    /** Every door of every module that is on, as {@code p} sees it, then the Homes offered to {@code p} that no module declares. */
    public List<Row> of(Principal p) {
        List<com.ash.drishtiplatform.framework.identity.DoorGate> others = gates.stream().filter(g -> !(g instanceof TableGate)).toList();
        return gated(table(p, true, null), com.ash.drishtiplatform.framework.identity.DoorGate.all(others, p));   // the table's own closed rows are in it already
    }

    /**
     * The addresses the doors table closes to the person, each with its row's own reason. The one rule: what the table says is not theirs is
     * what every link to it draws disabled ({@link TableGate}; no data probe is made for it).
     * <ul>
     * <li>A module active for them: every not-for-you row with an address (a record kind their roles do not open, an Admin page, a Home not
     *     offered, a word switched off); within the module, not-for-you wins (a landing onto a Home not offered is closed with it).</li>
     * <li>A module on for the site but not granted to them, or switched off by them: its doors at the module's OWN addresses only
     *     ({@code /doors/open?module=<id>&...}, {@code /m/<id>/...}, and the addresses of its own Homes, lenses, words and
     *     {@code /admin/<id>} pages, and a {@code cmd:} go-link whose first word is its own, arguments or not). An {@code href:} to a kernel
     *     page, or a {@code cmd:} go-link to a word that is not its own, is not the module's to close: the kernel's own links to that page stay
     *     open.</li>
     * <li>An address a row of ANOTHER module leaves reachable to them (open, no-data or unknown; matched as the console matches,
     *     {@link com.ash.drishtiplatform.framework.identity.DoorGate.Closed#covers}) stays open: two modules naming one address, the one that
     *     is theirs wins. Not under the module's own prefix ({@code /m/<id>}, {@code /doors/open?module=<id>&}): only it can own those.</li>
     * </ul>
     */
    public List<com.ash.drishtiplatform.framework.identity.DoorGate.Closed> closedOf(Principal p) {
        Set<String> active = new LinkedHashSet<>();
        List<Row> rows = table(p, false, active);
        List<Row> reachable = rows.stream().filter(r -> !"not-for-you".equals(r.state()) && !"missing".equals(r.state()) && r.address() != null).toList();
        Map<String, Set<String>> ownOf = new LinkedHashMap<>();         // module -> the addresses of its own Homes, lenses, words, Admin pages
        Map<String, Set<String>> wordsOf = new LinkedHashMap<>();       // module -> its own words (a go-link whose first word is one is its own)
        for (Row r : rows) {
            if (r.kind().equals("word") && r.id() != null) {
                wordsOf.computeIfAbsent(r.module(), m -> new LinkedHashSet<>()).add(r.id().toUpperCase(java.util.Locale.ROOT));
            }
            boolean own = switch (r.kind()) {
                case "home", "lens", "word" -> true;
                case "admin" -> ("/admin/" + r.id()).equals(r.address());
                default -> false;
            };
            if (own && r.address() != null) {
                ownOf.computeIfAbsent(r.module(), m -> new LinkedHashSet<>()).add(r.address());
            }
        }
        Set<String> allWords = new LinkedHashSet<>();                  // every module's words: a go-link's command is read against them all
        wordsOf.values().forEach(allWords::addAll);
        Set<String> seen = new LinkedHashSet<>();
        List<com.ash.drishtiplatform.framework.identity.DoorGate.Closed> out = new ArrayList<>();
        for (Row r : rows) {
            if (!"not-for-you".equals(r.state()) || r.address() == null || r.address().isBlank() || seen.contains(r.address())) {
                continue;
            }
            if (!active.contains(r.module()) && !ownAddress(r.module(), r.address(), ownOf.getOrDefault(r.module(), Set.of()),
                    wordsOf.getOrDefault(r.module(), Set.of()), allWords)) {
                continue;
            }
            var c = new com.ash.drishtiplatform.framework.identity.DoorGate.Closed(r.address(), false, r.reason());
            // only the module owns its prefix addresses: another module's door onto one never reopens it
            if (!ownPrefix(r.module(), r.address()) && reachable.stream().anyMatch(o -> !o.module().equals(r.module()) && c.covers(o.address()))) {
                continue;
            }
            seen.add(r.address());
            out.add(c);
        }
        return out;
    }

    /**
     * Whether {@code address} is the module's own: its record-picking door, a path under its routes ({@link #ownPrefix}), one of {@code own}
     * (its Homes, lenses, words and Admin pages), or a command go-link whose command is one of its {@code words} (upper case), such as
     * {@code /go?q=WORD%20ARG%20<GO>}: the command line refuses that word to a person without the module, so the door is drawn closed to match.
     * The command is read as the command line reads it ({@link #goWord(String, Set)} against {@code known}, every module's words).
     */
    static boolean ownAddress(String module, String address, Set<String> own, Set<String> words, Set<String> known) {
        return ownPrefix(module, address) || own.contains(address) || words.contains(goWord(address, known));
    }

    /** Whether {@code address} is under an address only the module can have: {@code /doors/open?module=<id>&...} or {@code /m/<id>}. */
    static boolean ownPrefix(String module, String address) {
        return address.startsWith(DeclaredDoors.OPEN_ADDRESS + "?module=" + enc(module) + "&") || address.equals("/m/" + module)
                || address.startsWith("/m/" + module + "/") || address.startsWith("/m/" + module + "?");
    }

    /** The first word of a command go-link ({@code /go?q=...}), upper case, as the command line reads it; null for any other address. */
    static String goWord(String address) {
        if (address == null || !address.startsWith("/go?q=")) {
            return null;
        }
        String q = address.substring("/go?q=".length());
        int amp = q.indexOf('&');
        String typed;
        try {
            typed = java.net.URLDecoder.decode(amp < 0 ? q : q.substring(0, amp), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return null;
        }
        String[] words = typed.replace("<GO>", " ").replace("<go>", " ").trim().split("\\s+");
        return words[0].isEmpty() ? null : words[0].toUpperCase(java.util.Locale.ROOT);
    }

    /**
     * The command of a go-link as the command line reads it: its first two words when they are a known command of two words (such as
     * {@code PLAY VAR} in {@code PLAY VAR BANK}), else its first word ({@link #goWord(String)}); null for any other address.
     */
    static String goWord(String address, Set<String> known) {
        String one = goWord(address);
        if (one == null) {
            return null;
        }
        String q = address.substring("/go?q=".length());
        int amp = q.indexOf('&');
        String[] words = java.net.URLDecoder.decode(amp < 0 ? q : q.substring(0, amp), java.nio.charset.StandardCharsets.UTF_8)
                .replace("<GO>", " ").replace("<go>", " ").trim().toUpperCase(java.util.Locale.ROOT).split("\\s+");
        String two = words.length > 1 ? words[0] + " " + words[1] : null;
        return two != null && known.contains(two) ? two : one;
    }

    /** The table before the gates: each door's row ({@code probe}: whether the module has data is asked; {@code activeOut}: filled with the
     *  modules active for the person, when given). */
    private List<Row> table(Principal p, boolean probe, Set<String> activeOut) {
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
            if (active != null && active && activeOut != null) {
                activeOut.add(mid);
            }
            Probe data = probe && active != null && active ? dataOf(mid) : null;
            for (DeclaredDoors.Door d : doors(mid)) {
                if (d.kind().equals("home") && d.id() != null) {
                    moduleHomes.add(d.id());
                }
                out.add(kindRight(p, row(d, active, data, offered, sw, measures)));
            }
        }
        for (HomeDefinition d : byName.values()) {                  // the View as row: every Home offered, the module's own ones already listed
            if (!moduleHomes.contains(d.name())) {
                String owner = d.modules().size() == 1 ? d.modules().get(0) : "core";
                out.add(new Row(owner, "home", d.name(), d.title(), "/home/" + d.name(), "open", null, null));
            }
        }
        return out;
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
                out.add(row(d, Boolean.TRUE, null, null, null, measures));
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
                if (!r.state().equals("open") && !r.state().equals("no-data") && !r.state().equals("unknown")) {
                    return Optional.empty();
                }
                DeclaredDoors.Door d = doors(module).stream().filter(x -> x.kind().equals(kind) && x.id().equals(id)).findFirst().orElse(null);
                if (d == null || d.open() == null) {
                    return Optional.of(r.address());
                }
                Probe probe = probe(d.record());
                if (probe.state().equals(Probe.EMPTY) || probe.state().equals(Probe.UNKNOWN) && probe.ids().isEmpty()) {
                    return Optional.of(FIRST_USE.formatted(module));            // no rows, or whether it has any could not be told: its first-use page says which
                }
                List<String> order = new ArrayList<>(probe.ids());
                if (!d.open().equals("first")) {
                    java.util.Collections.reverse(order);
                }
                return visible(p, kindOf(d.record()), order).map(x -> DeclaredDoors.fill(d.address(), x));
            }
        }
        return Optional.empty();
    }

    /** How many of the newest ids are read, at most, to find the first one a person with a row rule may see. */
    static final int ROW_RULE_TRIES = 100;

    /**
     * The first of {@code order} the person may see: any, when no row rule limits them on the kind; else the first whose record passes their
     * rule (read in batches, at most {@link #ROW_RULE_TRIES}). Empty when none does, or the kind's ids could not be listed: the door then says
     * so instead of naming a record they may not open.
     */
    Optional<String> visible(Principal p, String kind, List<String> order) {
        if (order.isEmpty()) {
            return Optional.empty();
        }
        if (entitlements == null || !entitlements.limited(p, kind)) {
            return Optional.of(order.get(0));
        }
        SourceRouter router = sources.getIfAvailable();
        if (router == null) {
            return Optional.empty();
        }
        List<String> tries = order.subList(0, Math.min(order.size(), ROW_RULE_TRIES));
        com.ash.drishtiplatform.api.AsOf asOf = pageAsOf();             // the rule is judged on the version the record page shows
        for (int i = 0; i < tries.size(); i += 25) {
            List<com.ash.drishtiplatform.api.EntityRef> refs = tries.subList(i, Math.min(tries.size(), i + 25)).stream()
                    .map(x -> com.ash.drishtiplatform.api.EntityRef.of(kind, x)).toList();
            Map<com.ash.drishtiplatform.api.EntityRef, com.ash.drishtiplatform.api.EntityDocument> docs = router.fetchAll(refs, SEARCH_BUDGET, asOf);
            for (com.ash.drishtiplatform.api.EntityRef ref : refs) {
                com.ash.drishtiplatform.api.EntityDocument doc = docs.get(ref);
                if (doc != null && !doc.deleted() && entitlements.mayView(p, kind, doc.data())) {
                    return Optional.of(ref.id());
                }
            }
        }
        return Optional.empty();
    }

    /** An open door onto a record (picked or named) of a kind the person's roles do not open: not-for-you, with the entitlement's words. */
    private Row kindRight(Principal p, Row r) {
        if (entitlements != null && r.kind().equals("admin") && (r.state().equals("open") || r.state().equals("no-data") || r.state().equals("unknown"))
                && !entitlements.isAdmin(p)) {
            return new Row(r.module(), r.kind(), r.id(), r.title(), r.address(), "not-for-you", "an Admin page: for administrators", null);
        }
        if (entitlements == null || r.address() == null || r.state().equals("missing") || r.state().equals("not-for-you")) {
            return r;
        }
        DeclaredDoors.Door d = doors(r.module()).stream().filter(x -> x.kind().equals(r.kind()) && x.id().equals(r.id())).findFirst().orElse(null);
        // a door onto one record, picked when clicked (open:) or named (a literal id): the record's kind right decides
        String kind = d == null || d.open() == null && d.literal() == null ? null : kindOf(d.record());
        if (kind == null || entitlements.mayOpenKind(p, kind)) {
            return r;
        }
        return new Row(r.module(), r.kind(), r.id(), r.title(), r.address(), "not-for-you", "you may not open " + kind
                + " records: an administrator grants the kind on a role", null);
    }

    /** The doors table as a door gate: {@link #closedOf} (the table is read lazily, so the table's own gate list can hold it). */
    @Component
    static class TableGate implements com.ash.drishtiplatform.framework.identity.DoorGate {
        private final ObjectProvider<ModuleDoors> doors;

        TableGate(ObjectProvider<ModuleDoors> doors) {
            this.doors = doors;
        }

        @Override
        public List<Closed> closed(Principal p) {
            ModuleDoors d = doors.getIfAvailable();
            return d == null ? List.of() : d.closedOf(p);
        }
    }

    private static String kindOf(String record) {
        return record == null ? null : record.substring(record.indexOf('/') + 1);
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
            Probe probe = probe(domainOf(c, kind) + "/" + kind);
            k.put("rows", probe.state().equals(Probe.ROWS) ? Boolean.TRUE : probe.state().equals(Probe.EMPTY) ? Boolean.FALSE : null);
            if (probe.state().equals(Probe.UNKNOWN)) {
                k.put("unknown", probe.why());                          // could not be told: said, never taken as no rows
            }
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
        out.put("empty", !rows.isEmpty() && rows.stream().allMatch(r -> Boolean.FALSE.equals(r.get("rows"))));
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

    /** At start, each module's doors are read once, so a module that leans on the playground fallback is warned about in the start log. */
    @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    void readAtStart() {
        try {
            on().forEach(this::doors);
        } catch (RuntimeException e) {
            LOG.debug("module doors: not read at start ({}); read on first ask", e.toString());
        }
    }

    private List<DeclaredDoors.Door> doors(String mid) {
        String version = node.entry(mid).map(ModuleNode.Entry::version).orElse("");
        return declared.computeIfAbsent(mid + "@" + version, k -> node.runtime().candidate(mid).map(DeclaredDoors::of).orElse(List.of()));
    }

    /** measure -> the modules whose package names it as a playground: two modules for one measure leave PLAY ambiguous, a fault of both. */
    private Map<String, List<String>> measures() {
        List<DeclaredDoors.Door> all = new ArrayList<>();
        for (String mid : on()) {
            all.addAll(doors(mid));
        }
        return DeclaredDoors.claims(all);
    }

    private Row row(DeclaredDoors.Door d, Boolean active, Probe data, Set<String> offered, CommandSwitches sw, Map<String, List<String>> measures) {
        d = DeclaredDoors.clashed(d, measures);                         // the one clash rule (DeclaredDoors): two modules, one measure
        String address = d.tableAddress();
        if (d.missing()) {
            return new Row(d.module(), d.kind(), d.id(), d.title(), null, "missing", d.problem(), d.fix());
        }
        String notLoaded = packNotLoaded(d.module());
        if (notLoaded != null) {
            return new Row(d.module(), d.kind(), d.id(), d.title(), null, "missing", notLoaded, "/admin/artifacts");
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
        boolean entry = d.kind().equals("landing") || d.kind().equals("home") || d.open() != null;
        if (data != null && entry && data.state().equals(Probe.EMPTY)) {
            return new Row(d.module(), d.kind(), d.id(), d.title(), address, "no-data", "the module " + d.module() + " has no data loaded yet: its first-use panel says how",
                    FIRST_USE.formatted(d.module()));
        }
        if (data != null && entry && data.state().equals(Probe.UNKNOWN)) {
            return new Row(d.module(), d.kind(), d.id(), d.title(), address, "unknown", "whether the module " + d.module() + " has data could not be told: "
                    + data.why(), null);
        }
        return new Row(d.module(), d.kind(), d.id(), d.title(), address, "open", null, null);
    }

    /**
     * Whether the module has data, from the kinds it needs ({@code data/needs.yaml}, else {@code provides.kinds}): rows when one has a row,
     * empty when every stored one is empty, unknown when none has a row and one could not be asked (a computed kind is left out); null when
     * nothing can be asked here (no source router).
     */
    private Probe dataOf(String mid) {
        ModuleCandidate c = node.runtime().candidate(mid).orElse(null);
        if (c == null || sources.getIfAvailable() == null) {
            return null;
        }
        Map<String, Object> needs;
        try {
            needs = c.yaml(str(map(c.manifest().section("data")).get("needs")), "V1");
        } catch (ModuleRefusedException e) {
            needs = Map.of();
        }
        List<String> why = new ArrayList<>();
        boolean stored = false;
        for (String k : needed(c, needs)) {
            Probe probe = probe(domainOf(c, k) + "/" + k);
            switch (probe.state()) {
                case Probe.ROWS -> {
                    return probe;
                }
                case Probe.UNKNOWN -> why.add(k + ": " + probe.why());
                case Probe.EMPTY -> stored = true;
                default -> { }
            }
        }
        if (!why.isEmpty()) {
            return Probe.unknown(String.join("; ", why));
        }
        return stored ? new Probe(Probe.EMPTY, List.of(), null) : null;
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

    /** The ids of a record kind ({@code <domain>/<kind>}), oldest first (at most 500 a day), none when it has none or that cannot be told. */
    List<String> ids(String record) {
        return probe(record).ids();
    }

    /**
     * What is known of a record kind's rows ({@code <domain>/<kind>}, as a Sutra route names it): first its store (DATA: its oldest
     * and newest day, its key and date columns), else the search (the kind's name, then the domain-qualified one). A source that failed
     * or ran out of time makes it unknown, never empty; rows, empty and computed are kept a minute, unknown is asked again next time.
     */
    Probe probe(String record) {
        if (record == null) {
            return new Probe(Probe.COMPUTED, List.of(), null);
        }
        long now = System.currentTimeMillis();
        Known k = kinds.get(record);
        if (k != null && now - k.at() < KIND_TTL_MILLIS) {
            return k.probe();
        }
        Probe probe = listed(record);
        if (!probe.state().equals(Probe.UNKNOWN)) {
            kinds.put(record, new Known(probe, now));
        }
        return probe;
    }

    /**
     * The store first, because it knows the kind's dates (first and latest are by date, F10); a kind no store holds (computed, or only a
     * connector's) is asked of the search, whose ids carry no date and are in text order. A store that cannot be read falls back to the search.
     */
    private Probe listed(String record) {
        String bare = kindOf(record);
        Probe stored = stored(bare);
        if (stored.state().equals(Probe.ROWS) || stored.state().equals(Probe.EMPTY)) {
            return stored;
        }
        Probe searched = searched(record);
        if (searched.state().equals(Probe.ROWS) || stored.state().equals(Probe.COMPUTED)) {
            return searched;
        }
        return stored;                                                  // the store could not be read and the search found nothing: unknown
    }

    private Probe searched(String record) {
        SourceRouter router = sources.getIfAvailable();
        if (router == null) {
            return Probe.unknown("no source router on this server");
        }
        String bare = kindOf(record);
        com.ash.drishtiplatform.rachana.bind.SourceFailures failures = new com.ash.drishtiplatform.rachana.bind.SourceFailures();
        com.ash.drishtiplatform.api.AsOf asOf = pageAsOf();             // a later-dated record would answer 404
        List<String> ids = new ArrayList<>();
        for (String name : bare.equals(record) ? List.of(record) : List.of(bare, record)) {
            try {
                SourceRouter.Listing l = router.list(name, "", SEARCH_LIMIT, SEARCH_BUDGET, asOf, failures);
                for (EntityHit h : l == null ? List.<EntityHit>of() : l.hits()) {
                    ids.add(h.ref().id());
                }
            } catch (RuntimeException e) {
                failures.add(name, String.valueOf(e.getMessage()));
            }
            if (!ids.isEmpty()) {
                return new Probe(Probe.ROWS, ids.stream().distinct().sorted().toList(), null);
            }
        }
        if (!failures.asMap().isEmpty()) {
            return Probe.unknown("the search of " + bare + " did not answer (" + failures.asMap().entrySet().stream()
                    .map(e -> e.getKey() + ": " + e.getValue()).collect(java.util.stream.Collectors.joining("; ")) + ")");
        }
        return new Probe(Probe.EMPTY, List.of(), null);
    }

    /** What a record page reads by default, and so what a door may pick from and judge: as of business today (the store probe's bound). */
    private com.ash.drishtiplatform.api.AsOf pageAsOf() {
        return businessDates == null ? com.ash.drishtiplatform.api.AsOf.LATEST : businessDates.resolve(com.ash.drishtiplatform.api.AsOf.LATEST);
    }

    /** Two values of a date column in order (none first): as dates when they compare as one type, else as text (ISO dates sort as text). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static int byDate(Object a, Object b) {
        if (a == null || b == null) {
            return a == null ? (b == null ? 0 : -1) : 1;
        }
        if (a instanceof Comparable ca && a.getClass().equals(b.getClass())) {
            return ca.compareTo(b);
        }
        return String.valueOf(a).compareTo(String.valueOf(b));
    }

    /** The column that dates a kind's rows: its first {@code timestamp} column, else its first {@code date} column; null when it has none. */
    static String dateColumn(List<com.ash.drishtiplatform.framework.server.data.DataViewService.Column> columns) {
        for (String type : List.of("timestamp", "date")) {
            for (var c : columns) {
                if (type.equalsIgnoreCase(c.type())) {
                    return c.name();
                }
            }
        }
        return null;
    }

    /**
     * A kind asked of its store: ids by date, oldest first (a dated kind: its oldest day's rows, then its newest day's; within a day, or for an
     * undated kind, by its date column, then id), empty, computed (no store holds it) or unknown (the store failed or ran out of time).
     */
    private Probe stored(String kind) {
        com.ash.drishtiplatform.framework.server.data.DataViewService dv = data;
        if (dv == null) {
            return new Probe(Probe.COMPUTED, List.of(), null);
        }
        com.ash.drishtiplatform.framework.server.data.DataViewService.Dataset ds;
        try {
            ds = dv.dataset(kind);
        } catch (com.ash.drishtiplatform.api.error.DrishtiException e) {
            return new Probe(Probe.COMPUTED, List.of(), null);           // no store holds it: the search is asked
        } catch (RuntimeException e) {
            return Probe.unknown("the store of " + kind + " could not be asked: " + e.getMessage());
        }
        String key = ds.key();
        if (key == null) {
            return new Probe(Probe.COMPUTED, List.of(), null);           // rows with no key name no record: the search is asked
        }
        try {
            List<java.time.LocalDate> days = new ArrayList<>();
            if (ds.dated()) {
                List<java.time.LocalDate> dates = dv.dates(kind);
                if (businessDates != null) {                            // the record page reads on or before business today: a later date's id would not open
                    java.time.LocalDate today = businessDates.current();
                    dates = dates.stream().filter(x -> !x.isAfter(today)).toList();
                }
                if (dates.isEmpty()) {
                    return new Probe(Probe.EMPTY, List.of(), null);
                }
                days.add(dates.get(0));
                if (dates.size() > 1) {
                    days.add(dates.get(dates.size() - 1));
                }
            } else {
                days.add(null);
            }
            String when = dateColumn(ds.columns());
            List<String> columns = when == null || when.equals(key) ? List.of(key) : List.of(key, when);
            List<String> ids = new ArrayList<>();
            boolean stopped = false;
            long deadline = System.nanoTime() + SEARCH_BUDGET.toNanos();
            for (java.time.LocalDate day : days) {
                List<Object[]> rows = new ArrayList<>();
                var walk = dv.walk(ds, day, com.ash.drishtiplatform.framework.server.data.DataSelection.parse(null, null), columns, null, false, deadline, row -> {
                    Object id = row.get(key);
                    if (id != null) {
                        rows.add(new Object[] {String.valueOf(id), when == null ? null : row.get(when)});
                    }
                    return rows.size() < SEARCH_LIMIT;
                });
                stopped |= walk.stopped() && walk.seen() == 0;
                rows.sort((a, b) -> {
                    int c = byDate(a[1], b[1]);
                    return c != 0 ? c : ((String) a[0]).compareTo((String) b[0]);
                });
                rows.forEach(r -> ids.add((String) r[0]));
            }
            if (!ids.isEmpty()) {
                LinkedHashSet<String> ordered = new LinkedHashSet<>();
                for (String id : ids) {                                 // an id seen again later stands at its later place: latest is by date
                    ordered.remove(id);
                    ordered.add(id);
                }
                return new Probe(Probe.ROWS, List.copyOf(ordered), null);
            }
            return stopped ? Probe.unknown("the store of " + kind + " ran out of time before its first row") : new Probe(Probe.EMPTY, List.of(), null);
        } catch (java.io.IOException | RuntimeException e) {
            return Probe.unknown("the store of " + kind + " could not be read: " + e.getMessage());
        }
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
