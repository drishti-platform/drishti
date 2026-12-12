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
import com.ash.drishtiplatform.framework.common.sources.UploadSpace;
import com.ash.drishtiplatform.framework.identity.RoleDefinition;
import com.ash.drishtiplatform.framework.identity.RoleStore;
import com.ash.drishtiplatform.framework.identity.content.FileContentStore;
import com.ash.drishtiplatform.framework.server.net.RunCluster;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.RoleCatalog;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import java.nio.charset.StandardCharsets;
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
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** The upload space over HTTP: a streamed upload, then a table declared on it; quota and name refusals in words; one person's alone; delete; the cluster refusal. */
@Tag("kernel")
class UploadsControllerTest {

    @TempDir Path base;
    MockMvc mvc;
    UploadsController uploads;
    DeclaredTables store;
    Principal alice = new Principal("alice", List.of("any"), null);
    Principal bob = new Principal("bob", List.of("any"), null);
    Principal carol = new Principal("carol", List.of("plain"), null);
    Principal admin = new Principal("ada", List.of("admin"), null);

    @RestControllerAdvice
    static class Refusals {
        @ExceptionHandler(DrishtiException.class)
        ResponseEntity<String> refuse(DrishtiException e) {
            int code = switch (e.errorCode()) {
                case FORBIDDEN -> 403;
                case ENTITY_NOT_FOUND -> 404;
                case PROPOSAL_CONFLICT -> 409;
                case PAYLOAD_TOO_LARGE -> 413;
                case ENGINE_OFF -> 503;
                default -> 400;
            };
            return ResponseEntity.status(HttpStatus.valueOf(code)).body(e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private void build(boolean clusterOn, boolean shared, boolean enabled) throws Exception {
        Path lakes = Files.createDirectories(base.resolve("lakes"));
        RoleStore roles = Mockito.mock(RoleStore.class);
        SecurityProperties props = new SecurityProperties(true, null, null, Map.of(), null, null, null, null, null, null, null, null, null);
        Mockito.when(roles.find("any")).thenReturn(java.util.Optional.of(new RoleDefinition("any", "", List.of("*"), false, false, false, false, false, true, true,
                false, false, null, "", Set.of(), false, Set.of(UploadsController.PERMISSION))));
        Mockito.when(roles.find("plain")).thenReturn(java.util.Optional.of(new RoleDefinition("plain", "", List.of("*"), false, false, false, false, false, true, true,
                false, false, null, "", Set.of(), false, Set.of())));
        Entitlements entitlements = new Entitlements(props, null, new RoleCatalog(props, roles));
        UploadSpace space = new UploadSpace(base.resolve("data/personal"), new UploadSpace.Limits(200, 300, 90, 30), Clock.systemUTC());
        Files.createDirectories(base.resolve("content"));
        store = new DeclaredTables(new FileContentStore(base.resolve("content")), () -> SourceRoots.read(lakes, k -> null).withPersonal(space), Clock.systemUTC(), 0, 0);
        RunCluster cluster = Mockito.mock(RunCluster.class);
        Mockito.when(cluster.on()).thenReturn(clusterOn);
        ObjectProvider<RunCluster> provider = Mockito.mock(ObjectProvider.class);
        Mockito.when(provider.getIfAvailable()).thenReturn(cluster);
        uploads = new UploadsController(entitlements, space, store, provider, enabled, shared);
        mvc = MockMvcBuilders.standaloneSetup(uploads, new DeclaredTablesController(entitlements, () -> store)).setControllerAdvice(new Refusals()).build();
    }

    @BeforeEach
    void server() throws Exception {
        build(false, false, true);
    }

    private org.springframework.test.web.servlet.ResultActions up(Principal who, String file, String body) throws Exception {
        return mvc.perform(post("/api/v1/uploads").param("file", file).requestAttr(Principal.ATTRIBUTE, who).contentType(MediaType.APPLICATION_OCTET_STREAM)
                .content(body.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void anUploadIsDeclaredAsAPersonalTableAndRead() throws Exception {
        up(alice, "sales.csv", "desk,qty\nA,1\nB,2\n").andExpect(status().isOk()).andExpect(jsonPath("$.name").value("sales.csv")).andExpect(jsonPath("$.root").value("personal"));
        mvc.perform(get("/api/v1/uploads").requestAttr(Principal.ATTRIBUTE, alice)).andExpect(jsonPath("$.files.length()").value(1))
                .andExpect(jsonPath("$.maxUserBytes").value(300)).andExpect(jsonPath("$.canUpload").value(true));
        mvc.perform(post("/api/v1/sources/inspect").requestAttr(Principal.ATTRIBUTE, alice).contentType(MediaType.APPLICATION_JSON)
                .content("{\"root\":\"personal\",\"path\":\"sales.csv\",\"rows\":2}")).andExpect(status().isOk()).andExpect(jsonPath("$.preview[1].qty").value(2));
        mvc.perform(post("/api/v1/tables/external").requestAttr(Principal.ATTRIBUTE, alice).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"sales\",\"root\":\"personal\",\"path\":\"sales.csv\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.id").value("personal:sales"));
        mvc.perform(get("/api/v1/tables/external/sales/preview").requestAttr(Principal.ATTRIBUTE, alice)).andExpect(status().isOk());
    }

    @Test
    void overTheQuotaAndTheFileLimitAreRefusedInWords() throws Exception {
        String row = "1,2\n";
        up(alice, "a.csv", "a,b\n" + row.repeat(40)).andExpect(status().isOk());         // 164 bytes
        String why = up(alice, "b.csv", "a,b\n" + row.repeat(40)).andExpect(status().isPayloadTooLarge()).andReturn().getResponse().getContentAsString();
        assertThat(why).contains("does not fit in your upload space").doesNotContain(base.toString());
        up(alice, "c.csv", "a,b\n" + row.repeat(60)).andExpect(status().isPayloadTooLarge());     // over 200 bytes for one file
        mvc.perform(get("/api/v1/uploads").requestAttr(Principal.ATTRIBUTE, alice)).andExpect(jsonPath("$.files.length()").value(1));
    }

    @Test
    void aBadNameIsRefusedWithoutAServerPath() throws Exception {
        for (String bad : List.of("../x.csv", "a/b.csv", ".h.csv", "x.exe")) {
            String why = up(alice, bad, "a,b\n1,2\n").andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
            assertThat(why).doesNotContain(base.toString());
        }
    }

    @Test
    void anotherPersonSeesAndDeletesNothing() throws Exception {
        up(alice, "mine.csv", "a,b\n1,2\n").andExpect(status().isOk());
        mvc.perform(get("/api/v1/uploads").requestAttr(Principal.ATTRIBUTE, bob)).andExpect(jsonPath("$.files.length()").value(0));
        mvc.perform(delete("/api/v1/uploads/mine.csv").requestAttr(Principal.ATTRIBUTE, bob)).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/sources/inspect").requestAttr(Principal.ATTRIBUTE, bob).contentType(MediaType.APPLICATION_JSON)
                .content("{\"root\":\"personal\",\"path\":\"mine.csv\"}")).andExpect(status().is4xxClientError());
        mvc.perform(get("/api/v1/uploads").requestAttr(Principal.ATTRIBUTE, alice)).andExpect(jsonPath("$.files.length()").value(1));
    }

    @Test
    void deleteIsRefusedWhileATableReadsTheFileUnlessForced() throws Exception {
        up(alice, "t.csv", "a,b\n1,2\n").andExpect(status().isOk());
        mvc.perform(post("/api/v1/tables/external").requestAttr(Principal.ATTRIBUTE, alice).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"t\",\"root\":\"personal\",\"path\":\"t.csv\"}")).andExpect(status().isOk());
        String why = mvc.perform(delete("/api/v1/uploads/t.csv").requestAttr(Principal.ATTRIBUTE, alice)).andExpect(status().isConflict()).andReturn().getResponse().getContentAsString();
        assertThat(why).contains("personal:t");
        mvc.perform(delete("/api/v1/uploads/t.csv").param("force", "true").requestAttr(Principal.ATTRIBUTE, alice)).andExpect(status().isOk())
                .andExpect(jsonPath("$.tablesAffected[0]").value("personal:t"));
        mvc.perform(get("/api/v1/uploads").requestAttr(Principal.ATTRIBUTE, alice)).andExpect(jsonPath("$.files.length()").value(0));
        up(alice, "u.csv", "a,b\n1,2\n").andExpect(status().isOk());
        mvc.perform(delete("/api/v1/uploads/u.csv").requestAttr(Principal.ATTRIBUTE, alice)).andExpect(status().isOk());
    }

    @Test
    void aSharedTableNeverReadsAnUploadSpace() throws Exception {
        up(admin, "s.csv", "a,b\n1,2\n").andExpect(status().isOk());
        mvc.perform(post("/api/v1/tables/external").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"s\",\"scope\":\"shared\",\"root\":\"personal\",\"path\":\"s.csv\"}")).andExpect(status().isBadRequest());
    }

    @Test
    void onAClusterNodeWithoutTheSharedFolderAnUploadIsRefusedInWords() throws Exception {
        build(true, false, true);
        String why = up(alice, "a.csv", "a,b\n1,2\n").andExpect(status().isServiceUnavailable()).andReturn().getResponse().getContentAsString();
        assertThat(why).contains("one node of a cluster").contains("drishti.sources.personal-shared");
        mvc.perform(get("/api/v1/uploads").requestAttr(Principal.ATTRIBUTE, alice)).andExpect(jsonPath("$.canUpload").value(false));
        build(true, true, true);
        up(alice, "a.csv", "a,b\n1,2\n").andExpect(status().isOk());
    }

    @Test
    void theSiteSwitchTurnsUploadsOff() throws Exception {
        build(false, false, false);
        up(alice, "a.csv", "a,b\n1,2\n").andExpect(status().isForbidden());
    }

    @Test
    void theSweepIsForAdministratorsAndKeepsAFileATableReads() throws Exception {
        up(alice, "a.csv", "a,b\n1,2\n").andExpect(status().isOk());
        mvc.perform(post("/api/v1/admin/uploads/sweep").requestAttr(Principal.ATTRIBUTE, alice)).andExpect(status().is4xxClientError());
        mvc.perform(post("/api/v1/admin/uploads/sweep").requestAttr(Principal.ATTRIBUTE, admin)).andExpect(status().isOk()).andExpect(jsonPath("$.deleted.length()").value(0));
    }

    @Test
    void uploadingNeedsTheGrantablePermissionAndAdministratorsHoldIt() throws Exception {
        String why = up(carol, "a.csv", "a,b\n1,2\n").andExpect(status().isForbidden()).andReturn().getResponse().getContentAsString();
        assertThat(why).contains("sources:upload").doesNotContain(base.toString());
        mvc.perform(get("/api/v1/uploads").requestAttr(Principal.ATTRIBUTE, carol)).andExpect(jsonPath("$.canUpload").value(false))
                .andExpect(jsonPath("$.refusal").value(org.hamcrest.Matchers.containsString("sources:upload")));
        up(admin, "a.csv", "a,b\n1,2\n").andExpect(status().isOk());
        mvc.perform(get("/api/v1/uploads").requestAttr(Principal.ATTRIBUTE, admin)).andExpect(jsonPath("$.canUpload").value(true));
    }
}
