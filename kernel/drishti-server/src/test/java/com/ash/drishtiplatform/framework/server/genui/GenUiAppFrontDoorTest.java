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
package com.ash.drishtiplatform.framework.server.genui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The application routes through the real front door (sign-in on, the AI layer off): an agent's token with {@code genui:use} checks and stores
 * a draft but cannot propose it (token-never); the author proposes as a person and cannot approve it (four eyes); a second person approves;
 * the approved application is served to a reader with AI off; another person's draft is not found; nothing answered carries a row.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false", "drishti.genui.enabled=true",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.identity.iterations=1000",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/genui-apps-${random.uuid}.db"})
@AutoConfigureMockMvc
class GenUiAppFrontDoorTest {

    static final ObjectMapper JSON = new ObjectMapper();

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier signer;
    @Autowired ApplicationContext ctx;

    private String person(String user, String role) {
        return "Bearer " + signer.mint(user, List.of(role), 300);
    }

    private void user(String name, String role) throws Exception {
        call(post("/api/v1/admin/users"), person("drishti-dev-admin", "admin"), Map.of("username", name, "roles", List.of(role), "password", "apps-pass-1234"), 201);
    }

    private String token(String user, String role) throws Exception {
        JsonNode t = call(post("/api/v1/me/tokens"), person(user, role), Map.of("name", "agent", "days", 30, "scopes", List.of("genui:use")), 201);
        return "Bearer " + t.path("secret").asText();
    }

    private JsonNode call(MockHttpServletRequestBuilder req, String bearer, Object body, int expect) throws Exception {
        req = req.header("Authorization", bearer);
        if (body != null) {
            req = req.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body));
        }
        var res = mvc.perform(req).andReturn().getResponse();
        String out = res.getContentAsString(StandardCharsets.UTF_8);
        assertThat(res.getStatus()).as(req + " -> " + out).isEqualTo(expect);
        assertThat(out).as("no row in any answer").doesNotContain("\"rows\":[{");
        return out.isBlank() ? JSON.createObjectNode() : JSON.readTree(out);
    }

    static Map<String, String> folder(String marker) {
        Map<String, String> f = new TreeMap<>();
        f.put("desk-notes.app.yaml", "rachana: 1.10\napp: desk-notes\ntitle: Desk notes\npages:\n  home: { sutra: desk-notes-home@1 }\n");
        f.put("pages/desk-notes-home.sutra.yaml", "rachana: 1.10\nsutra: desk-notes-home\nversion: 1\napp: desk-notes\npanels:\n"
                + "  - { id: intro, kind: markdown, text: \"" + marker + "\" }\n");
        return f;
    }

    @Test
    void anAgentPreparesAPersonProposesASecondPersonApprovesAndItRunsWithAiOff() throws Exception {
        assertThat(ctx.getBeanNamesForType(GenUiAsk.class)).as("the AI layer is off").isEmpty();
        user("maya", "author");
        user("omar", "approver");
        user("rhea", "viewer");
        String maya = person("maya", "author");
        String omar = person("omar", "approver");
        String rhea = person("rhea", "viewer");
        String agent = token("maya", "author");

        JsonNode checked = call(post("/api/v1/genui/apps/check"), agent, Map.of("files", folder("Notes for the desk")), 200);
        assertThat(checked.path("ok").asBoolean()).as(checked.toString()).isTrue();
        assertThat(checked.path("capability").path("layers").toString()).isEqualTo("[\"sutra\"]");
        JsonNode rows = call(post("/api/v1/genui/apps/check"), agent, Map.of("files", Map.of("desk-notes.app.yaml", folder("x").get("desk-notes.app.yaml"),
                "pages/desk-notes-home.sutra.yaml", "rachana: 1.10\nsutra: desk-notes-home\nversion: 1\napp: desk-notes\ndata:\n  t: { rows: [ { a: 1 } ] }\npanels: []\n")), 200);
        assertThat(rows.path("ok").asBoolean()).isFalse();
        assertThat(rows.path("problems").get(0).path("code").asText()).isEqualTo("RGK-110");
        JsonNode elements = call(post("/api/v1/genui/apps/check"), agent, Map.of("files", Map.of("desk-notes.app.yaml", folder("x").get("desk-notes.app.yaml"),
                "pages/desk-notes-home.sutra.yaml", "rachana: 1.10\nsutra: desk-notes-home\nversion: 1\napp: desk-notes\npanels:\n  - { id: w, kind: el.wizard, alt: W }\n")), 200);
        assertThat(elements.path("problems").get(0).path("code").asText()).as("layers default to sutra").isEqualTo("RGK-214");

        JsonNode draft = call(post("/api/v1/genui/apps"), agent, Map.of("files", folder("Notes for the desk"), "provenance", Map.of("model", "test-model")), 200);
        String v1 = draft.path("version").asText();
        assertThat(draft.path("state").asText()).isEqualTo("draft");
        assertThat(draft.path("author").asText()).isEqualTo("maya");

        call(get("/api/v1/genui/apps/desk-notes/versions/" + v1), omar, null, 404);             // another person's draft: unknown
        call(post("/api/v1/genui/apps/desk-notes/versions/" + v1 + "/propose"), agent, Map.of(), 403);     // sharing is never a token's call
        JsonNode proposed = call(post("/api/v1/genui/apps/desk-notes/versions/" + v1 + "/propose"), maya, Map.of("note", "for the desk"), 200);
        assertThat(proposed.path("state").asText()).isEqualTo("proposed");
        call(get("/api/v1/genui/apps/desk-notes"), rhea, null, 404);                                // nothing served before approval
        call(post("/api/v1/genui/apps/desk-notes/versions/" + v1 + "/approve"), agent, Map.of(), 403);
        call(post("/api/v1/genui/apps/desk-notes/versions/" + v1 + "/approve"), maya, Map.of(), 403);       // maya is no approver
        JsonNode review = call(get("/api/v1/genui/apps/desk-notes/diff?to=" + v1), omar, null, 200);
        assertThat(review.path("capability").path("pages").path("added").toString()).contains("home = desk-notes-home@1");
        JsonNode approved = call(post("/api/v1/genui/apps/desk-notes/versions/" + v1 + "/approve"), omar, Map.of("comment", "fine"), 200);
        assertThat(approved.path("state").asText()).isEqualTo("approved");

        JsonNode served = call(get("/api/v1/genui/apps/desk-notes"), rhea, null, 200);
        assertThat(served.path("version").asText()).isEqualTo(v1);
        assertThat(served.path("files").path("pages/desk-notes-home.sutra.yaml").asText()).contains("Notes for the desk");
        assertThat(served.path("lock").asText()).contains("test-model").contains("\"lock\" : 1");

        JsonNode next = call(post("/api/v1/genui/apps"), agent, Map.of("files", folder("Notes, second"), "base", v1), 200);
        String v2 = next.path("version").asText();
        call(delete("/api/v1/genui/apps/desk-notes/versions/" + v2), omar, null, 404);             // only its author deletes a draft
        call(delete("/api/v1/genui/apps/desk-notes/versions/" + v2), agent, null, 200);
    }
}
