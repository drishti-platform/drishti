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
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.identity.db.IdentityRepositories;
import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Personal API tokens with write scopes: the scope matrix, the roles ceiling, expiry, disabled users and the audit trail. */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.sources.plugins.demo.settings.ticking=false", "drishti.identity.iterations=1000",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db"})
@AutoConfigureMockMvc
class TokenScopeTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    @Autowired MockMvc mvc;
    @Autowired TokenVerifier signer;
    @Autowired com.ash.drishtiplatform.framework.server.security.TokenScopes scopes;
    @Autowired IdentityRepositories.ApiTokens tokenRows;

    private String as(String user, String... roles) {
        return "Bearer " + signer.mint(user, List.of(roles), 300);
    }

    private void user(String name, String role) throws Exception {
        mvc.perform(post("/api/v1/admin/users").header("Authorization", as("drishti-dev-admin", "admin")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + name + "\",\"roles\":[\"" + role + "\"],\"password\":\"scoped-pass-12\"}")).andExpect(status().isCreated());
    }

    /** Makes a token for the user (signed in as them) and returns its bearer header. */
    private String token(String user, String role, String body) throws Exception {
        var res = mvc.perform(post("/api/v1/me/tokens").header("Authorization", as(user, role)).contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn().getResponse();
        assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(201);
        String out = res.getContentAsString();
        return "Bearer " + JSON.readTree(out).path("secret").asText();
    }

    private ResultActions send(String bearer, String method, String path) throws Exception {
        var b = switch (method) {
            case "PUT" -> put(path);
            case "DELETE" -> delete(path);
            default -> post(path);
        };
        return mvc.perform(b.header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content("{}"));
    }

    private int code(String bearer, String method, String path) throws Exception {
        return send(bearer, method, path).andReturn().getResponse().getStatus();
    }

    private static String idOf(String bearer) {
        return bearer.substring("Bearer drk_".length(), "Bearer drk_".length() + 12);
    }

    @Test
    void readTokensCannotWriteAndWriteScopesOpenOnlyTheirDoor() throws Exception {
        user("ada", "author");
        String read = token("ada", "author", "{\"name\":\"plain\",\"days\":30}");
        String write = token("ada", "author", "{\"name\":\"ci\",\"days\":30,\"scopes\":[\"design:write\"]}");
        send(read, "POST", "/api/v1/builder/designs").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("this token lacks the scope design:write"));
        send(write, "POST", "/api/v1/builder/designs").andExpect(status().isCreated());                       // design:write creates a design
        assertThat(code(write, "POST", "/api/v1/approvals/sutra/nope/approve")).isEqualTo(403);              // but cannot approve
        assertThat(code(write, "PUT", "/api/v1/admin/packs/market-risk")).isEqualTo(403);                     // nor administer packs
        assertThat(code(write, "POST", "/api/v1/me/tokens")).isEqualTo(403);                                  // nor mint tokens
        assertThat(code(write, "POST", "/api/v1/admin/users")).isEqualTo(403);
        mvc.perform(get("/api/v1/auth/me").header("Authorization", write)).andExpect(jsonPath("$.username").value("ada"));   // and it still reads
    }

    @Test
    void theGenUiBoardRoutesNeedTheGenUiScopeEvenToReadAndSaveIsNeverATokensCall() {
        var plain = List.of("read");
        var genui = List.of("read", "genui:use");
        for (String path : List.of("/api/v1/genui/boards", "/api/v1/genui/boards/abc12345/view", "/api/v1/genui/boards/abc12345", "/api/v1/genui/boards/abc12345/version")) {
            assertThat(scopes.check(plain, "GET", path)).as("a plain read token: GET " + path).isEqualTo(com.ash.drishtiplatform.framework.server.security.TokenScopes.Verdict.NEEDS_SCOPE);
            assertThat(scopes.check(genui, "GET", path)).as("genui:use: GET " + path).isEqualTo(com.ash.drishtiplatform.framework.server.security.TokenScopes.Verdict.ALLOWED);
        }
        for (String path : List.of("/api/v1/genui/tables", "/api/v1/genui/tables/limit_use", "/api/v1/genui/fragments/finance/limit-table")) {
            assertThat(scopes.check(plain, "GET", path)).as("the catalogue and the tables stay reads: " + path).isEqualTo(com.ash.drishtiplatform.framework.server.security.TokenScopes.Verdict.ALLOWED);
        }
        assertThat(scopes.check(genui, "POST", "/api/v1/genui/boards/abc12345/save")).as("a person proposes in the console").isEqualTo(com.ash.drishtiplatform.framework.server.security.TokenScopes.Verdict.NEVER);
        assertThat(scopes.check(genui, "POST", "/api/v1/genui/boards")).isEqualTo(com.ash.drishtiplatform.framework.server.security.TokenScopes.Verdict.ALLOWED);
        assertThat(scopes.check(plain, "POST", "/api/v1/genui/check")).as("the check is a read post").isEqualTo(com.ash.drishtiplatform.framework.server.security.TokenScopes.Verdict.ALLOWED);
    }

    @Test
    void anActionsDryRunNeedsTheGenUiScopeAndItsSubmitIsNeverATokensCall() {
        var plain = List.of("read");
        var genui = List.of("read", "genui:use");
        assertThat(scopes.check(plain, "GET", "/api/v1/genui/actions")).as("the offered actions are names and shapes: a read").isEqualTo(com.ash.drishtiplatform.framework.server.security.TokenScopes.Verdict.ALLOWED);
        assertThat(scopes.check(plain, "GET", "/api/v1/genui/actions/var-limit.explain-breach")).isEqualTo(com.ash.drishtiplatform.framework.server.security.TokenScopes.Verdict.ALLOWED);
        assertThat(scopes.check(plain, "POST", "/api/v1/genui/actions/var-limit.explain-breach/dry-run"))
                .isEqualTo(com.ash.drishtiplatform.framework.server.security.TokenScopes.Verdict.NEEDS_SCOPE);
        assertThat(scopes.check(genui, "POST", "/api/v1/genui/actions/var-limit.explain-breach/dry-run"))
                .as("an agent checks an action as its user").isEqualTo(com.ash.drishtiplatform.framework.server.security.TokenScopes.Verdict.ALLOWED);
        for (var granted : List.of(genui, List.of("read", "genui:use", "edit"))) {
            assertThat(scopes.check(granted, "POST", "/api/v1/genui/actions/var-limit.explain-breach"))
                    .as("a person confirms an action's submit, whatever the token's scopes").isEqualTo(com.ash.drishtiplatform.framework.server.security.TokenScopes.Verdict.NEVER);
        }
    }

    @Test
    void aDrivenSessionNeedsTheDriveScopeAndTheExportIsNeverATokensCall() {
        var use = List.of("read", "genui:use");
        var drive = List.of("read", "genui:drive");
        String version = "/api/v1/genui/drive/limits/versions/" + "a".repeat(64);
        assertThat(scopes.check(use, "GET", version)).as("genui:use does not open a driven session").isEqualTo(com.ash.drishtiplatform.framework.server.security.TokenScopes.Verdict.NEEDS_SCOPE);
        assertThat(scopes.check(drive, "GET", version)).isEqualTo(com.ash.drishtiplatform.framework.server.security.TokenScopes.Verdict.ALLOWED);
        assertThat(scopes.check(use, "POST", version + "/actions/limits.propose")).isEqualTo(com.ash.drishtiplatform.framework.server.security.TokenScopes.Verdict.NEEDS_SCOPE);
        assertThat(scopes.check(drive, "POST", version + "/actions/limits.propose")).as("a driven write is a dry run of the checks")
                .isEqualTo(com.ash.drishtiplatform.framework.server.security.TokenScopes.Verdict.ALLOWED);
        String app = "/api/v1/genui/apps/limits/versions/" + "a".repeat(64);
        assertThat(scopes.check(drive, "POST", app + "/promotion")).as("an agent may request a promotion")
                .isEqualTo(com.ash.drishtiplatform.framework.server.security.TokenScopes.Verdict.ALLOWED);
        for (var granted : List.of(use, drive, List.of("read", "genui:use", "genui:drive", "edit"))) {
            assertThat(scopes.check(granted, "POST", app + "/export")).as("a person exports an approved version into a module")
                    .isEqualTo(com.ash.drishtiplatform.framework.server.security.TokenScopes.Verdict.NEVER);
            assertThat(scopes.check(granted, "POST", "/api/v1/genui/promotions/r1/decline"))
                    .isEqualTo(com.ash.drishtiplatform.framework.server.security.TokenScopes.Verdict.NEVER);
        }
    }

    @Test
    void aTokenNeverExceedsItsUsersRoles() throws Exception {
        user("ari", "author");
        user("rae", "approver");
        user("pat", "author");
        user("scope-admin", "admin");  // its own admin: the seeded development admin is shared with tests that change it
        String authorApprove = token("ari", "author", "{\"name\":\"a\",\"days\":30,\"scopes\":[\"design:approve\"]}");
        String approverApprove = token("rae", "approver", "{\"name\":\"a\",\"days\":30,\"scopes\":[\"design:approve\"]}");
        String authorPacks = token("pat", "author", "{\"name\":\"p\",\"days\":30,\"scopes\":[\"packs:admin\"]}");
        String adminPacks = token("scope-admin", "admin", "{\"name\":\"p\",\"days\":30,\"scopes\":[\"packs:admin\"]}");
        // the scope opens the door; the role behind it decides
        assertThat(code(authorApprove, "POST", "/api/v1/approvals/sutra/nope/approve")).isEqualTo(403);
        assertThat(code(approverApprove, "POST", "/api/v1/approvals/sutra/nope/approve")).isNotIn(401, 403);   // unknown proposal, not a refusal
        assertThat(code(authorPacks, "PUT", "/api/v1/admin/packs/market-risk")).isEqualTo(403);
        assertThat(code(adminPacks, "PUT", "/api/v1/admin/packs/market-risk")).isNotIn(401, 403);
    }

    @Test
    void writeTokensMustExpireAndScopesMustExist() throws Exception {
        user("eli", "author");
        for (String body : new String[] {"{\"name\":\"x\",\"scopes\":[\"design:write\"]}",                        // no expiry
                "{\"name\":\"x\",\"days\":91,\"scopes\":[\"design:write\"]}",                                     // longer than the maximum
                "{\"name\":\"x\",\"days\":30,\"scopes\":[\"root\"]}"}) {                                          // not a scope
            mvc.perform(post("/api/v1/me/tokens").header("Authorization", as("eli", "author")).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post("/api/v1/me/tokens").header("Authorization", as("eli", "author")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"ok\",\"scopes\":[\"read\"]}")).andExpect(status().isCreated());              // read keeps today's rules
        mvc.perform(get("/api/v1/me/tokens/scopes").header("Authorization", as("eli", "author")))
                .andExpect(jsonPath("$.writeMaxDays").value(90)).andExpect(jsonPath("$.scopes[*].name").value(hasItem("packs:admin")));
        mvc.perform(get("/api/v1/me/tokens").header("Authorization", as("eli", "author"))).andExpect(jsonPath("$[0].scopes").isArray());
    }

    @Test
    void expiredAndDisabledUsersTokensFail() throws Exception {
        user("exa", "author");
        user("dis", "author");
        String expiring = token("exa", "author", "{\"name\":\"old\",\"days\":30,\"scopes\":[\"design:write\"]}");
        var row = tokenRows.findById(idOf(expiring)).orElseThrow();
        row.expiresAt = Instant.now().minusSeconds(60);
        tokenRows.save(row);
        send(expiring, "POST", "/api/v1/builder/designs").andExpect(status().isUnauthorized());
        String live = token("dis", "author", "{\"name\":\"ci\",\"days\":30,\"scopes\":[\"design:write\"]}");
        send(live, "POST", "/api/v1/builder/designs").andExpect(status().isCreated());
        mvc.perform(post("/api/v1/admin/users/dis/enabled").header("Authorization", as("drishti-dev-admin", "admin")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false}")).andExpect(status().isOk());
        send(live, "POST", "/api/v1/builder/designs").andExpect(status().isUnauthorized());
    }

    @Test
    void everyWriteDoneWithATokenIsAudited() throws Exception {
        user("aud", "author");
        String bearer = token("aud", "author", "{\"name\":\"ci\",\"days\":30,\"scopes\":[\"design:write\"]}");
        String id = idOf(bearer);
        send(bearer, "POST", "/api/v1/builder/designs").andExpect(status().isCreated());
        send(bearer, "POST", "/api/v1/admin/users").andExpect(status().isForbidden());
        String audit = mvc.perform(get("/api/v1/admin/audit").param("limit", "500").header("Authorization", as("drishti-dev-admin", "admin")))
                .andReturn().getResponse().getContentAsString();
        assertThat(audit).contains("token-write").contains("token " + id + " POST /api/v1/builder/designs -> 201")
                .contains("token-denied").contains("token " + id + " POST /api/v1/admin/users -> 403").doesNotContain("drk_");
        mvc.perform(delete("/api/v1/me/tokens/" + id).header("Authorization", as("aud", "author"))).andExpect(status().isNoContent());   // revoke
        send(bearer, "POST", "/api/v1/builder/designs").andExpect(status().isUnauthorized());
    }

    /** jobs:admin opens the jobs' writes to a token, never beyond its user: a person without the admin role is refused by the route itself. */
    @Test
    void theJobsScopeOpensTheDoorButTheRouteStillWantsAnAdministrator() throws Exception {
        user("joan", "author");
        user("jadmin", "admin");
        String notAdmin = token("joan", "author", "{\"name\":\"ops\",\"days\":30,\"scopes\":[\"jobs:admin\"]}");
        var refused = send(notAdmin, "POST", "/api/v1/admin/jobs/host/alerts/run").andReturn().getResponse();
        assertThat(refused.getStatus()).as(refused.getContentAsString()).isEqualTo(403);
        assertThat(refused.getContentAsString()).as("the route's own refusal, not the scope's").doesNotContain("lacks the scope");
        String adminRead = token("jadmin", "admin", "{\"name\":\"plain\",\"days\":30}");
        send(adminRead, "POST", "/api/v1/admin/jobs/host/alerts/run").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("this token lacks the scope jobs:admin"));
        String adminJobs = token("jadmin", "admin", "{\"name\":\"ops\",\"days\":30,\"scopes\":[\"jobs:admin\"]}");
        assertThat(code(adminJobs, "POST", "/api/v1/admin/jobs/no-module/no-job/run")).as("the scope lets an administrator's token reach the route").isNotEqualTo(403);
    }

    /** The live lookup sends an id outside the site: a token asks it only with lookup:use (and its user's data:lookup). */
    @Test
    void aTokenWithoutTheLookupScopeIsRefusedTheLookup() throws Exception {
        user("ladmin", "admin");
        String read = token("ladmin", "admin", "{\"name\":\"plain\",\"days\":30}");
        send(read, "POST", "/api/v1/lookup/quote/QUOTE-ACME").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("this token lacks the scope lookup:use"));
        String lookup = token("ladmin", "admin", "{\"name\":\"probe\",\"days\":30,\"scopes\":[\"lookup:use\"]}");
        var res = send(lookup, "POST", "/api/v1/lookup/quote/QUOTE-ACME").andReturn().getResponse();
        assertThat(res.getContentAsString()).as("the scope opens the route (it answers that the lookup is off here)").doesNotContain("lacks the scope");
    }

    /** A {@code *} in a scope's pattern is one path segment: the jobs and lookup scopes open their own routes and nothing deeper. */
    @Test
    void aStarInAScopePatternIsOneSegment() {
        var jobs = List.of("read", "jobs:admin");
        var lookup = List.of("read", "lookup:use");
        var allowed = com.ash.drishtiplatform.framework.server.security.TokenScopes.Verdict.ALLOWED;
        assertThat(scopes.check(jobs, "POST", "/api/v1/admin/jobs/host/alerts/run")).isEqualTo(allowed);
        assertThat(scopes.check(jobs, "POST", "/api/v1/admin/jobs/runs/r-1/cancel")).isEqualTo(allowed);
        assertThat(scopes.check(jobs, "POST", "/api/v1/admin/jobs/host/alerts/extra/run")).isNotEqualTo(allowed);
        assertThat(scopes.check(jobs, "POST", "/api/v1/admin/jobs/host/run")).isNotEqualTo(allowed);
        assertThat(scopes.check(lookup, "POST", "/api/v1/lookup/quote/QUOTE-ACME")).isEqualTo(allowed);
        assertThat(scopes.check(lookup, "POST", "/api/v1/lookup/quote/QUOTE-ACME/more")).isNotEqualTo(allowed);
        assertThat(scopes.check(List.of("read"), "POST", "/api/v1/lookup/quote/QUOTE-ACME"))
                .isEqualTo(com.ash.drishtiplatform.framework.server.security.TokenScopes.Verdict.NEEDS_SCOPE);
    }
}
