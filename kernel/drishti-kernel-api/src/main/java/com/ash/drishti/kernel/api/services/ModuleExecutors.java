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
package com.ash.drishti.kernel.api.services;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ScheduledExecutorService;

/**
 * The executors the kernel gives a module (docs/architecture/MICROKERNEL.md): named, bounded, shown on the module's card and stopped when
 * the module stops. A module's Java makes no thread of its own ({@code Thread}, {@code Executors}, the common pool, {@code parallelStream}:
 * module conformance finding C15 refuses it). One bean in the module's own context.
 *
 * <p>The same name answers the same executor. When the module stops, every executor of it is shut down (its running tasks are interrupted,
 * 5 s are allowed for them to end) and a task offered afterwards is refused.
 */
public interface ModuleExecutors {

    /** A fixed pool of platform daemon threads named {@code drishti-m-<module>-<name>-N}, with a queue of 1,024 tasks; a full queue refuses with {@link java.util.concurrent.RejectedExecutionException}. */
    ExecutorService pool(String name, int threads);

    /** One virtual thread a task, named {@code drishti-m-<module>-<name>-N}. */
    ExecutorService perTask(String name);

    /** One platform daemon thread {@code drishti-m-<module>-<name>-0} running scheduled tasks. */
    ScheduledExecutorService scheduler(String name);

    /** A fork-join pool of the given parallelism, in place of the common pool and {@code parallelStream()}; its workers are named {@code drishti-m-<module>-<name>-N}. */
    ForkJoinPool forkJoin(String name, int parallelism);
}
