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
import com.ash.drishtiplatform.api.kernel.api.home.HomeDefinition;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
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
        ArrayNode areas = json.createArrayNode();
        for (JsonNode row : rows) {
            String fixed = fixRow(row.asText(), droppedAreas, alive);
            if (!fixed.isEmpty()) {
                areas.add(fixed);
            }
        }
        return areas;
    }

    private static int rank(List<String> want, String id) {
        int i = want.indexOf(id);
        return i < 0 ? Integer.MAX_VALUE : i;
    }

    /** One row of the layout picture without the areas of dropped panels: each such cell takes its neighbour's name; a row left with none is empty. */
    static String fixRow(String row, List<String> droppedAreas, List<String> aliveAreas) {
        String[] cells = row.trim().split("\\s+");
        List<String> out = new ArrayList<>();
        for (String c : cells) {
            if (!droppedAreas.contains(c) || aliveAreas.contains(c)) {
                out.add(c);
            }
        }
        if (out.isEmpty()) {
            return "";
        }
        // keep the row's width: a gap takes the name of the nearest cell that remains (the one before it, else the one after)
        List<String> filled = new ArrayList<>();
        String last = null;
        for (String c : cells) {
            boolean gone = droppedAreas.contains(c) && !aliveAreas.contains(c);
            if (gone) {
                filled.add(last == null ? "" : last);
            } else {
                filled.add(c);
                last = c;
            }
        }
        String first = out.get(0);
        return String.join(" ", filled.stream().map(x -> x.isEmpty() ? first : x).toList());
    }

    private static ObjectNode action(ObjectMapper json, String id, String label, String action, String panel) {
        ObjectNode a = json.createObjectNode().put("id", id).put("label", label);
        ObjectNode effect = a.putArray("effects").addObject().put("do", "host").put("action", action);
        effect.putObject("with").put("panel", panel);
        return a;
    }
}
