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
package com.ash.drishtiplatform.framework.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Four eyes on Admin -> Users: with a second active administrator, a change of roles, creating a user with roles, disabling or enabling an
 * administrator and a password reset through the admin routes file the published action's request and change nothing until another
 * administrator approves (never the maker, never the subject). A password reset carries no password: the approval sets a one-time password the
 * approver alone takes, once; the user must change it. A rejected request leaves the account as it was. A request nobody could approve is refused
 * when it is asked. With a sole administrator the routes change the account at once, audited as such.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.identity.iterations=1000",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db",
        "drishti.identity.access-change.approval=one"})
@AutoConfigureMockMvc
class UsersFourEyesTest {

    static final ObjectMapper JSON = new ObjectMapper();

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired Environment env;

    String ada;
    String bob;

    /** This test proves four eyes: it fails, never skips, when the server it runs on does not ask for them. */
    @BeforeEach
    void fourEyesAreOn() {
        assertThat(env.getProperty("drishti.identity.access-change.approval")).as("the setting this test proves").isEqualTo("one");
        ada = "Bearer " + tokens.mint("drishti-dev-admin", List.of("admin"), 300);
        bob = "Bearer " + tokens.mint("bob", List.of("admin"), 300);
    }

    ResultActions send(String who, MockHttpServletRequestBuilder r, String body) throws Exception {
        return mvc.perform(r.header("Authorization", who).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    static JsonNode json(ResultActions r) throws Exception {
        return JSON.readTree(r.andReturn().getResponse().getContentAsString());
    }

    JsonNode user(String name) throws Exception {
        return json(send(ada, get("/api/v1/admin/users/" + name), "").andExpect(status().isOk()));
    }

    ResultActions signIn(String name, String password) throws Exception {
        return send("Bearer " + tokens.mint("console", List.of("service"), 300), post("/api/v1/auth/login"),
                JSON.writeValueAsString(Map.of("username", name, "password", password)));
    }

    static String request(JsonNode answer) {
        assertThat(answer.path("waiting")).hasSize(1);
        return answer.path("waiting").get(0).path("request").asText();
    }

    ResultActions decide(String who, String request, String action) throws Exception {
        return send(who, post("/api/v1/approvals/action/" + request + "/" + action), "{\"comment\":\"checked\"}");
    }

    String audit() throws Exception {
        return send(ada, get("/api/v1/admin/audit?limit=1000"), "").andReturn().getResponse().getContentAsString();
    }

    @Test
    void aSecondAdministratorDecidesEveryChangeOfAccessAndAloneSeesTheOneTimePassword() throws Exception {
        // a sole administrator: the change runs at once, and the audit says why
        send(ada, post("/api/v1/admin/users"), "{\"username\":\"tina\",\"roles\":[\"viewer\"],\"password\":\"tina-own-secret-1\"}").andExpect(status().isCreated());
        send(ada, put("/api/v1/admin/users/tina"), "{\"roles\":[\"viewer\",\"author\"]}").andExpect(status().isOk());
        assertThat(user("tina").path("roles").toString()).contains("author");
        assertThat(audit()).contains("direct: sole administrator");
        send(ada, post("/api/v1/admin/users"), "{\"username\":\"bob\",\"roles\":[\"admin\"],\"password\":\"bob-own-secret-1\"}").andExpect(status().isCreated());
        send(ada, post("/api/v1/admin/users"), "{\"username\":\"tom\",\"password\":\"tom-own-secret-1\"}").andExpect(status().isCreated());

        // two administrators: a change of roles waits, the maker cannot approve it, the other administrator can
        String roles = request(json(send(ada, put("/api/v1/admin/users/tina"), "{\"roles\":[\"viewer\"]}").andExpect(status().isAccepted())));
        assertThat(user("tina").path("roles").toString()).as("nothing changed yet").contains("author");
        decide(ada, roles, "approve").andExpect(status().isForbidden());
        decide(bob, roles, "approve").andExpect(status().isOk());
        assertThat(user("tina").path("roles").toString()).doesNotContain("author");

        // creating a user with roles: the account comes with none, the roles wait
        JsonNode made = json(send(ada, post("/api/v1/admin/users"), "{\"username\":\"una\",\"roles\":[\"viewer\"],\"password\":\"una-own-secret-1\"}")
                .andExpect(status().isAccepted()));
        assertThat(made.path("user").path("roles")).isEmpty();
        assertThat(made.path("waiting").get(0).path("action").asText()).isEqualTo("kernel.users.set-roles");

        // disabling bob: only bob could approve it, and he is its subject: refused when asked, never filed
        send(ada, post("/api/v1/admin/users/bob/enabled"), "{\"enabled\":false}").andExpect(status().isConflict());
        assertThat(user("bob").path("enabled").asBoolean()).isTrue();

        // a password reset carries no password: a chosen one is refused
        send(ada, post("/api/v1/admin/users/tina/password"), "{\"password\":\"ada-picked-pass-1\"}").andExpect(status().isForbidden());
        String reset = request(json(send(ada, post("/api/v1/admin/users/tina/password"), "{}").andExpect(status().isAccepted())));
        signIn("tina", "tina-own-secret-1").andExpect(status().isOk());       // untouched while it waits
        decide(ada, reset, "approve").andExpect(status().isForbidden());
        decide(bob, reset, "approve").andExpect(status().isOk());
        signIn("tina", "tina-own-secret-1").andExpect(status().isUnauthorized());
        send(ada, post("/api/v1/admin/users/tina/one-time-password"), "").andExpect(status().isNotFound());
        String once = json(send(bob, post("/api/v1/admin/users/tina/one-time-password"), "").andExpect(status().isOk())).path("password").asText();
        assertThat(once).hasSizeGreaterThanOrEqualTo(20);
        send(bob, post("/api/v1/admin/users/tina/one-time-password"), "").andExpect(status().isNotFound());
        JsonNode signedIn = json(signIn("tina", once).andExpect(status().isOk()));
        assertThat(signedIn.path("mustChangePassword").asBoolean()).as("she chooses her own at this sign-in").isTrue();
        String item = send(bob, get("/api/v1/approvals/action/" + reset), "").andReturn().getResponse().getContentAsString();
        assertThat(item).doesNotContain(once).doesNotContain("\"password\"");
        assertThat(audit()).doesNotContain(once);

        // a rejected reset leaves the account as it was
        String refused = request(json(send(ada, post("/api/v1/admin/users/tom/password"), "{}").andExpect(status().isAccepted())));
        decide(bob, refused, "reject").andExpect(status().isOk());
        signIn("tom", "tom-own-secret-1").andExpect(status().isOk());
        assertThat(user("tom").path("mustChangePassword").asBoolean()).isFalse();
    }
}
