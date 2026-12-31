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
package com.ash.drishtiplatform.framework.server.home;

import com.ash.drishtiplatform.api.kernel.home.HomeData;
import com.ash.drishtiplatform.api.kernel.home.HomeDefinition;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.identity.PreferenceStore;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.modules.ModuleNode;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.switches.CommandCatalog;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The Homes API (docs/architecture/ROLE_HOME_SUTRAS.md): which Homes the caller is offered and which opens, a Home's Sutra (compiled with
 * the administrator's lock), a home table's rows for the caller, what stands behind the "Since" panel, and the caller's own choice of start
 * Home. Everything is read as the caller: a Home never reveals a subject, row or Home the caller's role does not reach.
 */
@RestController
@RequestMapping("/api/v1/homes")
public class HomeController {

    static final String NS = "home";                           // the person's setting: key "start"
    private final HomeProperties props;
    private final HomeCatalogue catalogue;
    private final HomeTables tables;
    private final HomeStore store;
    private final HomeClock clock;
    private final ChangeEngineHost changes;
    private final MeasureSnapshotJob snapshots;
    private final Entitlements entitlements;
    private final PreferenceStore prefs;
    private final ModuleNode modules;
    private final CommandCatalog commands;
    private final HomeComposer composer;
    private final ObjectMapper json = new ObjectMapper();

    @SuppressWarnings("java:S107")
    public HomeController(HomeProperties props, HomeCatalogue catalogue, HomeTables tables, HomeStore store, HomeClock clock, ChangeEngineHost changes,
            MeasureSnapshotJob snapshots, Entitlements entitlements, PreferenceStore prefs, ModuleNode modules, CommandCatalog commands, HomeComposer composer) {
        this.props = props;
        this.catalogue = catalogue;
        this.tables = tables;
        this.store = store;
        this.clock = clock;
        this.changes = changes;
        this.snapshots = snapshots;
        this.entitlements = entitlements;
        this.prefs = prefs;
        this.modules = modules;
        this.commands = commands;
        this.composer = composer;
    }

    /** The mnemonic switches (Admin, Functions): a panel's {@code requires} is answered here; absent in a test that makes the controller itself. */
    private com.ash.drishtiplatform.framework.server.security.CommandSwitches switches;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void switches(com.ash.drishtiplatform.framework.server.security.CommandSwitches s) {
        this.switches = s;
    }

    /** How long the facts of Home wait for a cold first computation before answering "pending" (the computation goes on). */
    static final long FACTS_WAIT_MILLIS = 5000;

    private HomeFacts facts;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void facts(HomeFacts f) {
        this.facts = f;
    }

    /** The date the facts are for: the one asked ({@code asOf}, the person's selected business date), else the Home clock's today. */
    static java.time.LocalDate factDay(String asOf, java.time.LocalDate today) {
        if (asOf == null || asOf.isBlank()) {
            return today;
        }
        try {
            return java.time.LocalDate.parse(asOf.strip());
        } catch (java.time.format.DateTimeParseException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "asOf is a date such as 2026-09-30");
        }
    }

    /**
     * The facts of the day for the caller ({@code home_fact}, ONE_WAY_AUDIT F12): the facts that hold on the business date (the person's selected one, {@code asOf}) for the packs they have
     * on, the day's first. For the public landing, so it needs no Home offered to them; empty when none holds or facts are off.
     */
    @GetMapping("/facts")
    public Map<String, Object> facts(@RequestParam(required = false) String asOf, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        java.time.LocalDate day = factDay(asOf, clock.today());
        java.util.Optional<List<Map<String, Object>>> rows = facts == null ? java.util.Optional.of(List.of())
                : facts.rowsWithin(new com.ash.drishtiplatform.api.kernel.home.HomeTable.Context(p, null, day, clock.previous()), FACTS_WAIT_MILLIS);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("date", day.toString());
        out.put("facts", rows.orElse(List.of()));
        out.put("pending", rows.isEmpty());                 // true: still being worked out (a cold first computation), ask again; false with no facts: none hold
        return out;
    }

    /**
     * Whether a mnemonic is active for the site: the function switch (an engine's function such as VAR is not a pack command, so asking only the
     * pack commands left every VaR panel out), else, without the switches, a pack command that exists.
     */
    private boolean active(String code) {
        return switches != null ? switches.commandOn(code) : commands.command(code).isPresent();
    }

    /** The Homes offered to a person, in order: the one list the View as row, {@code /api/v1/homes} and the doors table read. */
    public List<HomeDefinition> offeredTo(Principal p) {
        return offered(p);
    }

    private List<HomeDefinition> offered(Principal p) {
        if (!props.enabled()) {
            return List.of();
        }
        return catalogue.offered(p, entitlements.isAdmin(p), m -> modules.entry(m).map(e -> e.state() == ModuleNode.State.ACTIVE).orElse(false) && entitlements.mayModule(p, m),
                this::active);
    }

    private HomeDefinition mine(String name, Principal p) {
        return offered(p).stream().filter(d -> d.name().equals(name)).findFirst()
                .orElseThrow(() -> new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no Home " + name + " is offered to you"));
    }

    // ---- the one Home page --------------------------------------------------------------------------------------------------------

    static final String STATE_KEY = "state";

    private HomeState stateOf(Principal p) {
        return HomeState.of(prefs.get(p.user(), NS, STATE_KEY).orElse(null));
    }

    /**
     * The Home page. {@code named}: the Home the address names ({@code /home/<id>}, a module's landing; the page's own actions carry it), shown
     * whatever the person's start Home or an administrator's "View as" is, and refused when it is not offered. Without one: the Home viewed as,
     * else the person's start Home, else {@code lensHome} (the Home of the lens the person is in), else the catalogue's first.
     */
    private Map<String, Object> page(Principal p, HomeState state, java.time.Instant now, String named, String lensHome) {
        List<HomeDefinition> o = offered(p);
        boolean admin = entitlements.isAdmin(p);
        List<String> names = o.stream().map(HomeDefinition::name).toList();
        String chosen = prefs.get(p.user(), NS, "start").map(n -> n.path("home").asText("")).orElse("");
        if (chosen.isEmpty() && lensHome != null && names.contains(lensHome)) {
            chosen = lensHome;                                // the Home of the lens the person is in, until they choose a start Home of their own
        }
        String start = catalogue.start(o, chosen).map(HomeDefinition::name).orElseThrow(() -> new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no Home is offered to you"));
        HomeDefinition d = mine(state.homeToShow(named, start, admin, names), p);   // mine() refuses a named Home that is not offered
        HomeComposer.Composed c = composer.compose(p, d, state, now, this::active);
        List<Map<String, Object>> homes = new ArrayList<>();
        for (HomeDefinition h : o) {
            homes.add(Map.of("home", h.name(), "title", h.title()));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("home", d.name());
        out.put("title", d.title());
        out.put("start", start);
        out.put("homes", homes);
        out.put("picker", o.size() > 1);
        out.put("viewAs", Map.of("allowed", admin, "value", admin && names.contains(state.viewAs()) ? state.viewAs() : ""));
        out.put("arrange", d.arrange());
        out.put("layouts", new ArrayList<>(d.layouts().keySet()));      // a templated Home's variants (cockpit, wall, ...): the person may pick one
        String variant = state.layoutOf(d.name());
        out.put("layout", variant != null && d.layouts().containsKey(variant) ? variant : d.layout() == null ? "" : d.layout());
        out.put("sutraName", d.sutraName());
        out.put("hidden", c.hidden());
        out.put("panels", c.panelIds());
        out.put("lastVisit", state.lastVisit() == null ? "" : state.lastVisit().toString());
        out.put("view", c.view());
        return out;
    }

    /** The caller's Home as one document: the Home's Sutra bound over the home tables as the caller, with the caller's own state applied. */
    @GetMapping("/view")
    public Map<String, Object> view(@RequestParam(required = false) String home, @RequestParam(required = false) String lens,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return page(p, stateOf(p), java.time.Instant.now(), home, lens);
    }

    /**
     * One change to the caller's own Home: {@code {action, panel, keys}} with the action one of {@link HomeState#ACTIONS}. Answers the Home as it
     * now is. {@code viewas} is an administrator's and names a Home that is offered; one visit counts per half hour.
     */
    @PostMapping("/state")
    public Map<String, Object> act(@RequestBody JsonNode body, @RequestParam(name = "home", required = false) String named,
            @RequestParam(name = "lens", required = false) String lensHome, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        java.time.Instant now = java.time.Instant.now();
        HomeState before = stateOf(p);
        String action = body.path("action").asText("");
        List<String> keys = new ArrayList<>();
        body.path("keys").forEach(k -> keys.add(k.asText("")));
        List<String> visible = List.of();
        if ("up".equals(action) || "down".equals(action)) {
            visible = page(p, before, now, named, lensHome).get("panels") instanceof List<?> l ? l.stream().map(String::valueOf).toList() : List.of();
        }
        if ("visited".equals(action) && before.lastVisit() != null && java.time.Duration.between(before.lastVisit(), now).toMinutes() < HomeState.VISIT_MINUTES) {
            return page(p, before, now, named, lensHome);                      // one visit counts per half hour: a refresh does not erase "since you were here"
        }
        List<String> names = offered(p).stream().map(HomeDefinition::name).toList();
        HomeState after = before.apply(action, body.path("panel").asText(""), now, keys, visible, entitlements.isAdmin(p), names);
        prefs.put(p.user(), NS, STATE_KEY, after.toJson());
        return page(p, after, now, named, lensHome);
    }

    /** The Homes offered to the caller, the one to open first marked. One role, one Home: the console shows no picker. */
    @GetMapping
    public Map<String, Object> list(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        List<HomeDefinition> o = offered(p);
        String chosen = prefs.get(p.user(), NS, "start").map(n -> n.path("home").asText("")).orElse("");
        String start = catalogue.start(o, chosen).map(HomeDefinition::name).orElse(null);
        List<Map<String, Object>> homes = new ArrayList<>();
        for (HomeDefinition d : o) {
            homes.add(Map.of("home", d.name(), "title", d.title(), "description", d.description(), "arrange", d.arrange(), "start", d.name().equals(start)));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("enabled", props.enabled());
        out.put("picker", o.size() > 1);
        out.put("start", start);
        out.put("homes", homes);
        out.put("faults", entitlements.isAdmin(p) ? catalogue.faults() : Map.of());
        return out;
    }

    /** The Home's Sutra as served (a locked Home has {@code user-can-arrange: false}), with the name its arrangement is kept under. */
    @GetMapping("/{home}")
    public Map<String, Object> get(@PathVariable String home, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        HomeDefinition d = mine(home, p);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("home", d.name());
        out.put("title", d.title());
        out.put("sutra", catalogue.sutraFor(d));
        out.put("sutraName", d.sutraName());
        out.put("arrange", d.arrange());
        out.put("layouts", new ArrayList<>(d.layouts().keySet()));      // a templated Home's variants; the template it is made from
        out.put("layout", d.layout() == null ? "" : d.layout());
        out.put("template", d.template() == null ? "" : d.template());
        out.put("tables", tables.names());
        out.put("mnemonics", catalogue.mnemonicsOf(d));
        return out;
    }

    /** One home table's rows for the caller. */
    @GetMapping("/{home}/tables/{table}")
    public Map<String, Object> table(@PathVariable String home, @PathVariable String table, @RequestParam(required = false) String since,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        HomeDefinition d = mine(home, p);
        java.time.Instant from = null;
        if (since != null && !since.isBlank()) {
            try {
                from = java.time.Instant.parse(since);
            } catch (java.time.format.DateTimeParseException e) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "since is a UTC time such as 2026-11-27T09:00:00Z");
            }
        }
        List<Map<String, Object>> rows = tables.rows(table, p, d, from)
                .orElseThrow(() -> new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no home table " + table));
        return Map.of("table", table, "rows", rows);
    }

    /** What stands behind the panels: the snapshot there is, and why "Since" may be empty, in words. */
    @GetMapping("/{home}/status")
    public Map<String, Object> status(@PathVariable String home, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        HomeDefinition d = mine(home, p);
        Map<String, Object> out = new LinkedHashMap<>();
        boolean snap = store.hasSnapshot(clock.previous());
        out.put("snapshot", snap);
        out.put("since", clock.words(d.measures().cutoff() == null ? props.cutoffTime() : LocalTime.parse(d.measures().cutoff())));
        out.put("changes", changes.available());
        out.put("note", !changes.available() ? changes.reason() : !snap ? "no cut-off snapshot yet: the first one is taken at " + props.cutoff() : "");
        return out;
    }

    /** The engine's explanation of one change: the move and each driver's share (what {@code WHY <key>} opens). */
    @GetMapping("/{home}/why")
    public Map<String, Object> why(@PathVariable String home, @RequestParam String subject, @RequestParam String measure,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        HomeDefinition d = mine(home, p);
        List<Map<String, Object>> rows = tables.rows("home_changes", p, d).orElse(List.of());
        Map<String, Object> hit = rows.stream().filter(r -> subject.equals(r.get("SUBJECT")) && measure.equals(r.get("MEASURE"))).findFirst()
                .orElseThrow(() -> new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no change of " + subject + " " + measure + " is shown to you"));
        HomeData.Change c = new HomeData.Change("", subject, measure, String.valueOf(hit.get("KIND")), num(hit.get("THEN")), num(hit.get("NOW")),
                ((Number) hit.get("CHANGE")).doubleValue(), String.valueOf(hit.get("WHY")), String.valueOf(hit.get("COMMAND")));
        return Map.of("subject", subject, "measure", measure, "steps", changes.explain(p, c, store.drivers(clock.today()).stream()
                .filter(x -> x.subject().equals(subject) && x.measure().equals(measure)).toList()));
    }

    private static Double num(Object o) {
        return o instanceof Number n ? n.doubleValue() : null;
    }

    /** The caller's own start Home (their setting {@code home}): one they are offered. */
    @PutMapping("/me")
    public Map<String, Object> choose(@RequestBody JsonNode body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        String name = body.path("home").asText("");
        mine(name, p);
        prefs.put(p.user(), NS, "start", json.createObjectNode().put("home", name));
        return Map.of("start", name);
    }

    /** Administrator: take the snapshot now (after a late load), or read the Home files again. */
    @PostMapping("/admin/snapshot")
    public Map<String, Object> snapshotNow(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        admin(p);
        return Map.of("values", snapshots.run(clock.today(), props.cutoffTime()));
    }

    @PostMapping("/admin/reload")
    public Map<String, Object> reload(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        admin(p);
        catalogue.reload();
        return Map.of("homes", catalogue.all().size(), "faults", catalogue.faults());
    }

    private void admin(Principal p) {
        if (!entitlements.isAdmin(p)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, "only an administrator may do this");
        }
    }
}
