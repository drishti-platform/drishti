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
package com.ash.drishtiplatform.framework.packs.distribution;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.packs.edition.EditionEnvironmentPostProcessor;
import com.ash.drishtiplatform.lake.tck.TestRoots;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

/** The shipped Kalpana Studio distribution: GenUI on (the site's variable still wins), one data module, AI left to the site. */
@Tag("kernel")
class KalpanaStudioDistributionTest {

    private static final Path REPO = Path.of(TestRoots.repo());

    @Test
    void oneDataModuleAndGenUiOn() {
        Distribution d = Distributions.read(REPO.resolve("config/distributions/drishti.kalpana-studio.yaml"),
                REPO.resolve("config/distributions/kernel.yaml"),
                com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.source(REPO), REPO.resolve("config/packs"));
        assertThat(d.title()).isEqualTo("Drishti Kalpana Studio");
        assertThat(d.all()).isFalse();
        assertThat(d.modules()).containsExactly("reference_data");
        assertThat(d.packs()).contains("core");
        assertThat(d.spec().path("features").path("genui").asText()).isIn("on", "true");   // YAML may read a bare on as true
        assertThat(d.spec().path("features").has("ai")).isFalse();
        assertThat(EditionEnvironmentPostProcessor.featureMapping(REPO.resolve("config/distributions"), "server"))
                .containsEntry("genui", java.util.List.of("drishti.genui.enabled"));
    }

    @Test
    void theServerSettingIsPresetAndTheSitesVariableStillWins() {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        env.getPropertySources().addLast(new MapPropertySource("site", Map.of("drishti.distribution", "kalpana-studio",
                "drishti.distributions-dir", REPO.resolve("config/distributions").toString(),
                "drishti.packs.dir", REPO.resolve("config/packs").toString(), "drishti.home", REPO.toString(),
                // the modules a booted server publishes: the checkout's module folders (a build's shipped .dmods may not exist yet)
                com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.PROPERTY,
                com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.source(REPO).toProperty())));
        env.getPropertySources().addLast(new MapPropertySource("Config resource 'class path resource [application.yaml]' via location 'optional:classpath:/'",
                Map.of("drishti.genui.enabled", "${DRISHTI_GENUI_ENABLED:false}")));
        new EditionEnvironmentPostProcessor().postProcessEnvironment(env, new SpringApplication());
        assertThat(env.getProperty("drishti.genui.enabled")).isEqualTo("true");
        assertThat(env.getProperty("drishti.ai.enabled")).isNull();
        env.getPropertySources().addFirst(new MapPropertySource("variable", Map.of("DRISHTI_GENUI_ENABLED", "false")));
        assertThat(env.getProperty("drishti.genui.enabled")).isEqualTo("false");
    }
}
