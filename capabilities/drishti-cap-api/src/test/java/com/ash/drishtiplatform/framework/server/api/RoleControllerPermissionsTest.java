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
package com.ash.drishtiplatform.framework.server.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.RoleStore;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.RoleCatalog;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** The role editor's API: the permission choices include the source roots, a role is saved with one and refused for an unknown root. */
@Tag("kernel")
class RoleControllerPermissionsTest {

    Principal admin = new Principal("ada", List.of("admin"), null);
    MockMvc mvc;
    RoleStore store = Mockito.mock(RoleStore.class);

    @RestControllerAdvice
    static class Refusals {
        @ExceptionHandler(DrishtiException.class)
        ResponseEntity<String> refuse(DrishtiException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @BeforeEach
    void setUp() {
        SecurityProperties props = new SecurityProperties(true, null, null, Map.of(), null, null, null, null, null, null, null, null, null);
        RoleCatalog catalog = new RoleCatalog(props, store);
        catalog.registerFamily("sources:declare:", () -> Set.of("files", "reports"));
        UserService users = Mockito.mock(UserService.class);
        Mockito.when(store.save(Mockito.any(), Mockito.any(), Mockito.any())).thenAnswer(i -> i.getArgument(0));
        mvc = MockMvcBuilders.standaloneSetup(new RoleController(catalog, users, new Entitlements(props, null, catalog))).setControllerAdvice(new Refusals()).build();
    }

    @Test
    void theEditorIsOfferedTheRootsAsChoices() throws Exception {
        mvc.perform(get("/api/v1/admin/role-definitions/permissions").requestAttr(Principal.ATTRIBUTE, admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.families['sources:declare:'].length()").value(2)).andExpect(jsonPath("$.grantable").value(
                        org.hamcrest.Matchers.hasItems("modules:install", "sources:upload", "quality:release", "issues:manage", "sources:declare:files", "sources:declare:reports")));
    }

    @Test
    void aRoleIsSavedWithTheUploadPermission() throws Exception {
        mvc.perform(put("/api/v1/admin/role-definitions/uploader").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"kinds\":[\"*\"],\"permissions\":[\"sources:upload\"]}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.permissions[0]").value("sources:upload"));
    }

    @Test
    void aRoleIsSavedWithOneRootAndRefusedForAnUnknownOne() throws Exception {
        mvc.perform(put("/api/v1/admin/role-definitions/reader").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"kinds\":[\"*\"],\"permissions\":[\"sources:declare:files\"]}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.permissions[0]").value("sources:declare:files"));
        mvc.perform(put("/api/v1/admin/role-definitions/reader").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"kinds\":[\"*\"],\"permissions\":[\"sources:declare:nope\"]}")).andExpect(status().isBadRequest())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("not a configured source root")));
    }
}
