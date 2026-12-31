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

import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.framework.engine.ViewPipeline;
import com.ash.drishtiplatform.api.kernel.home.HomeDefinition;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.yaml.snakeyaml.Yaml;

/**
 * The one Home page's document (docs/architecture/ROLE_HOME_SUTRAS.md): the Home's Sutra, bound over the home tables the server serves
 * <em>for the person</em> (their row rules and masks, their packs), as a ViewModel, with the person's own state applied (hidden and snoozed
 * panels left out, pinned and moved panels first, the buttons that change that). Every panel is a library fragment of the Home's Sutra;
 * nothing is drawn or computed here. The Sutra's {@code data:} entries name the tables ({@code kpis: {table: home_kpis}}); the document handed
 * to the binder is {@code {kpis: [rows...]}}, which is what {@code $.kpis} reads.
 */
public final class HomeComposer {

    /** The panels that carry a "Snooze" button: what needs the person's attention. */
    static final Set<String> SNOOZABLE = Set.of("exc", "needs", "loads");

    private final HomeTables tables;
    private final HomeCatalogue catalogue;
    private final SutraRegistry sutras;
    private final ViewPipeline pipeline;
    private final Entitlements entitlements;
    private final com.ash.drishtiplatform.framework.common.JsonCodec codec;
    private final ObjectMapper json;

    public HomeComposer(HomeTables tables, HomeCatalogue catalogue, SutraRegistry sutras, ViewPipeline pipeline, Entitlements entitlements,
            com.ash.drishtiplatform.framework.common.JsonCodec codec, ObjectMapper json) {
        this.tables = tables;
        this.catalogue = catalogue;
        this.sutras = sutras;
        this.pipeline = pipeline;
        this.entitlements = entitlements;
        this.codec = codec;
        this.json = json;
    }

    /** The Home as the person sees it: the ViewModel, with the panels they hid listed apart. Every read is as the person. */
    public Composed compose(Principal p, HomeDefinition d, HomeState state, Instant now, java.util.function.Predicate<String> mnemonicActive) {
        ObjectNode doc = json.createObjectNode();
        Instant window = state.digestSince(now);
        String text;
        HomeTemplate.Built made = null;
        if (d.templated()) {                                     // the generic template: every table its panels may read, then the Sutra of what is there
            java.util.Set<String> wanted = new java.util.LinkedHashSet<>();
            catalogue.panels().values().forEach(x -> wanted.addAll(x.tables()));
            java.util.Set<String> present = new java.util.HashSet<>();
            for (String t : wanted) {
                if (!inLayouts(d, t)) {
                    continue;
                }
                Optional<List<Map<String, Object>>> rows = tables.rows(t, p, d, "home_digest".equals(t) ? window : null);
                if (rows.isPresent()) {
                    present.add(t);
                    doc.set(t, json.valueToTree(rows.get()));
                }
            }
            made = HomeTemplate.build(d, state.layoutOf(d.name()), catalogue.panels(), present::contains, mnemonicActive);
            text = stripData(made.sutraText());
        } else {
            for (Map.Entry<String, String> e : aliases(d.sutraText()).entrySet()) {
                List<Map<String, Object>> rows = tables.rows(e.getValue(), p, d, "home_digest".equals(e.getValue()) ? window : null).orElse(List.of());
                doc.set(e.getKey(), json.valueToTree(rows));
            }
            text = compilable(catalogue.sutraFor(d), mnemonicActive);
        }
        var sutra = sutras.check(text);
        var entity = new com.ash.drishtiplatform.api.EntityDocument(EntityRef.of("home", d.name()), codec.read(doc.toString()),
                new com.ash.drishtiplatform.api.Provenance("home tables of " + d.name(), 0, now, false));
        var built = entitlements.restrict(p, pipeline.preview(Optional.of(sutra), entity, entitlements.viewer(p)));
        ObjectNode view = (ObjectNode) json.valueToTree(built);
        if (made != null) {
            hint(view, made.hints(), json);
            opens(view, made.hints(), doc, json);
        }
        List<Map<String, String>> hidden = applyState(view, state, now, d.arrange(), json);
        return new Composed(view, hidden);
    }

    private static final java.util.regex.Pattern ROW_PATH = java.util.regex.Pattern.compile("^\\$\\.([a-z0-9_]+)\\[(\\d+)]$");
    private static final java.util.regex.Pattern FIELD = java.util.regex.Pattern.compile("\\{([A-Z0-9_]+)}");

    /**
     * The command each row opens (a panel's {@code place.open}, such as {@code VAR DESK {DESK}}): the fields filled from the row's own home-table
     * row (its {@code path}), set as the row's click effect, the host's {@code open}. The ViewModel's rows carry the effect; the console runs it.
     * A row whose fields are blank opens nothing. The template is the server's: it is not handed to the painter.
     */
    static void opens(ObjectNode view, Map<String, Object> hints, ObjectNode doc, ObjectMapper json) {
        Map<String, String> open = new java.util.HashMap<>();
        if (hints.get("place") instanceof Map<?, ?> place) {
            place.forEach((id, v) -> {
                if (v instanceof Map<?, ?> m && m.get("open") instanceof String t) {
                    open.put(String.valueOf(id), t);
                }
            });
        }
        if (view.path("layout").path("place") instanceof ObjectNode at) {
            at.fields().forEachRemaining(e -> { if (e.getValue() instanceof ObjectNode o) { o.remove("open"); } });
        }
        for (JsonNode p : view.path("panels")) {
            String t = open.get(p.path("id").asText());
            if (t == null || !p.path("data").path("rows").isArray()) {
                continue;
            }
            for (JsonNode r : p.path("data").path("rows")) {
                java.util.regex.Matcher m = ROW_PATH.matcher(r.path("path").asText(""));
                if (!m.matches() || !(r instanceof ObjectNode row)) {
                    continue;
                }
                JsonNode raw = doc.path(m.group(1)).path(Integer.parseInt(m.group(2)));
                StringBuilder cmd = new StringBuilder();
                java.util.regex.Matcher f = FIELD.matcher(t);
                boolean blank = false;
                while (f.find()) {
                    String v = raw.path(f.group(1)).asText("");
                    blank |= v.isBlank() || raw.path(f.group(1)).isNull();
                    f.appendReplacement(cmd, java.util.regex.Matcher.quoteReplacement(v));
                }
                f.appendTail(cmd);
                if (blank || cmd.toString().isBlank()) {
                    continue;
                }
                ObjectNode effect = json.createObjectNode().put("do", "host").put("action", "open");
                effect.putObject("with").put("command", cmd.toString().trim());
                row.putObject("on").putArray("row-click").add(effect);
            }
        }
    }

    /** Whether a table is read by any panel a layout of the Home may show (the skeleton's panels always). */
    private boolean inLayouts(HomeDefinition d, String table) {
        java.util.Set<String> names = new java.util.HashSet<>(List.of(HomeTemplate.STATUS, HomeTemplate.KPIS, HomeTemplate.LAUNCH));
        for (Map<String, Object> l : d.layouts().values()) {
            if (l.get("panels") instanceof Map<?, ?> byArea) {
                byArea.values().forEach(ns -> (ns instanceof List<?> x ? x : List.of(ns)).forEach(n -> names.add(String.valueOf(n))));
            }
        }
        return names.stream().map(n -> catalogue.panels().get(n)).anyMatch(x -> x != null && x.tables().contains(table));
    }

    /**
     * The template's painter hints laid over the compiled layout (the ViewModel's layout is an open object): {@code density}, {@code large}, the
     * variants, and each panel's {@code place} keys (present, draw, rows) beside the place the compiler wrote.
     */
    static void hint(ObjectNode view, Map<String, Object> hints, ObjectMapper json) {
        ObjectNode lay = view.path("layout") instanceof ObjectNode l ? l : view.putObject("layout");
        hints.forEach((k, v) -> {
            if (!"place".equals(k)) {
                lay.set(k, json.valueToTree(v));
            }
        });
        if (hints.get("place") instanceof Map<?, ?> place && !place.isEmpty()) {
            ObjectNode at = lay.path("place") instanceof ObjectNode o ? o : lay.putObject("place");
            place.forEach((id, v) -> {
                ObjectNode one = at.path(String.valueOf(id)) instanceof ObjectNode o ? o : at.putObject(String.valueOf(id));
                ((Map<?, ?>) v).forEach((k, x) -> one.set(String.valueOf(k), json.valueToTree(x)));
            });
        }
    }

    /** The ViewModel and the panels the person has hidden (so the page can bring them back). */
    public record Composed(ObjectNode view, List<Map<String, String>> hidden) {
        public List<String> panelIds() {
            List<String> out = new ArrayList<>();
            view.path("panels").forEach(x -> out.add(x.path("id").asText()));
            return out;
        }
    }

    // ---- the Sutra's tables ----------------------------------------------------------------------------------------------------------

    /** The {@code data:} entries of a Sutra: alias to the home table it reads (an entry that names no table is not one). */
    @SuppressWarnings("unchecked")
    public static Map<String, String> aliases(String sutraText) {
        Map<String, String> out = new LinkedHashMap<>();
        Object root = new Yaml().load(sutraText);
        if (root instanceof Map<?, ?> m && m.get("data") instanceof Map<?, ?> data) {
            ((Map<String, Object>) data).forEach((alias, spec) -> {
                if (spec instanceof Map<?, ?> s && s.get("table") != null) {
                    out.put(alias, String.valueOf(s.get("table")));
                }
            });
        }
        return out;
    }

    /** The Sutra without its top-level {@code data:} block: the tables are read here, so the binder takes the document as it is. */
    public static String stripData(String sutraText) {
        StringBuilder out = new StringBuilder();
        boolean in = false;
        for (String line : sutraText.split("\n", -1)) {
            if (line.startsWith("data:")) {
                in = true;
                continue;
            }
            if (in && (line.isBlank() || line.startsWith(" ") || line.startsWith("\t") || line.startsWith("#"))) {
                continue;
            }
            in = false;
            out.append(line).append('\n');
        }
        return out.toString();
    }

    private static final java.util.regex.Pattern REQUIRES = java.util.regex.Pattern.compile("^\\s+requires:\\s*mnemonic\\.([A-Za-z0-9_-]+)\\s*(#.*)?$");

    /**
     * The text the registry compiles for a Home: {@link #stripData} of it, with each panel's {@code requires: mnemonic.X} answered here
     * (ROLE_HOME_SUTRAS.md 2): a panel whose mnemonic is not active is left out, and the line is taken off the others, since a use of
     * Rachana 1.1.2 carries no {@code requires}. A panel is an item of the top-level {@code panels:} list.
     */
    public static String compilable(String sutraText, java.util.function.Predicate<String> mnemonicActive) {
        String[] lines = stripData(sutraText).split("\n", -1);
        StringBuilder out = new StringBuilder();
        boolean inPanels = false;
        List<String> item = null;
        for (String line : lines) {
            boolean top = !line.isEmpty() && !line.startsWith(" ") && !line.startsWith("#");
            if (inPanels && (top || line.startsWith("  - "))) {
                flushPanel(item, mnemonicActive, out);
                item = null;
            }
            if (top) {
                inPanels = line.startsWith("panels:");
                out.append(line).append('\n');
            } else if (inPanels && line.startsWith("  - ")) {
                item = new ArrayList<>();
                item.add(line);
            } else if (item != null) {
                item.add(line);
            } else {
                out.append(line).append('\n');
            }
        }
        flushPanel(item, mnemonicActive, out);
        String s = out.toString();
        return s.endsWith("\n\n") ? s.substring(0, s.length() - 1) : s;
    }

    private static void flushPanel(List<String> item, java.util.function.Predicate<String> mnemonicActive, StringBuilder out) {
        if (item == null) {
            return;
        }
        for (String l : item) {
            java.util.regex.Matcher m = REQUIRES.matcher(l);
            if (m.matches() && !mnemonicActive.test(m.group(1))) {
                return;
            }
        }
        for (String l : item) {
            if (!REQUIRES.matcher(l).matches()) {
                out.append(l).append('\n');
            }
        }
    }

    // ---- the person's state ------------------------------------------------------------------------------------------------------------

    /**
     * Applies the person's state to a Home's ViewModel in place: a hidden or sleeping panel is removed (from the panels, the phone order, the
     * places and the layout picture), pinned panels then the person's own order come first, and each panel gets its buttons (Pin, Up, Down, Hide,
     * and Snooze for what needs attention). Returns the hidden panels (id, title). With {@code arrange} false (a locked Home) the order is the Sutra's.
     */
    public static List<Map<String, String>> applyState(ObjectNode view, HomeState st, Instant now, boolean arrange, ObjectMapper json) {
        ArrayNode panels = (ArrayNode) view.path("panels");
        List<JsonNode> kept = new ArrayList<>();
        List<Map<String, String>> hidden = new ArrayList<>();
        List<String> dropped = new ArrayList<>();
        List<String> droppedAreas = new ArrayList<>();
        for (JsonNode p : panels) {
            String id = p.path("id").asText();
            if (arrange && st.hidden().contains(id)) {
                hidden.add(Map.of("id", id, "title", p.path("title").asText(id)));
            }
            if (arrange && st.hidden().contains(id) || st.asleep(id, now)) {
                dropped.add(id);
                droppedAreas.add(p.path("area").asText(id));
            } else {
                kept.add(p);
            }
        }
        if (arrange) {
            List<String> want = new ArrayList<>(st.pins());
            st.order().stream().filter(x -> !want.contains(x)).forEach(want::add);
            kept.sort((a, b) -> Integer.compare(rank(want, a.path("id").asText()), rank(want, b.path("id").asText())));   // stable: the Sutra's order for the rest
        }
        ArrayNode out = json.createArrayNode();
        for (int i = 0; i < kept.size(); i++) {
            ObjectNode p = (ObjectNode) kept.get(i);
            String id = p.path("id").asText();
            ArrayNode actions = p.path("actions").isArray() ? (ArrayNode) p.get("actions") : p.putArray("actions");
            if (arrange) {
                actions.add(action(json, id + "-pin", st.pins().contains(id) ? "Unpin" : "Pin", st.pins().contains(id) ? "unpin" : "pin", id));
                if (i > 0) {
                    actions.add(action(json, id + "-up", "Up", "up", id));
                }
                if (i < kept.size() - 1) {
                    actions.add(action(json, id + "-down", "Down", "down", id));
                }
                actions.add(action(json, id + "-hide", "Hide", "hide", id));
            }
            if (SNOOZABLE.contains(id)) {
                ObjectNode a = action(json, id + "-snooze", "Snooze for " + HomeState.SNOOZE_HOURS + " hours", "snooze", id);
                ((ObjectNode) a.path("effects").get(0).path("with")).putArray("keys").add(id);
                actions.add(a);
            }
            out.add(p);
        }
        view.set("panels", out);
        JsonNode layout = view.path("layout");
        if (layout instanceof ObjectNode lay) {
            List<String> ids = new ArrayList<>();
            kept.forEach(p -> ids.add(p.path("id").asText()));
            if (lay.path("phone").isArray()) {
                ArrayNode phone = json.createArrayNode();
                ids.forEach(phone::add);
                lay.set("phone", phone);
            }
            if (lay.path("place") instanceof ObjectNode place) {
                dropped.forEach(place::remove);
            }
            List<String> alive = new ArrayList<>();
            kept.forEach(p -> alive.add(p.path("area").asText(p.path("id").asText())));
            if (lay.path("areas").isArray()) {
                lay.set("areas", fixRows(lay.path("areas"), droppedAreas, alive, json));
            }
            if (lay.path("large") instanceof ObjectNode large && large.path("areas").isArray()) {     // the wide picture of a templated Home
                large.set("areas", fixRows(large.path("areas"), droppedAreas, alive, json));
            }
        }
        return hidden;
    }

    private static ArrayNode fixRows(JsonNode rows, List<String> droppedAreas, List<String> alive, ObjectMapper json) {
        List<String> picture = new ArrayList<>();
        rows.forEach(r -> picture.add(r.asText()));
        ArrayNode areas = json.createArrayNode();
        reflow(picture, droppedAreas, alive).forEach(areas::add);
        return areas;
    }

    private static int rank(List<String> want, String id) {
        int i = want.indexOf(id);
        return i < 0 ? Integer.MAX_VALUE : i;
    }

    /**
     * The layout picture without the areas of dropped panels, every area left still a rectangle: an emptied area is taken by a neighbour whose
     * edge it matches whole (the one before it in the row, else after, else above, else below), so the neighbour grows to a larger rectangle;
     * with no such neighbour its cells stay empty ({@code .}). An area that fills whole rows takes its rows with it: a row left with nothing but
     * empty cells is left out.
     */
    static List<String> reflow(List<String> picture, List<String> droppedAreas, List<String> aliveAreas) {
        List<String[]> grid = new ArrayList<>();
        picture.forEach(r -> grid.add(r.trim().split("\\s+")));
        java.util.LinkedHashSet<String> gone = new java.util.LinkedHashSet<>();
        grid.forEach(r -> { for (String c : r) { if (droppedAreas.contains(c) && !aliveAreas.contains(c)) { gone.add(c); } } });
        // an emptied area with no neighbour yet waits: once another emptied area beside it is taken, the one that took it may match
        boolean taken = true;
        while (taken) {
            taken = false;
            for (var it = gone.iterator(); it.hasNext();) {
                if (take(grid, it.next(), gone)) {
                    it.remove();
                    taken = true;
                }
            }
        }
        gone.forEach(a -> fill(grid, box(grid, a), "."));
        List<String> out = new ArrayList<>();
        for (String[] r : grid) {
            if (java.util.Arrays.stream(r).anyMatch(c -> !".".equals(c))) {
                out.add(String.join(" ", r));
            }
        }
        return out;
    }

    /** One emptied area given to a neighbour (its whole rows left out, else a matching edge, else row by row); false when none can take it yet. */
    private static boolean take(List<String[]> grid, String a, java.util.Set<String> gone) {
        int[] box = box(grid, a);
        boolean wholeRows = box[1] == 0 && java.util.stream.IntStream.rangeClosed(box[0], box[2]).allMatch(r -> box[3] == grid.get(r).length - 1);
        if (wholeRows) {                                                     // whole rows of its own: the rows go
            fill(grid, box, ".");
            return true;
        }
        for (int[] side : new int[][] {{0, -1}, {0, 1}, {-1, 0}, {1, 0}}) {
            int r = side[0] < 0 ? box[0] - 1 : side[0] > 0 ? box[2] + 1 : box[0];
            int c = side[1] < 0 ? box[1] - 1 : side[1] > 0 ? box[3] + 1 : box[1];
            if (r < 0 || r >= grid.size() || c < 0 || c >= grid.get(r).length) {
                continue;
            }
            String n = grid.get(r)[c];
            if (".".equals(n) || gone.contains(n)) {                         // an emptied area still to go takes nothing
                continue;
            }
            int[] nb = box(grid, n);
            if (side[1] != 0 ? nb[0] == box[0] && nb[2] == box[2] : nb[1] == box[1] && nb[3] == box[3]) {
                fill(grid, box, n);
                return true;
            }
        }
        return byRows(grid, box, gone);
    }

    private static void fill(List<String[]> grid, int[] box, String name) {
        for (int r = box[0]; r <= box[2]; r++) {
            for (int c = box[1]; c <= box[3]; c++) {
                grid.get(r)[c] = name;
            }
        }
    }

    /** Each row of an emptied area taken by its neighbour in that row (before, else after), kept only when every area is still a rectangle. */
    private static boolean byRows(List<String[]> grid, int[] box, java.util.Set<String> gone) {
        List<String[]> trial = new ArrayList<>();
        grid.forEach(r -> trial.add(r.clone()));
        for (int r = box[0]; r <= box[2]; r++) {
            String[] row = trial.get(r);
            String before = box[1] > 0 ? row[box[1] - 1] : null, after = box[3] + 1 < row.length ? row[box[3] + 1] : null;
            String n = before != null && !".".equals(before) && !gone.contains(before) ? before
                    : after != null && !".".equals(after) && !gone.contains(after) ? after : null;
            if (n == null) {
                return false;
            }
            for (int c = box[1]; c <= box[3]; c++) {
                row[c] = n;
            }
        }
        java.util.Set<String> names = new java.util.HashSet<>();
        trial.forEach(r -> names.addAll(List.of(r)));
        for (String n : names) {
            int[] b = box(trial, n);
            for (int r = b[0]; r <= b[2] && !".".equals(n); r++) {
                for (int c = b[1]; c <= b[3]; c++) {
                    if (!trial.get(r)[c].equals(n)) {
                        return false;
                    }
                }
            }
        }
        for (int r = 0; r < grid.size(); r++) {
            grid.set(r, trial.get(r));
        }
        return true;
    }

    /** An area's bounding box in the picture: top row, left column, bottom row, right column; null when it is not there. */
    private static int[] box(List<String[]> grid, String area) {
        int[] b = null;
        for (int r = 0; r < grid.size(); r++) {
            for (int c = 0; c < grid.get(r).length; c++) {
                if (grid.get(r)[c].equals(area)) {
                    b = b == null ? new int[] {r, c, r, c} : new int[] {Math.min(b[0], r), Math.min(b[1], c), Math.max(b[2], r), Math.max(b[3], c)};
                }
            }
        }
        return b;
    }

    private static ObjectNode action(ObjectMapper json, String id, String label, String action, String panel) {
        ObjectNode a = json.createObjectNode().put("id", id).put("label", label);
        ObjectNode effect = a.putArray("effects").addObject().put("do", "host").put("action", action);
        effect.putObject("with").put("panel", panel);
        return a;
    }
}
