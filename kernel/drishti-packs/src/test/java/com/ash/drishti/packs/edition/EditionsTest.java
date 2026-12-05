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
package com.ash.drishti.packs.edition;

import com.ash.lake.tck.TestRoots;
import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishti.packs.PackPaths;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

/** The edition layer (docs/guides/ADMIN_GUIDE.md): the shipped risk edition file, the property layer and its place, the one default pack list. */
@Tag("module")
@Tag("module-genomics")
class EditionsTest {

    static final String PRODUCT_DEFAULTS = "Config resource 'class path resource [application.yaml]' via location 'optional:classpath:/'";

    static StandardEnvironment env(Map<String, Object> site, Map<String, Object> product) {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        env.getPropertySources().addLast(new MapPropertySource("site", site));
        env.getPropertySources().addLast(new MapPropertySource(PRODUCT_DEFAULTS, product));
        return env;
    }

    static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    @Test
    void theDefaultPacksAreEveryModulesPacks() {
        java.util.List<String> d = com.ash.drishti.packs.distribution.Distributions.defaultPacks(Path.of(TestRoots.repo(), "config", "distributions", "kernel.yaml"),
                com.ash.drishti.api.resolution.ModuleHomes.source(Path.of(TestRoots.repo())));
        assertThat(d).contains("core", "market-data", "trading", "counterparty-risk", "market-risk", "world-economy", "news-and-markets",
                "genomics-showcase", "protein-engineering", "us-equities", "funds", "gleif", "world-development", "central-banks", "gdelt-events")
                .doesNotContain("compute-demo");                                        // every module's pack is on by default (owner 2026-11-28); an example is not
        assertThat(d.indexOf("core")).isLessThan(d.indexOf("market-data"));        // the reference data module first: market-data packs extend core
        assertThat(d.indexOf("market-data")).isLessThan(d.indexOf("trading"));     // requirement order: market-data before the packs that extend it
        assertThat(Files.exists(Path.of(TestRoots.repo(), "config", "packs", "default-packs.yaml"))).as("no pack list beside the manifests").isFalse();
    }

    @Test
    void noEditionAddsNothingAndAllowsEverything() {
        StandardEnvironment env = env(map(), map("drishti.packs.enabled", "${DRISHTI_PACKS:default}"));
        new EditionEnvironmentPostProcessor().postProcessEnvironment(env, new SpringApplication());
        assertThat(env.getProperty("drishti.edition")).isEmpty();         // Drishti All: only the distribution facts, no filter
        assertThat(env.getProperty(EditionEnvironmentPostProcessor.INFO + ".id")).isEqualTo("drishti.all");
        Edition none = Editions.of(env);
        assertThat(none).isSameAs(Edition.NONE);
        assertThat(none.packAllowed("anything")).isTrue();
        assertThat(none.commandShown("FRTB")).isTrue();
        assertThat(none.wordOn("FORM")).isTrue();
        assertThat(none.datasetShown("trades-basic-trade")).isTrue();
        assertThat(none.adminPageShown("ai")).isTrue();
        assertThat(none.about()).isNull();
        assertThat(PackPaths.enabled(env)).isEqualTo(PackPaths.defaultEnabled(env));
    }

    @Test
    void aSitesOldEditionKeyStopsTheStartNamingTheNewWay() {
        StandardEnvironment env = env(map("drishti.edition", "risk"), map("drishti.packs.enabled", "${DRISHTI_PACKS:default}"));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new EditionEnvironmentPostProcessor().postProcessEnvironment(env, new SpringApplication()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("drishti.edition").hasMessageContaining("is retired");
    }

    @Test
    void aSitesOldFeedsPythonKeyStopsTheStartNamingDrishtiPython() {
        StandardEnvironment env = env(map("drishti.feeds.python", "/usr/bin/python3"), map("drishti.packs.enabled", "${DRISHTI_PACKS:default}"));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new EditionEnvironmentPostProcessor().postProcessEnvironment(env, new SpringApplication()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("drishti.feeds.python").hasMessageContaining("is retired")
                .hasMessageContaining("use drishti.python");
    }

    @Test
    void theServerKnowsOnlyTheLensNames() {
        StandardEnvironment env = env(map("drishti.lenses", "risk, world"), map());
        assertThat(Editions.lensNames(env)).containsExactly("risk", "world");
        assertThat(Editions.lensNames(env(map(), map()))).isEmpty();
    }
}
