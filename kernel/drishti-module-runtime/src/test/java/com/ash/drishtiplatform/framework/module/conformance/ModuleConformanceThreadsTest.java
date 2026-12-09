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
package com.ash.drishtiplatform.framework.module.conformance;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Finding C15 (MK-6): a class of a module that makes a thread itself is named with the reference; a clean one passes. */
@Tag("kernel")
class ModuleConformanceThreadsTest {

    static final class NewThread {
        Thread make(Runnable r) {
            return new Thread(r);
        }
    }

    static final class OfPlatform {
        Thread make(Runnable r) {
            return Thread.ofPlatform().unstarted(r);
        }
    }

    static final class OfVirtual {
        Thread make(Runnable r) {
            return Thread.ofVirtual().unstarted(r);
        }
    }

    static final class ViaExecutors {
        ExecutorService make() {
            return Executors.newFixedThreadPool(2);
        }
    }

    static final class CommonPool {
        ForkJoinPool make() {
            return ForkJoinPool.commonPool();
        }
    }

    static final class Parallel {
        long make(List<String> rows) {
            return rows.parallelStream().count();
        }
    }

    static final class Clean {
        long make(List<String> rows, ExecutorService given) {
            given.execute(() -> { });
            return rows.stream().count() + Thread.currentThread().getId();
        }
    }

    private static List<String> findings(Class<?> c) throws IOException {
        String name = c.getName().replace('.', '/') + ".class";
        try (InputStream in = c.getClassLoader().getResourceAsStream(name)) {
            return ModuleConformance.threads(List.of(ClassFiles.read(in.readAllBytes())));
        }
    }

    @Test
    void eachOfTheSixReferencesIsAFindingNamingTheClassAndTheReference() throws IOException {
        assertThat(findings(NewThread.class)).singleElement().asString().contains(NewThread.class.getName(), "refers to Thread.<init>");
        assertThat(findings(OfPlatform.class)).singleElement().asString().contains(OfPlatform.class.getName(), "refers to Thread.ofPlatform");
        assertThat(findings(OfVirtual.class)).singleElement().asString().contains(OfVirtual.class.getName(), "refers to Thread.ofVirtual");
        assertThat(findings(ViaExecutors.class)).singleElement().asString().contains(ViaExecutors.class.getName(), "refers to Executors.newFixedThreadPool");
        assertThat(findings(CommonPool.class)).singleElement().asString().contains(CommonPool.class.getName(), "refers to ForkJoinPool.commonPool");
        assertThat(findings(Parallel.class)).singleElement().asString().contains(Parallel.class.getName(), "refers to parallelStream");
    }

    @Test
    void aCleanClassPassesAndTheFindingSaysWhereTheThreadsComeFrom() throws IOException {
        assertThat(findings(Clean.class)).isEmpty();
        assertThat(findings(NewThread.class).get(0)).contains("ModuleExecutors");
    }
}
