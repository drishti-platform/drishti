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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.framework.identity.RoleDefinition;
import com.ash.drishtiplatform.framework.server.security.RoleCatalog;
import com.ash.drishtiplatform.framework.identity.RoleStore;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** The permission family {@code functions:<pack or engine>} beside {@code sources:declare:<root>}. */
@Tag("kernel")
class FunctionsPermissionTest {

    private static RoleCatalog catalog() {
        SecurityProperties props = new SecurityProperties(true, null, null, Map.of(), null, null, null, null, null, null, null, null, null);
        RoleCatalog c = new RoleCatalog(props, Mockito.mock(RoleStore.class));
        c.registerFamily("sources:declare:", () -> Set.of("files"));
        c.registerFamily("functions:", () -> Set.of("compute-demo"));
        return c;
    }

    @Test
    void theFamilyIsKnownAndWellFormedNamesAreStorable() {
        assertThat(RoleDefinition.PERMISSION_FAMILIES).containsExactly("sources:declare:", "functions:");
        assertThat(RoleDefinition.isPermission("functions:x")).isTrue();
        assertThat(RoleDefinition.isPermission("functions:")).isFalse();
        assertThat(RoleDefinition.isPermission("functions:Bad Name")).isFalse();
    }

    @Test
    void anOwnerThatDeclaresFunctionsIsGrantable() {
        catalog().requireGrantable(List.of("functions:compute-demo", "sources:declare:files"));
    }

    @Test
    void anUnknownOwnerIsRefusedInGenericWords() {
        assertThatThrownBy(() -> catalog().requireGrantable(List.of("functions:nope"))).isInstanceOf(DrishtiException.class)
                .hasMessageContaining("functions:nope").hasMessageContaining("not a configured functions:<name> name").hasMessageContaining("compute-demo");
    }

    @Test
    void theSourceRootWordsAreUnchanged() {
        assertThatThrownBy(() -> catalog().requireGrantable(List.of("sources:declare:nope"))).isInstanceOf(DrishtiException.class)
                .hasMessageContaining("which is not a configured source root; the roots are [files]");
    }
}
