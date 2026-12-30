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

import com.ash.drishtiplatform.framework.identity.ApiTokenStore;
import com.ash.drishtiplatform.framework.identity.PreferenceStore;
import com.ash.drishtiplatform.framework.identity.SessionStore;
import com.ash.drishtiplatform.framework.identity.User;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.identity.collab.InboxStore;
import com.ash.drishtiplatform.framework.identity.design.DesignService;
import com.ash.drishtiplatform.framework.server.collab.Principals;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** Every change of roles, enabled or existence tells the principals cache at once, single and batch alike (KG-P, before merge 5). */
@Tag("kernel")
class UserAdministrationRightsTest {

    final UserService users = Mockito.mock(UserService.class);
    final Principals principals = Mockito.mock(Principals.class);
    final UserAdministration admin = new UserAdministration(users, Mockito.mock(PackAccess.class), Mockito.mock(PreferenceStore.class),
            Mockito.mock(DesignService.class), Mockito.mock(InboxStore.class), Mockito.mock(ApiTokenStore.class), Mockito.mock(SessionStore.class));

    static User user(String name, boolean enabled) {
        Instant t = Instant.parse("2026-12-01T00:00:00Z");
        return new User(name, name, null, null, Set.of(), enabled, false, "hash", 0, null, t, t, null, null, Set.of());
    }

    @Test
    void theCacheForgetsTheUserAtOnce() {
        admin.principals(principals);
        Mockito.when(users.update(Mockito.any(), Mockito.eq("eve"), Mockito.any())).thenReturn(user("eve", true));
        Mockito.when(users.setEnabled("ada", "fay", false)).thenReturn(user("fay", false));
        Mockito.when(users.setRolesMany(Mockito.any(), Mockito.any())).thenReturn(List.of(user("gus", true), user("hal", true)));
        admin.update("ada", "eve", new UserService.Profile(null, null, null, Set.of("viewer"), null, null));
        admin.setEnabled("ada", "fay", false);
        admin.setRolesMany("ada", Map.of("gus", Set.of(), "hal", Set.of()));
        admin.delete("ada", " Ivy ");
        for (String n : List.of("eve", "fay", "gus", "hal", "ivy")) {
            Mockito.verify(principals).invalidate(n);
        }
    }
}
