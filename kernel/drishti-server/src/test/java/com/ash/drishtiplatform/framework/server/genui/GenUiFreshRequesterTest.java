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
package com.ash.drishtiplatform.framework.server.genui;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.identity.User;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.server.collab.Principals;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * KG-P fix 5: at a decision the requester is judged by their rights as they are now. A role removed after they asked counts at once, though
 * the principals cache (one minute) still holds the old roles; a user deleted meanwhile is nobody.
 */
@Tag("kernel")
class GenUiFreshRequesterTest {

    static User user(String name, String... roles) {
        Instant t = Instant.parse("2026-12-01T00:00:00Z");
        return new User(name, name, null, null, Set.of(roles), true, false, "hash", 0, null, t, t, null, null, Set.of());
    }

    @Test
    void aRoleRemovedAfterAskingCountsAtTheDecision() {
        UserService users = Mockito.mock(UserService.class);
        AtomicReference<User> ada = new AtomicReference<>(user("ada", "admin"));
        Mockito.when(users.find("ada")).thenAnswer(i -> Optional.ofNullable(ada.get()));
        Principals principals = new Principals(users, Mockito.mock(Entitlements.class));
        assertThat(principals.of("ada").roles()).containsExactly("admin");      // cached when she asked

        ada.set(user("ada", "analyst"));                                         // the role is removed afterwards
        assertThat(principals.of("ada").roles()).as("the cache alone is stale").containsExactly("admin");
        GenUiServiceActions.People people = GenUiServiceConfiguration.fresh(principals);
        assertThat(people.now("ada").roles()).as("the decision reads her as she is now").containsExactly("analyst");
        assertThat(GenUiServiceActions.holds(people.now("ada"), java.util.List.of("admin"))).isFalse();

        ada.set(null);                                                            // deleted meanwhile
        assertThat(people.now("ada")).isNull();
    }
}
