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
package com.ash.drishtiplatform.framework.enginehost;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A module's engines (VaR, exposure) attach after the host reads its folder, so an engine file that names one first finds no JAR and no
 * in-tree engine and is held as "not installed". Once the server knows the engine, the host stops listing it: a file of a built-in engine
 * is a switch file (and a route), never a hosted engine that is down (i9e: Admin showed six of them DOWN while their route was the engine).
 */
@Tag("kernel")
class BuiltInEngineFileTest {

    private static final String SWITCH_FILE = """
            drishti:
              engines:
                var:
                  enabled: true
            """;

    @Test
    void anEngineFileOfABuiltInEngineIsNotListedOnceTheServerKnowsTheEngine(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS, "var", SWITCH_FILE), null);
        AtomicBoolean known = new AtomicBoolean();      // false while the module has not attached its engines
        try (EngineHost host = new EngineHost(s, Fixtures.class.getClassLoader(), new EngineHost.Ports(Fixtures.items(), KindContracts.NONE,
                PackUses.NONE, Fixtures::where, new Outputs(null), null, Set.of("row-rules"), Function.identity(), id -> known.get() && id.equals("var"), null))) {
            host.start();
            assertThat(host.engines()).extracting(HostedEngine::id).contains("group-totals", "var");
            assertThat(host.engine("var")).isPresent();
            assertThat(host.engine("var").orElseThrow().state()).isEqualTo("not installed");

            known.set(true);                            // the module attached its engines
            assertThat(host.engines()).extracting(HostedEngine::id).containsExactly("group-totals", "wmean");
            assertThat(host.engine("var")).isEmpty();
            assertThat(host.engine("group-totals")).isPresent();
        }
    }

    @Test
    void anEngineWithAJarIsListedWhateverTheServerKnows(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        try (EngineHost host = new EngineHost(s, Fixtures.class.getClassLoader(), new EngineHost.Ports(Fixtures.items(), KindContracts.NONE,
                PackUses.NONE, Fixtures::where, new Outputs(null), null, Set.of("row-rules"), Function.identity(), id -> true, null))) {
            host.start();
            assertThat(host.engines()).extracting(HostedEngine::id).containsExactly("group-totals", "wmean");
        }
    }
}
