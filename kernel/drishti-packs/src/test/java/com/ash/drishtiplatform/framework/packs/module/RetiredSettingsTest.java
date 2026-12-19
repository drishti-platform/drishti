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
package com.ash.drishtiplatform.framework.packs.module;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

/**
 * The renames of the BI names cleanup (slices S3 and S4): a site that still sets an old `drishti.bi.*` key of the analytics, item, model or Rupaka settings, or one of
 * their environment variables, is told at start which key replaces it. Every row of the refusal list is tried alone.
 */
@Tag("kernel")
class RetiredSettingsTest {

    private static StandardEnvironment env(Map<String, Object> vars) {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().replace(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                new SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, vars));
        ConfigurationPropertySources.attach(env);
        return env;
    }

    private static List<String> lines(StandardEnvironment env) {
        return RetiredSettings.in(env);
    }

    @Test
    void theListIsNotEmptyAndEveryRowNamesAnOldAndANewSpelling() {
        List<RetiredSettings.Row> rows = RetiredSettings.rows();
        assertThat(rows).hasSizeGreaterThan(100);
        assertThat(rows).allSatisfy(r -> {
            assertThat(r.old()).matches("(drishti\\.bi(\\.[A-Za-z0-9-]+)*|DRISHTI_BI_[A-Z0-9_]+)");
            assertThat(r.use()).isNotBlank();
        });
        assertThat(rows.stream().filter(r -> r.kind().equals("key")).map(RetiredSettings.Row::use)).allMatch(u -> u.matches("drishti\\.(analytics|items|model|rupaka)\\..+"));
    }

    @Test
    void everyKeyRowAloneStopsTheStartAndNamesTheNewKey() {
        for (RetiredSettings.Row r : RetiredSettings.rows()) {
            if (!r.kind().equals("key")) {
                continue;
            }
            StandardEnvironment env = env(Map.of());
            env.getPropertySources().addFirst(new MapPropertySource("Config resource 'file [/srv/drishti/application.local.yaml]'", Map.of(r.old(), "x")));
            List<String> got = lines(env);
            assertThat(got).as(r.old()).hasSize(1);
            assertThat(got.get(0)).contains(r.old() + " (set in Config resource 'file [/srv/drishti/application.local.yaml]') is retired: use " + r.use());
        }
    }

    @Test
    void aKeyUnderARetiredFamilyHeadIsRefusedWithTheNewHeadAndTheSameTail() {
        StandardEnvironment env = env(Map.of());
        env.getPropertySources().addFirst(new MapPropertySource("commandLineArgs", Map.of("drishti.bi.query.a-future-key", "1")));
        assertThat(lines(env)).containsExactly("  drishti.bi.query.a-future-key (set in commandLineArgs) is retired: use drishti.analytics.query.a-future-key");
    }

    @Test
    void anEnvironmentVariableIsRefusedUnderItsOwnNameOnce() {
        assertThat(lines(env(Map.of("DRISHTI_BI_NODE", "n1")))).containsExactly("  DRISHTI_BI_NODE (set in environment) is retired: use DRISHTI_ANALYTICS_NODE");
        assertThat(lines(env(Map.of("DRISHTI_BI_DIR", "/x")))).containsExactly("  DRISHTI_BI_DIR (set in environment) is retired: use DRISHTI_ITEMS_DIR");
        assertThat(lines(env(Map.of("DRISHTI_BI_QUERY_STORE_MAX_GB", "9")))).hasSize(1);          // the name Spring binds to the old key
    }

    @Test
    void theRetiredSwitchHasNoSuccessorExceptTheModule() {
        StandardEnvironment env = env(Map.of("DRISHTI_BI_ENABLED", "false"));
        env.getPropertySources().addFirst(new MapPropertySource("commandLineArgs", Map.of("drishti.bi.enabled", "false")));
        List<String> got = lines(env);
        assertThat(got).hasSize(2).allSatisfy(l -> assertThat(l).contains("is retired: use the Rupaka module's own switch (Admin, Modules)"));
    }

    @Test
    void rupakasOldKeysAreRefusedWithTheirNewNamesAndItsNewKeysAreNot() {
        StandardEnvironment env = env(Map.of());
        env.getPropertySources().addFirst(new MapPropertySource("commandLineArgs", Map.of("drishti.bi.ai.model", "m", "drishti.bi.report.painter", "sutra")));
        assertThat(lines(env)).containsExactlyInAnyOrder(
                "  drishti.bi.ai.model (set in commandLineArgs) is retired: use drishti.rupaka.ai.model",
                "  drishti.bi.report.painter (set in commandLineArgs) is retired: use the Sutra painter, the report page's only painter (there is no setting of this name any more)");
        StandardEnvironment fresh = env(Map.of("DRISHTI_RUPAKA_REPORT_SERVER_PORT", "18990"));
        fresh.getPropertySources().addFirst(new MapPropertySource("commandLineArgs", Map.of("drishti.rupaka.ai.model", "m", "drishti.rupaka.report.chart-rows", "300")));
        assertThat(lines(fresh)).isEmpty();
    }

    @Test
    void theNewKeysAndTheProductsOwnFilesAreNotRefused() {
        StandardEnvironment env = env(Map.of("DRISHTI_ITEMS_DIR", "/x", "DRISHTI_ANALYTICS_NODE", "n"));
        env.getPropertySources().addFirst(new MapPropertySource("commandLineArgs", Map.of("drishti.analytics.query.store-dir", "/s", "drishti.rupaka.ai.model", "m")));
        env.getPropertySources().addLast(new MapPropertySource("Config resource 'class path resource [application.yaml]' via location 'optional:classpath:/application.yaml'", Map.of("drishti.bi.dir", "${x}")));
        assertThat(lines(env)).isEmpty();
    }
}
