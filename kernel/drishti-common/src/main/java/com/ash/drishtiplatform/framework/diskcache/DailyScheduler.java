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
package com.ash.drishtiplatform.framework.diskcache;

import java.time.LocalTime;
import java.time.ZoneId;

/**
 * A connector's scheduler that can also run a task at a fixed time each day as a job with its own row (the node's scheduler does; see
 * the connector context's scheduler). A user of a plain scheduled executor checks for it and keeps its own daily wait otherwise. It lives
 * beside the disk cache, its user, so that the cache stays plain Java (it sees nothing of the connectors' common package).
 */
public interface DailyScheduler {

    /**
     * Runs {@code work} every day at {@code at} in {@code zone}; on the day clocks change, a time in the gap runs once, shifted by the gap,
     * and a time in the repeated hour runs once, at its first occurrence. A {@code work} that throws runs no more, as a scheduled task.
     *
     * @param what what the task does, in words (the job's title)
     * @return the handle that stops it
     * @throws java.util.concurrent.RejectedExecutionException when the scheduler is shut down
     */
    AutoCloseable daily(String what, LocalTime at, ZoneId zone, Runnable work);
}
