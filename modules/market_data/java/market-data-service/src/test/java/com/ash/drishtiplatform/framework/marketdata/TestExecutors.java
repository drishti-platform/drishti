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
package com.ash.drishtiplatform.framework.marketdata;

import com.ash.drishtiplatform.api.kernel.api.services.ModuleExecutors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ScheduledExecutorService;

/** The kernel's executors for a test that builds a service by hand: plain JDK executors (the server's own, with names and bounds, are tested there). */
final class TestExecutors implements ModuleExecutors {

    @Override
    public ExecutorService pool(String name, int threads) {
        return Executors.newFixedThreadPool(threads);
    }

    @Override
    public ExecutorService perTask(String name) {
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    @Override
    public ScheduledExecutorService scheduler(String name) {
        return Executors.newSingleThreadScheduledExecutor();
    }

    @Override
    public ForkJoinPool forkJoin(String name, int parallelism) {
        return new ForkJoinPool(parallelism);
    }
}
