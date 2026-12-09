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
package com.ash.drishtiplatform.framework.server.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.server.TestRun;
import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Admin, Configuration's proposals over HTTP: propose, approve, reject, withdraw, the override rows, each with its effect (the list, the state, the
 * audit trail), four eyes, a refusal for a secret or a bad key, and a non-administrator refused at every step. An approval is a row of the
 * override store (listed, reset, restored); no {@code application.local.yaml} is written anywhere.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false", "drishti.packs.enabled=finance",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.identity.iterations=1000",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db"})
@AutoConfigureMockMvc
class SettingProposalsApiTest {

    static final String API = "/api/v1/admin/settings/proposals";
    private static final ObjectMapper JSON = new ObjectMapper();

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        Path data = TestRun.temp("setting-proposals");
        r.add("drishti.data.dir", data::toString);
    }

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;

    private String as(String user, String role) {
        return "Bearer " + tokens.mint(user, List.of(role), 300);
    }

    private ResultActions send(String method, String path, String who, String role, String body) throws Exception {
        var req = ("GET".equals(method) ? get(path) : post(path)).header("Authorization", as(who, role));
        if (body != null) {
            req = req.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(req);
    }

    private JsonNode body(ResultActions a) throws Exception {
        return JSON.readTree(a.andReturn().getResponse().getContentAsString());
    }

    private JsonNode listed(String id) throws Exception {
        JsonNode all = JSON.readTree(mvc.perform(get(API).header("Authorization", as("ada", "admin"))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        for (JsonNode p : all.path("proposals")) {
            if (id.equals(p.path("id").asText())) {
                return p;
            }
        }
        throw new AssertionError(id + " is not listed");
    }

    private String propose(String key, String reason) throws Exception {
        return body(send("POST", API, "ada", "admin", "{\"key\":\"" + key + "\",\"area\":\"console\",\"value\":\"42\",\"was\":\"40\",\"reason\":\"" + reason + "\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("proposed"))).path("id").asText();
    }

    @Test
    void aProposalIsFiledApprovedByASecondAdministratorAndBecomesAnOverrideRow() throws Exception {
        String id = propose("console.sample.limit", "the desk asked");
        assertThat(listed(id).path("proposedBy").asText()).isEqualTo("ada");
        // a person who is not an administrator decides nothing
        send("POST", API + "/" + id + "/approve", "tia", "trader", "{}").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("DRS-5002"));
        assertThat(listed(id).path("state").asText()).as("a refusal changed nothing").isEqualTo("proposed");
        // four eyes: not the proposer
        send("POST", API + "/" + id + "/approve", "ada", "admin", "{}").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("DRS-2007"));
        send("GET", API + "/overrides?area=console", "bob", "admin", null).andExpect(status().isOk()).andExpect(jsonPath("$.overrides.length()").value(0));
        send("POST", API + "/" + id + "/approve", "bob", "admin", "{\"comment\":\"checked\"}").andExpect(status().isOk()).andExpect(jsonPath("$.state").value("approved"))
                .andExpect(jsonPath("$.decidedBy").value("bob")).andExpect(jsonPath("$.comment").value("checked")).andExpect(jsonPath("$.applied").value(true));
        // the approval is a row of the override store: listed, with its history; a reset withdraws it, a restore brings it back
        send("GET", API + "/overrides?area=console", "tia", "trader", null).andExpect(status().isForbidden());
        send("GET", API + "/overrides?area=console", "bob", "admin", null).andExpect(status().isOk()).andExpect(jsonPath("$.overrides[0].key").value("console.sample.limit"))
                .andExpect(jsonPath("$.overrides[0].value").value("42"));
        send("POST", API + "/overrides/reset", "tia", "trader", "{\"area\":\"console\",\"key\":\"console.sample.limit\",\"reason\":\"x\"}").andExpect(status().isForbidden());
        // a reset is a proposal: filed, not applied; the proposer cannot approve it, a second administrator can
        JsonNode rp = body(send("POST", API + "/overrides/reset", "bob", "admin", "{\"area\":\"console\",\"key\":\"console.sample.limit\",\"reason\":\"file value\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("reset")).andExpect(jsonPath("$.state").value("proposed")).andExpect(jsonPath("$.applied").value(false)));
        send("GET", API + "/overrides?area=console", "bob", "admin", null).andExpect(jsonPath("$.overrides.length()").value(1));
        send("POST", API + "/" + rp.path("id").asText() + "/approve", "bob", "admin", "{}").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("DRS-2007"));
        send("POST", API + "/" + rp.path("id").asText() + "/approve", "ada", "admin", "{}").andExpect(status().isOk()).andExpect(jsonPath("$.applied").value(true));
        send("GET", API + "/overrides?area=console", "bob", "admin", null).andExpect(jsonPath("$.overrides.length()").value(0));
        JsonNode hist = body(send("GET", API + "/overrides/history?area=console&key=console.sample.limit", "bob", "admin", null).andExpect(status().isOk()));
        assertThat(hist.path("history").size()).isEqualTo(2);
        assertThat(hist.path("history").get(0).path("reset").asBoolean()).isTrue();
        String was = hist.path("history").get(1).path("id").asText();
        JsonNode sp = body(send("POST", API + "/overrides/restore", "bob", "admin", "{\"area\":\"console\",\"key\":\"console.sample.limit\",\"revision\":\"" + was + "\",\"reason\":\"back\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.kind").value("restore")));
        send("GET", API + "/overrides?area=console", "bob", "admin", null).andExpect(jsonPath("$.overrides.length()").value(0));
        send("POST", API + "/" + sp.path("id").asText() + "/approve", "ada", "admin", "{}").andExpect(status().isOk());
        send("GET", API + "/overrides?area=console", "bob", "admin", null).andExpect(jsonPath("$.overrides[0].value").value("42"));
        send("POST", API + "/overrides/reset", "bob", "admin", "{\"area\":\"nowhere\",\"key\":\"x\",\"reason\":\"x\"}").andExpect(status().isBadRequest());
        JsonNode now = listed(id);
        assertThat(now.path("state").asText()).isEqualTo("approved");
        assertThat(now.path("applied").asBoolean()).isTrue();
        // decided already: a second decision is a conflict, and the proposer can no longer withdraw it
        send("POST", API + "/" + id + "/reject", "bob", "admin", "{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DRS-2006"));
        send("POST", API + "/" + id + "/withdraw", "ada", "admin", null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DRS-2006"));
        String audit = mvc.perform(get("/api/v1/admin/audit").header("Authorization", as("ada", "admin"))).andReturn().getResponse().getContentAsString();
        assertThat(audit).contains("setting-proposed", "setting-approved", "console.sample.limit");
    }

    @Test
    void aProposalIsRejectedWithItsCommentOrWithdrawnByItsProposerOnly() throws Exception {
        String rejected = propose("console.sample.other", "try it");
        send("POST", API + "/" + rejected + "/reject", "tia", "trader", "{}").andExpect(status().isForbidden());
        send("POST", API + "/" + rejected + "/reject", "ada", "admin", "{}").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("DRS-2007"));
        send("POST", API + "/" + rejected + "/reject", "bob", "admin", "{\"comment\":\"not now\"}").andExpect(status().isOk()).andExpect(jsonPath("$.state").value("rejected"))
                .andExpect(jsonPath("$.comment").value("not now"));
        assertThat(listed(rejected).path("state").asText()).isEqualTo("rejected");
        send("POST", API + "/" + rejected + "/approve", "bob", "admin", "{}").andExpect(status().isConflict());

        String withdrawn = propose("console.sample.third", "changed my mind");
        send("POST", API + "/" + withdrawn + "/withdraw", "tia", "trader", null).andExpect(status().isForbidden());
        send("POST", API + "/" + withdrawn + "/withdraw", "bob", "admin", null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DRS-2006"));   // not its proposer
        send("POST", API + "/" + withdrawn + "/withdraw", "ada", "admin", null).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("withdrawn"));
        assertThat(listed(withdrawn).path("state").asText()).isEqualTo("withdrawn");
        send("POST", API + "/" + withdrawn + "/withdraw", "ada", "admin", null).andExpect(status().isConflict());                                              // no second withdrawal
        // a withdrawn key can be proposed again
        propose("console.sample.third", "again");
        send("POST", API + "/no-such-proposal/approve", "bob", "admin", "{}").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("DRS-2005"));
    }

    @Test
    void aBadProposalIsRefusedInWordsAndAnOpenKeyIsNotProposedTwice() throws Exception {
        send("POST", API, "tia", "trader", "{\"key\":\"console.x\",\"area\":\"console\",\"value\":\"1\",\"reason\":\"r\"}").andExpect(status().isForbidden());
        send("POST", API, "ada", "admin", "{\"key\":\"Not A Key\",\"area\":\"console\",\"value\":\"1\",\"reason\":\"r\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(startsWith("DRS-")));
        send("POST", API, "ada", "admin", "{\"key\":\"console.x\",\"area\":\"elsewhere\",\"value\":\"1\",\"reason\":\"r\"}").andExpect(status().isBadRequest());
        send("POST", API, "ada", "admin", "{\"key\":\"console.api-key\",\"area\":\"console\",\"value\":\"1\",\"reason\":\"r\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("secret")));
        send("POST", API, "ada", "admin", "{\"key\":\"console.x\",\"area\":\"console\",\"value\":\"1\",\"reason\":\" \"}").andExpect(status().isBadRequest());
        send("POST", API, "ada", "admin", "{\"key\":\"console.x\",\"area\":\"console\",\"value\":\"a\\nb\",\"reason\":\"r\"}").andExpect(status().isBadRequest());
        propose("console.sample.once", "first");
        send("POST", API, "bob", "admin", "{\"key\":\"console.sample.once\",\"area\":\"console\",\"value\":\"7\",\"reason\":\"second\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DRS-2006"));
        mvc.perform(get(API).header("Authorization", as("tia", "trader"))).andExpect(status().isForbidden());
    }
}
