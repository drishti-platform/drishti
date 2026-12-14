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

import com.ash.drishtiplatform.api.engine.Functions;
import com.ash.drishtiplatform.framework.testkit.EngineFaultJar;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The function catalogue as a hosted engine sees it (engine API 0.1.6): the host gives each instance the view it names, before init. */
@Tag("kernel")
class EngineHostFunctionsTest {

    @Test
    void anInstanceSeesTheCatalogueTheHostNamedForItsEngine(@TempDir Path root) throws Exception {
        EngineHost host = EngineSlicesTest.host(root, 40 * TableFilesHostedTest.MB, "        memory-share: 0.1\n", "        memory-share: 0.1\n");
        java.util.Set<String> forEngine = java.util.concurrent.ConcurrentHashMap.newKeySet();
        Functions mine = new Functions() {
            @Override
            public java.util.List<com.ash.drishtiplatform.api.engine.FunctionInfo> list() {
                return java.util.List.of();
            }

            @Override
            public Call function(String ref) throws com.ash.drishtiplatform.api.engine.EngineException {
                throw new com.ash.drishtiplatform.api.engine.EngineException("ENG-3006", com.ash.drishtiplatform.api.engine.EngineException.Kind.REFUSED, ref);
            }
        };
        host.functions(h -> {
            forEngine.add(h.id());
            return mine;
        });
        try {
            host.start();
            HostedEngine faulty = host.require(EngineFaultJar.FAULTY);
            assertThat(faulty.context().functions()).isSameAs(mine);
            assertThat(forEngine).contains(EngineFaultJar.FAULTY);
            assertThat(faulty.viewerOf("no-such-request")).isEmpty();
        } finally {
            host.close();
        }
    }

    @Test
    void withoutACatalogueAnInstanceHasNone(@TempDir Path root) throws Exception {
        EngineHost host = EngineSlicesTest.host(root, 40 * TableFilesHostedTest.MB, "        memory-share: 0.1\n", "        memory-share: 0.1\n");
        try {
            host.start();
            assertThat(host.require(EngineFaultJar.FAULTY).context().functions()).isSameAs(Functions.NONE);
        } finally {
            host.close();
        }
    }
}
