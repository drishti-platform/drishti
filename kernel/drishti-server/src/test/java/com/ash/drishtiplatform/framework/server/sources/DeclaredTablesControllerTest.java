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
package com.ash.drishtiplatform.framework.server.sources;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.common.sources.SourceRoots;
import com.ash.drishtiplatform.framework.identity.RoleStore;
import com.ash.drishtiplatform.framework.identity.content.FileContentStore;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.RoleCatalog;
import com.ash.drishtiplatform.framework.identity.RoleDefinition;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * The declared-table endpoints (preview): inspect, declare, list, preview, refresh and delete as the owner; another person and a role without the
 * root's permission refused; a traversal refused without a server path in the words; an administrator publishes a shared table, nobody else does.
 */
@Tag("kernel")
class DeclaredTablesControllerTest {

    @TempDir Path base;
    Path data;
    MockMvc mvc;
    Principal admin = new Principal("ada", List.of("admin"), null);
    Principal alice = new Principal("alice", List.of("files-user"), null);
    Principal bob = new Principal("bob", List.of("files-user"), null);
    Principal rita = new Principal("rita", List.of("no-roots"), null);

    @RestControllerAdvice
    static class Refusals {
        @ExceptionHandler(DrishtiException.class)
        ResponseEntity<String> refuse(DrishtiException e) {
            int code = switch (e.errorCode()) {
                case FORBIDDEN -> 403;
                case ENTITY_NOT_FOUND -> 404;
                case PROPOSAL_CONFLICT -> 409;
                default -> 400;
            };
            return ResponseEntity.status(HttpStatus.valueOf(code)).body(e.getMessage());
        }
    }

    @BeforeEach
    void server() throws Exception {
        Path lakes = Files.createDirectories(base.resolve("lakes"));
        data = Files.createDirectories(base.resolve("data"));
        Files.writeString(lakes.resolve("files.yaml"), "lake: files\nmanaged: false\nroot: " + data + "\n");
        Files.writeString(data.resolve("sales.csv"), "desk,qty\nA,1\nB,2\nA,3\n");
        RoleStore roles = Mockito.mock(RoleStore.class);
        SecurityProperties props = new SecurityProperties(true, null, null, Map.of(), null, null, null, null, null, null, null, null, null);
        RoleCatalog catalog = new RoleCatalog(props, roles);
        Mockito.when(roles.find("files-user")).thenReturn(java.util.Optional.of(role("files-user", "sources:declare:files")));
        Mockito.when(roles.find("no-roots")).thenReturn(java.util.Optional.of(role("no-roots")));
        Entitlements entitlements = new Entitlements(props, null, catalog);
        Files.createDirectories(base.resolve("content"));
        DeclaredTables store = new DeclaredTables(new FileContentStore(base.resolve("content")), () -> SourceRoots.read(lakes, k -> null), Clock.systemUTC(), 0, 0);
        mvc = MockMvcBuilders.standaloneSetup(new DeclaredTablesController(entitlements, () -> store)).setControllerAdvice(new Refusals()).build();
    }

    private static RoleDefinition role(String name, String... permissions) {
        return new RoleDefinition(name, "", List.of("*"), false, false, false, false, false, true, true, false, false, null, "", Set.of(), false, Set.of(permissions));
    }

    private String declare(Principal who, String body) throws Exception {
        return mvc.perform(post("/api/v1/tables/external").requestAttr(Principal.ATTRIBUTE, who).contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn().getResponse().getContentAsString();
    }

    private static final String SALES = "{\"name\":\"sales\",\"root\":\"files\",\"path\":\"sales.csv\",\"says\":\"one row per sale\"}";

    @Test
    void inspectShowsTheSchemaAndATypedPreview() throws Exception {
        mvc.perform(post("/api/v1/sources/inspect").requestAttr(Principal.ATTRIBUTE, alice).contentType(MediaType.APPLICATION_JSON)
                .content("{\"root\":\"files\",\"path\":\"sales.csv\",\"rows\":2}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.format").value("csv")).andExpect(jsonPath("$.columns[1].type").value("integer"))
                .andExpect(jsonPath("$.preview.length()").value(2)).andExpect(jsonPath("$.preview[0].qty").value(1));
    }

    @Test
    void theOwnerDeclaresListsPreviewsRefreshesAndDeletes() throws Exception {
        mvc.perform(post("/api/v1/tables/external").requestAttr(Principal.ATTRIBUTE, alice).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"sales\",\"root\":\"files\",\"path\":\"sales.csv\",\"types\":{\"qty\":\"string\"}}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("personal:sales")).andExpect(jsonPath("$.columns.qty").value("string"));
        mvc.perform(get("/api/v1/tables/external").requestAttr(Principal.ATTRIBUTE, alice)).andExpect(jsonPath("$.tables.length()").value(1));
        mvc.perform(get("/api/v1/tables/external/sales/preview").param("rows", "3").requestAttr(Principal.ATTRIBUTE, alice)).andExpect(status().isOk())
                .andExpect(jsonPath("$.preview[2].qty").value("3"));
        mvc.perform(post("/api/v1/tables/external/sales/refresh").requestAttr(Principal.ATTRIBUTE, alice)).andExpect(status().isOk())
                .andExpect(jsonPath("$.drifted").value(true));                                 // qty was kept as string: the file says integer
        mvc.perform(post("/api/v1/tables/external/sales/refresh").param("accept", "true").requestAttr(Principal.ATTRIBUTE, alice)).andExpect(status().isOk())
                .andExpect(jsonPath("$.drifted").value(false)).andExpect(jsonPath("$.columns.qty").value("integer"));
        Files.writeString(data.resolve("sales.csv"), "desk,price\nA,1.5\n");
        String drift = mvc.perform(post("/api/v1/tables/external/sales/refresh").requestAttr(Principal.ATTRIBUTE, alice)).andExpect(status().isOk())
                .andExpect(jsonPath("$.drifted").value(true)).andReturn().getResponse().getContentAsString();
        assertThat(drift).contains("qty").doesNotContain(base.toString());
        mvc.perform(delete("/api/v1/tables/external/sales").requestAttr(Principal.ATTRIBUTE, alice)).andExpect(status().isOk());
        mvc.perform(delete("/api/v1/tables/external/sales").requestAttr(Principal.ATTRIBUTE, alice)).andExpect(status().isNotFound());
        assertThat(data.resolve("sales.csv")).exists();
    }

    @Test
    void anotherPersonSeesAndTouchesNothingOfIt() throws Exception {
        declare(alice, SALES);
        mvc.perform(get("/api/v1/tables/external").requestAttr(Principal.ATTRIBUTE, bob)).andExpect(jsonPath("$.tables.length()").value(0));
        mvc.perform(get("/api/v1/tables/external/sales/preview").requestAttr(Principal.ATTRIBUTE, bob)).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/tables/external/sales/refresh").requestAttr(Principal.ATTRIBUTE, bob)).andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/tables/external/sales").requestAttr(Principal.ATTRIBUTE, bob)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/tables/external").requestAttr(Principal.ATTRIBUTE, alice)).andExpect(jsonPath("$.tables.length()").value(1));
    }

    @Test
    void aRoleWithoutTheRootsPermissionIsRefusedNamingIt() throws Exception {
        for (String url : List.of("/api/v1/sources/inspect", "/api/v1/tables/external")) {
            String words = mvc.perform(post(url).requestAttr(Principal.ATTRIBUTE, rita).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"sales\",\"root\":\"files\",\"path\":\"sales.csv\"}")).andExpect(status().isForbidden()).andReturn().getResponse().getContentAsString();
            assertThat(words).contains("sources:declare:files");
        }
        mvc.perform(get("/api/v1/tables/external").requestAttr(Principal.ATTRIBUTE, rita)).andExpect(jsonPath("$.tables.length()").value(0));
    }

    @Test
    void aTraversalIsRefusedWithoutAServerPath() throws Exception {
        Files.writeString(base.resolve("secret.csv"), "a\n1\n");
        for (String path : List.of("../secret.csv", "/etc/passwd", "a/../../secret.csv", "file:///etc/passwd", "~/x.csv", "..%2fsecret.csv")) {
            String words = mvc.perform(post("/api/v1/sources/inspect").requestAttr(Principal.ATTRIBUTE, alice).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"root\":\"files\",\"path\":\"" + path + "\"}")).andExpect(status().is4xxClientError()).andReturn().getResponse().getContentAsString();
            assertThat(words).doesNotContain(base.toString());
            assertThat(declare(alice, "{\"name\":\"t\",\"root\":\"files\",\"path\":\"" + path + "\"}")).doesNotContain(base.toString());
        }
        mvc.perform(get("/api/v1/tables/external").requestAttr(Principal.ATTRIBUTE, alice)).andExpect(jsonPath("$.tables.length()").value(0));
    }

    @Test
    void anAdministratorPublishesASharedTableAndEveryoneSeesItButOnlyHeChangesIt() throws Exception {
        mvc.perform(post("/api/v1/tables/external").requestAttr(Principal.ATTRIBUTE, alice).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"shared.sales\",\"scope\":\"shared\",\"root\":\"files\",\"path\":\"sales.csv\"}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/tables/external").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"shared.sales\",\"scope\":\"shared\",\"root\":\"files\",\"path\":\"sales.csv\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.scope").value("shared")).andExpect(jsonPath("$.id").value("shared.sales"));
        mvc.perform(get("/api/v1/tables/external").requestAttr(Principal.ATTRIBUTE, bob)).andExpect(jsonPath("$.tables.length()").value(1))
                .andExpect(jsonPath("$.tables[0].scope").value("shared"));
        mvc.perform(delete("/api/v1/tables/external/shared.sales").param("scope", "shared").requestAttr(Principal.ATTRIBUTE, bob)).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/tables/external/shared.sales/refresh").param("scope", "shared").requestAttr(Principal.ATTRIBUTE, bob)).andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/tables/external/shared.sales").param("scope", "shared").requestAttr(Principal.ATTRIBUTE, admin)).andExpect(status().isOk());
    }

    @Test
    void aNameTakenAndABadScopeAreRefusedInWords() throws Exception {
        declare(alice, SALES);
        mvc.perform(post("/api/v1/tables/external").requestAttr(Principal.ATTRIBUTE, alice).contentType(MediaType.APPLICATION_JSON).content(SALES))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/v1/tables/external").param("scope", "personal:bob").requestAttr(Principal.ATTRIBUTE, alice)).andExpect(status().isBadRequest());
    }
}
