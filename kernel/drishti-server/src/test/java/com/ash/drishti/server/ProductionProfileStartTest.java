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
package com.ash.drishti.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ash.drishti.identity.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * A server started under the production profile with safe settings seeds nobody: no development administrator, no demo users, no
 * default-password warning (docs/admin/PRODUCTION_STANDARD.md, "Identity and access").
 */
@SpringBootTest(properties = {"drishti.profile=production", "drishti.production.tls=proxy",
        "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.identity.iterations=1000",
        "drishti.engine-lib.trust=pinned", "drishti.engine-lib.licence=${drishti.test.dir}/prodprofile-licence.yaml",
        "drishti.access.dir=${drishti.test.dir}/prodprofile-access", "drishti.site.dir=${drishti.test.dir}/prodprofile-site", "drishti.home=${drishti.test.dir}/prodprofile-home",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/prodprofile-${random.uuid}/identity.db"})
class ProductionProfileStartTest {

    @org.junit.jupiter.api.BeforeAll
    static void licences() throws java.io.IOException {
        java.nio.file.Path root = TestRun.root();
        java.nio.file.Files.writeString(root.resolve("prodprofile-licence.yaml"), "licence:\n  products: [var]\n");
        java.nio.file.Files.createDirectories(root.resolve("prodprofile-access"));
        java.nio.file.Files.createDirectories(root.resolve("prodprofile-home"));
        java.nio.file.Files.writeString(root.resolve("prodprofile-access/licence.yaml"), "licence: {}\n");
    }

    @Autowired UserService users;

    @Autowired(required = false) com.ash.drishti.server.modules.ModuleNode modules;

    /**
     * R8 (P18): the server above started, so the ready check passed: every loaded module's {@code compute.engines} is in the
     * {id, required, version} form and every required engine is installed within its range. A required engine that is missing or of the
     * wrong version refuses the start with the sentence below (the rule's own cases: ModuleEnginesTest).
     */
    @Test
    void loadedModulesNameTheirEnginesInTheNewFormAndTheyAreInstalled() {
        if (modules == null || modules.runtime() == null) {
            return;
        }
        for (String id : modules.runtime().loadedIds()) {
            var m = modules.runtime().loaded(id).orElseThrow().manifest();
            assertTrue(com.ash.drishti.server.enginehost.ModuleEngines.read(id, m.sections()).problems().isEmpty(), id);
        }
        var needs = java.util.List.of(new com.ash.drishti.server.enginehost.ModuleEngines.Need("banking", "var", true, ">=9.0"));
        String line = com.ash.drishti.server.enginehost.ModuleEngines.check(needs, n -> "1.0.0", "lib/engines").refusals().get(0);
        assertTrue(com.ash.drishti.server.profile.ProductionProfile.message(java.util.List.of(line))
                .contains("module banking requires the engine 'var', which is installed as 1.0.0 (found: 1.0.0; wanted: >=9.0)"));
    }

    @Test
    void startsSecureAndSeedsNobody() {
        assertEquals(0, users.list("").size());
        assertTrue(users.defaultPasswordUsers().isEmpty());
    }
}
