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
package com.ash.drishtiplatform.framework.packs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

/** An unknown DRISHTI_PACKS name refuses the start under the production profile (one line) and is only reported elsewhere. */
@Tag("kernel")
class UnknownPackProductionTest {

    private static final Map<String, String> FAILED = Map.of("astrology", "no pack 'astrology': looked in the site's packs (DRS-1041)",
            "broken", "syntax error in pack.yaml");

    private static StandardEnvironment env(String profile) {
        StandardEnvironment e = new StandardEnvironment();
        e.getPropertySources().addFirst(new MapPropertySource("t", Map.of("drishti.profile", profile)));
        return e;
    }

    @Test
    void productionRefusesAnUnknownNameInOneLine() {
        StandardEnvironment env = env("production");
        assertThatThrownBy(() -> PackEnvironmentPostProcessor.refuseUnknownInProduction(env, List.of("core", "astrology"), FAILED))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("astrology").hasMessageNotContaining("\n");
    }

    @Test
    void productionStillStartsWithABrokenButKnownPack() {
        StandardEnvironment env = env("prod");
        PackEnvironmentPostProcessor.refuseUnknownInProduction(env, List.of("core", "broken"), FAILED);
    }

    @Test
    void developmentAndDemoOnlyReport() {
        for (String profile : new String[] {"", "demo", "development"}) {
            StandardEnvironment env = env(profile);
            PackEnvironmentPostProcessor.refuseUnknownInProduction(env, List.of("astrology"), FAILED);
        }
        assertThat(FAILED).containsKey("astrology");
    }
}
