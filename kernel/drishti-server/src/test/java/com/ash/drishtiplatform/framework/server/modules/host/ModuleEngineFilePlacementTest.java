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
package com.ash.drishtiplatform.framework.server.modules.host;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.server.engines.EngineSwitches;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.MutablePropertySources;

/**
 * A module's own {@code engines/<id>.yaml} wins over the same file on the class path (the Risk engine jar's): it joins just above that shipped copy,
 * and Admin, Engines names it "shipped copy (module sample)". A file that is only on the class path stays below everything.
 */
@Tag("kernel")
class ModuleEngineFilePlacementTest {

    private static MutablePropertySources server() {
        MutablePropertySources s = new MutablePropertySources();
        s.addLast(new MapPropertySource("systemProperties", Map.of()));
        s.addLast(new MapPropertySource("Config resource 'class path resource [engines/var.yaml]' via location 'optional:classpath:engines/var.yaml'",
                Map.of("drishti.var.confidence", "0.95")));
        s.addLast(new MapPropertySource("Config resource 'class path resource [application.yaml]' via location 'optional:classpath:/'",
                Map.of("drishti.var.window", "250")));
        return s;
    }

    @Test
    void theModulesOwnFileWinsOverTheClassPathsCopyOfTheSameEngine() {
        MutablePropertySources s = server();
        MapPropertySource own = new MapPropertySource(EngineSwitches.moduleCopy("sample", "var.yaml"), Map.of("drishti.var.confidence", "0.99"));
        ModuleWiring.place(s, own, "var.yaml", true);
        assertThat(s.get(own.getName())).isSameAs(own);
        assertThat(s.precedenceOf(own)).isLessThan(s.precedenceOf(s.get("Config resource 'class path resource [engines/var.yaml]' via location 'optional:classpath:engines/var.yaml'")));
        String value = null;
        for (var ps : s) {
            if (ps.getProperty("drishti.var.confidence") != null) {
                value = String.valueOf(ps.getProperty("drishti.var.confidence"));
                break;
            }
        }
        assertThat(value).isEqualTo("0.99");
        assertThat(s.precedenceOf(own)).as("below the command line and system properties").isGreaterThan(s.precedenceOf(s.get("systemProperties")));
    }

    @Test
    void aFileOnlyTheClassPathHasStaysBelowEverything() {
        MutablePropertySources s = server();
        MapPropertySource jar = new MapPropertySource(EngineSwitches.moduleCopy("sample", "other.yaml"), Map.of("x", "1"));
        ModuleWiring.place(s, jar, "other.yaml", false);
        assertThat(s.precedenceOf(jar)).isEqualTo(s.size() - 1);
    }
}
