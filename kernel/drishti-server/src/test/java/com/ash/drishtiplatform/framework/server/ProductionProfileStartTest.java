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
package com.ash.drishtiplatform.framework.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ash.drishtiplatform.framework.identity.UserService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * A server started under the production profile with safe settings seeds nobody: no development administrator, no demo users, no
 * default-password warning (docs/admin/PRODUCTION_STANDARD.md, "Identity and access"). Production only verifies the identity schema (rule
 * U1), so the identity database is made first from the schema file, as the database administrator does.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.profile=production", "drishti.production.tls=proxy",
        "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.identity.iterations=1000",
        "drishti.engine-lib.trust=pinned", "drishti.engine-lib.licence=${drishti.test.dir}/prodprofile-licence.yaml",
        "drishti.access.dir=${drishti.test.dir}/prodprofile-access", "lake.var.official.root=${drishti.test.dir}/prodprofile-official",
        "lake.ccr.official.root=${drishti.test.dir}/prodprofile-official", "drishti.site.dir=${drishti.test.dir}/prodprofile-site", "drishti.home=${drishti.test.dir}/prodprofile-home",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/prodprofile-identity/identity.db"})
class ProductionProfileStartTest {

    @org.junit.jupiter.api.BeforeAll
    static void licences() throws java.io.IOException {
        java.nio.file.Path root = TestRun.root();
        java.nio.file.Files.writeString(root.resolve("prodprofile-licence.yaml"), "licence:\n  products: [var]\n");
        java.nio.file.Files.createDirectories(root.resolve("prodprofile-access"));
        java.nio.file.Files.createDirectories(root.resolve("prodprofile-home"));
        java.nio.file.Files.writeString(root.resolve("prodprofile-access/licence.yaml"), "licence: {}\n");
        java.nio.file.Path db = java.nio.file.Files.createDirectories(root.resolve("prodprofile-identity")).resolve("identity.db");
        java.nio.file.Files.deleteIfExists(db);
        new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(new org.springframework.core.io.ByteArrayResource(
                com.ash.drishtiplatform.framework.identity.IdentitySchema.text(false).getBytes(java.nio.charset.StandardCharsets.UTF_8)))
                .execute(new org.springframework.jdbc.datasource.DriverManagerDataSource("jdbc:sqlite:" + db));
    }

    @Autowired UserService users;

    @Autowired(required = false) com.ash.drishtiplatform.framework.server.modules.ModuleNode modules;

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
            assertTrue(com.ash.drishtiplatform.framework.server.enginehost.ModuleEngines.read(id, m.sections()).problems().isEmpty(), id);
        }
        var needs = java.util.List.of(new com.ash.drishtiplatform.framework.server.enginehost.ModuleEngines.Need("banking", "var", true, ">=9.0"));
        String line = com.ash.drishtiplatform.framework.server.enginehost.ModuleEngines.check(needs, n -> "1.0.0", "lib/engines").refusals().get(0);
        assertTrue(com.ash.drishtiplatform.framework.server.profile.ProductionProfile.message(java.util.List.of(line))
                .contains("module banking requires the engine 'var', which is installed as 1.0.0 (found: 1.0.0; wanted: >=9.0)"));
    }

    @Test
    void startsSecureAndSeedsNobody() {
        assertEquals(0, users.list("").size());
        assertTrue(users.defaultPasswordUsers().isEmpty());
    }

    // ---- the start itself is refused (R2, R14, R15): the post-processor stops the start before any bean is built ----------------

    /** A bare application source (not a configuration class, so the test's own context is untouched): only the environment post-processors run before a refusal. */
    static class Bare {
    }

    private static String refusedStart(String... extra) {
        java.nio.file.Path root = TestRun.root();
        java.util.List<String> args = new java.util.ArrayList<>(java.util.List.of("--drishti.profile=production", "--drishti.production.tls=proxy",
                "--drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "--drishti.engine-lib.trust=pinned",
                "--drishti.engine-lib.licence=" + root.resolve("prodprofile-licence.yaml"), "--drishti.access.dir=" + root.resolve("prodprofile-access"),
                "--drishti.site.dir=" + root.resolve("prodprofile-site"), "--drishti.home=" + root.resolve("prodprofile-home"),
                "--drishti.data.dir=" + root.resolve("prodprofile-data"), "--lake.var.official.root=" + root.resolve("prodprofile-official"),
                "--lake.ccr.official.root=" + root.resolve("prodprofile-official"), "--drishti.identity.database-url=jdbc:sqlite:" + root.resolve("prodprofile-bare-identity/identity.db")));
        // an extra replaces the base option of the same name (a repeated command-line option is read as its values joined by commas)
        args.removeIf(a -> java.util.Arrays.stream(extra).anyMatch(x -> x.substring(0, x.indexOf('=') + 1).equals(a.substring(0, a.indexOf('=') + 1))));
        args.addAll(java.util.List.of(extra));
        org.springframework.boot.SpringApplication app = new org.springframework.boot.SpringApplication(Bare.class);
        app.setWebApplicationType(org.springframework.boot.WebApplicationType.NONE);
        try {
            app.run(args.toArray(new String[0])).close();
            return "";
        } catch (IllegalStateException e) {
            return String.valueOf(e.getMessage());
        }
    }

    @Test
    void aSafeBareStartIsNotRefused() {
        assertEquals("", refusedStart());
    }

    @Test
    void anUnsetOfficialRootRefusesTheStart() {
        // a module's engine file declares the capture and the setting its root names first (neutral names: any module's)
        String[] capture = {"--drishti.sample.official.enabled=true", "--drishti.sample.official.root=${lake.sample.official.root:/demo}"};
        String message = refusedStart(capture[0], capture[1], "--lake.sample.official.root=");
        assertTrue(message.contains("Drishti will not start under the production profile") && message.contains("lake.sample.official.root is not set"), message);
        assertEquals("", refusedStart("--drishti.sample.official.enabled=false", capture[1], "--lake.sample.official.root="));
        assertEquals("", refusedStart("--lake.sample.official.root="));                 // no module declares a capture: no rule
    }

    @Test
    void aPackLakeBindingRefusesTheStart() {
        String message = refusedStart("--pack.market-risk.lake=risk");
        assertTrue(message.contains("pack.market-risk.lake") && message.contains("retired"), message);
    }

    @Test
    void aRetiredServerNameRefusesTheStartAndNamesItsReplacement() {
        for (String old : new String[] {"DRISHTI_BACKEND_URL", "DRISHTI_SERVER_URL", "DRISHTI_NODE_URL", "DRISHTI_SIGNAL_URL"}) {
            String message = refusedStart("--" + old + "=http://h:1");
            assertTrue(message.contains(old) && message.contains("rename it to DRISHTI_SERVER"), message);
        }
        assertTrue(refusedStart("--DRISHTI_BACKEND_URLS=http://h:1").contains("rename it to DRISHTI_SERVERS"));
    }
}
