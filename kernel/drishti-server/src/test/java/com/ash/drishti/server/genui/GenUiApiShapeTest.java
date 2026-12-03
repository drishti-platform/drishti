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
}
