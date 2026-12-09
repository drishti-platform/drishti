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
package com.ash.drishtiplatform.framework.server.feeds;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ash.drishtiplatform.api.engine.host.process.Supervisor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Lane H0: Run now is a kernel job of the node's supervisor: the feed's script runs as a job (its output in the admin run log, the data
 * folder and the feed files named as arguments), a second Run now of the same feed while it runs is refused with today's words, a refusal
 * of the supervisor (no interpreter) lands in the run's log, and the feeds end what they started when they stop.
 */
@Tag("kernel")
class DataFeedsJobTest {

    @TempDir
    Path tmp;

    private static String python() {
        String p = System.getenv("DRISHTI_PYTHON");
        assumeTrue(p != null && Files.isExecutable(Path.of(p)), "no interpreter in DRISHTI_PYTHON");
        return p;
    }

    private DataFeeds feeds(Supervisor jobs) throws Exception {
        Files.createDirectories(tmp.resolve("config"));
        Files.writeString(tmp.resolve("config/demo.yaml"), "title: Demo\n");
        Files.createDirectories(tmp.resolve("root/tools"));
        Files.createDirectories(tmp.resolve("data"));
        Files.writeString(tmp.resolve("root/tools/drishti.py"), """
                import os, sys, time
                data = sys.argv[sys.argv.index('--data-dir') + 1]
                open(os.path.join(data, 'started.txt'), 'w').write(' '.join(sys.argv[1:]))
                while not os.path.exists(os.path.join(data, 'release.txt')):
                    time.sleep(0.05)
                print('feed finished')
                """);
        return new DataFeeds(tmp.resolve("config"), tmp.resolve("data"), tmp.resolve("root"), null, jobs);
    }

    private static void await(Path file) throws Exception {
        long until = System.currentTimeMillis() + 30_000;
        while (!Files.exists(file) && System.currentTimeMillis() < until) {
            Thread.sleep(50);
        }
        assertThat(file).exists();
    }

    @Test
    void runNowIsAJobASecondRunOfTheSameFeedIsRefusedAndTheLogHasItsOutput() throws Exception {
        String py = python();
        Supervisor jobs = new Supervisor(tmp.resolve("jobs"), Supervisor.Os.current(), py);
        DataFeeds f = feeds(jobs);
        try {
            Map<String, Object> first = f.runNow("demo", "ada");
            assertThat(first).containsEntry("started", true).doesNotContainKey("pid");
            await(tmp.resolve("data/started.txt"));
            assertThat(Files.readString(tmp.resolve("data/started.txt"))).startsWith("feed run demo --trigger admin --config")
                    .contains("--data-dir " + tmp.resolve("data").toAbsolutePath().normalize());
            Map<String, Object> second = f.runNow("demo", "bob");
            assertThat(second).containsEntry("started", false);
            assertThat(String.valueOf(second.get("skipped"))).contains("a run of demo is in progress");
            Files.writeString(tmp.resolve("data/release.txt"), "go");
            Path log = tmp.resolve("data/datafeeds/demo/admin-run.log");
            long until = System.currentTimeMillis() + 30_000;
            while (!Files.readString(log).contains("feed finished") && System.currentTimeMillis() < until) {
                Thread.sleep(50);
            }
            assertThat(Files.readString(log)).contains("Run now by ada", "feed finished");
        } finally {
            f.stop();
            jobs.close();
        }
    }

    @Test
    void aSupervisorThatCannotRunPythonLandsItsWordsInTheRunLogAndStartsNothing() throws Exception {
        String missing = tmp.resolve("no-such-python").toString();
        Supervisor jobs = new Supervisor(tmp.resolve("jobs"), Supervisor.Os.current(), missing);
        DataFeeds f = feeds(jobs);
        try {
            assertThat(f.runNow("demo", "ada")).containsEntry("started", true);
            Path log = tmp.resolve("data/datafeeds/demo/admin-run.log");
            long until = System.currentTimeMillis() + 30_000;
            while (!Files.readString(log).contains("cannot start") && System.currentTimeMillis() < until) {
                Thread.sleep(50);
            }
            assertThat(Files.readString(log)).contains("job feed-demo cannot start");
            assertThat(tmp.resolve("data/started.txt")).doesNotExist();
        } finally {
            f.stop();
            jobs.close();
        }
    }

    @Test
    void theNodesSupervisorRunsTheJobAndStoppingTheFeedsNeverClosesIt() throws Exception {
        String py = python();
        try (Supervisor shared = new Supervisor(tmp.resolve("shared"), Supervisor.Os.current(), py)) {
            DataFeeds f = feeds(shared);
            assertThat(f.runNow("demo", "ada")).containsEntry("started", true);
            await(tmp.resolve("data/started.txt"));
            assertThat(shared.running("feed:demo")).as("the run is the shared supervisor's job").isTrue();
            Files.writeString(tmp.resolve("data/release.txt"), "go");
            f.stop();                                       // stops the pool: the job is interrupted and killed; the shared supervisor stays usable
            long until = System.currentTimeMillis() + 30_000;
            while (shared.running("feed:demo") && System.currentTimeMillis() < until) {
                Thread.sleep(50);
            }
            assertThat(shared.running("feed:demo")).isFalse();
            assertThat(shared.offers()).contains("python");
        }
    }
}
