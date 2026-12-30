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

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.identity.ApiTokenStore;
import com.ash.drishtiplatform.framework.identity.PreferenceStore;
import com.ash.drishtiplatform.framework.identity.SessionStore;
import com.ash.drishtiplatform.framework.identity.User;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.identity.collab.InboxStore;
import com.ash.drishtiplatform.framework.identity.design.DesignService;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** The one user-administration path (KV-D1 finding 1.2): one test per follow-up of an account change, called without the controller. */
@Tag("kernel")
class UserAdministrationTest {

    final UserService users = Mockito.mock(UserService.class);
    final PackAccess packAccess = Mockito.mock(PackAccess.class);
    final PreferenceStore preferences = Mockito.mock(PreferenceStore.class);
    final DesignService designs = Mockito.mock(DesignService.class);
    final InboxStore inbox = Mockito.mock(InboxStore.class);
    final ApiTokenStore apiTokens = Mockito.mock(ApiTokenStore.class);
    final SessionStore sessions = Mockito.mock(SessionStore.class);
    final UserAdministration admin = new UserAdministration(users, packAccess, preferences, designs, inbox, apiTokens, sessions);
    final UserService.Profile disable = new UserService.Profile(null, null, null, null, false, null);

    static User user(String name, boolean enabled) {
        Instant t = Instant.parse("2026-12-01T00:00:00Z");
        return new User(name, name, null, null, Set.of(), enabled, false, "hash", 0, null, t, t, null, null, Set.of());
    }

    @Test
    void sessionsEndWhenAnUpdateOrTheSwitchDisablesTheUser() {
        Mockito.when(users.update("ada", "Tina", disable)).thenReturn(user("tina", false));
        Mockito.when(users.setEnabled("ada", "tina", false)).thenReturn(user("tina", false));
        Mockito.when(users.setEnabled("ada", "tina", true)).thenReturn(user("tina", true));
        admin.update("ada", "Tina", disable);
        admin.setEnabled("ada", "tina", false);
        admin.setEnabled("ada", "tina", true);
        Mockito.verify(sessions, Mockito.times(2)).endAll("tina", "ada", "disabled");
        Mockito.verifyNoMoreInteractions(sessions);
    }

    @Test
    void sessionsEndWhenThePasswordIsReset() {
        User u = user("tina", true);
        Mockito.when(users.resetPassword("ada", "tina", "new-pass-123")).thenReturn(u);
        assertSame(u, admin.resetPassword("ada", "tina", "new-pass-123"));
        Mockito.verify(sessions).endAll("tina", "ada", "password reset");
    }

    @Test
    void sessionsEndWhenTheUserIsDeletedUnderTheNormalisedName() {
        admin.delete("ada", " Tina ");
        Mockito.verify(sessions).endAll("tina", "ada", "deleted");
    }

    @Test
    void packAccessForgetsTheUserAfterAnUpdateAndADeleteButNotACreate() {
        Mockito.when(users.update(Mockito.any(), Mockito.any(), Mockito.any())).thenReturn(user("tina", true));
        UserService.Profile packs = new UserService.Profile(null, null, null, null, null, Set.of("fx"));
        admin.create("ada", "tina", packs, "trader-pass-1", null);
        admin.update("ada", "tina", packs);
        admin.delete("ada", "tina");
        Mockito.verify(packAccess, Mockito.times(2)).validate(Set.of("fx"));
        Mockito.verify(packAccess, Mockito.times(2)).forget("tina");
        Mockito.verifyNoMoreInteractions(packAccess);
    }

    @Test
    void preferencesAreForgottenWhenTheUserIsDeleted() {
        admin.delete("ada", "tina");
        Mockito.verify(preferences).forget("tina");
    }

    @Test
    void designsAreForgottenWhenTheUserIsDeleted() {
        admin.delete("ada", "tina");
        Mockito.verify(designs).forget("tina");
    }

    @Test
    void theInboxIsForgottenWhenTheUserIsDeleted() {
        admin.delete("ada", "tina");
        Mockito.verify(inbox).forget("tina");
    }

    @Test
    void apiTokensAreForgottenWhenTheUserIsDeleted() {
        admin.delete("ada", "tina");
        Mockito.verify(apiTokens).forget("tina");
    }

    @Test
    void createUsesTheSettingWhenNoChoiceIsGiven() {
        Mockito.when(users.forceChangeOnCreate()).thenReturn(true);
        UserService.Profile p = new UserService.Profile(null, null, null, Set.of(), null, null);
        admin.create("ada", "tina", p, "trader-pass-1", null);
        admin.create("ada", "rita", p, "risk-pass-123", false);
        Mockito.verify(users).create("ada", "tina", p, "trader-pass-1", true);
        Mockito.verify(users).create("ada", "rita", p, "risk-pass-123", false);
    }

    @Test
    void aRefusalOfTheUserServiceLeavesEveryOtherStoreUntouched() {
        DrishtiException no = new DrishtiException(ErrorCode.LAST_ADMIN, "refused");
        Mockito.when(users.update(Mockito.any(), Mockito.any(), Mockito.any())).thenThrow(no);
        Mockito.when(users.setEnabled(Mockito.any(), Mockito.any(), Mockito.anyBoolean())).thenThrow(no);
        Mockito.when(users.resetPassword(Mockito.any(), Mockito.any(), Mockito.any())).thenThrow(no);
        Mockito.doThrow(no).when(users).delete(Mockito.any(), Mockito.any());
        assertSame(no, assertThrows(DrishtiException.class, () -> admin.update("ada", "ada", disable)));
        assertSame(no, assertThrows(DrishtiException.class, () -> admin.setEnabled("ada", "ada", false)));
        assertSame(no, assertThrows(DrishtiException.class, () -> admin.resetPassword("ada", "ada", "x")));
        assertSame(no, assertThrows(DrishtiException.class, () -> admin.delete("ada", "ada")));
        Mockito.verifyNoInteractions(preferences, designs, inbox, apiTokens, sessions);
        Mockito.verify(packAccess, Mockito.never()).forget(Mockito.any());
    }
}
