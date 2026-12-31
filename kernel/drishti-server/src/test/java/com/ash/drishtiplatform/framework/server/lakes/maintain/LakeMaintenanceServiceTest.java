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
package com.ash.drishtiplatform.framework.server.lakes.maintain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.lakehost.LakeRowsLoad;
import com.ash.drishtiplatform.api.engine.host.process.Supervisor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The service over the installation's real {@code tools/lake/maintapi.py} and a small Delta lake: the owner of a table (only what lake build
 * made is maintained), a table another system published is refused with 403, a root that is not this server's with 400, settings and schedules
 * in the one YAML, and a dry run as a supervised job polled to its end (Lake's classes come from the test's own class path through LAKE_CLASSPATH, no exec jar needed). Needs {@code DRISHTI_PYTHON}.
 */
@Tag("kernel")
class LakeMaintenanceServiceTest {

    @TempDir
    Path tmp;
    Supervisor jobs;
    LakeMaintenanceService service;
    Path lake;
    final Principal ada = new Principal("ada", List.of("admin"));

    private static Path installation() {
        Path p = Path.of(System.getProperty("lake.repo.root", "")).toAbsolutePath();
        while (p != null && !Files.isRegularFile(p.resolve("tools/lake/maintapi.py"))) {
            p = p.getParent();
        }
        assumeTrue(p != null, "no installation with tools/lake/maintapi.py above the test's folder");
        return p;
    }

    /**
     * The interpreter the jobs start: a one-line launcher that sets {@code LAKE_CLASSPATH} to this build's own test class path (where Lake's
     * classes are) and runs the real interpreter, so a run needs no exec jar in {@code <home>/lib}; the tools' own development switch, and what
     * DeltaAfterMaintenanceTest does. It also names the test's own data folder ({@code DRISHTI_DATA_DIR}); the launch roots of the tool default to the data folder of the installation it runs from.
     * The production code is untouched.
     */
    private String withLakeClasspath(String python) throws Exception {
        String cp = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
        Files.createDirectories(tmp.resolve("launcher"));
        // the supervisor accepts only an interpreter named python, python3 or python3.N, so the launcher carries that name
        Path launcher = tmp.resolve("launcher").resolve(windows ? "python.cmd" : "python3");
        if (windows) {
            Files.writeString(launcher, "@echo off\r\nset \"LAKE_CLASSPATH=" + cp + "\"\r\n"
                    + String.join("\r\n", "set \"DRISHTI_DATA_DIR=" + tmp.resolve("data") + "\"", "\"" + python + "\" %*") + "\r\n");
        } else {
            Files.writeString(launcher, "#!/bin/sh\nLAKE_CLASSPATH='" + cp.replace("'", "'\\''") + "'\nDRISHTI_DATA_DIR='" + tmp.resolve("data").toString().replace("'", "'\\''") + "'\nexport LAKE_CLASSPATH DRISHTI_DATA_DIR\nexec '" + python + "' \"$@\"\n");
        }
        assertThat(launcher.toFile().setExecutable(true)).as("the launcher is executable").isTrue();
        return launcher.toString();
    }

    @BeforeEach
    void setUp() throws Exception {
        String py = System.getenv("DRISHTI_PYTHON");
        assumeTrue(py != null && Files.isExecutable(Path.of(py)), "no interpreter in DRISHTI_PYTHON");
        lake = tmp.resolve("lake");
        for (String t : List.of("trade", "published")) {
            Path table = lake.resolve(t.equals("trade") ? "trading" : "risk").resolve(t);
            for (int d = 14; d <= 16; d++) {
                LakeRowsLoad.load("delta", table.toString(), t.equals("trade") ? "trading" : "risk", t, LocalDate.of(2026, 10, d), "replace-date",
                        List.of(new LakeRowsLoad.Row("T-" + d, "{\"id\":\"T-" + d + "\"}", Map.of("DESK", "A"))), List.of("DESK"), List.of(), Map.of(), Map.of());
            }
        }
        Files.createDirectories(lake.resolve("_drishti-lake"));
        Files.writeString(lake.resolve("_drishti-lake/tables-built.json"),
                "{\"trading/trade\": {\"pack\": \"trading\", \"kind\": \"trade\", \"firstBuild\": \"2026-10-14T00:00:00Z\", \"lastBuild\": \"2026-10-16T00:00:00Z\", \"run\": \"r1\"}}");
        jobs = new Supervisor(tmp.resolve("jobs"), Supervisor.Os.current(), withLakeClasspath(py));
        List<Map<String, Object>> tables = new ArrayList<>();
        for (String[] t : new String[][] {{"trading", "trade"}, {"risk", "published"}}) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("table", t[0] + "/" + t[1]);
            m.put("root", lake.toString());
            m.put("lake", "demo");
            m.put("name", t[0] + "." + t[1]);
            m.put("domain", t[0]);
            m.put("format", "delta");
            m.put("files", 3);
            m.put("bytes", 1024L);
            tables.add(m);
        }
        service = new LakeMaintenanceService(tmp.resolve("data"), installation(), jobs, new LakeMaintenanceService.Tables() {
            public List<Map<String, Object>> figures() {
                return tables;
            }

            public List<Map<String, Object>> places() {
                return tables;
            }
        }, (pack, body, by) -> Map.of(), () -> true);
    }

    @AfterEach
    void tearDown() {
        if (service != null) {
            service.stop();
        }
        if (jobs != null) {
            jobs.close();
        }
    }

    @SuppressWarnings("unchecked")
    @Test
    void overviewNamesTheOwnerAndAForeignTableIsRefusedForARun() {
        Map<String, Object> o = service.overview();
        List<Map<String, Object>> rows = (List<Map<String, Object>>) o.get("tables");
        Map<String, Object> trade = rows.stream().filter(r -> "trading/trade".equals(r.get("table"))).findFirst().orElseThrow();
        Map<String, Object> pub = rows.stream().filter(r -> "risk/published".equals(r.get("table"))).findFirst().orElseThrow();
        assertThat(trade).containsEntry("owned", true);
        assertThat(String.valueOf(pub.get("reason"))).contains("maintained by its publisher");
        assertThat(String.valueOf(o.get("configFile"))).endsWith("lakes/lake-maintenance.yaml");
        assertThatThrownBy(() -> service.start(Map.of("tables", Map.of(lake.toString(), List.of("risk/published"))), ada, null, null))
                .isInstanceOf(DrishtiException.class).extracting(e -> ((DrishtiException) e).errorCode()).isEqualTo(ErrorCode.FORBIDDEN);
        assertThatThrownBy(() -> service.start(Map.of("tables", Map.of("/etc", List.of("trading/trade"))), ada, null, null))
                .isInstanceOf(DrishtiException.class).extracting(e -> ((DrishtiException) e).errorCode()).isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @SuppressWarnings("unchecked")
    @Test
    void settingsAndSchedulesLiveInTheSharedYamlAndAreRefusedInWords() throws Exception {
        Map<String, Object> sel = Map.of(lake.toString(), List.of("trading/trade"));
        assertThat(service.saveSettings(Map.of("tables", sel, "settings", Map.of("keep-business-days", "260", "vacuum-hours", "24")))).containsKey("warnings");
        assertThat(Files.readString(tmp.resolve("data/lakes/lake-maintenance.yaml"))).contains("trading/trade").contains("260");
        Map<String, Object> a = service.addSchedule(Map.of("name", "nightly", "tables", sel, "days", List.of("tue", "wed"), "at", "02:30"), ada);
        assertThat(a).containsEntry("when", "30 2 * * 2,3").containsEntry("friendly", "Tue, Wed 02:30");
        assertThatThrownBy(() -> service.addSchedule(Map.of("name", "bad", "tables", sel, "cron", "61 2 * * *"), ada)).hasMessageEndingWith("the time: '61' is outside 0-59");
        assertThatThrownBy(() -> service.addSchedule(Map.of("name", "", "tables", sel, "cron", "61 2 * * *"), ada)).as("the name is checked before the time")
                .hasMessageContaining("name the schedule");
        assertThat(((List<Map<String, Object>>) service.overview().get("schedules")).getFirst()).containsEntry("friendly", "Tue, Wed 02:30")
                .hasEntrySatisfying("next", n -> assertThat(String.valueOf(n)).matches("(Tue|Wed) \\d{4}-\\d{2}-\\d{2} 02:30"));
        assertThatThrownBy(() -> service.addSchedule(Map.of("name", "nightly", "tables", sel, "afterBuild", true), ada))
                .extracting(e -> ((DrishtiException) e).errorCode()).isEqualTo(ErrorCode.LAKE_MAINTENANCE_CONFLICT);
        assertThat(service.pauseSchedule(Map.of("root", lake.toString(), "name", "nightly", "paused", true))).containsEntry("paused", true);
        assertThatThrownBy(() -> service.deleteSchedule(Map.of("root", lake.toString(), "name", "none")))
                .extracting(e -> ((DrishtiException) e).errorCode()).isEqualTo(ErrorCode.LAKE_MAINTENANCE_NOT_FOUND);
        assertThat(service.deleteSchedule(Map.of("root", lake.toString(), "name", "nightly"))).containsEntry("deleted", true);
        assertThat(service.tick()).as("nothing is due and nothing was started").isEmpty();
        assertThat(service.command(Map.of("tables", sel, "dryRun", true)).get("command").toString()).contains("--tables trading/trade --dry-run");
    }

    @Test
    void aTimedScheduleIsAJobOfTheNodesSchedulerThatFollowsTheFile() throws Exception {
        Map<String, Object> sel = Map.of(lake.toString(), List.of("trading/trade"));
        java.time.Instant now = java.time.Instant.now();
        try (com.ash.drishtiplatform.framework.server.TestJobs t = new com.ash.drishtiplatform.framework.server.TestJobs(tmp.resolve("sched"), now, true)) {
            service.scheduleOn(t.jobs, "lake-maintenance.schedules");
            assertThat(t.jobs.next(LakeMaintenanceService.LOOK_JOB)).contains(now.plusSeconds(30));
            service.addSchedule(Map.of("name", "every minute", "tables", sel, "cron", "* * * * *"), ada);
            service.addSchedule(Map.of("name", "after", "tables", sel, "afterBuild", true), ada);
            String id = LakeMaintenanceService.jobId(lake.toString(), "every minute");
            assertThat(service.tick()).as("the after-build one waits for the next build").isEmpty();
            java.time.Instant next = t.jobs.next(id).orElseThrow();
            assertThat(next).as("the next whole minute, not a catch-up").isAfter(now).isBefore(now.plusSeconds(61));
            assertThat(t.jobs.show(id).schedule()).contains("* * * * *");
            t.runDueAt(next);
            assertThat(t.states(id)).containsExactly("done");
            Map<String, Object> o = service.overview();
            List<?> running = (List<?>) o.get("running");
            List<?> history = (List<?>) o.get("history");
            assertThat(running.size() + history.size()).as("the run started: " + o).isEqualTo(1);
            service.pauseSchedule(Map.of("root", lake.toString(), "name", "every minute", "paused", true));
            service.tick();
            assertThat(t.jobs.list()).as("paused: the job goes").noneMatch(v -> v.id().equals(id));
        }
    }

    @SuppressWarnings("unchecked")
    @Test
    void aDryRunIsAJobThePageSeesToItsEndAndOnlyOneRunsPerLake() throws Exception {
        Map<String, Object> started = service.start(Map.of("tables", Map.of(lake.toString(), List.of("trading/trade")), "dryRun", true), ada, null, null);
        assertThat(started).containsEntry("state", "running").containsEntry("by", "ada").containsEntry("total", 1);
        assertThatThrownBy(() -> service.start(Map.of("tables", Map.of(lake.toString(), List.of("trading/trade"))), ada, null, null))
                .extracting(e -> ((DrishtiException) e).errorCode()).as("a second run on the same lake waits").isEqualTo(ErrorCode.LAKE_MAINTENANCE_CONFLICT);
        long until = System.currentTimeMillis() + 120_000;
        Map<String, Object> run;
        do {
            Thread.sleep(200);
            run = service.run(String.valueOf(started.get("id")));
        } while ("running".equals(run.get("state")) && System.currentTimeMillis() < until);
        assertThat(run).as(String.valueOf(run)).containsEntry("state", "done");
        assertThat(((Map<String, Object>) run.get("entry"))).containsEntry("outcome", "ok");
        assertThat(((List<?>) run.get("results"))).hasSize(1);
        assertThat(((List<?>) service.overview().get("history"))).hasSize(1);
    }
}
