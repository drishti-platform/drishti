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
package com.ash.drishti.server.genui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.ash.drishti.kernel.api.security.Principal;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * GenUI endpoint set, part 1 (the fragment catalogue): the answers have the key sets Rachana lane GR1 recorded
 * ({@code genui/drishti_shapes.json}, copied from the kit's fixtures), a user without a module or pack sees none of its fragments,
 * an unseen fragment is an unknown one ({@code 404}, never {@code 403}, the same body), and nothing one user sees reaches another.
 * The route switch is {@link GenUiSwitchOffTest} and {@link GenUiSwitchOnTest}.
 */
class GenUiApiShapeTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static JsonNode shapes;

    /** The fake world: module {@code banking} owns pack {@code risk}; pack {@code solo} has no module; users differ in what they have. */
    private static final GenUiVisibility.Access ACCESS = new GenUiVisibility.Access() {
        @Override
        public boolean moduleOn(String module) {
            return !module.equals("off-module");
        }

        @Override
        public String moduleOfPack(String pack) {
            return pack.equals("risk") ? "banking" : null;
        }

        @Override
        public boolean packVisible(Principal who, String pack) {
            return switch (who.user()) {
                case "banker" -> true;
                case "soloist" -> pack.equals("solo");
                default -> false;                       // "nobody": no pack at all
            };
        }
    };

    private static GenUiSource source() {
        GenUiSource live = GenUiSource.live(p -> null);
        List<GenUiSource.Raw> extra = List.of(
                raw("risk", "var-strip", "module", "risk", "banking", "VaR strip: the day's value at risk by desk."),
                raw("risk", "stress-grid", "module", "risk", "banking", "Stress grid: shocks against books."),
                raw("gone", "ghost-card", "module", "gone", "off-module", "Ghost card: a module that is off."),
                raw("solo", "lone-list", "pack", "solo", null, "Lone list: a pack without a module."));
        return new GenUiSource() {
            @Override
            public List<Raw> fragments() {
                List<Raw> all = new ArrayList<>(live.fragments());
                all.addAll(extra);
                return all;
            }

            @Override
            public String fingerprint() {
                return live.fingerprint() + "+" + extra.size();
            }
        };
    }

    private static GenUiSource.Raw raw(String library, String name, String origin, String pack, String module, String summary) {
        return new GenUiSource.Raw(library, name, 1, origin, pack, module, "", library + "/" + name + "@1",
                Map.of("summary", summary, "category", "risk"), "fragment: " + name + "\nversion: 1\nparams:\n  rows: { type: table, required: true, columns: { name: { type: text } } }\n");
    }

    private final GenUiCatalogue catalogue = new GenUiCatalogue(source());
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new GenUiController(catalogue, new GenUiVisibility(ACCESS))).build();

    @BeforeAll
    static void fixture() throws Exception {
        try (InputStream in = GenUiApiShapeTest.class.getResourceAsStream("/genui/drishti_shapes.json")) {
            shapes = JSON.readTree(in);
        }
    }

    private JsonNode search(String user, String body) throws Exception {
        var r = mvc.perform(post("/api/v1/genui/fragments/search").requestAttr(Principal.ATTRIBUTE, new Principal(user, List.of("trader")))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().getResponse();
        assertThat(r.getStatus()).as(body).isEqualTo(200);
        return JSON.readTree(r.getContentAsString());
    }

    private org.springframework.mock.web.MockHttpServletResponse fragment(String user, String path) throws Exception {
        return mvc.perform(get("/api/v1/genui/fragments/" + path).requestAttr(Principal.ATTRIBUTE, new Principal(user, List.of("trader"))))
                .andReturn().getResponse();
    }

    private static Set<String> keys(JsonNode n) {
        Set<String> out = new TreeSet<>();
        n.fieldNames().forEachRemaining(out::add);
        return out;
    }

    private static final String LIMIT_TABLES = "{\"limit_use\":{\"columns\":[{\"name\":\"LIMIT_NAME\",\"type\":\"text\"},"
            + "{\"name\":\"LIMIT_USD\",\"type\":\"number\"},{\"name\":\"USED_USD\",\"type\":\"number\"}]}}";

    @Test
    void searchKeySetsMatchTheRecordedShapes() throws Exception {
        JsonNode out = search("banker", "{\"query\":\"limits\",\"tables\":" + LIMIT_TABLES + "}");
        JsonNode recorded = shapes.get("search");
        assertThat(keys(out)).containsAll(keys(recorded));
        JsonNode hit = null;
        for (JsonNode r : out.get("results")) {
            if (r.get("id").asText().equals("finance/limit-table@1")) {
                hit = r;
            }
        }
        assertThat(hit).as("finance/limit-table@1 is found by words and shape").isNotNull();
        JsonNode rec = recorded.get("results").get(0);
        assertThat(keys(hit)).containsAll(keys(rec));
        assertThat(keys(hit.get("fit"))).containsAll(keys(rec.get("fit")));
        assertThat(keys(hit.get("fit").get("tables").get("rows"))).containsAll(keys(rec.get("fit").get("tables").get("rows")));
        assertThat(keys(hit.get("shape"))).containsAll(keys(rec.get("shape")));
        assertThat(keys(hit.get("shape").get("tables").get("rows"))).containsAll(keys(rec.get("shape").get("tables").get("rows")));
        assertThat(hit.get("origin").asText()).isEqualTo("library");
        assertThat(hit.get("fit").get("coverage").asDouble()).isEqualTo(1.0);
        assertThat(hit.get("fit").get("tables").get("rows").get("table").asText()).isEqualTo("limit_use");
        // the ready use: maps the caller's columns, exactly as the recorded one
        assertThat(hit.get("use").get("with").get("rows").get("from")).isEqualTo(rec.get("use").get("with").get("rows").get("from"));
        assertThat(hit.get("use").get("with").get("rows").get("columns").get("name").asText()).isEqualTo("LIMIT_NAME");
        assertThat(hit.get("use").get("with").get("rows").get("columns").get("limit").asText()).isEqualTo("LIMIT_USD");
        assertThat(hit.get("use").get("with").get("rows").get("columns").get("used").asText()).isEqualTo("USED_USD");
        assertThat(hit.get("use").get("use").asText()).isEqualTo("finance/limit-table@1");
    }

    @Test
    void aFragmentAnswersWithTheRecordedKeySets() throws Exception {
        var r = fragment("banker", "finance/limit-table");
        assertThat(r.getStatus()).isEqualTo(200);
        JsonNode out = JSON.readTree(r.getContentAsString());
        Set<String> recorded = keys(shapes.get("fragment"));
        recorded.remove("example_sutra");              // the kit's example file is not part of what Drishti reads (documented, optional)
        assertThat(keys(out)).containsAll(recorded);
        assertThat(out.get("found").asBoolean()).isTrue();
        assertThat(out.get("id").asText()).isEqualTo("finance/limit-table@1");
        assertThat(out.get("libraries_line").asText()).isEqualTo("finance@1");
        assertThat(out.get("params").has("rows")).isTrue();
        assertThat(out.get("source").asText()).startsWith("# Copyright").contains("fragment: limit-table");
    }

    @Test
    void errorsAreTheRecordedShape() throws Exception {
        var r = fragment("banker", "finance/no-such-thing");
        assertThat(r.getStatus()).isEqualTo(404);
        JsonNode body = JSON.readTree(r.getContentAsString());
        assertThat(keys(body)).containsExactly("error");
        assertThat(keys(body.get("error"))).containsExactlyElementsOf(keys(shapes.get("errors").get("unknown_board").get("error")));
        assertThat(body.get("error").get("code").asText()).isEqualTo("DRS-404");
        var bad = mvc.perform(post("/api/v1/genui/fragments/search").requestAttr(Principal.ATTRIBUTE, new Principal("banker", List.of()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"tables\":{\"t\":{\"nope\":1}}}")).andReturn().getResponse();
        assertThat(bad.getStatus()).isEqualTo(400);
        assertThat(JSON.readTree(bad.getContentAsString()).get("error").get("code").asText()).isEqualTo("DRS-400");
        var long_ = mvc.perform(post("/api/v1/genui/fragments/search").requestAttr(Principal.ATTRIBUTE, new Principal("banker", List.of()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"query\":\"" + "x".repeat(401) + "\"}")).andReturn().getResponse();
        assertThat(long_.getStatus()).isEqualTo(400);
    }

    private static Set<String> ids(JsonNode out) {
        Set<String> ids = new TreeSet<>();
        out.get("results").forEach(r -> ids.add(r.get("id").asText()));
        return ids;
    }

    @Test
    void aUserWithoutTheModuleOrPackSeesNoneOfItsFragments() throws Exception {
        String all = "{\"query\":\"strip stress ghost lone limits\",\"limit\":25}";
        assertThat(ids(search("banker", all))).contains("risk/var-strip@1", "risk/stress-grid@1", "solo/lone-list@1", "finance/limit-table@1")
                .doesNotContain("gone/ghost-card@1");                        // a module that is off is off for everybody
        assertThat(ids(search("soloist", all))).contains("solo/lone-list@1", "finance/limit-table@1")
                .doesNotContain("risk/var-strip@1", "risk/stress-grid@1", "gone/ghost-card@1");
        assertThat(ids(search("nobody", all))).contains("finance/limit-table@1")
                .doesNotContain("risk/var-strip@1", "solo/lone-list@1", "gone/ghost-card@1");
        assertThat(search("nobody", "{\"category\":\"risk\",\"limit\":25}").get("results").size())
                .as("a category only a hidden pack has is empty, and is not named").isEqualTo(0);
        assertThat(search("nobody", "{\"limit\":25}").get("categories").toString()).doesNotContain("\"risk\"");
        assertThat(search("banker", "{\"limit\":25}").get("categories").toString()).contains("\"risk\"");
        assertThat(search("nobody", "{\"library\":\"risk\"}").get("count").asInt()).isZero();
    }

    @Test
    void unseenIsUnknownNeverForbidden() throws Exception {
        var unknown = fragment("banker", "risk/never-written");
        assertThat(unknown.getStatus()).isEqualTo(404);
        for (String path : List.of("risk/var-strip", "gone/ghost-card", "solo/lone-list")) {
            var unseen = fragment("nobody", path);
            assertThat(unseen.getStatus()).as(path).isEqualTo(404);
            assertThat(unseen.getContentAsString()).as("the same words as an unknown fragment").isEqualTo(unknown.getContentAsString());
        }
        assertThat(fragment("banker", "risk/var-strip").getStatus()).isEqualTo(200);
        assertThat(fragment("soloist", "solo/lone-list").getStatus()).isEqualTo(200);
        assertThat(fragment("soloist", "risk/var-strip").getStatus()).isEqualTo(404);
        assertThat(fragment("banker", "gone/ghost-card").getStatus()).as("module off").isEqualTo(404);
    }

    @Test
    void twoUsersAtOnceNeverSeeEachOthersFragments() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<String>> jobs = new ArrayList<>();
            for (int i = 0; i < 160; i++) {
                String user = i % 2 == 0 ? "banker" : "soloist";
                jobs.add(() -> user + ":" + ids(search(user, "{\"query\":\"strip stress lone limits\",\"limit\":25}")).contains("risk/var-strip@1")
                        + ":" + fragment(user, "risk/var-strip").getStatus());
            }
            for (Future<String> f : pool.invokeAll(jobs)) {
                String r = f.get();
                assertThat(r).isIn("banker:true:200", "soloist:false:404");
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void theCatalogueRebuildsWhenTheSourceChangesAndKeepsNoUserState() {
        int[] version = {0};
        GenUiSource s = new GenUiSource() {
            @Override
            public List<Raw> fragments() {
                return List.of(raw("risk", "n" + version[0], "pack", "risk", null, "Fragment number " + version[0]));
            }

            @Override
            public String fingerprint() {
                return "v" + version[0];
            }
        };
        GenUiCatalogue c = new GenUiCatalogue(s);
        assertThat(c.search(GenUiCatalogue.Query.of(Map.of("query", "number")), e -> true).results().get(0).get("id")).isEqualTo("risk/n0@1");
        version[0] = 1;
        assertThat(c.search(GenUiCatalogue.Query.of(Map.of("query", "number")), e -> true).results().get(0).get("id")).isEqualTo("risk/n1@1");
        assertThat(c.search(GenUiCatalogue.Query.of(Map.of("query", "number")), e -> false).results()).isEmpty();
    }

    // ---- part 2: tables and check, as the caller ---------------------------------------------------------------------------

    /**
     * The fake world of part 2: {@code banker} may use limit_use (a risk table; its figures carry no additive mark) and news_items; {@code analyst}
     * the same with OWNER masked; {@code soloist} only lone_table; {@code nobody} no table.
     */
    private static final GenUiData DATA = who -> {
        boolean masked = who.user().equals("analyst");
        GenUiData.Table limits = new GenUiData.Table("limit_use", "Limit use", "One row per limit: what is used against what is allowed.", "limit", false,
                true, "risk", true, List.of(new GenUiData.Col("LIMIT_NAME", "text", null, "the limit's name", false, null),
                        new GenUiData.Col("LIMIT_USD", "number", "USD", "the limit in dollars", false, null),
                        new GenUiData.Col("USED_USD", "number", "USD", "what is used", false, null),
                        new GenUiData.Col("OWNER", "text", null, "who owns the limit", masked, null)));
        GenUiData.Table news = new GenUiData.Table("news_items", "News", "One row per headline.", null, true, true, "news", false,
                List.of(new GenUiData.Col("HEADLINE", "text", null, "the headline", false, null), new GenUiData.Col("SCORE", "number", null, null, false, true)));
        GenUiData.Table lone = new GenUiData.Table("lone_table", "Lone", "Only the soloist has it.", null, false, true, "solo", false,
                List.of(new GenUiData.Col("NAME", "text", null, null, false, null)));
        return switch (who.user()) {
            case "banker", "analyst" -> List.of(limits, news);
            case "soloist" -> List.of(lone);
            default -> List.of();
        };
    };

    private static final String LIMITS_SUTRA = "rachana: 1.2\nsutra: limits-board\nversion: 1\ndoc:\n  summary: Limit use across the firm, breaches first.\n"
            + "  description: The limits of the day with what is used, the headroom and the share used.\nlibraries: [finance@1]\ntitle: { id: \"'Limits'\" }\n"
            + "data:\n  limit_use: { table: limit_use }\npanels:\n  - use: finance/limit-table@1\n    with: { rows: { from: $.limit_use, columns:"
            + " { name: LIMIT_NAME, limit: LIMIT_USD, used: USED_USD } } }\n";

    private MockMvc dataMvc(boolean words, int attempts) {
        GenUiVisibility vis = new GenUiVisibility(ACCESS);
        return MockMvcBuilders.standaloneSetup(new GenUiDataController(new GenUiTables(DATA, words),
                new GenUiCheck(DATA, catalogue, vis, com.ash.drishti.rachana.LiveCompiler.of(com.ash.drishti.rachana.DrishtiRachana.compiler()), attempts))).build();
    }

    private JsonNode tables(MockMvc m, String user, String path) throws Exception {
        var r = m.perform(get("/api/v1/genui/tables" + path).requestAttr(Principal.ATTRIBUTE, new Principal(user, List.of("trader")))).andReturn().getResponse();
        assertThat(r.getStatus()).as(path).isEqualTo(200);
        return JSON.readTree(r.getContentAsString());
    }

    private JsonNode check(MockMvc m, String user, String sutra) throws Exception {
        var r = m.perform(post("/api/v1/genui/check").requestAttr(Principal.ATTRIBUTE, new Principal(user, List.of("trader")))
                .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(Map.of("sutra", sutra)))).andReturn().getResponse();
        assertThat(r.getStatus()).isEqualTo(200);
        return JSON.readTree(r.getContentAsString());
    }

    private static JsonNode column(JsonNode table, String name) {
        for (JsonNode c : table.get("columns")) {
            if (c.get("name").asText().equals(name)) {
                return c;
            }
        }
        throw new AssertionError("no column " + name);
    }

    private static Set<String> codes(JsonNode check) {
        Set<String> out = new TreeSet<>();
        check.get("problems").forEach(p -> out.add(p.get("code").asText()));
        return out;
    }

    @Test
    void tablesHaveTheRecordedKeySetsAndFlagFiguresOfRiskTables() throws Exception {
        MockMvc m = dataMvc(true, 3);
        JsonNode out = tables(m, "banker", "");
        JsonNode rec = shapes.get("tables");
        assertThat(keys(out)).containsAll(keys(rec));
        JsonNode limit = out.get("tables").get(0);
        JsonNode recorded = rec.get("tables").get(0);
        Set<String> need = keys(recorded);
        need.remove("sample-row");                               // synthetic sample rows are not served yet (optional in the schema)
        assertThat(keys(limit)).containsAll(need);
        assertThat(limit.get("name").asText()).isEqualTo("limit_use");
        assertThat(limit.get("source").get("table").asText()).isEqualTo("limit_use");
        assertThat(keys(column(limit, "LIMIT_USD"))).containsAll(keys(recorded.get("columns").get(1)));
        assertThat(column(limit, "LIMIT_USD").get("additive").asBoolean()).as("a risk figure no contract calls additive").isFalse();
        assertThat(column(limit, "LIMIT_USD").get("unit").asText()).isEqualTo("USD");
        assertThat(column(limit, "LIMIT_NAME").has("additive")).isFalse();
        assertThat(column(limit, "OWNER").has("masked")).as("banker sees OWNER").isFalse();
        JsonNode news = out.get("tables").get(1);
        assertThat(column(news, "SCORE").get("additive").asBoolean()).as("a contract that says additive").isTrue();
        assertThat(tables(m, "banker", "/limit_use").get("tables").size()).isEqualTo(1);
        assertThat(tables(m, "banker", "?query=headline").get("tables").get(0).get("name").asText()).isEqualTo("news_items");
        assertThat(tables(m, "banker", "?domain=risk").get("tables").size()).isEqualTo(1);
        assertThat(tables(m, "banker", "?limit=1").get("more").asBoolean()).isTrue();
        assertThat(m.perform(get("/api/v1/genui/tables?limit=0").requestAttr(Principal.ATTRIBUTE, new Principal("banker", List.of()))).andReturn().getResponse()
                .getStatus()).isEqualTo(400);
    }

    @Test
    void aMaskedUsersColumnsAreMaskedAndTheContractWordsHonourD14() throws Exception {
        JsonNode limit = tables(dataMvc(true, 3), "analyst", "/limit_use").get("tables").get(0);
        JsonNode owner = column(limit, "OWNER");
        assertThat(owner.get("masked").asBoolean()).isTrue();
        assertThat(owner.has("in-words")).as("no words about what it holds, no value").isFalse();
        assertThat(limit.has("sample-row")).isFalse();
        assertThat(column(limit, "LIMIT_NAME").get("in-words").asText()).isEqualTo("the limit's name");
        assertThat(limit.get("in-words").asText()).startsWith("One row per limit");
        JsonNode strict = tables(dataMvc(false, 3), "analyst", "/limit_use").get("tables").get(0);       // D14 (b): name and type only
        assertThat(strict.has("title") || strict.has("in-words") || strict.has("grain")).isFalse();
        assertThat(keys(column(strict, "LIMIT_USD"))).containsExactlyInAnyOrder("name", "type", "additive");     // the protecting flag stays
        assertThat(column(strict, "OWNER").get("masked").asBoolean()).isTrue();
        assertThat(column(strict, "LIMIT_NAME").has("in-words")).isFalse();
        assertThat(tables(dataMvc(false, 3), "analyst", "?query=owns").get("tables").size()).as("the words are not searched either").isZero();
    }

    @Test
    void aHiddenTableIsUnknownNeverForbidden() throws Exception {
        MockMvc m = dataMvc(true, 3);
        var unknown = m.perform(get("/api/v1/genui/tables/never_written").requestAttr(Principal.ATTRIBUTE, new Principal("banker", List.of()))).andReturn().getResponse();
        assertThat(unknown.getStatus()).isEqualTo(404);
        for (String[] c : new String[][] {{"nobody", "limit_use"}, {"soloist", "limit_use"}, {"soloist", "news_items"}}) {
            var r = m.perform(get("/api/v1/genui/tables/" + c[1]).requestAttr(Principal.ATTRIBUTE, new Principal(c[0], List.of()))).andReturn().getResponse();
            assertThat(r.getStatus()).as(c[0] + " " + c[1]).isEqualTo(404);
            assertThat(r.getContentAsString().replace(c[1], "never_written")).as("the same words as an unknown table").contains("DRS-404");
        }
        assertThat(tables(m, "nobody", "").get("tables").size()).isZero();
        assertThat(tables(m, "soloist", "").toString()).doesNotContain("limit_use").contains("lone_table");
    }

    @Test
    void checkAnswersTheRecordedShapesOkAndBad() throws Exception {
        MockMvc m = dataMvc(true, 3);
        JsonNode ok = check(m, "banker", LIMITS_SUTRA);
        assertThat(ok.toString()).contains("\"ok\":true");
        assertThat(ok.get("problems").size()).isZero();
        assertThat(keys(ok)).containsAll(keys(shapes.get("check_ok")));
        assertThat(ok.get("plan").get("fragments").get(0).asText()).isEqualTo("finance/limit-table@1");
        assertThat(ok.get("check_token").asText()).isEqualTo(ok.get("sutra_hash").asText());
        assertThat(ok.get("attempt").get("max").asInt()).isEqualTo(3);
        JsonNode bad = check(m, "banker", LIMITS_SUTRA.replace("used: USED_USD", "used: USED"));
        assertThat(bad.get("ok").asBoolean()).isFalse();
        assertThat(keys(bad)).containsAll(keys(shapes.get("check_bad")));
        JsonNode p = bad.get("problems").get(0);
        assertThat(keys(p)).containsAll(keys(shapes.get("check_bad").get("problems").get(0)));
        assertThat(p.get("code").asText()).isEqualTo("RGK-112");
        assertThat(p.get("path").asText()).isEqualTo("/panels/0/with/rows/columns/used");
        assertThat(p.get("range").get("start").get("line").asInt()).isEqualTo(13);
        List<String> expected = new ArrayList<>();
        p.get("expected").forEach(e -> expected.add(e.asText()));
        assertThat(expected).containsExactly("LIMIT_NAME", "LIMIT_USD", "OWNER", "USED_USD");
        assertThat(bad.has("check_token")).isFalse();
        var noBody = m.perform(post("/api/v1/genui/check").requestAttr(Principal.ATTRIBUTE, new Principal("banker", List.of())).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andReturn().getResponse();
        assertThat(noBody.getStatus()).isEqualTo(400);
        assertThat(codes(check(m, "banker", "not: [a sutra"))).as("text that is not YAML").isNotEmpty();
        assertThat(codes(check(m, "banker", "- a\n- list\n"))).containsExactly("RGK-102");
    }

    @Test
    void checkCompilesAsTheCaller() throws Exception {
        MockMvc m = dataMvc(true, 3);
        JsonNode r = check(m, "soloist", LIMITS_SUTRA);
        assertThat(r.get("ok").asBoolean()).isFalse();
        JsonNode table = null;
        for (JsonNode p : r.get("problems")) {
            if (p.get("code").asText().equals("RGK-111")) {
                table = p;
            }
        }
        assertThat(table).as("a table the soloist may not see is not offered").isNotNull();
        assertThat(table.get("message").asText()).isEqualTo("table 'limit_use' was not offered");
        assertThat(table.get("expected").toString()).as("only the caller's own names").isEqualTo("[\"lone_table\"]");
        assertThat(r.toString()).doesNotContain("news_items");
        assertThat(codes(check(m, "nobody", LIMITS_SUTRA))).contains("RGK-111");
        assertThat(check(m, "nobody", LIMITS_SUTRA).get("problems").toString()).doesNotContain("\"expected\"");
        // a fragment of a pack or module the caller does not have is not in the catalogue for them
        String stress = LIMITS_SUTRA.replace("finance/limit-table@1", "risk/var-strip@1").replace("libraries: [finance@1]", "libraries: []");
        assertThat(codes(check(m, "soloist", stress))).contains("RGK-121");
        assertThat(codes(check(m, "banker", stress))).doesNotContain("RGK-121");
        // a filter on a column the caller sees masked
        String filter = LIMITS_SUTRA.replace("limit_use: { table: limit_use }", "limit_use: { table: limit_use, where: \"OWNER == 'x'\" }");
        assertThat(check(m, "banker", filter).get("problems").toString()).doesNotContain("9161");
        assertThat(check(m, "analyst", filter).get("problems").toString()).contains("RCH-9161");
    }

    @Test
    void rowsWrittenByAModelAreRefusedAndSoAreAddresses() throws Exception {
        MockMvc m = dataMvc(true, 3);
        String rows = LIMITS_SUTRA.replace("limit_use: { table: limit_use }", "limit_use: { rows: [ { LIMIT_NAME: A, LIMIT_USD: 1, USED_USD: 1 } ] }");
        JsonNode r = check(m, "banker", rows);
        assertThat(r.get("ok").asBoolean()).isFalse();
        assertThat(codes(r)).contains("RGK-110");
        assertThat(r.get("problems").toString()).contains("every figure on a Drishti board comes from Drishti");
        assertThat(codes(check(m, "banker", LIMITS_SUTRA.replace("limit_use: { table: limit_use }", "limit_use: { url: 'https://x.example/rows.json' }"))))
                .contains("RGK-110");
        assertThat(codes(check(m, "banker", LIMITS_SUTRA.replace("limit_use: { table: limit_use }", "limit_use: { record: { A: 1 } }")))).contains("RGK-110");
    }

    @Test
    void anAggregateOfRiskFiguresIsRefusedUnlessAContractSaysAdditive() throws Exception {
        MockMvc m = dataMvc(true, 3);
        String total = LIMITS_SUTRA.replace("title: { id: \"'Limits'\" }", "title: { id: \"'Total ' & text(sum($.limit_use, @.LIMIT_USD))\" }");
        JsonNode r = check(m, "banker", total);
        assertThat(codes(r)).contains("RGK-114");
        assertThat(r.get("problems").toString()).contains("no contract says its figures are additive");
        String agg = LIMITS_SUTRA.replace("with: {", "agg: avg\n    with: {");
        assertThat(codes(check(m, "banker", agg))).contains("RGK-114");
        String grouped = LIMITS_SUTRA.replace("title: { id: \"'Limits'\" }", "title: { id: \"'By owner ' & text(group($.limit_use, 'OWNER', 'LIMIT_USD'))\" }");
        assertThat(codes(check(m, "banker", grouped))).contains("RGK-114");
        String count = LIMITS_SUTRA.replace("title: { id: \"'Limits'\" }", "title: { id: \"'Limits: ' & text(count($.limit_use))\" }");
        assertThat(codes(check(m, "banker", count))).as("a count is not a sum").doesNotContain("RGK-114");
        String additive = "rachana: 1.2\nsutra: news-board\nversion: 1\nlibraries: []\ntitle: { id: \"'News ' & text(sum($.news_items, @.SCORE))\" }\n"
                + "data:\n  news_items: { table: news_items }\npanels: []\n";
        assertThat(codes(check(m, "banker", additive))).as("a figure the contract calls additive, in a table that is not risk").doesNotContain("RGK-114");
    }

    @Test
    void attemptsAreCountedPerCallerAndStopAtTheMax() throws Exception {
        MockMvc m = dataMvc(true, 2);
        String bad = LIMITS_SUTRA.replace("used: USED_USD", "used: USED");
        assertThat(check(m, "banker", bad).get("attempt").get("n").asInt()).isEqualTo(1);
        assertThat(check(m, "analyst", bad).get("attempt").get("n").asInt()).as("another caller's count is its own").isEqualTo(1);
        assertThat(check(m, "banker", bad).get("attempt").get("n").asInt()).isEqualTo(2);
        JsonNode third = check(m, "banker", bad);
        assertThat(third.get("stop").asBoolean()).isTrue();
        assertThat(third.get("problems").get(0).get("code").asText()).isEqualTo("RGK-140");
        assertThat(check(m, "banker", LIMITS_SUTRA).get("ok").asBoolean()).isTrue();
        assertThat(check(m, "banker", bad).get("attempt").get("n").asInt()).as("an ok check clears the count").isEqualTo(1);
    }

    @Test
    void twoUsersAtOnceNeverSeeEachOthersTablesOrChecks() throws Exception {
        MockMvc m = dataMvc(true, 3);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<String>> jobs = new ArrayList<>();
            for (int i = 0; i < 160; i++) {
                String user = i % 2 == 0 ? "banker" : "soloist";
                jobs.add(() -> user + ":" + tables(m, user, "").toString().contains("limit_use") + ":" + check(m, user, LIMITS_SUTRA).get("ok").asBoolean());
            }
            for (Future<String> f : pool.invokeAll(jobs)) {
                assertThat(f.get()).isIn("banker:true:true", "soloist:false:false");
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
