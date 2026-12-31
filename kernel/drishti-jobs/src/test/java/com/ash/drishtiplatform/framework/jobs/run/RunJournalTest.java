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
package com.ash.drishtiplatform.framework.jobs.run;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@link RunJournal}: rows folded into runs, one file per node read together, a stopped node, half-written lines, keep. */
@Tag("kernel")
class RunJournalTest {

    @TempDir Path dir;
    private final TestClock clock = new TestClock(Instant.parse("2027-01-12T10:00:00Z"));

    private RunJournal node(String id) {
        return new RunJournal(dir.resolve("jobs/journal"), id, clock, Duration.ofDays(7));
    }

    private static Map<String, Object> queued(String id, String by) {
        return Map.of("runId", id, "job", "loads.run", "trigger", "action", "by", by, "runAs", by, "inputNames", List.of("file"));
    }

    @Test
    void rowsFoldIntoARunAndARowAfterTheEndChangesNothing() {
        RunJournal a = node("a");
        a.append(RunJournal.K_QUEUED, queued("r-1", "ana"));
        assertThat(a.get("r-1").orElseThrow().state()).isEqualTo("queued");
        a.append(RunJournal.K_START, Map.of("runId", "r-1"));
        a.append(RunJournal.K_PROGRESS, Map.of("runId", "r-1", "step", 2, "of", 3, "fraction", 0.4, "words", "Checking 2 of 5 files"));
        RunRecord r = a.get("r-1").orElseThrow();
        assertThat(r.state()).isEqualTo("running");
        assertThat(r.step()).isEqualTo(2);
        assertThat(r.of()).isEqualTo(3);
        assertThat(r.percent()).isEqualTo(40);
        assertThat(r.words()).isEqualTo("Checking 2 of 5 files");
        assertThat(r.row()).as("no seconds while it runs").containsEntry("seconds", null);
        a.append(RunRecord.DONE, Map.of("runId", "r-1", "words", "Loaded 1200 rows", "output", Map.of("rows", 1200)));
        a.append(RunRecord.FAILED, Map.of("runId", "r-1", "words", "late"));
        r = a.get("r-1").orElseThrow();
        assertThat(r.state()).isEqualTo("done");
        assertThat(r.words()).isEqualTo("Loaded 1200 rows");
        assertThat(r.output()).containsEntry("rows", 1200);
        assertThat(r.row()).containsEntry("id", "r-1").containsEntry("action", "loads.run").containsEntry("state", "done").containsEntry("percent", 40)
                .containsKeys("started", "ended", "result", "by", "step", "of", "words");
        assertThat(r.row()).containsKeys("trigger", "scheduledFor", "seconds");
        assertThat((Double) r.row().get("seconds")).as("an ended run's seconds, start to end").isNotNull().isGreaterThanOrEqualTo(0.0);
        assertThat(r.inputNames()).containsExactly("file");
    }

    @Test
    void eachNodeWritesOnlyItsOwnFileAndReadsEveryFile() throws Exception {
        RunJournal a = node("node-a");
        RunJournal b = node("node-b");
        a.append(RunJournal.K_QUEUED, queued("r-2", "ana"));
        a.append(RunJournal.K_START, Map.of("runId", "r-2"));
        b.refresh();
        assertThat(b.get("r-2").orElseThrow().state()).as("read on the other node").isEqualTo("running");
        b.append(RunJournal.K_CANCEL_ASKED, Map.of("runId", "r-2", "askedBy", "admin1"));
        a.refresh();
        assertThat(a.get("r-2").orElseThrow().cancelAsked()).isEqualTo("admin1");
        Path month = dir.resolve("jobs/journal/2027-01");
        assertThat(Files.readString(month.resolve("node-a.jsonl"))).doesNotContain("cancel-asked");
        assertThat(Files.readString(month.resolve("node-b.jsonl"))).contains("cancel-asked").doesNotContain("\"queued\"");
    }

    @Test
    void aRunWhoseNodeWroteNothingForThirtySecondsReadsAsFailed() {
        RunJournal a = node("a");
        RunJournal b = node("b");
        a.append(RunJournal.K_QUEUED, queued("r-3", "ana"));
        a.append(RunJournal.K_START, Map.of("runId", "r-3"));
        b.refresh();
        clock.advance(Duration.ofSeconds(20));
        assertThat(b.get("r-3").orElseThrow().state()).isEqualTo("running");
        clock.advance(Duration.ofSeconds(15));
        RunRecord r = b.get("r-3").orElseThrow();
        assertThat(r.state()).isEqualTo("failed");
        assertThat(r.words()).isEqualTo(RunJournal.NODE_STOPPED);
        assertThat(a.get("r-3").orElseThrow().state()).as("its own node does not read itself as stopped").isEqualTo("running");
    }

    @Test
    void aHalfWrittenLastLineWaitsForTheNextRead() throws Exception {
        RunJournal a = node("a");
        a.append(RunJournal.K_QUEUED, queued("r-4", "ana"));
        Path other = dir.resolve("jobs/journal/2027-01/b.jsonl");
        Files.writeString(other, "{\"kind\":\"start\",\"at\":\"2027-01-12T10:00:00Z\",\"node\":\"b\",\"runId\":\"r-4\"", StandardCharsets.UTF_8);
        a.refresh();
        assertThat(a.get("r-4").orElseThrow().state()).isEqualTo("queued");
        Files.writeString(other, "}\n", StandardCharsets.UTF_8, StandardOpenOption.APPEND);
        a.refresh();
        assertThat(a.get("r-4").orElseThrow().state()).isEqualTo("running");
        Files.writeString(other, "not json\n", StandardCharsets.UTF_8, StandardOpenOption.APPEND);
        a.refresh();
        assertThat(a.get("r-4")).isPresent();
    }

    @Test
    void endedRunsAreForgottenAfterKeepAndOldMonthsDeleted() {
        RunJournal a = node("a");
        a.append(RunJournal.K_QUEUED, queued("r-5", "ana"));
        a.append(RunRecord.DONE, Map.of("runId", "r-5"));
        clock.advance(Duration.ofDays(40));
        a.append(RunJournal.K_BEAT, Map.of());
        assertThat(a.prune()).isEqualTo(1);
        assertThat(a.get("r-5")).isEmpty();
        assertThat(Files.exists(dir.resolve("jobs/journal/2027-01"))).isFalse();
        assertThat(Files.exists(dir.resolve("jobs/journal/2027-02"))).isTrue();
    }

    @Test
    void listsAPersonsAndAJobsRunsNewestFirst() {
        RunJournal a = node("a");
        a.append(RunJournal.K_QUEUED, queued("r-6", "ana"));
        clock.advance(Duration.ofSeconds(1));
        a.append(RunJournal.K_QUEUED, queued("r-7", "ana"));
        a.append(RunJournal.K_QUEUED, queued("r-8", "bo"));
        assertThat(a.mine("ana", 10)).extracting(RunRecord::runId).containsExactly("r-7", "r-6");
        assertThat(a.byJob("loads.run", 2)).hasSize(2);
        assertThat(a.mine("nobody", 10)).isEmpty();
    }
}
