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

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A module's doors as its package declares them (S15 module doors, design D2): every way in a person can be shown, read from what the module
 * already declares and nowhere else: {@code landing:} (a landing), {@code home:} (its Home), {@code lenses:} (each lens), {@code console/plugin.yaml}
 * {@code menus:} and {@code home.cards:} (menu entries and cards), {@code functions} (each word), a route's {@code playground:} (each
 * {@code PLAY <MEASURE>}) and {@code admin-pages:} (an administrator's tabs). Each door carries its address, or the problem that leaves it with
 * none (the file and key at fault, and the fix). Two menu entries (or two cards) with one label are both missing: a label is a door's name.
 * An {@code href:} is a console path or an {@code https:} address outside Drishti, which the console draws as external (an icon and the words
 * "opens outside Drishti", a new tab, {@code rel="noopener noreferrer"}), never as an internal link.
 *
 * <p>One reader for two users: the server's doors table (per person, {@code GET /api/v1/modules/doors}) and conformance C19 "Doors open"
 * (static, no server). Nothing here branches on the module's language: a Python module and a Java module that declare the same get the same doors.
 */
public final class DeclaredDoors {

    /** The kinds of door, in the order the table lists them. */
    public static final List<String> KINDS = List.of("landing", "home", "lens", "menu", "card", "word", "playground", "admin", "hook");

    /** {@code open:} of a menu entry or card to a record: the kind's first id, or its latest. */
    public static final Set<String> OPEN = Set.of("first", "latest");

    /** A measure as the kernel's word PLAY takes it: VAR, SACVA, SACCR, FRTB. */
    public static final Pattern MEASURE = Pattern.compile("[A-Z][A-Z0-9]{1,15}");

    /** The kernel's playground word. */
    public static final String PLAY = "PLAY";

    private static final Pattern PARAM = Pattern.compile("\\{(\\w+)(\\.\\.\\.)?}");

    /**
     * One declared door.
     *
     * @param module  the module's id
     * @param kind    one of {@link #KINDS}
     * @param id      what names it in the module (the landing's target, the Home, the lens, a menu entry's label, a card's title, the word, the measure)
     * @param title   what a person reads
     * @param address where it opens; for {@code open: first|latest} the route's path with its one parameter left as {@code {name}}; null when missing
     * @param open    {@code first} or {@code latest} when the record is picked by the server, else null
     * @param record  the Sutra kind of the record route ({@code <domain>/<kind>}), else null
     * @param literal the literal id a record (Sutra) route is opened by ({@code params:}), right only for the sample data of one day; else null
     *                (a page route's parameters are the page's own, such as a name: never a record id)
     * @param sample  the entry says {@code sample: true}: its literal id is the shipped sample data's
     * @param problem why it has no address (the file and key at fault), else null
     * @param fix     what to write so it opens, else null
     */
    public record Door(String module, String kind, String id, String title, String address, String open, String record, String literal,
            boolean sample, String problem, String fix) {

        /** Whether the door has no address. */
        public boolean missing() {
            return problem != null;
        }

        /** The address the doors table gives it: an {@code open:} door goes through {@link #OPEN_ADDRESS} (its record picked when it is clicked), else its own. */
        public String tableAddress() {
            return open != null ? OPEN_ADDRESS + "?module=" + enc(module) + "&kind=" + kind + "&id=" + enc(id) : address;
        }

        /** Its row of the doors table at site level (no person): address and open, or missing with the reason and fix (ModuleDoors, {@code module doors}). */
        public Map<String, Object> siteRow() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("module", module);
            m.put("kind", kind);
            m.put("id", id);
            m.put("title", title);
            m.put("address", missing() ? null : tableAddress());
            m.put("state", missing() ? "missing" : "open");
            m.put("reason", problem);
            m.put("fix", fix);
            return m;
        }
    }

    /** measure -> the modules whose doors name it as a playground (in the order given): more than one leaves PLAY of it ambiguous. */
    public static Map<String, List<String>> claims(java.util.Collection<Door> doors) {
        Map<String, List<String>> out = new java.util.TreeMap<>();
        for (Door d : doors) {
            if (d.kind().equals("playground") && !d.missing()) {
                List<String> mods = out.computeIfAbsent(d.id(), k -> new ArrayList<>());
                if (!mods.contains(d.module())) {
                    mods.add(d.module());
                }
            }
        }
        return out;
    }

    /**
     * The one clash rule of playgrounds: a playground door whose measure two or more modules name is missing in each of them, with the
     * modules said (PLAY of it cannot tell which); any other door as it is. The server's table and every console list of playgrounds read it.
     */
    public static Door clashed(Door d, Map<String, List<String>> claims) {
        List<String> claim = d.kind().equals("playground") && !d.missing() ? claims.getOrDefault(d.id(), List.of()) : List.of();
        if (claim.size() < 2) {
            return d;
        }
        return new Door(d.module(), d.kind(), d.id(), d.title(), null, null, null, null, false, "two modules name the playground " + d.id() + ": "
                + String.join(", ", claim) + "; PLAY " + d.id() + " cannot tell which", "rename the measure in one module's console/plugin.yaml `playground:`");
    }

    /** The address of a door whose record the server picks when it is opened ({@code ?module=&kind=&id=}). */
    public static final String OPEN_ADDRESS = "/doors/open";

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private DeclaredDoors() {
    }

    /** The doors of one module package, in {@link #KINDS} order. */
    public static List<Door> of(ModuleCandidate c) {
        DmodManifest m = c.manifest();
        String mid = m.id();
        List<Door> out = new ArrayList<>();
        List<RouteTable.Route> routes;
        Map<String, Object> plugin;
        String pluginFile = DmodManifest.str(m.console() == null ? null : m.console().get("plugin"));
        try {
            routes = ModuleRuntime.routesOf(c, new ArrayList<>());
            plugin = pluginFile == null ? Map.of() : c.yaml(pluginFile, "V1");
        } catch (ModuleRefusedException e) {
            out.add(missing(mid, "menu", String.valueOf(pluginFile), String.valueOf(pluginFile), e.getMessage(), "make console/plugin.yaml read (format: 2, each route an id and a path)"));
            routes = List.of();
            plugin = Map.of();
        }
        Map<String, RouteTable.Route> byId = new LinkedHashMap<>();
        routes.forEach(r -> byId.putIfAbsent(r.id(), r));
        landing(c, routes, out);
        home(c, out);
        try {
            for (String lens : lensIds(c)) {
                out.add(open(mid, "lens", lens, lens, "/lens/" + lens));
            }
        } catch (ModuleRefusedException e) {
            out.add(missing(mid, "lens", String.valueOf(m.section("lenses")), "lenses", e.getMessage(), "ship the lens file module.yaml `lenses:` names"));
        }
        entries(mid, "menu", "label", list(plugin.get("menus")), byId, pluginFile, out);
        entries(mid, "card", "title", list(DmodManifest.map(plugin.get("home")).get("cards")), byId, pluginFile, out);
        try {
            for (String w : new LinkedHashSet<>(c.words())) {
                out.add(open(mid, "word", w, w, go(w)));
            }
        } catch (ModuleRefusedException e) {
            out.add(missing(mid, "word", "functions", "functions", e.getMessage(), "make the functions file module.yaml names read"));
        }
        playgrounds(mid, list(plugin.get("routes")), pluginFile, out);
        admin(mid, list(plugin.get("admin-pages")), byId, pluginFile, out);
        hooks(mid, list(plugin.get("type-ahead")), byId, pluginFile, out);
        return out;
    }

    /**
     * The routes a module's type-ahead lines open ({@code type-ahead: [{route: <id>, param: <name>}]}): one door each, kind {@code hook}, id the
     * route's id, address the route's path with its parameter left for the typed text ({@link #fill}); missing when the plugin has no such route.
     * A route with a word opens through the word's door; a wordless one through this door, so the line still shows and opens.
     */
    private static void hooks(String mid, List<?> lines, Map<String, RouteTable.Route> byId, String file, List<Door> out) {
        Set<String> seen = new LinkedHashSet<>();
        for (Object o : lines) {
            String route = DmodManifest.str(DmodManifest.map(o).get("route"));
            if (route == null || !seen.add(route)) {
                continue;
            }
            RouteTable.Route r = byId.get(route);
            out.add(r == null ? missing(mid, "hook", route, route, file + ": a type-ahead line names the route " + route + "; the plugin has no such route",
                    "name one of: " + String.join(", ", byId.keySet())) : open(mid, "hook", route, route, r.path()));
        }
    }

    /**
     * The menu entries or cards of the plugin, each by its label (title). A label two of them carry (C19 refuses it in a new package) still
     * opens for a package already released: each entry is a door keyed by its target, {@code <label>@<route|href|cmd|fill>} ({@link #sharedKey}),
     * so the doors table stays unambiguous; the server warns once per module version ({@link #sharedLabels}). The runtime fallback ends in S16.
     */
    private static void entries(String mid, String kind, String key, List<?> items, Map<String, RouteTable.Route> byId, String file, List<Door> out) {
        Map<String, Integer> seen = counts(items, key);
        Set<String> keyed = new LinkedHashSet<>();
        for (Object o : items) {
            Map<String, Object> x = DmodManifest.map(o);
            String id = DmodManifest.str(x.get(key));
            if (id == null) {
                continue;
            }
            if (seen.get(id) == 1) {
                out.add(entry(mid, kind, id, x, byId, file));
                continue;
            }
            String shared = id + "@" + sharedKey(x);
            if (keyed.add(shared)) {                                  // the same label to the same target twice: one door
                Door d = entry(mid, kind, id, x, byId, file);
                out.add(new Door(d.module(), d.kind(), shared, id, d.address(), d.open(), d.record(), d.literal(), d.sample(), d.problem(), d.fix()));
            }
        }
    }

    /** The target an entry or card that shares its label is keyed by: its {@code route}, else {@code href}, {@code cmd} or {@code fill}. */
    public static String sharedKey(Map<String, Object> x) {
        for (String k : List.of("route", "href", "cmd", "fill")) {
            String v = DmodManifest.str(x.get(k));
            if (v != null) {
                return v;
            }
        }
        return "";
    }

    private static Map<String, Integer> counts(List<?> items, String key) {
        Map<String, Integer> seen = new LinkedHashMap<>();
        for (Object o : items) {
            String id = DmodManifest.str(DmodManifest.map(o).get(key));
            if (id != null) {
                seen.merge(id, 1, Integer::sum);
            }
        }
        return seen;
    }

    /**
     * The labels two or more menu entries (or cards) of a package share, each in plain words ({@code "menu L: console/plugin.yaml: 2 menu
     * entries are labelled 'L'; a label names one door (give each its own `label:`)"}): C19 refuses a package with any; the server warns.
     */
    public static List<String> sharedLabels(ModuleCandidate c) {
        String pluginFile = DmodManifest.str(c.manifest().console() == null ? null : c.manifest().console().get("plugin"));
        if (pluginFile == null) {
            return List.of();
        }
        Map<String, Object> plugin;
        try {
            plugin = c.yaml(pluginFile, "V1");
        } catch (ModuleRefusedException e) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String[] k : new String[][] {{"menu", "label"}, {"card", "title"}}) {
            List<?> items = k[0].equals("menu") ? list(plugin.get("menus")) : list(DmodManifest.map(plugin.get("home")).get("cards"));
            counts(items, k[1]).forEach((id, n) -> {
                if (n > 1) {
                    out.add(k[0] + " " + id + ": " + pluginFile + ": " + n + " " + (k[0].equals("menu") ? "menu entries are" : "cards are") + " labelled '" + id
                            + "'; a label names one door (give each its own `" + k[1] + ":`)");
                }
            });
        }
        return out;
    }

    /** An administrator's tab ({@code admin-pages:}): its route (no parameters), a console path ({@code href:}), else {@code /admin/<id>}. */
    private static void admin(String mid, List<?> pages, Map<String, RouteTable.Route> byId, String file, List<Door> out) {
        for (Object o : pages) {
            Map<String, Object> x = DmodManifest.map(o);
            String id = DmodManifest.str(x.get("id"));
            if (id == null) {
                continue;
            }
            String title = DmodManifest.str(x.get("label")) == null ? id : DmodManifest.str(x.get("label"));
            String route = DmodManifest.str(x.get("route"));
            String href = DmodManifest.str(x.get("href"));
            String where = file + ": the Admin page '" + id + "'";
            if (route != null) {
                RouteTable.Route r = byId.get(route);
                if (r == null) {
                    out.add(missing(mid, "admin", id, title, where + " names the route " + route + "; the plugin has no such route",
                            "name one of: " + String.join(", ", byId.keySet())));
                } else if (PARAM.matcher(r.path()).find()) {
                    out.add(missing(mid, "admin", id, title, where + ": route " + route + " needs parameters", "name a route with no parameters"));
                } else {
                    out.add(open(mid, "admin", id, title, r.path()));
                }
            } else if (href != null) {
                out.add(href.startsWith("/") && !href.startsWith("//") ? open(mid, "admin", id, title, href)
                        : missing(mid, "admin", id, title, where + ": `href: " + href + "` is not a console path", "link a console path (starting with /) or a route"));
            } else {
                out.add(open(mid, "admin", id, title, "/admin/" + id));
            }
        }
    }

    /** Whether an address leaves Drishti (an {@code https:} link): drawn as external, in a new tab, never as an internal link. */
    public static boolean external(String address) {
        return address != null && address.startsWith("https://");
    }

    /** {@code /go?q=<text> <GO>}: what the command line opens for a typed command. */
    public static String go(String text) {
        return "/go?q=" + URLEncoder.encode(text + " <GO>", StandardCharsets.UTF_8).replace("+", "%20");
    }

    /** The address with its one {@code {name}} parameter filled in. */
    public static String fill(String template, String id) {
        Matcher p = PARAM.matcher(template);
        return p.replaceFirst(Matcher.quoteReplacement(URLEncoder.encode(id, StandardCharsets.UTF_8).replace("+", "%20")));
    }

    /** The module's lens ids: a list file ({@code lenses: [{id}]}), else the one lens a lens file is ({@code edition: <id>}). */
    private static List<String> lensIds(ModuleCandidate c) {
        List<String> ids = c.lenses();
        Object l = c.manifest().section("lenses");
        if (ids.isEmpty() && l instanceof String file) {
            String one = DmodManifest.str(c.yaml(file, "V6").get("edition"));
            return one == null ? List.of() : List.of(one);
        }
        return ids;
    }

    private static void landing(ModuleCandidate c, List<RouteTable.Route> routes, List<Door> out) {
        DmodManifest m = c.manifest();
        String landing = m.landing();
        if (landing == null) {
            return;
        }
        String id = landing.substring(landing.indexOf(':') + 1);
        if (landing.startsWith("home:") && !shipsHome(c, id)) {
            out.add(missing(m.id(), "landing", landing, m.title(), "module.yaml `landing: " + landing + "`: the package has no Home " + id,
                    "give module.yaml a `home:` section {home: " + id + ", file: homes/" + id + ".home.yaml} and ship that file"));
            return;
        }
        ModuleLanding.address(m, routes).ifPresentOrElse(a -> out.add(open(m.id(), "landing", landing, m.title(), a)),
                () -> out.add(missing(m.id(), "landing", landing, m.title(), "module.yaml `landing: " + landing + "`: its console plugin has no route " + id,
                        "name a route of console/plugin.yaml (" + String.join(", ", routes.stream().map(RouteTable.Route::id).toList()) + ")")));
    }

    private static void home(ModuleCandidate c, List<Door> out) {
        DmodManifest m = c.manifest();
        Map<String, Object> home = DmodManifest.map(m.section("home"));
        String hid = DmodManifest.str(home.get("home"));
        if (hid == null) {
            return;
        }
        if (!HomeIds.isValid(hid)) {
            out.add(missing(m.id(), "home", hid, hid, "module.yaml `home.home: " + hid + "` is not a Home name", "a Home name is " + HomeIds.MESSAGE));
        } else if (!shipsHome(c, hid)) {
            out.add(missing(m.id(), "home", hid, hid, "module.yaml `home.file: " + home.get("file") + "`: the package has no such file",
                    "ship homes/" + hid + ".home.yaml and name it in `home.file`"));
        } else {
            out.add(open(m.id(), "home", hid, hid, ModuleLanding.HOME + hid));
        }
    }

    private static boolean shipsHome(ModuleCandidate c, String id) {
        Map<String, Object> home = DmodManifest.map(c.manifest().section("home"));
        String file = DmodManifest.str(home.get("file"));
        boolean declared = id.equals(DmodManifest.str(home.get("home"))) && file != null && Files.isRegularFile(c.dir().resolve(file).normalize());
        return declared || Files.isRegularFile(c.dir().resolve("homes").resolve(id + ".home.yaml"));
    }

    private static Door entry(String mid, String kind, String id, Map<String, Object> x, Map<String, RouteTable.Route> byId, String file) {
        String where = file + ": the " + (kind.equals("menu") ? "menu entry" : "card") + " '" + id + "'";
        String route = DmodManifest.str(x.get("route"));
        boolean sample = Boolean.TRUE.equals(x.get("sample"));
        if (route != null) {
            RouteTable.Route r = byId.get(route);
            if (r == null) {
                return missing(mid, kind, id, id, where + " names the route " + route + "; the plugin has no such route",
                        "name one of: " + String.join(", ", byId.keySet()));
            }
            String open = DmodManifest.str(x.get("open"));
            if (open != null && !OPEN.contains(open)) {
                return missing(mid, kind, id, id, where + ": `open: " + open + "` is first or latest", "write `open: first` or `open: latest`");
            }
            Map<String, Object> params = DmodManifest.map(x.get("params"));
            List<String> names = new ArrayList<>();
            Matcher p = PARAM.matcher(r.path());
            while (p.find()) {
                names.add(p.group(1));
            }
            List<String> unfilled = names.stream().filter(n -> DmodManifest.str(params.get(n)) == null).toList();
            String record = r.kind() == RouteTable.Kind.SUTRA ? r.target() : null;
            if (open != null) {
                if (names.size() != 1 || !unfilled.equals(names)) {
                    return missing(mid, kind, id, id, where + ": `open: " + open + "` picks the one record of a route with one parameter; route " + route
                            + " has " + names, "drop `open:` or the route's other parameters");
                }
                return new Door(mid, kind, id, id, r.path(), open, record, null, sample, null, null);
            }
            if (!unfilled.isEmpty()) {
                return missing(mid, kind, id, id, where + ": route " + route + " needs " + unfilled + " and the entry gives no value",
                        "write `open: first` or `open: latest` (the server picks the record), or `params:` with `sample: true`");
            }
            StringBuilder addr = new StringBuilder();
            Matcher q = PARAM.matcher(r.path());
            while (q.find()) {
                String v = DmodManifest.str(params.get(q.group(1)));
                q.appendReplacement(addr, Matcher.quoteReplacement(q.group(2) != null ? v : URLEncoder.encode(v, StandardCharsets.UTF_8).replace("+", "%20")));
            }
            q.appendTail(addr);
            return new Door(mid, kind, id, id, addr.toString(), null, record, record == null || names.isEmpty() ? null : DmodManifest.str(params.get(names.get(0))), sample, null, null);
        }
        String href = DmodManifest.str(x.get("href"));
        if (href != null) {
            if (href.startsWith("/") && !href.startsWith("//") || external(href)) {
                return open(mid, kind, id, id, href);                // an https: address is drawn as external (opens outside Drishti, a new tab)
            }
            return missing(mid, kind, id, id, where + ": `href: " + href + "` is neither a console path nor an https: address",
                    "link a console path (starting with /), a route, or an https: address");
        }
        String cmd = DmodManifest.str(x.get("cmd"));
        if (cmd != null) {
            return open(mid, kind, id, id, go(cmd));
        }
        return missing(mid, kind, id, id, where + " names no route, href or cmd", "give it `route: <id>` (or `cmd:`)");
    }

    /**
     * The measures inferred from route words for a module that declares no {@code playground:} at all (a page route whose word is
     * {@code <MEASURE>PLAY}): the fallback of one release, so released modules keep {@code PLAY <MEASURE>}; the server warns at start
     * ({@code <id>: declare playground:, the inference from route names ends next release}). Empty when any route declares {@code playground:}.
     */
    public static List<String> inferredPlaygrounds(List<?> routes) {
        List<String> out = new ArrayList<>();
        for (Object o : routes) {
            if (DmodManifest.map(o).containsKey("playground")) {
                return List.of();
            }
        }
        for (Object o : routes) {
            Map<String, Object> r = DmodManifest.map(o);
            String fn = String.valueOf(r.get("function") == null ? "" : r.get("function")).toUpperCase(Locale.ROOT);
            if (r.get("page") != null && fn.endsWith(PLAY) && MEASURE.matcher(fn.substring(0, fn.length() - PLAY.length())).matches()
                    && !out.contains(fn.substring(0, fn.length() - PLAY.length()))) {
                out.add(fn.substring(0, fn.length() - PLAY.length()));
            }
        }
        return out;
    }

    /** {@link #inferredPlaygrounds(List)} of one module package (none when its console plugin does not read). */
    public static List<String> inferredPlaygrounds(ModuleCandidate c) {
        String pluginFile = DmodManifest.str(c.manifest().console() == null ? null : c.manifest().console().get("plugin"));
        try {
            return pluginFile == null ? List.of() : inferredPlaygrounds(list(c.yaml(pluginFile, "V1").get("routes")));
        } catch (ModuleRefusedException e) {
            return List.of();
        }
    }

    private static void playgrounds(String mid, List<?> routes, String file, List<Door> out) {
        Set<String> seen = new LinkedHashSet<>();
        List<String> inferred = inferredPlaygrounds(routes);
        for (Object o : routes) {
            Map<String, Object> r = DmodManifest.map(o);
            Object raw = r.get("playground");
            List<String> given = new ArrayList<>();
            if (raw instanceof String s) {
                given.add(s);
            } else if (raw instanceof List<?> l) {
                l.forEach(v -> given.add(String.valueOf(v)));
            } else if (!inferred.isEmpty()) {
                String fn = String.valueOf(r.get("function") == null ? "" : r.get("function")).toUpperCase(Locale.ROOT);
                if (r.get("page") != null && fn.endsWith(PLAY) && inferred.contains(fn.substring(0, fn.length() - PLAY.length()))) {
                    given.add(fn.substring(0, fn.length() - PLAY.length()));    // the fallback of one release (inferredPlaygrounds)
                }
            }
            for (String g : given) {
                String measure = g.strip().toUpperCase(Locale.ROOT);
                if (!MEASURE.matcher(measure).matches()) {
                    out.add(missing(mid, "playground", g, g, file + ": route " + r.get("id") + ": `playground: " + g + "` is not a measure",
                            "a measure is upper-case letters and digits, 2 to 16 (VAR, SACVA)"));
                } else if (!seen.add(measure)) {
                    out.add(missing(mid, "playground", measure, PLAY + " " + measure, file + ": two routes are the playground of " + measure,
                            "name each measure on one route only"));
                } else {
                    out.add(open(mid, "playground", measure, PLAY + " " + measure, go(PLAY + " " + measure)));
                }
            }
        }
    }

    private static Door open(String module, String kind, String id, String title, String address) {
        return new Door(module, kind, id, title, address, null, null, null, false, null, null);
    }

    private static Door missing(String module, String kind, String id, String title, String problem, String fix) {
        return new Door(module, kind, id, title, null, null, null, null, false, problem, fix);
    }

    private static List<?> list(Object o) {
        return o instanceof List<?> l ? l : List.of();
    }
}
