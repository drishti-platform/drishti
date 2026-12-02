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
package com.ash.drishti.server.caches;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishti.server.DrishtiApplication;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

/** A closed application context leaves no thread of its own running (a live thread pins the whole context: its registries, caches and documents). */
class ContextThreadsReleaseTest {

    private static Set<Thread> owned() {
        return Thread.getAllStackTraces().keySet().stream().filter(Thread::isAlive)
                .filter(t -> t.getName().startsWith("drishti-source-sched") || t.getName().startsWith("drishti-bi-live"))
                .collect(Collectors.toSet());
    }

    @Test
    void aClosedContextStopsItsSchedulers() throws Exception {
        Set<Thread> before = owned();
        var ctx = new SpringApplicationBuilder(DrishtiApplication.class).web(WebApplicationType.NONE)
                .properties("drishti.rachana.hot-reload=false").run();
        Set<Thread> started = owned();
        assertThat(started.size()).as("the context started its schedulers").isGreaterThan(before.size());
        ctx.close();
        long end = System.currentTimeMillis() + 10_000;
        Set<Thread> left = owned();
        left.removeAll(before);
        while (!left.isEmpty() && System.currentTimeMillis() < end) {
            Thread.sleep(100);
            left = owned();
            left.removeAll(before);
        }
        assertThat(left.stream().map(Thread::getName).toList()).as("threads left by the closed context").isEmpty();
    }
}
