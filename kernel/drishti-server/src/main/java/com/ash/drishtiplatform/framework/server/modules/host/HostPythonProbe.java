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

import com.ash.drishtiplatform.framework.module.runtime.HostLibraries;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.WorkerSpec;
import com.ash.drishtiplatform.api.engine.host.process.JobResult;
import com.ash.drishtiplatform.api.engine.host.process.JobSpec;
import com.ash.drishtiplatform.api.engine.host.process.Supervisor;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

/**
 * Runs the host-libraries probe ({@link HostLibraries#script()}) as a kernel job through the node's one supervisor (guard mk-g4: no other code
 * starts a process): the host's interpreter, bounded by the time-out, one at a time. The script and its log live in a folder under the data folder.
 */
public final class HostPythonProbe implements HostLibraries.Runner {

    private final Supplier<Supervisor> supervisor;
    private final Path work;
    private final Duration timeout;

    /**
     * @param supervisor the node's supervisor, asked when the probe runs (null when there is none: the probe then says so)
     * @param work       the folder for the script and its log
     * @param timeout    the longest the probe may run
     */
    public HostPythonProbe(Supplier<Supervisor> supervisor, Path work, Duration timeout) {
        this.supervisor = supervisor;
        this.work = work.toAbsolutePath().normalize();
        this.timeout = timeout;
    }

    @Override
    public HostLibraries.Run run(String script, List<String> names) {
        Supervisor sup = supervisor.get();
        if (sup == null) {
            return new HostLibraries.Run(-1, "", "could not be started (this node has no process supervisor)");
        }
        try {
            Files.createDirectories(work);
            Path file = work.resolve("host-libraries-probe.py");
            Files.writeString(file, script, StandardCharsets.UTF_8);
            Path log = work.resolve("host-libraries-probe.log");
            JobResult r = sup.job(new JobSpec("host-libraries-probe", WorkerSpec.Kind.PYTHON, file.toString(), names, work, List.of(), log, timeout,
                    "host-libraries-probe"));
            if (r.timedOut()) {
                return new HostLibraries.Run(-1, "", "did not answer within " + timeout.toSeconds() + " s");
            }
            return new HostLibraries.Run(r.exitCode(), Files.exists(log) ? Files.readString(log, StandardCharsets.UTF_8) : "", null);
        } catch (EngineException | IOException e) {
            return new HostLibraries.Run(-1, "", "could not be started (" + e.getMessage() + ")");
        }
    }
}
