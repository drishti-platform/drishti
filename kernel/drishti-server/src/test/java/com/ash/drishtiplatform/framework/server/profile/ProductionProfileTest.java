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
package com.ash.drishtiplatform.framework.server.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

/**
 * The production profile (docs/admin/PRODUCTION_STANDARD.md, section 1): a safe configuration starts, and each unsafe setting is refused by
 * one line that names the setting and the fix. Nothing is refused outside production.
 */
@Tag("kernel")
class ProductionProfileTest {

    @TempDir Path dir;
    Map<String, Object> safe;

    @BeforeEach
    void safeSet() throws IOException {
        Path licence = Files.writeString(dir.resolve("engines-licence.yaml"), "licence:\n  products: [var]\n");
        Path access = Files.createDirectories(dir.resolve("access"));
        Files.writeString(access.resolve("licence.yaml"), "licence: {}\n");
        safe = new java.util.LinkedHashMap<>(Map.of(
                "drishti.profile", "production",
                "drishti.security.enabled", "true",
                "drishti.security.secret", "a-production-secret-of-at-least-32-bytes",
                "drishti.identity.seed-admin", "false",
                "drishti.sources.plugins.demo.enabled", "false",
                "drishti.engine-lib.trust", "pinned",
                "drishti.engine-lib.licence", licence.toString(),
                "drishti.access.dir", access.toString(),
                "drishti.identity.database-url", "jdbc:postgresql://db.bank.internal:5432/drishti",
                "drishti.production.tls", "proxy"));
        safe.put("drishti.home", dir.resolve("release").toString());
        safe.put("drishti.config.dir", dir.resolve("release/config").toString());     // named here: an earlier test's server start publishes its own into the JVM's system properties
        safe.put("drishti.site.dir", dir.resolve("etc-drishti").toString());
        safe.put("drishti.data.dir", dir.resolve("srv-data").toString());
        // R15: the captures a module's engine files declare, each with the setting its root names first (neutral names: any module's)
        safe.put("drishti.sample.official.enabled", "true");
        safe.put("drishti.sample.official.root", "${lake.sample.official.root:${DRISHTI_DELTA_ROOT:/demo}}");
        safe.put("drishti.partner.flows.official.enabled", "true");
        safe.put("drishti.partner.flows.official.root", "${lake.partner.official.root:${DRISHTI_DELTA_ROOT:/demo}}");
        safe.put("lake.sample.official.root", dir.resolve("srv-official").toString());               // R15: the official results' own roots
        safe.put("lake.partner.official.root", dir.resolve("srv-official").toString());
    }

    /** R15: the official results have a root of their own under production; the demo lake's variable is no fallback. */
    @Test
    void theOfficialResultsNeedARootOfTheirOwn() {
        assertOne(refusals(m -> m.remove("lake.sample.official.root")), "lake.sample.official.root is not set");
        assertOne(refusals(m -> m.put("lake.partner.official.root", " ")), "lake.partner.official.root is not set");
        assertOne(refusals(m -> {
            m.remove("lake.sample.official.root");
            m.put("DRISHTI_DELTA_ROOT", dir.resolve("demo-delta").toString());          // the demo variable does not stand in
        }), "lake.sample.official.root is not set");
        assertEquals(List.of(), refusals(m -> {                                         // the capture off, or the module off: nothing to publish
            m.remove("lake.sample.official.root");
            m.put("drishti.sample.official.enabled", "false");
        }));
        assertEquals(List.of(), refusals(m -> {
            m.remove("lake.sample.official.root");
            m.remove("lake.partner.official.root");
            // no module that publishes official results is on: its engine file, the only place the captures' switches come from, is absent
            m.remove("drishti.sample.official.enabled");
            m.remove("drishti.partner.flows.official.enabled");
        }));
    }

    /** R14: a pack is never bound to a lake; tables are bound by name. */
    @Test
    void aPackLakeBindingIsRetired() {
        List<String> lines = refusals(m -> m.put("pack.sample-pack.lake", "risk"));
        assertOne(lines, "pack.sample-pack.lake");
        assertTrue(lines.get(0).contains("retired") && lines.get(0).contains("uri:"), lines.get(0));
        assertEquals(List.of(), refusals(m -> m.put("pack.sample-pack.lake", "")));
        Map<String, Object> dev = new java.util.LinkedHashMap<>(Map.of("pack.sample-pack.lake", "risk"));
        assertEquals(List.of(), ProductionProfile.refusals(env(dev)));                  // development and demo keep the binding
    }

    /** P2: a secret published in the repositories (drills, development starts) is refused, however long; its value is never in the line. */
    @Test
    void aPublishedSecretIsRefused() throws IOException {
        String launcher = Files.readString(Path.of(System.getProperty("basedir", ".")).resolve("../../tools/launch/devsecrets.py"));
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"DRISHTI_(TOKEN|SESSION|NET)_SECRET\":\\s*\"([^\"]+)\"").matcher(launcher);
        int seen = 0;
        while (m.find()) {                                                               // the drift guard: every development secret is listed
            seen++;
            String value = m.group(2);
            for (String key : List.of("drishti.security.secret", "DRISHTI_SESSION_SECRET")) {
                List<String> lines = refusals(x -> x.put(key, value));
                assertOne(lines, "published");
                assertTrue(lines.get(0).contains(key) && !lines.get(0).contains(value), "the line names " + key + " and never the value");
            }
        }
        assertEquals(3, seen, "tools/launch/devsecrets.py spells three secrets");
        assertEquals(List.of(), refusals(x -> x.put("DRISHTI_SESSION_SECRET", "a-session-secret-of-this-site-alone-0123")));
    }

    /** R2: the server's address has one name; the retired ones refuse and name their replacement. */
    @Test
    void aRetiredNameOfTheServersAddressIsRefused() {
        for (Map.Entry<String, String> e : ProductionProfile.RETIRED_NAMES.entrySet()) {
            List<String> lines = refusals(m -> m.put(e.getKey(), "http://h:1"));
            assertOne(lines, e.getKey());
            assertTrue(lines.get(0).contains("rename it to " + e.getValue()), lines.get(0));
        }
        assertEquals(List.of(), refusals(m -> m.put("DRISHTI_SERVER", "http://h:1")));
    }

    /** Pre-gate S3: the data folder is named, absolute and outside the release. */
    @Test
    void theDataFolderMustBeNamedAndOutsideTheRelease() {
        assertOne(refusals(m -> m.put("drishti.data.dir", "")), "drishti.data.dir is not set");      // blank: surefire sets the property for the run
        assertOne(refusals(m -> m.put("drishti.data.dir", "data")), "relative path");
        assertOne(refusals(m -> m.put("drishti.data.dir", dir.resolve("release/data").toString())), "inside the release folder");
    }

    private StandardEnvironment env(Map<String, Object> m) {
        StandardEnvironment e = new StandardEnvironment();
        e.getPropertySources().addFirst(new MapPropertySource("test", m));
        return e;
    }

    private List<String> refusals(Consumer<Map<String, Object>> change) {
        Map<String, Object> m = new java.util.LinkedHashMap<>(safe);
        change.accept(m);
        return ProductionProfile.refusals(env(m));
    }

    @Test
    void aSafeConfigurationIsNotRefused() {
        assertEquals(List.of(), ProductionProfile.refusals(env(safe)));
    }

    @Test
    void theProcessorStartsWithSafeSettingsAndSetsTheSafeDefaults() {
        StandardEnvironment e = env(safe);
        new ProductionProfileProcessor().postProcessEnvironment(e, new SpringApplication());
        assertEquals("true", e.getProperty("drishti.defaults.secure"));
        assertEquals("false", e.getProperty("drishti.defaults.open"));
    }

    @Test
    void theProcessorRefusesWithOneLinePerUnsafeSetting() {
        Map<String, Object> m = new java.util.LinkedHashMap<>(safe);
        m.put("drishti.security.enabled", "false");
        m.put("drishti.sources.plugins.demo.enabled", "true");
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> new ProductionProfileProcessor().postProcessEnvironment(env(m), new SpringApplication()));
        String[] lines = e.getMessage().split("\n");
        assertEquals(3, lines.length, e.getMessage());
        assertTrue(lines[0].contains("2 settings are unsafe"));
        assertTrue(lines[1].contains("drishti.security.enabled") && lines[1].contains("Fix:"));
        assertTrue(lines[2].contains("drishti.sources.plugins.demo.enabled") && lines[2].contains("Fix:"));
    }

    @Test
    void developmentAndDemoAreNeverRefused() {
        for (String profile : new String[] {"", "demo"}) {
            Map<String, Object> open = new java.util.LinkedHashMap<>();
            open.put("drishti.profile", profile);
            open.put("drishti.security.enabled", "false");
            open.put("drishti.identity.seed-admin", "true");
            assertEquals(List.of(), ProductionProfile.refusals(env(open)));
            StandardEnvironment e = env(open);
            new ProductionProfileProcessor().postProcessEnvironment(e, new SpringApplication());
            assertEquals("true", e.getProperty("drishti.defaults.open"));
        }
    }

    @Test
    void theSpringProfileProdIsProduction() {
        StandardEnvironment e = env(Map.of());
        e.setActiveProfiles("prod");
        assertTrue(ProductionProfile.production(e));
        assertTrue(ProductionProfile.refusals(e).size() >= 5);
    }

    /** Pre-gate B2: a name outside the one list (config/profiles/profile-names.json) refuses the start, never an open server. */
    @Test
    void anUnknownProfileNameRefusesTheStart() {
        for (String typo : new String[] {"prodution", "live", "Production2"}) {
            Map<String, Object> m = new java.util.LinkedHashMap<>(Map.of("drishti.profile", typo, "drishti.security.enabled", "false"));
            IllegalStateException e = assertThrows(IllegalStateException.class,
                    () -> new ProductionProfileProcessor().postProcessEnvironment(env(m), new SpringApplication()), typo);
            assertTrue(e.getMessage().contains("not a profile name") && e.getMessage().contains("production (or prod)")
                    && e.getMessage().contains("development (or blank)") && e.getMessage().contains("demo"), e.getMessage());
        }
        for (String known : new String[] {"production", "PROD", " Production ", "demo", "development", ""}) {
            ProductionProfile.name(env(Map.of("drishti.profile", known)));          // known spellings never refuse
        }
        assertEquals("production", ProductionProfile.name(env(Map.of("drishti.profile", "prod"))));
        assertEquals("development", ProductionProfile.name(env(Map.of("drishti.profile", ""))));
    }

    @Test
    void signInOffIsRefused() {
        assertOne(refusals(m -> m.put("drishti.security.enabled", "false")), "drishti.security.enabled");
    }

    @Test
    void aModulesDeclaredDemoSwitchIsRefusedOnlyUnderProduction() {      // a module's manifest: settings.production-off [{key, why}]
        java.util.Map<String, String> declared = java.util.Map.of("drishti.module.sample.synthetic", "demo records would be published. Fix: remove it");
        org.springframework.mock.env.MockEnvironment on = new org.springframework.mock.env.MockEnvironment()
                .withProperty("drishti.profile", "production").withProperty("drishti.module.sample.synthetic", "true");
        assertEquals(List.of("drishti.module.sample.synthetic is on: demo records would be published. Fix: remove it"), ProductionProfile.moduleRefusals(on, declared));
        org.springframework.mock.env.MockEnvironment dev = new org.springframework.mock.env.MockEnvironment().withProperty("drishti.module.sample.synthetic", "true");
        assertEquals(List.of(), ProductionProfile.moduleRefusals(dev, declared));
    }

    @Test
    void aShortOrMissingTokenSecretIsRefused() {
        assertOne(refusals(m -> m.put("drishti.security.secret", "short")), "drishti.security.secret");
        assertOne(refusals(m -> m.remove("drishti.security.secret")), "drishti.security.secret");
    }

    @Test
    void theBuiltInAdministratorIsRefused() {
        assertEquals(2, refusals(m -> m.put("drishti.identity.seed-admin", "true")).size());   // the built-in name and no password of its own
        List<String> own = refusals(m -> {
            m.put("drishti.identity.seed-admin", "true");
            m.put("drishti.identity.seed-username", "alice-admin");
            m.put("drishti.identity.seed-password", "a-first-admin-password-9");
        });
        assertEquals(List.of(), own);                                                               // a first administrator of your own is allowed
        assertOne(refusals(m -> {
            m.put("drishti.identity.seed-admin", "true");
            m.put("drishti.identity.seed-username", "alice-admin");
            m.put("drishti.identity.seed-password", "drishti-dev-admin123");
        }), "drishti.identity.seed-password");
    }

    @Test
    void demoUsersAreRefused() {
        assertOne(refusals(m -> m.put("drishti.identity.seed-demo-users", "true")), "drishti.identity.seed-demo-users");
    }

    @Test
    void theDemoSourceIsRefused() {
        assertOne(refusals(m -> m.put("drishti.sources.plugins.demo.enabled", "true")), "drishti.sources.plugins.demo.enabled");
    }

    @Test
    void developmentSwitchesAreRefused() {
        assertOne(refusals(m -> m.put("drishti.modules.dev", "true")), "drishti.modules.dev");
        assertOne(refusals(m -> m.put("drishti.rachana.studio-save", "true")), "drishti.rachana.studio-save");
        assertOne(refusals(m -> m.put("springdoc.api-docs.enabled", "true")), "springdoc.api-docs.enabled");
    }

    @Test
    void folderTrustAndAMissingLicenceAreRefused() {
        assertOne(refusals(m -> m.put("drishti.engine-lib.trust", "folder")), "drishti.engine-lib.trust");
        assertOne(refusals(m -> m.put("drishti.engine-lib.licence", dir.resolve("none.yaml").toString())), "drishti.engine-lib.licence");
        assertOne(refusals(m -> m.put("drishti.access.dir", dir.resolve("nowhere").toString())), "licence file is missing");
    }

    @Test
    void aClusterNodeOnPlainHttpIsRefusedUnlessAMeshIsDeclared() throws IOException {
        Path net = Files.createDirectories(dir.resolve("net"));
        Files.writeString(net.resolve("node.yaml"), "enabled: true\nadvertise-url: http://10.0.0.5:18480\n");
        assertOne(refusals(m -> m.put("drishti.net.dir", net.toString())), "plain HTTP");
        assertEquals(List.of(), refusals(m -> {
            m.put("drishti.net.dir", net.toString());
            m.put("drishti.production.net-tls", "mesh");
        }));
        Files.writeString(net.resolve("node.yaml"), "enabled: true\nadvertise-url: https://node1.bank.internal:18480\n");
        assertEquals(List.of(), refusals(m -> m.put("drishti.net.dir", net.toString())));
        Files.writeString(net.resolve("node.yaml"), "enabled: true\n");            // pre-gate S6: no advertise-url advertises http without server.ssl
        assertOne(refusals(m -> m.put("drishti.net.dir", net.toString())), "no advertise-url");
    }

    @Test
    void sqliteWithAClusterIsRefused() throws IOException {
        Path net = Files.createDirectories(dir.resolve("net"));
        Files.writeString(net.resolve("node.yaml"), "enabled: true\nadvertise-url: https://node1.bank.internal:18480\n");
        assertOne(refusals(m -> {
            m.put("drishti.identity.database-url", "jdbc:sqlite:/x/drishti.db");
            m.put("drishti.net.dir", net.toString());
        }), "drishti.identity.database-url");
        assertEquals(List.of(), refusals(m -> m.put("drishti.identity.database-url", "jdbc:sqlite:/x/drishti.db")));   // one node: allowed
    }

    @Test
    void plainHttpMustBeStated() {
        assertOne(refusals(m -> m.put("drishti.site.dir", "")), "drishti.site.dir is not set");
        assertOne(refusals(m -> {
            m.put("drishti.home", dir.resolve("rel").toString());
            m.put("drishti.config.dir", dir.resolve("rel/config").toString());
            m.put("drishti.site.dir", dir.resolve("rel/config").toString());
        }), "release's configuration folder");
        assertOne(refusals(m -> {
            m.put("drishti.home", dir.resolve("rel/drishti").toString());
            m.put("drishti.config.dir", dir.resolve("rel/drishti/config").toString());
            m.put("drishti.site.dir", dir.resolve("rel/drishti/site").toString());
        }), "inside the release folder");
        assertOne(refusals(m -> m.remove("drishti.production.tls")), "TLS is not stated");
        assertEquals(List.of(), refusals(m -> {
            m.remove("drishti.production.tls");
            m.put("server.ssl.enabled", "true");
        }));
    }

    private static void assertOne(List<String> lines, String names) {
        assertEquals(1, lines.size(), lines.toString());
        assertTrue(lines.get(0).contains(names) && lines.get(0).contains("Fix:") && !lines.get(0).contains("\n"), lines.get(0));
    }
}
