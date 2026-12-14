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
package com.ash.drishtiplatform.framework.server.items;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.RoleDefinition;
import com.ash.drishtiplatform.framework.server.security.RoleCatalog;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** The permission names modules register are counted: one application context withdrawing them leaves them known to the others in the JVM. */
@Tag("kernel")
class ItemAccessAliasTest {

    private static final String NAME = "alias-test:author";

    @Test
    void aNameStaysKnownUntilTheLastRegistrationIsWithdrawn() {
        RoleCatalog roles = mock(RoleCatalog.class);
        RoleDefinition role = mock(RoleDefinition.class);
        Mockito.when(role.bi()).thenReturn(java.util.Set.of(ItemAccess.AUTHOR));
        Mockito.when(roles.find("author")).thenReturn(Optional.of(role));
        ItemAccess access = new ItemAccess(new SecurityProperties(true, null, null, null, null, null, null, null, null, null, null, null, null), roles);
        Principal p = new Principal("wes", List.of("author"));

        assertThrows(DrishtiException.class, () -> access.require(p, NAME));   // unknown name: no role holds it
        ItemAccess.alias(NAME, ItemAccess.AUTHOR);   // context A registers
        ItemAccess.alias(NAME, ItemAccess.AUTHOR);   // context B registers
        ItemAccess.unalias(NAME);                  // context A closes
        assertDoesNotThrow(() -> access.require(p, NAME));   // B still sees the name
        ItemAccess.unalias(NAME);                  // B closes
        assertThrows(DrishtiException.class, () -> access.require(p, NAME));
        ItemAccess.unalias(NAME);                  // an extra withdraw is harmless
        assertThrows(DrishtiException.class, () -> access.require(p, NAME));
    }
}
