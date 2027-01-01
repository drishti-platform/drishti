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
package com.ash.drishtiplatform.framework.server.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.ApiTokenStore;
import com.ash.drishtiplatform.framework.identity.PreferenceStore;
import com.ash.drishtiplatform.framework.identity.SessionStore;
import com.ash.drishtiplatform.framework.identity.User;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.identity.collab.InboxStore;
import com.ash.drishtiplatform.framework.identity.design.DesignService;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Characterisation of the user administration routes (KV-D1 finding 1.2): which stores each route touches, in which order, with which
 * names, and that a refused change touches none. Pinned before the side effects moved from the controller into
 * {@code UserAdministration}; only {@link #controller()} knows how the controller is built.
 */
@Tag("kernel")
class IdentityControllerSideEffectsTest {

    final Principal admin = new Principal("ada", List.of("admin"), null);
    final UserService users = Mockito.mock(UserService.class);
    final Entitlements entitlements = Mockito.mock(Entitlements.class);
    final PreferenceStore preferences = Mockito.mock(PreferenceStore.class);
    final PackAccess packAccess = Mockito.mock(PackAccess.class);
    final ApiTokenStore apiTokens = Mockito.mock(ApiTokenStore.class);
    final SessionStore sessions = Mockito.mock(SessionStore.class);
    final DesignService designs = Mockito.mock(DesignService.class);
    final InboxStore inbox = Mockito.mock(InboxStore.class);
    final Object[] all = {users, entitlements, preferences, packAccess, apiTokens, sessions, designs, inbox};
    MockMvc mvc;

    @RestControllerAdvice
    static class Refusals {
        @ExceptionHandler(DrishtiException.class)
        ResponseEntity<String> refuse(DrishtiException e) {
            return ResponseEntity.status(409).body(e.getMessage());
        }
    }

    IdentityController controller() {
        return new IdentityController(users, entitlements, new UserAdministration(users, packAccess, preferences, designs, inbox, apiTokens, sessions), packAccess,
                com.ash.drishtiplatform.framework.server.api.access.ApprovalPolicy.access("one", () -> 1));   // a sole administrator: changes run at once
    }

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(controller()).setControllerAdvice(new Refusals()).build();
    }

    static User user(String name, boolean enabled) {
        Instant t = Instant.parse("2026-12-01T00:00:00Z");
        return new User(name, name, null, null, Set.of("trader"), enabled, false, "hash", 0, null, t, t, null, null, Set.of());
    }

    @Test
    void createValidatesThePacksThenCreatesWithTheSettingsDefaultAndTouchesNoOtherStore() throws Exception {
        Mockito.when(users.forceChangeOnCreate()).thenReturn(true);
        Mockito.when(users.create(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.anyBoolean())).thenReturn(user("tina", true));
        mvc.perform(post("/api/v1/admin/users").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"tina\",\"desk\":\"FX\",\"password\":\"trader-pass-1\",\"packs\":[\"fx\"]}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.username").value("tina")).andExpect(jsonPath("$.passwordHash").doesNotExist());
        InOrder o = Mockito.inOrder(all);
        o.verify(entitlements).requireAdmin(admin);
        o.verify(packAccess).validate(Set.of("fx"));
        o.verify(users).create("ada", "tina", new UserService.Profile(null, null, "FX", Set.of(), null, Set.of("fx")), "trader-pass-1", true);
        Mockito.verifyNoInteractions(preferences, apiTokens, sessions, designs, inbox);
        Mockito.verify(packAccess, Mockito.never()).forget(Mockito.any());
    }

    @Test
    void createKeepsAnExplicitPasswordChangeChoice() throws Exception {
        Mockito.when(users.create(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.anyBoolean())).thenReturn(user("tina", true));
        mvc.perform(post("/api/v1/admin/users").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"tina\",\"roles\":[\"trader\"],\"password\":\"trader-pass-1\",\"mustChangePassword\":false}"))
                .andExpect(status().isCreated());
        Mockito.verify(users).create("ada", "tina", new UserService.Profile(null, null, null, Set.of("trader"), null, null), "trader-pass-1", false);
        Mockito.verify(users, Mockito.never()).forceChangeOnCreate();
    }

    @Test
    void anUpdateThatKeepsTheUserEnabledForgetsThePacksAndEndsNoSession() throws Exception {
        Mockito.when(users.update(Mockito.any(), Mockito.any(), Mockito.any())).thenReturn(user("tina", true));
        mvc.perform(put("/api/v1/admin/users/tina").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"desk\":\"Risk\",\"packs\":[\"risk\"]}")).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(true));
        InOrder o = Mockito.inOrder(all);
        o.verify(entitlements).requireAdmin(admin);
        o.verify(packAccess).validate(Set.of("risk"));
        o.verify(users).update("ada", "tina", new UserService.Profile(null, null, "Risk", null, null, Set.of("risk")));
        o.verify(packAccess).forget("tina");
        Mockito.verifyNoInteractions(sessions, preferences, apiTokens, designs, inbox);
    }

    @Test
    void anUpdateThatDisablesTheUserEndsTheirSessionsUnderTheStoredName() throws Exception {
        Mockito.when(users.update(Mockito.any(), Mockito.any(), Mockito.any())).thenReturn(user("tina", false));
        mvc.perform(put("/api/v1/admin/users/Tina").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false}")).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
        InOrder o = Mockito.inOrder(all);
        o.verify(users).update("ada", "Tina", new UserService.Profile(null, null, null, null, false, null));
        o.verify(packAccess).forget("Tina");
        o.verify(sessions).endAll("tina", "ada", "disabled");
        Mockito.verifyNoInteractions(preferences, apiTokens, designs, inbox);
    }

    @Test
    void disablingEndsTheSessionsAndEnablingEndsNone() throws Exception {
        Mockito.when(users.setEnabled("ada", "tina", false)).thenReturn(user("tina", false));
        Mockito.when(users.setEnabled("ada", "tina", true)).thenReturn(user("tina", true));
        mvc.perform(post("/api/v1/admin/users/tina/enabled").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false}")).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
        InOrder o = Mockito.inOrder(all);
        o.verify(entitlements).requireAdmin(admin);
        o.verify(users).setEnabled("ada", "tina", false);
        o.verify(sessions).endAll("tina", "ada", "disabled");
        mvc.perform(post("/api/v1/admin/users/tina/enabled").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true}")).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(true));
        Mockito.verify(sessions, Mockito.times(1)).endAll(Mockito.any(), Mockito.any(), Mockito.any());
        Mockito.verifyNoInteractions(preferences, apiTokens, designs, inbox);
        Mockito.verify(packAccess, Mockito.never()).forget(Mockito.any());
    }

    @Test
    void aPasswordResetEndsEverySessionOfTheUser() throws Exception {
        Mockito.when(users.resetPassword("ada", "tina", "new-pass-123")).thenReturn(user("tina", true));
        mvc.perform(post("/api/v1/admin/users/tina/password").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"new-pass-123\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.passwordHash").doesNotExist());
        InOrder o = Mockito.inOrder(all);
        o.verify(entitlements).requireAdmin(admin);
        o.verify(users).resetPassword("ada", "tina", "new-pass-123");
        o.verify(sessions).endAll("tina", "ada", "password reset");
        Mockito.verifyNoInteractions(preferences, apiTokens, designs, inbox);
        Mockito.verify(packAccess, Mockito.never()).forget(Mockito.any());
    }

    @Test
    void deletingForgetsEverythingOfTheUserInOrderAndEndsTheSessionsUnderTheNormalisedName() throws Exception {
        mvc.perform(delete("/api/v1/admin/users/ Tina ").requestAttr(Principal.ATTRIBUTE, admin)).andExpect(status().isNoContent());
        InOrder o = Mockito.inOrder(all);
        o.verify(entitlements).requireAdmin(admin);
        o.verify(users).delete("ada", " Tina ");
        o.verify(packAccess).forget(" Tina ");
        o.verify(preferences).forget(" Tina ");
        o.verify(designs).forget(" Tina ");
        o.verify(inbox).forget(" Tina ");
        o.verify(apiTokens).forget(" Tina ");
        o.verify(sessions).endAll("tina", "ada", "deleted");
        o.verifyNoMoreInteractions();
    }

    @Test
    void aRefusedChangeTouchesNoOtherStore() throws Exception {
        DrishtiException no = new DrishtiException(ErrorCode.LAST_ADMIN, "refused");
        Mockito.when(users.update(Mockito.any(), Mockito.any(), Mockito.any())).thenThrow(no);
        Mockito.when(users.setEnabled(Mockito.any(), Mockito.any(), Mockito.anyBoolean())).thenThrow(no);
        Mockito.when(users.resetPassword(Mockito.any(), Mockito.any(), Mockito.any())).thenThrow(no);
        Mockito.doThrow(no).when(users).delete(Mockito.any(), Mockito.any());
        mvc.perform(put("/api/v1/admin/users/drishti-dev-admin").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false}")).andExpect(status().isConflict());
        mvc.perform(post("/api/v1/admin/users/ada/enabled").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false}")).andExpect(status().isConflict());
        mvc.perform(post("/api/v1/admin/users/ada/password").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"x\"}")).andExpect(status().isConflict());
        mvc.perform(delete("/api/v1/admin/users/ada").requestAttr(Principal.ATTRIBUTE, admin)).andExpect(status().isConflict());
        Mockito.verifyNoInteractions(preferences, apiTokens, sessions, designs, inbox);
        Mockito.verify(packAccess, Mockito.never()).forget(Mockito.any());
    }

    @Test
    void packsThatDoNotValidateStopTheChangeBeforeTheUserService() throws Exception {
        DrishtiException no = new DrishtiException(ErrorCode.LAST_ADMIN, "unknown pack");
        Mockito.doThrow(no).when(packAccess).validate(Set.of("nope"));
        mvc.perform(post("/api/v1/admin/users").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"tina\",\"password\":\"trader-pass-1\",\"packs\":[\"nope\"]}")).andExpect(status().isConflict());
        mvc.perform(put("/api/v1/admin/users/tina").requestAttr(Principal.ATTRIBUTE, admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"packs\":[\"nope\"]}")).andExpect(status().isConflict());
        Mockito.verify(users, Mockito.never()).create(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.anyBoolean());
        Mockito.verify(users, Mockito.never()).update(Mockito.any(), Mockito.any(), Mockito.any());
        Mockito.verify(packAccess, Mockito.never()).forget(Mockito.any());
        Mockito.verifyNoInteractions(preferences, apiTokens, sessions, designs, inbox);
    }
}
