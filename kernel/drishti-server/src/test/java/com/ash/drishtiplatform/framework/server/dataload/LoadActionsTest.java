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
package com.ash.drishtiplatform.framework.server.dataload;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.preview.ActionHandler;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.lake.inbox.DataInbox;
import com.ash.drishtiplatform.lake.inbox.ReadyChecks;
import com.ash.drishtiplatform.lake.inbox.ReadyDesk;
import com.ash.drishtiplatform.lake.inbox.ReadyForm;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

/**
 * The data-load actions (KV-D1 section 6, "Data loads"): an administrator only; {@code loads.preview} answers the {@code .ready} and changes
 * nothing; {@code loads.push} takes the uploaded file onto the ready desk, waits for its checks and pushes it by the route's own push (with the
 * fields and the desk's item); {@code loads.run} then starts a cycle by the route's own Load now; a file that fails its checks, or a run cancelled
 * while it is checked, is discarded and nothing is pushed; a server that does not run the inbox refuses before anything starts.
 */
@Tag("kernel")
class LoadActionsTest {

    static final Principal ADA = new Principal("ada", List.of("admin"));
    static final Principal CAL = new Principal("cal", List.of("analyst"));

    @TempDir Path dir;
    final Entitlements entitlements = Mockito.mock(Entitlements.class);
    /** The desk's answer to {@code state(item)} (its item type is the desk's own, so the answer is given by method name). */
    volatile java.util.function.Supplier<Map<String, Object>> state = () -> Map.of("state", "ready");
    final ReadyDesk desk = Mockito.mock(ReadyDesk.class, Mockito.withSettings().defaultAnswer(i -> "state".equals(i.getMethod().getName())
            ? state.get() : Mockito.RETURNS_DEFAULTS.answer(i)));
    final DataInbox inbox = Mockito.mock(DataInbox.class);
    final ReadyController ready = Mockito.mock(ReadyController.class);
    final DataLoadController loads = Mockito.mock(DataLoadController.class);
    Path file;

    @BeforeEach
    void setUp() throws Exception {
        Mockito.when(entitlements.isAdmin(Mockito.any())).thenAnswer(i -> ((Principal) i.getArgument(0)).roles().contains("admin"));
        Mockito.when(inbox.started()).thenReturn(true);
        file = dir.resolve("u.bin");
        Files.writeString(file, "{\"a\":1}\n", StandardCharsets.UTF_8);
        Mockito.when(desk.receive(Mockito.any(), Mockito.eq("trades-2026-12-30.jsonl"), Mockito.eq(8L), Mockito.eq("ada"))).thenReturn(Map.of("id", "it-1"));
    }

    ActionHandler.Input in(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("file", new ActionHandler.UploadedFile("trades-2026-12-30.jsonl", 8, "application/x-ndjson", file));
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return new ActionHandler.Input(m, Set.of());
    }

    /** A run that records its steps; cancelled when asked. */
    static final class Steps implements ActionHandler.Run {
        final List<String> said = new ArrayList<>();
        volatile boolean cancel;

        @Override
        public void step(int step, int of, String words) {
            said.add(step + "/" + of + " " + words);
        }

        @Override
        public boolean cancelled() {
            return cancel;
        }
    }

    @Test
    void onlyAnAdministratorOnTheServerThatRunsTheInbox() {
        var push = new LoadActions.Push("loads.push", entitlements, () -> desk, () -> inbox, () -> ready);
        assertThat(push.check(CAL, in())).extracting(ActionHandler.Problem::message).containsExactly("only an administrator loads data");
        assertThat(push.check(ADA, in())).isEmpty();
        Mockito.when(inbox.started()).thenReturn(false);
        assertThat(push.check(ADA, in())).extracting(ActionHandler.Problem::message).first().asString().contains("does not run on this server");
        assertThat(new LoadActions.Preview(entitlements, () -> null).check(ADA, in("name", "x.jsonl")))
                .extracting(ActionHandler.Problem::message).containsExactly("the data inbox is not set up on this server");
        assertThat(push.owner()).isEqualTo("core");
    }

    @Test
    void aPreviewAnswersTheReadyAndChangesNothing() throws Exception {
        Mockito.when(desk.preview(Mockito.any(), Mockito.eq("ada"))).thenReturn(new ReadyChecks.Built("table: trades\n", Map.of(), Map.of(), null, null, List.of(), false));
        var o = new LoadActions.Preview(entitlements, () -> desk).apply(ADA, in("name", "trades-2026-12-30.jsonl", "table", "trades"), ActionHandler.Run.NONE);
        assertThat(o.done()).isTrue();
        assertThat(o.output()).containsEntry("text", "table: trades\n");
        ArgumentCaptor<ReadyForm> f = ArgumentCaptor.forClass(ReadyForm.class);
        Mockito.verify(desk).preview(f.capture(), Mockito.eq("ada"));
        assertThat(f.getValue().item()).isNull();
        assertThat(f.getValue().file()).isEqualTo("trades-2026-12-30.jsonl");
        assertThat(f.getValue().table()).isEqualTo("trades");
        Mockito.verify(desk, Mockito.never()).receive(Mockito.any(), Mockito.any(), Mockito.anyLong(), Mockito.any());
    }

    @Test
    void aPushWaitsForTheChecksThenPushesByTheRoute() throws Exception {
        AtomicInteger asked = new AtomicInteger();
        state = () -> Map.of("state", asked.incrementAndGet() < 2 ? "inspecting" : "ready");
        Mockito.when(ready.push(Mockito.any(), Mockito.eq(ADA))).thenReturn(new ReadyDesk.Pushed("trades-2026-12-30.jsonl", "trades-2026-12-30.jsonl.ready",
                "abc", 1L, "table: trades", false, "local", null));
        Steps run = new Steps();
        var o = new LoadActions.Push("loads.push", entitlements, () -> desk, () -> inbox, () -> ready).apply(ADA, in("table", "trades", "mode", "append"), run);
        assertThat(o.done()).as(String.valueOf(o.problems())).isTrue();
        assertThat(o.output()).containsEntry("rows", 1L).containsEntry("marker", "trades-2026-12-30.jsonl.ready");
        ArgumentCaptor<ReadyForm> f = ArgumentCaptor.forClass(ReadyForm.class);
        Mockito.verify(ready).push(f.capture(), Mockito.eq(ADA));
        assertThat(f.getValue().item()).isEqualTo("it-1");
        assertThat(f.getValue().mode()).isEqualTo("append");
        assertThat(run.said).containsExactly("1/3 taking the file in", "2/3 checking the file: its SHA-256 and rows",
                "3/3 pushing the file and its .ready into the inbox");
    }

    @Test
    void aRunPushesThenStartsACycle() throws Exception {
        Mockito.when(ready.push(Mockito.any(), Mockito.eq(ADA))).thenReturn(new ReadyDesk.Pushed("trades-2026-12-30.jsonl", "m", "abc", 1L, "t", false, "local", null));
        Mockito.when(loads.run(ADA)).thenReturn(Map.of("started", true, "by", "ada"));
        var o = new LoadActions.RunLoad(entitlements, () -> desk, () -> inbox, () -> ready, () -> loads).apply(ADA, in(), new Steps());
        assertThat(o.output()).containsEntry("started", true);
        assertThat(o.words()).contains("a load cycle started");
        Mockito.verify(loads).run(ADA);
    }

    @Test
    void aFileThatFailsItsChecksOrACancelPushesNothing() throws Exception {
        state = () -> Map.of("state", "failed", "error", "line 3 is not JSON");
        var push = new LoadActions.Push("loads.push", entitlements, () -> desk, () -> inbox, () -> ready);
        var o = push.apply(ADA, in(), new Steps());
        assertThat(o.done()).isFalse();
        assertThat(o.problems().get(0).message()).contains("line 3 is not JSON");
        state = () -> Map.of("state", "inspecting");
        Steps cancelled = new Steps();
        cancelled.cancel = true;
        assertThat(push.apply(ADA, in(), cancelled).problems().get(0).message()).contains("stopped when asked");
        Mockito.verify(desk, Mockito.times(2)).discard("it-1", "ada");
        Mockito.verify(ready, Mockito.never()).push(Mockito.any(), Mockito.any());
    }
}
