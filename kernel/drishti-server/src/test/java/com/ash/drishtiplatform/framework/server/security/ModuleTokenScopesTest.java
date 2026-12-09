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
package com.ash.drishtiplatform.framework.server.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A module's {@code META-INF/drishti/token-scopes.yaml}: its read POSTs, scopes and person-only writes ({@code never:}) join the core's while
 * it is on, and none of them exists while it is off (the kernel names no module's route).
 */
@Tag("kernel")
class ModuleTokenScopesTest {

    @TempDir
    Path tmp;

    @Test
    void aModulesNeverListJoinsTheCoresOnlyWhileItIsOn() throws Exception {
        Path f = tmp.resolve("META-INF/drishti/token-scopes.yaml");
        Files.createDirectories(f.getParent());
        Files.writeString(f, """
                module: sample
                read-posts: [/api/v1/sample/what-if]
                never: ["POST /api/v1/sample/reload"]
                scopes:
                  "sample:write": {description: "keep your items", allow: [POST /api/v1/sample/items]}
                """);
        SecurityProperties core = new SecurityProperties(true, "s", null, null, null, List.of("/api/v1/x"), Map.of(), List.of("* /api/v1/auth/**"),
                null, null, null, null, null);
        try (URLClassLoader l = new URLClassLoader(new URL[] {tmp.toUri().toURL()}, null)) {
            SecurityProperties on = ModuleTokenScopes.merged(core, "sample"::equals, l);
            assertEquals(List.of("* /api/v1/auth/**", "POST /api/v1/sample/reload"), on.tokenNever());
            assertEquals(List.of("/api/v1/x", "/api/v1/sample/what-if"), on.tokenReadPosts());
            assertTrue(on.tokenScopes().containsKey("sample:write"));
            SecurityProperties off = ModuleTokenScopes.merged(core, id -> false, l);
            assertEquals(core.tokenNever(), off.tokenNever());
            assertEquals(core.tokenReadPosts(), off.tokenReadPosts());
        }
    }
}
