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
package com.ash.drishtiplatform.framework.server.genui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.kernel.preview.ActionContract;
import com.ash.drishtiplatform.api.kernel.preview.ActionHandler;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.common.sources.ContractUploads;
import com.ash.drishtiplatform.framework.common.sources.UploadSpace;
import com.ash.drishtiplatform.framework.identity.AccessLog;
import com.ash.drishtiplatform.framework.server.edit.ChangeRequests;
import com.ash.drishtiplatform.framework.jobs.run.JobSettings;
import com.ash.drishtiplatform.framework.jobs.run.RunExecutor;
import com.ash.drishtiplatform.framework.jobs.run.RunJournal;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * The job and upload modes through the one action pipeline: an upload answers a handle and never the
 * hash to the page; a job takes it as a {@code file} input, is answered {@code {job: id}}, runs the handler with the file and is seen and
 * cancelled only by whom the contract allows; a used handle is refused; a cluster without the shared folder offers no job and takes no upload.
 */
@Tag("kernel")
class GenUiModesTest {

    static final Principal DAN = new Principal("dan", List.of("data-admin"));
    static final Principal EVE = new Principal("eve", List.of("data-admin"));
    static final Principal VIC = new Principal("vic", List.of("viewer"));
    static final Principal OLA = new Principal("ola", List.of("ops"));
    static final Principal ADA = new Principal("ada", List.of("admin"));

    static final ActionContract FILE = GenUiServiceActionsTest.contract("""
            {id: loads.file, title: A file to load, mode: upload, accept: [text/csv], max-bytes: 4096, max-files: 1, scan: none, keep: 1h,
             requires: [data-admin]}""");
    static final ActionContract LOAD = GenUiServiceActionsTest.contract("""
            {id: loads.run, title: Load a file, mode: job, handler: loads.run, changes: false, timeout: 20m, confirm: Load this file,
             input: {file: {type: file, from: [loads.file], required: true}}, requires: [data-admin], watch: [viewer], cancel: [ops]}""");
    static final ActionContract PUSH = GenUiServiceActionsTest.contract("""
            {id: loads.push, title: Push a file, mode: job, handler: loads.push, changes: true, timeout: 20m, confirm: Push this file into the lake,
             input: {file: {type: file, from: [loads.file], required: true}}, requires: [data-admin]}""");

    /** A job handler that reads its file and reports its steps; {@code hold} keeps it running until released. */
    static final class Loader implements ActionHandler {
        final String id;
        final List<String> seen = new CopyOnWriteArrayList<>();
        volatile boolean hold;

        Loader(String id) {
            this.id = id;
        }

        @Override public String id() { return id; }

        @Override public String owner() { return "loads"; }

        @Override public List<Problem> check(Principal who, Input in) { return List.of(); }

        @Override public String summary(Principal who, Input in) { return "Load the file"; }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            try {
                for (UploadedFile f : in.files("file")) {
                    seen.add(who.user() + ":" + f.name() + ":" + f.mediaType() + ":" + Files.readString(f.path()).length());
                }
                run.step(1, 2, "read the file");
                while (hold && !run.cancelled()) {
                    Thread.sleep(20);
                }
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return run.cancelled() ? Outcome.refused(List.of(Problem.of(null, "stopped when asked"))) : Outcome.done("loaded");
        }
    }

    @TempDir
    Path dir;
    HikariDataSource ds;
    RunExecutor executor;
    GenUiActions actions;
    GenUiUploads uploads;
    GenUiJobs jobs;
    final Loader loader = new Loader("loads.run");
    final Loader pusher = new Loader("loads.push");
    final List<AccessLog.Event> events = new CopyOnWriteArrayList<>();
    final AtomicReference<String> cluster = new AtomicReference<>();

    @BeforeEach
    void open() {
        HikariConfig c = new HikariConfig();
        c.setPoolName("genui-modes-test");
        c.setJdbcUrl("jdbc:sqlite:" + dir.resolve("drishti.db"));
        c.setMaximumPoolSize(4);
        ds = new HikariDataSource(c);
        ResourceDatabasePopulator p = new ResourceDatabasePopulator(new ClassPathResource("db/schema-sqlite.sql"));
        p.setSqlScriptEncoding("UTF-8");
        p.execute(ds);
        GenUiConfirmations confirmations = new GenUiConfirmations(new AtomicLong(1_000_000)::get);
        GenUiAudit audit = new GenUiAudit(events::add, events::add, () -> Instant.EPOCH);
        Map<String, Principal> people = new HashMap<>(Map.of("dan", DAN, "eve", EVE, "vic", VIC, "ola", OLA, "ada", ADA));
        Map<String, ActionHandler> handlers = Map.of(loader.id(), loader, pusher.id(), pusher);
        GenUiServiceActions services = new GenUiServiceActions(id -> Optional.ofNullable(handlers.get(id)), (who, module) -> true,
                new GenUiActionRequests(new ChangeRequests(ds)), confirmations, audit, people::get);
        List<GenUiActions.Declared> declared = new ArrayList<>(List.of(new GenUiActions.Declared("loads", FILE), new GenUiActions.Declared("loads", LOAD),
                new GenUiActions.Declared("loads", PUSH)));
        GenUiActionsTest.Fake fake = new GenUiActionsTest.Fake();
        actions = new GenUiActions(() -> declared, fake, fake, audit, () -> LocalDate.of(2026, 12, 30));
        actions.services(services);
        UploadSpace space = new UploadSpace(dir.resolve("personal"), new UploadSpace.Limits(1 << 20, 1 << 22, 90, 30), Clock.systemUTC());
        ContractUploads area = new ContractUploads(space, Clock.systemUTC(), new ContractUploads.Quota(1 << 20, 16), null, null);
        uploads = new GenUiUploads(actions::declaredNow, (who, module) -> true, area, cluster::get, 200L << 20, Duration.ofSeconds(5), audit, false);
        actions.uploads(uploads);
        services.uploads(uploads);
        executor = new RunExecutor(new RunJournal(dir.resolve("jobs/journal"), "local", Clock.systemUTC(), Duration.ofDays(7)), JobSettings.DEFAULTS,
                Clock.systemUTC()).start();
        jobs = new GenUiJobs(executor, services, uploads, actions::declaredNow, cluster::get, confirmations, audit, people::get,
                who -> who.roles().contains("admin"));
        services.jobs(jobs);
    }

    @AfterEach
    void close() {
        loader.hold = false;
        executor.close();
        ds.close();
    }

    String upload(Principal p, String text) {
        Map<String, Object> r = uploads.receive(p, "loads.file", "trades.csv", -1, new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
        assertThat(r).containsKeys("handle", "name", "bytes", "mediaType", "checks");
        return (String) r.get("handle");
    }

    Map<String, Object> until(Principal p, String run, String state) throws InterruptedException {
        for (int i = 0; i < 250; i++) {
            Map<String, Object> row = jobs.one(p, run);
            if (state.equals(row.get("state"))) {
                return row;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("run " + run + " never reached " + state + ": " + jobs.one(p, run));
    }

    @Test
    void anUploadIsDescribedAndAnswersAHandleWithTheTypeFoundByContent() {
        assertThat(actions.describe(DAN)).anySatisfy(m -> assertThat(m).containsEntry("id", "loads.file").containsEntry("mode", "upload"));
        assertThat(actions.describe(VIC)).noneMatch(m -> "loads.file".equals(m.get("id")));
        Map<String, Object> r = uploads.receive(DAN, "loads.file", "../../etc/trades.csv", 12, new ByteArrayInputStream("a,b\n1,2\n".getBytes(StandardCharsets.UTF_8)));
        assertThat((String) r.get("handle")).matches("u-[A-Za-z0-9_-]{32,}");
        assertThat(r.get("mediaType")).isEqualTo("text/csv");
        assertThat(String.valueOf(r.get("name"))).doesNotContain("/");
        assertThat(events).anySatisfy(e -> assertThat(e.toString()).contains("genui.upload").contains("sha256=").doesNotContain((String) r.get("handle")));
        assertThatThrownBy(() -> uploads.receive(DAN, "loads.file", "big.csv", 5000, new ByteArrayInputStream(new byte[0])))
                .as("the length is refused before a byte is read").satisfies(t -> assertThat(((GenUiException) t).code()).isEqualTo("ACT-413"));
        assertThatThrownBy(() -> uploads.receive(VIC, "loads.file", "x.csv", 3, new ByteArrayInputStream("a,b".getBytes(StandardCharsets.UTF_8))))
                .satisfies(t -> assertThat(((GenUiException) t).code()).isEqualTo("ACT-404"));
    }

    @Test
    void aJobTakesTheHandleRunsWithTheFileAndTheHandleIsUsedOnce() throws Exception {
        String h = upload(DAN, "a,b\n1,2\n");
        Map<String, Object> out = actions.submit(DAN, "loads.run", GenUiServiceActionsTest.body("input", Map.of("file", h)));
        String run = (String) out.get("job");
        assertThat(run).as(String.valueOf(out)).startsWith("r-");
        Map<String, Object> done = until(DAN, run, "done");
        assertThat(done).containsEntry("by", "dan").containsEntry("words", "loaded");
        assertThat(loader.seen).containsExactly("dan:trades.csv:text/csv:8");
        assertThatThrownBy(() -> actions.submit(DAN, "loads.run", GenUiServiceActionsTest.body("input", Map.of("file", h))))
                .as("a used handle").satisfies(t -> assertThat(((GenUiException) t).code()).isEqualTo("ACT-423"));
        String other = upload(EVE, "a,b\n");
        assertThatThrownBy(() -> actions.submit(DAN, "loads.run", GenUiServiceActionsTest.body("input", Map.of("file", other))))
                .as("another person's handle reads as unknown").satisfies(t -> assertThat(((GenUiException) t).code()).isEqualTo("ACT-423"));
        assertThat(events).anySatisfy(e -> assertThat(e.toString()).contains("genui.job.start").contains("job=" + run));
    }

    @Test
    void aJobThatChangesIsConfirmedByAPerson() throws Exception {
        String h = upload(DAN, "a,b\n");
        Map<String, Object> input = Map.of("file", h);
        assertThatThrownBy(() -> actions.submit(DAN, "loads.push", GenUiServiceActionsTest.body("input", input)))
                .satisfies(t -> assertThat(((GenUiException) t).code()).isEqualTo("ACT-428"));
        Map<String, Object> c = actions.confirm(DAN, "loads.push", GenUiServiceActionsTest.body("input", input));
        assertThat(c.get("ok")).as(String.valueOf(c)).isEqualTo(true);
        Map<String, Object> out = actions.submit(DAN, "loads.push", GenUiServiceActionsTest.body("input", input, "confirmation", c.get("token")));
        until(DAN, (String) out.get("job"), "done");
        assertThatThrownBy(() -> actions.confirm(DAN, "loads.run", GenUiServiceActionsTest.body("input", input)))
                .as("a job that changes nothing is not confirmed").satisfies(t -> assertThat(((GenUiException) t).code()).isEqualTo("ACT-400"));
    }

    @Test
    void aRunIsSeenAndCancelledOnlyAsTheContractSays() throws Exception {
        loader.hold = true;
        String run = (String) actions.submit(DAN, "loads.run", GenUiServiceActionsTest.body("input", Map.of("file", upload(DAN, "a\n")))).get("job");
        until(DAN, run, "running");
        assertThatThrownBy(() -> jobs.one(EVE, run)).as("another data-admin without watch").satisfies(t -> assertThat(((GenUiException) t).code()).isEqualTo("ACT-404"));
        assertThat(jobs.rows(VIC, null, null, 10)).as("watch: viewer").anySatisfy(r -> assertThat(r).containsEntry("id", run).containsEntry("cancel", false));
        assertThatThrownBy(() -> jobs.confirmCancel(VIC, run)).satisfies(t -> assertThat(((GenUiException) t).code()).isEqualTo("ACT-403"));
        assertThatThrownBy(() -> jobs.cancel(OLA, run, null)).as("cancel: ops, without a token").satisfies(t -> assertThat(((GenUiException) t).code()).isEqualTo("ACT-428"));
        String token = (String) jobs.confirmCancel(OLA, run).get("token");
        assertThatThrownBy(() -> jobs.cancel(OLA, "r-other", token)).satisfies(t -> assertThat(((GenUiException) t).code()).isEqualTo("ACT-404"));
        jobs.cancel(OLA, run, (String) jobs.confirmCancel(OLA, run).get("token"));
        until(DAN, run, "cancelled");
        assertThatThrownBy(() -> jobs.confirmCancel(DAN, run)).satisfies(t -> assertThat(((GenUiException) t).code()).isEqualTo("ACT-409"));
        assertThat(jobs.rows(ADA, null, null, 10)).as("an administrator sees every run").anySatisfy(r -> assertThat(r).containsEntry("id", run));
    }

    @Test
    void aClusterWithoutTheSharedFolderOffersNoJobAndTakesNoUpload() {
        cluster.set("one node of a cluster, its data folder on its own disk");
        assertThat(actions.describe(DAN)).noneMatch(m -> "loads.run".equals(m.get("id")));
        assertThatThrownBy(() -> uploads.receive(DAN, "loads.file", "t.csv", 3, new ByteArrayInputStream("a,b".getBytes(StandardCharsets.UTF_8))))
                .satisfies(t -> assertThat(((GenUiException) t).code()).isEqualTo("ACT-503"));
    }

    @Test
    void noCodePanelStartsAJobOrSendsAFile() {
        assertThat(GenUiServiceActions.bridgeRefusal(LOAD)).isNotNull();
        assertThat(GenUiServiceActions.bridgeRefusal(PUSH)).isNotNull();
    }

    @Test
    void theSniffersAndTheContractsNameTheSameEndings() {
        assertThat(com.ash.drishtiplatform.framework.common.sources.UploadSniffers.MEDIA.keySet()).containsExactlyInAnyOrderElementsOf(ActionContract.SNIFFED);
    }

    @Test
    @SuppressWarnings("unchecked")
    void theKernelDeclaresTheRunsAndNoticesContracts() throws Exception {
        Map<String, Object> doc;
        try (var in = com.ash.drishtiplatform.framework.server.api.access.KernelContracts.class.getResourceAsStream("kernel-contracts.yaml")) {
            doc = (Map<String, Object>) new org.yaml.snakeyaml.Yaml().load(in);
        }
        List<Object> reads = ((List<Object>) doc.get("reads")).stream().filter(r -> List.of("job-runs", "notices").contains(((Map<?, ?>) r).get("name"))).toList();
        List<Object> acts = ((List<Object>) doc.get("actions")).stream()
                .filter(a -> String.valueOf(((Map<?, ?>) a).get("id")).matches("kernel\\.(job-runs|notices)\\..*")).toList();
        assertThat(com.ash.drishtiplatform.api.kernel.preview.ReadContract.listOf(reads, "kernel-contracts.yaml")).extracting(r -> r.provider())
                .containsExactly("kernel.job-runs", "kernel.notices");
        assertThat(com.ash.drishtiplatform.api.kernel.preview.ReadContract.listOf(reads, "kernel-contracts.yaml").get(0).columns().keySet())
                .as("a run's trigger, the fire it ran for and its seconds, as RunRecord.row writes them").contains("trigger", "scheduledFor", "seconds");
        assertThat(ActionContract.listOf(acts, "kernel-contracts.yaml")).extracting(ActionContract::handler)
                .containsExactly("kernel.job-runs.cancel", "kernel.notices.mark-read", "kernel.notices.subscribe");
    }
}
