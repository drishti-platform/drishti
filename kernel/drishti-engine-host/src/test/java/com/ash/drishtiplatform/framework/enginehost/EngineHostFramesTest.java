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

import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.Frames;
import com.ash.drishtiplatform.framework.testkit.EngineFaultJar;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The host's frames as a hosted engine sees them (engine API 0.1.11): the host gives each instance the frames it names, before init; none means {@code Frames.NONE}. */
@Tag("kernel")
class EngineHostFramesTest {

    @Test
    void anInstanceSeesTheFramesTheHostNamedForItsEngine(@TempDir Path root) throws Exception {
        EngineHost host = EngineSlicesTest.host(root, 40 * TableFilesHostedTest.MB, "        memory-share: 0.1\n", "        memory-share: 0.1\n");
        Set<String> forEngine = ConcurrentHashMap.newKeySet();
        Frames mine = new Frames() {
            @Override
            public Run plan(String planJson) throws EngineException {
                throw new EngineException("ENG-3009", EngineException.Kind.REFUSED, planJson);
            }
        };
        host.frames(h -> {
            forEngine.add(h.id());
            return mine;
        });
        try {
            host.start();
            assertThat(host.require(EngineFaultJar.FAULTY).context().frames()).isSameAs(mine);
            assertThat(forEngine).contains(EngineFaultJar.FAULTY);
        } finally {
            host.close();
        }
    }

    @Test
    void withoutFramesAnInstanceHasNoneAndEveryCallIsEng7012(@TempDir Path root) throws Exception {
        EngineHost host = EngineSlicesTest.host(root, 40 * TableFilesHostedTest.MB, "        memory-share: 0.1\n", "        memory-share: 0.1\n");
        try {
            host.start();
            Frames f = host.require(EngineFaultJar.FAULTY).context().frames();
            assertThat(f).isSameAs(Frames.NONE);
            try {
                f.plan("{}");
                throw new AssertionError("expected ENG-7012");
            } catch (EngineException e) {
                assertThat(e.code()).isEqualTo("ENG-7012");
            }
        } finally {
            host.close();
        }
    }
}
