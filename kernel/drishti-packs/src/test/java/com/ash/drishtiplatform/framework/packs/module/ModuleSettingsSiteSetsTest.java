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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

/**
 * A retired name counts as set wherever a site wrote it (RetiredNames.in, the one rule): the site's engine file, application.local.yaml, the
 * command line, system properties, and an environment variable Spring binds to the old key; never the product's own copies, and never an
 * environment variable a file names as a placeholder (DRISHTI_VAR_THREADS feeds the new key through the shipped engine file).
 */
@Tag("kernel")
class ModuleSettingsSiteSetsTest {

    private static StandardEnvironment env(Map<String, Object> vars) {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().replace(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                new org.springframework.core.env.SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, vars));
        // the shipped engine file, as Spring names it, with its placeholders
        env.getPropertySources().addLast(new MapPropertySource("Config resource 'class path resource [engines/var.yaml]' via location 'optional:classpath:engines/var.yaml'",
                Map.of("drishti.module.banking.var.threads", "${DRISHTI_VAR_THREADS:0}", "drishti.var.scenario-window", "250")));
        ConfigurationPropertySources.attach(env);
        return env;
    }

    @Test
    void anEnvironmentVariableAFileNamesAsAPlaceholderIsNotTheRetiredName() {
        StandardEnvironment env = env(Map.of("DRISHTI_VAR_THREADS", "4"));
        assertThat(env.getProperty("drishti.var.threads")).isEqualTo("4");      // Spring does read it so ...
        assertThat(ModuleSettingsEnvironmentPostProcessor.siteSets(env, "drishti.var.threads")).isNull();   // ... and it feeds the new key: not counted
    }

    @Test
    void anEnvironmentVariableSpringBindsToTheRetiredNameIsCountedInBothSpellings() {
        assertThat(ModuleSettingsEnvironmentPostProcessor.siteSets(env(Map.of("DRISHTI_VAR_RANK_RULE", "interpolated")), "drishti.var.rank-rule"))
                .isEqualTo("environment DRISHTI_VAR_RANK_RULE");
        assertThat(ModuleSettingsEnvironmentPostProcessor.siteSets(env(Map.of("DRISHTI_VAR_RANKRULE", "interpolated")), "drishti.var.rank-rule"))
                .isEqualTo("environment DRISHTI_VAR_RANKRULE");
    }

    @Test
    void theShippedCopyIsNeverTheSiteButTheSitesEngineFileIs() {
        StandardEnvironment env = env(Map.of());
        assertThat(ModuleSettingsEnvironmentPostProcessor.siteSets(env, "drishti.var.scenario-window")).as("the jar's copy").isNull();
        String site = "Config resource 'file [/srv/drishti/config/engines/var.yaml]' via location 'optional:file:/srv/drishti/config/engines/var.yaml'";
        env.getPropertySources().addFirst(new MapPropertySource(site, Map.of("drishti.var.scenario-window", "400")));
        assertThat(ModuleSettingsEnvironmentPostProcessor.siteSets(env, "drishti.var.scenario-window")).isEqualTo(site);
        env.getPropertySources().addFirst(new MapPropertySource(RetiredNames.MODULE_COPY + "[banking] engines/var.yaml", Map.of("drishti.var.confidence", "0.99")));
        assertThat(ModuleSettingsEnvironmentPostProcessor.siteSets(env, "drishti.var.confidence")).as("a module's shipped copy").isNull();
    }

    private static StandardEnvironment bare(Map<String, Object> vars) {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().replace(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                new org.springframework.core.env.SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, vars));
        ConfigurationPropertySources.attach(env);
        return env;
    }

    @Test
    void aPackagedModulesEngineFilePlaceholderIsNotTheRetiredName(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        // a module installed as a .dmod (a zip with engines/<engine>.yaml): its placeholder names the variable that feeds the new key
        java.nio.file.Path pkg = dir.resolve("banking-1.0.0.dmod");
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(pkg))) {
            z.putNextEntry(new java.util.zip.ZipEntry("engines/var.yaml"));
            z.write("drishti:\n  module:\n    banking:\n      var:\n        threads: ${DRISHTI_VAR_THREADS:0}\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            z.closeEntry();
        }
        StandardEnvironment env = bare(Map.of("DRISHTI_VAR_THREADS", "4", "DRISHTI_VAR_RANK_RULE", "interpolated"));
        assertThat(RetiredNames.in(env, java.util.List.of(dir)).whereSet("drishti.var.threads")).as("named by the package's engine file").isNull();
        assertThat(RetiredNames.in(env, java.util.List.of(dir)).whereSet("drishti.var.rank-rule")).as("named by no file: retired").isEqualTo("environment DRISHTI_VAR_RANK_RULE");
        assertThat(RetiredNames.in(env, java.util.List.of()).whereSet("drishti.var.threads")).as("without the package it would have been refused")
                .isEqualTo("environment DRISHTI_VAR_THREADS");
    }

    @Test
    void anUnpackedModulesEngineFilePlaceholderIsNotTheRetiredName(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        java.nio.file.Files.createDirectories(dir.resolve("engines"));
        java.nio.file.Files.writeString(dir.resolve("engines/var.yaml"), "drishti:\n  module:\n    banking:\n      var:\n        confidence: ${DRISHTI_VAR_CONFIDENCE:0.99}\n");
        assertThat(RetiredNames.in(bare(Map.of("DRISHTI_VAR_CONFIDENCE", "0.95")), java.util.List.of(dir)).whereSet("drishti.var.confidence")).isNull();
    }

    @Test
    void theRefusalNamesTheModuleKeyToUseInstead() throws Exception {
        com.fasterxml.jackson.databind.JsonNode m = new com.fasterxml.jackson.dataformat.yaml.YAMLMapper().readTree(
                "settings:\n  items:\n  - { key: var.rank-rule, type: string, retired: drishti.var.rank-rule }\n");
        java.util.List<String> lines = ModuleSettingsSchema.of("banking", m).retiredLines(k -> "environment DRISHTI_VAR_RANK_RULE");
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0)).contains("drishti.var.rank-rule").contains("drishti.module.banking.var.rank-rule");
    }

    @Test
    void aKeyWrittenInASiteFileIsStillFound() {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("site", Map.of("drishti.var.threads", "4")));
        ConfigurationPropertySources.attach(env);
        assertThat(ModuleSettingsEnvironmentPostProcessor.siteSets(env, "drishti.var.threads")).isEqualTo("site");
    }

    @Test
    void theRetiredR2RouteAndZeroCopyNamesStopTheStart() throws Exception {
        String yaml = """
                settings:
                  items:
                  - { key: var.route, type: string, retired: drishti.module.banking.var.path }
                  - { key: var.consumers.route, type: string, retired: drishti.module.banking.var.consumers.path }
                  - { key: exposure.route, type: string, retired: drishti.module.banking.exposure.path }
                  gone:
                  - var.zero-copy
                  - drishti.var.path
                  - drishti.var.zero-copy
                """;                                        // a fixture shaped like a module's manifest: the kernel's tests never open modules/
        com.fasterxml.jackson.databind.JsonNode m = new com.fasterxml.jackson.dataformat.yaml.YAMLMapper().readTree(yaml);
        ModuleSettingsSchema schema = ModuleSettingsSchema.of("banking", m);
        Map<String, String> set = Map.of(
                "drishti.module.banking.var.path", "engine", "drishti.module.banking.var.consumers.path", "engine",
                "drishti.module.banking.exposure.path", "engine", "drishti.module.banking.var.zero-copy", "on",
                "drishti.var.path", "engine", "drishti.var.zero-copy", "on");
        java.util.List<String> lines = schema.retiredLines(k -> set.containsKey(k) ? "site" : null);
        assertThat(lines).hasSize(set.size());
        assertThat(String.join("\n", lines)).contains("drishti.module.banking.var.route", "drishti.module.banking.var.consumers.route",
                "drishti.module.banking.exposure.route", "is retired and no longer exists");
        assertThatThrownBy(() -> RetiredNames.refuse(lines)).isInstanceOf(IllegalStateException.class).hasMessageContaining("var.path");
        assertThat(schema.retiredLines(k -> null)).as("nothing set: nothing refused").isEmpty();
    }
}
