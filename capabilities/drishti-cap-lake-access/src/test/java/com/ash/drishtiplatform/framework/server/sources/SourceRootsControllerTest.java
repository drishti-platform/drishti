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
 */
package com.ash.drishtiplatform.framework.server.sources;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.framework.common.sources.SourceRoots;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.RoleStore;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.RoleCatalog;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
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

/** The source roots API over HTTP: list as administrator, add as administrator, a non-administrator refused, a traversal refused. */
@Tag("kernel")
class SourceRootsControllerTest {

    @TempDir Path base;
    Path lakes;
    Path data;
    MockMvc mvc;
    Principal admin = new Principal("ada", List.of("admin"), null);
    Principal analyst = new Principal("bob", List.of("analyst"), null);

    /** What the server's exception handler does for these two codes. */
    @RestControllerAdvice
    static class Refusals {
        @ExceptionHandler(DrishtiException.class)
        ResponseEntity<String> refuse(DrishtiException e) {
            return ResponseEntity.status(e.errorCode() == ErrorCode.FORBIDDEN ? HttpStatus.FORBIDDEN : HttpStatus.BAD_REQUEST).body(e.getMessage());
        }
    }

    @BeforeEach
    void server() throws Exception {
        lakes = Files.createDirectories(base.resolve("lakes"));
        data = Files.createDirectories(base.resolve("data"));
        Files.writeString(lakes.resolve("files.yaml"), "lake: files\nmanaged: false\nroot: " + data + "\ndescription: shared files\n");
        Files.writeString(lakes.resolve("main.yaml"), "lake: main\nroot: " + base.resolve("main-data") + "\n");
        SecurityProperties props = new SecurityProperties(true, null, null, Map.of("analyst", new SecurityProperties.Role(List.of("*"), false, false, false,
                false, false, false, false, false)), null, null, null, null, null, null, null, null, null);
        Entitlements e = new Entitlements(props, null, new RoleCatalog(props, Mockito.mock(RoleStore.class)));
        mvc = MockMvcBuilders.standaloneSetup(new SourceRootsController(e, () -> lakes, () -> k -> null,
                () -> new SourceRoots.Reserved(Map.of("the data folder", base.resolve("server-data"))))).setControllerAdvice(new Refusals()).build();
    }

    @Test
    void anAdministratorListsTheRootsOnly() throws Exception {
        mvc.perform(get("/api/v1/admin/sources/roots").requestAttr(Principal.ATTRIBUTE, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.roots.length()").value(1)).andExpect(jsonPath("$.roots[0].name").value("files"))
                .andExpect(jsonPath("$.roots[0].permission").value("sources:declare:files")).andExpect(jsonPath("$.refused").isEmpty());
    }

    @Test
    void aNonAdministratorIsRefusedTheAdminListAndSeesNoFolderInHers() throws Exception {
        mvc.perform(get("/api/v1/admin/sources/roots").requestAttr(Principal.ATTRIBUTE, analyst)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/sources/roots").requestAttr(Principal.ATTRIBUTE, analyst)).andExpect(status().isOk())
                .andExpect(jsonPath("$.roots.length()").value(0));
        mvc.perform(get("/api/v1/sources/roots").requestAttr(Principal.ATTRIBUTE, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.roots[0].name").value("files")).andExpect(jsonPath("$.roots[0].folder").doesNotExist());
    }

    @Test
    void anAdministratorAddsARootAndItIsListed() throws Exception {
        String body = "{\"name\":\"reports\",\"root\":\"" + Files.createDirectories(base.resolve("reports-folder")).toString().replace("\\", "\\\\") + "\",\"description\":\"monthly\"}";
        mvc.perform(post("/api/v1/admin/sources/roots").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("reports"));
        assertThat(Files.readString(lakes.resolve("reports.yaml"))).contains("managed: false");
        mvc.perform(get("/api/v1/admin/sources/roots").requestAttr(Principal.ATTRIBUTE, admin)).andExpect(jsonPath("$.roots.length()").value(2));
    }

    @Test
    void aNonAdministratorCannotAddAndNothingIsWritten() throws Exception {
        String body = "{\"name\":\"sneaky\",\"root\":\"" + data + "\"}";
        mvc.perform(post("/api/v1/admin/sources/roots").requestAttr(Principal.ATTRIBUTE, analyst).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        assertThat(lakes.resolve("sneaky.yaml")).doesNotExist();
    }

    @Test
    void aTraversalOrARelativeFolderOrABadNameIsRefusedAndNothingIsWritten() throws Exception {
        for (String[] bad : new String[][] {{"x", "../etc"}, {"x", "data/relative"}, {"../x", "$"}, {"a/b", "$"}, {"x", "s3://bucket/p"}, {"x", "/"}}) {
            String root = bad[1].equals("$") ? data.toString() : bad[1];
            mvc.perform(post("/api/v1/admin/sources/roots").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"" + bad[0] + "\",\"root\":\"" + root + "\"}")).andExpect(status().isBadRequest());
        }
        try (var files = Files.list(lakes)) {
            assertThat(files.map(f -> f.getFileName().toString()).toList()).containsExactlyInAnyOrder("files.yaml", "main.yaml");
        }
        assertThat(base.resolveSibling("x.yaml")).doesNotExist();
    }

    @Test
    void aRootOverTheDataFolderOrAManagedLakeOrAPersonalFolderIsRefusedAndNothingIsWritten() throws Exception {
        Files.createDirectories(base.resolve("main-data"));
        Files.createDirectories(base.resolve("server-data/declared"));
        Files.createDirectories(base.resolve("else/personal/ann"));
        for (Path bad : List.of(base.resolve("server-data"), base.resolve("server-data/declared"), base.resolve("main-data"), base, base.resolve("else/personal/ann"))) {
            mvc.perform(post("/api/v1/admin/sources/roots").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"nope\",\"root\":\"" + bad.toString().replace("\\", "\\\\") + "\"}")).andExpect(status().isBadRequest());
        }
        assertThat(lakes.resolve("nope.yaml")).doesNotExist();
    }

    @Test
    void aLiteralCredentialIsRefusedWithoutEchoingIt() throws Exception {
        String body = "{\"name\":\"leaky\",\"root\":\"" + data + "\",\"storage\":{\"secret-key\":\"s3cr3t-VALUE\"}}";
        String out = mvc.perform(post("/api/v1/admin/sources/roots").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
        assertThat(out).contains("storage.secret-key").doesNotContain("s3cr3t-VALUE");
    }
}
