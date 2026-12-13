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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.common.sources.SourceRoots;
import com.ash.drishtiplatform.framework.identity.RoleDefinition;
import com.ash.drishtiplatform.framework.identity.RoleStore;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.RoleCatalog;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** {@code sources:declare:<root>} as a permission family: a role holds it for a configured root only, and a holder declares on that root and no other. */
@Tag("kernel")
class SourceRootPermissionTest {

    @TempDir Path base;
    Path lakes;
    RoleStore store = Mockito.mock(RoleStore.class);
    RoleCatalog catalog;
    Entitlements entitlements;
    MockMvc mvc;
    Principal admin = new Principal("ada", List.of("admin"), null);
    Principal reader = new Principal("rita", List.of("files-reader"), null);

    @BeforeEach
    void setUp() throws Exception {
        lakes = Files.createDirectories(base.resolve("lakes"));
        for (String n : List.of("files", "reports")) {
            Files.writeString(lakes.resolve(n + ".yaml"), "lake: " + n + "\nmanaged: false\nroot: " + Files.createDirectories(base.resolve(n + "-data")) + "\n");
            Files.writeString(base.resolve(n + "-data/a.csv"), "a\n1\n");
        }
        SecurityProperties props = new SecurityProperties(true, null, null, Map.of(), null, null, null, null, null, null, null, null, null);
        catalog = new RoleCatalog(props, store);
        entitlements = new Entitlements(props, null, catalog);
        SourceRootsController controller = new SourceRootsController(entitlements, () -> lakes, () -> k -> null,
                () -> new SourceRoots.Reserved(Map.of("the data folder", base.resolve("server-data"))));
        controller.registerPermissions(catalog);
        mvc = MockMvcBuilders.standaloneSetup(controller).build();
        Mockito.when(store.save(Mockito.any(), Mockito.any(), Mockito.any())).thenAnswer(i -> i.getArgument(0));
    }

    private RoleDefinition role(String... permissions) {
        return new RoleDefinition("files-reader", "", List.of("*"), false, false, false, false, false, true, true, false, false, null, "", Set.of(), false, Set.of(permissions));
    }

    private SourceRoots.Access access(Principal p) {
        return SourceRoots.access(entitlements.isAdmin(p), s -> entitlements.holds(p, s));
    }

    @Test
    void theRootsAreTheChoicesAndAreGrantable() {
        assertThat(catalog.choices("sources:declare:")).containsExactly("files", "reports");
        assertThat(catalog.grantable()).contains("var:system-baskets", "modules:install", "sources:declare:files", "sources:declare:reports");
    }

    @Test
    void aRoleHoldingOneRootDeclaresOnItAndIsRefusedOnAnother() throws Exception {
        catalog.save(role("sources:declare:files"), "ada");
        Mockito.when(store.find("files-reader")).thenReturn(java.util.Optional.of(role("sources:declare:files")));
        SourceRoots roots = SourceRoots.read(lakes, k -> null);
        assertThat(roots.resolve(access(reader), "files", "a.csv")).isEqualTo(base.resolve("files-data/a.csv").toRealPath());
        assertThatThrownBy(() -> roots.resolve(access(reader), "reports", "a.csv")).isInstanceOf(DrishtiException.class)
                .hasMessageContaining("sources:declare:reports");
        assertThat(roots.usableBy(access(reader))).extracting(r -> r.name()).containsExactly("files");
    }

    @Test
    void anUnknownRootIsRefusedInWordsAndNothingIsStored() {
        assertThatThrownBy(() -> catalog.save(role("sources:declare:nope"), "ada")).isInstanceOf(DrishtiException.class)
                .hasMessageContaining("sources:declare:nope").hasMessageContaining("not a configured source root").hasMessageContaining("files").hasMessageContaining("reports");
        assertThatThrownBy(() -> catalog.save(role("sources:declare:../etc"), "ada")).isInstanceOf(DrishtiException.class);
        assertThatThrownBy(() -> catalog.save(role("sources:declare:"), "ada")).isInstanceOf(DrishtiException.class);
        assertThatThrownBy(() -> catalog.save(role("sources:other"), "ada")).hasMessageContaining("not a permission");
        Mockito.verify(store, Mockito.never()).save(Mockito.any(), Mockito.any(), Mockito.any());
    }

    @Test
    void anAdministratorStillDeclaresOnEveryRoot() {
        SourceRoots roots = SourceRoots.read(lakes, k -> null);
        assertThat(roots.usableBy(access(admin))).hasSize(2);
        assertThat(roots.resolve(access(admin), "reports", "a.csv")).isNotNull();
    }

    @Test
    void theRoleHoldersListShowsOnlyTheirRoot() throws Exception {
        Mockito.when(store.find("files-reader")).thenReturn(java.util.Optional.of(role("sources:declare:files")));
        mvc.perform(get("/api/v1/sources/roots").requestAttr(Principal.ATTRIBUTE, reader)).andExpect(status().isOk())
                .andExpect(jsonPath("$.roots.length()").value(1)).andExpect(jsonPath("$.roots[0].name").value("files"));
    }
}
