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
package com.ash.drishtiplatform.framework.server.enginehost;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.enginehost.EngineHost;
import com.ash.drishtiplatform.framework.enginehost.EngineHostSettings;
import com.ash.drishtiplatform.framework.server.caches.MemoryBudget;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

/** i9b M1: the host's answer caches join the memory budget before the engines are made (the start order of the two ready listeners is free). */
@Tag("kernel")
class EngineAnswerCachesJoinTest {

    @Test
    void theJoinHappensBeforeTheEnginesAreMade(@TempDir Path root) throws Exception {
        EngineHostSettings s = EngineHostSettings.of(k -> null, root, Files.createDirectories(root.resolve("config")), root.resolve("data"));
        assertThat(s.answersBytes()).isEqualTo(40L << 20);
        EngineHost host = new EngineHost(s, getClass().getClassLoader(), new EngineHost.Ports(null, null, null, null, null, null, java.util.Set.of(),
                java.util.function.Function.identity(), id -> false, null));
        assertThat(host.answerCaches()).as("no engine scanned yet").isEmpty();
        StaticListableBeanFactory beans = new StaticListableBeanFactory(Map.of("host", host));
        MemoryBudget budget = new MemoryBudget(0.35, Map.of(), 0.85, 1536L << 20);
        new EngineAnswerCaches(beans.getBeanProvider(EngineHost.class)).join(budget);
        assertThat(budget.memberNames()).contains("engines.answers");
        assertThat(host.answersMaximum()).isLessThanOrEqualTo(budget.poolBytes("engine.answers"));
    }
}
