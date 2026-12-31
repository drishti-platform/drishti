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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.genui.tools.GenUiElements;
import com.ash.drishtiplatform.framework.server.genui.tools.GenUiStreams;
import com.ash.drishtiplatform.rachana.stream.StreamLimits;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The tools' server parts without a server: the card's kinds are the compiler's one Elements source; a stream is
 * its owner's alone, the open count holds, a quiet stream ends and its end op stays readable for a short time, AI off streams nothing, the end
 * stores a board only after its own check, a frame that throws is refused in words, and the ops are numbered and bounded.
 */
@Tag("kernel")
class GenUiToolsTest {

    static final Principal ANA = new Principal("ana", List.of("author"));
    static final Principal BEN = new Principal("ben", List.of("author"));

    // ---- elements: the one source -------------------------------------------------------------------------------------------------

    @Test
    void theCardOffersExactlyWhatTheCompilerHolds() {
        GenUiElementsSource source = GenUiElementsSource.read(GenUiElementsSourceTest.MANIFEST.toString(), List.of("el.test-dial"));
        GenUiElements card = new GenUiElements(source);
        assertThat(card.offered()).containsExactly("el.test-dial").isEqualTo(source.offered());
        assertThat(card.offered()).allSatisfy(k -> assertThat(source.manifest().kind(k)).isNotNull());
        assertThat(card.get("el.test-dial")).containsEntry("found", true).containsKey("schema");
        assertThat(card.get("el.test-picker")).as("not offered by the site: not on the card either").containsEntry("found", false);
        assertThat(card.get("el.test-view")).containsEntry("found", false).containsKey("use");
        assertThat(card.search("dial", 5, null)).singleElement().satisfies(h -> assertThat(h.get("kind")).isEqualTo("el.test-dial"));
        assertThat(GenUiElements.none().offered()).isEmpty();
    }

    // ---- streams ------------------------------------------------------------------------------------------------------------------

    final AtomicLong now = new AtomicLong(1_000_000);
    final AtomicBoolean ok = new AtomicBoolean(true);
    final AtomicBoolean boom = new AtomicBoolean(false);
    final AtomicReference<String> lastText = new AtomicReference<>();
    final java.util.concurrent.atomic.AtomicInteger inflate = new java.util.concurrent.atomic.AtomicInteger(1);   // a panel's dataset in its view
    final GenUiCheck check = mock(GenUiCheck.class);
    final GenUiBoardView views = mock(GenUiBoardView.class);
    final GenUiBoards boards = mock(GenUiBoards.class);
    final GenUiAudit audit = mock(GenUiAudit.class);
    final ObjectMapper json = spy(new ObjectMapper());

    @SuppressWarnings("unchecked")
    GenUiStreams streams(int maxOpen, boolean ai) {
        when(check.verify(any(), anyString())).thenAnswer(i -> {
            lastText.set(i.getArgument(1));
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("ok", ok.get());
            v.put("problems", ok.get() ? List.of() : List.of(Map.of("code", "RGK-111", "severity", "error", "message", "no")));
            v.put("plan", Map.of("tables", List.of(), "fragments", List.of()));
            v.put("sutra_hash", "h");
            return v;
        });
        when(views.view(any(), anyString(), anyString())).thenAnswer(i -> {
            if (boom.get()) {
                throw new IllegalStateException("a defect deep in the view");
            }
            return null;
        });
        doAnswer(i -> {                                                 // the view a frame draws: its panels by id, from the text checked
            Object root = new org.yaml.snakeyaml.Yaml().load(lastText.get());
            List<Map<String, Object>> panels = new ArrayList<>();
            if (root instanceof Map<?, ?> m && m.get("panels") instanceof List<?> l) {
                for (Object o : l) {
                    if (o instanceof Map<?, ?> p) {
                        panels.add(Map.of("id", String.valueOf(p.get("id")), "kind", String.valueOf(p.get("kind")), "data", String.valueOf(p.get("text")).repeat(inflate.get())));
                    }
                }
            }
            return Map.of("title", "t", "panels", panels);
        }).when(json).convertValue(any(), eq(Map.class));
        when(boards.create(anyString(), any())).thenReturn(new GenUiBoards.Board("b1", 1, "ana", "n", "s", "h", "q", List.of(), List.of(), false, 0L, 0L, null));
        return new GenUiStreams(check, views, boards, audit, json, StreamLimits.DEFAULTS, maxOpen, ai, now::get);
    }

    static Map<String, Object> head() {
        return Map.of("head", Map.of("rachana", "1.10", "sutra", "s", "version", 1, "title", Map.of("id", "'s'")));
    }

    static Map<String, Object> panel(String id, String text) {
        return Map.of("panel", Map.of("id", id, "kind", "markdown", "text", text));
    }

    @Test
    void aStreamIsItsOwnersAloneAndTheOpenCountHolds() {
        GenUiStreams s = streams(2, true);
        String a = String.valueOf(s.begin(ANA, head()).get("board"));
        assertThatThrownBy(() -> s.panel(BEN, a, panel("p", "x"))).isInstanceOf(GenUiException.class)
                .satisfies(e -> assertThat(((GenUiException) e).code()).isEqualTo("RGK-195"));
        assertThatThrownBy(() -> s.ops(BEN, a, 0)).as("another user's ops are unknown").isInstanceOf(GenUiException.class)
                .satisfies(e -> assertThat(((GenUiException) e).status()).isEqualTo(404));
        s.begin(ANA, head());
        assertThatThrownBy(() -> s.begin(ANA, head())).satisfies(e -> assertThat(((GenUiException) e).code()).isEqualTo("RGK-196"));
        s.begin(BEN, head());                                           // the count is per user
        assertThat(s.openCount()).isEqualTo(3);
    }

    @Test
    void twoBeginsAtOnceNeverBothPassTheLimit() throws Exception {
        GenUiStreams s = streams(1, true);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(8);
        List<java.util.concurrent.Future<Boolean>> runs = new ArrayList<>();
        java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
        for (int i = 0; i < 8; i++) {
            runs.add(pool.submit(() -> {
                go.await();
                try {
                    s.begin(ANA, head());
                    return true;
                } catch (GenUiException e) {
                    return false;
                }
            }));
        }
        go.countDown();
        int passed = 0;
        for (var r : runs) {
            passed += r.get() ? 1 : 0;
        }
        pool.shutdown();
        assertThat(passed).as("check-then-put is one step").isEqualTo(1);
        assertThat(s.openCount()).isEqualTo(1);
    }

    @Test
    void aQuietStreamEndsAndItsEndStaysReadableForAShortTime() {
        GenUiStreams s = streams(2, true);
        String a = String.valueOf(s.begin(ANA, head()).get("board"));
        now.addAndGet(StreamLimits.DEFAULTS.quietMs() + 1);
        s.reap();
        assertThat(s.openCount()).isZero();
        GenUiStreams.Ops ops = s.ops(ANA, a, 0);
        assertThat(ops.state()).isNotEqualTo("open");
        assertThat(ops.ops()).as("the end op is there for the board page").isNotEmpty();
        assertThatThrownBy(() -> s.panel(ANA, a, panel("p", "x"))).satisfies(e -> assertThat(((GenUiException) e).code()).isEqualTo("RGK-195"));
        now.addAndGet(GenUiStreamsAccess.keepEndedMs() + 1);
        s.reap();
        assertThatThrownBy(() -> s.ops(ANA, a, 0)).as("then it is forgotten").isInstanceOf(GenUiException.class);
        assertThat(s.keptBytes()).isZero();
    }

    @Test
    void aiOffStreamsNothing() {
        GenUiStreams s = streams(2, false);
        assertThatThrownBy(() -> s.begin(ANA, head())).satisfies(e -> assertThat(((GenUiException) e).code()).isEqualTo("RGK-215"));
        assertThat(s.openCount()).isZero();
    }

    @Test
    void theEndStoresABoardOnlyAfterItsOwnCheck() {
        GenUiStreams s = streams(2, true);
        String a = String.valueOf(s.begin(ANA, head()).get("board"));
        s.panel(ANA, a, panel("p", "hello"));
        ok.set(false);                                                  // the board check refuses at the end
        Map<String, Object> end = s.end(ANA, a);
        assertThat(end.get("published")).isEqualTo(false);
        verify(boards, never()).create(anyString(), any());
        ok.set(true);
        String b = String.valueOf(s.begin(ANA, head()).get("board"));
        s.panel(ANA, b, panel("p", "hello"));
        Map<String, Object> done = s.end(ANA, b);
        assertThat(done).containsEntry("published", true).containsEntry("board", "b1");
    }

    @Test
    void eachFrameIsCompiledWithTheRightsOfItsOwnCallNotThoseOfTheBegin() {
        GenUiStreams s = streams(2, true);
        Principal wide = new Principal("ana", List.of("author", "all-desks"));
        Principal narrow = new Principal("ana", List.of("author"));
        String a = String.valueOf(s.begin(wide, head()).get("board"));
        clearInvocations(check, views);
        s.panel(narrow, a, panel("p", "x"));
        org.mockito.ArgumentCaptor<Principal> checked = org.mockito.ArgumentCaptor.forClass(Principal.class);
        org.mockito.ArgumentCaptor<Principal> drawn = org.mockito.ArgumentCaptor.forClass(Principal.class);
        verify(check, atLeastOnce()).verify(checked.capture(), anyString());
        verify(views, atLeastOnce()).view(drawn.capture(), anyString(), anyString());
        assertThat(checked.getAllValues()).as("the frame is checked as the person now").containsOnly(narrow);
        assertThat(drawn.getAllValues()).as("and drawn as the person now: a role taken away after the begin is not kept").containsOnly(narrow);
        clearInvocations(check, views);
        s.end(wide, a);
        verify(check, atLeastOnce()).verify(checked.capture(), anyString());
        assertThat(checked.getValue()).isEqualTo(wide);
    }

    @Test
    void aFrameThatThrowsIsRefusedInWordsNeverA500() {
        GenUiStreams s = streams(2, true);
        String a = String.valueOf(s.begin(ANA, head()).get("board"));
        boom.set(true);
        Map<String, Object> r = s.panel(ANA, a, panel("p", "x"));
        assertThat(r.get("accepted")).isEqualTo(false);
        assertThat(String.valueOf(r.get("problems"))).contains("RCH-2001");
    }

    @Test
    void opsAreNumberedSoAReaderNeverSkipsOrRepeats() {
        GenUiStreams s = streams(2, true);
        String a = String.valueOf(s.begin(ANA, head()).get("board"));
        GenUiStreams.Ops first = s.ops(ANA, a, 0);
        assertThat(first.from()).isZero();
        long next = first.next();
        for (int i = 0; i < 5; i++) {
            s.panel(ANA, a, panel("p" + i, "text " + i));
        }
        GenUiStreams.Ops more = s.ops(ANA, a, next);
        assertThat(more.from()).isEqualTo(next);
        assertThat(more.next()).isEqualTo(next + more.ops().size());
        assertThat(s.ops(ANA, a, more.next()).ops()).as("nothing new: nothing repeated").isEmpty();
        assertThat(s.ops(ANA, a, 0).ops()).hasSize((int) more.next());
        assertThat(s.keptBytes()).isPositive();
    }

    @Test
    void opsHoldAByteBudgetAndAReaderBehindIsToldOfTheGap() {
        GenUiStreams s = streams(2, true);
        String a = String.valueOf(s.begin(ANA, head()).get("board"));
        inflate.set(400);                                               // each panel's view carries ~400 KB of dataset
        int sent = 0;
        for (int i = 0; i < 15; i++) {
            if (Boolean.TRUE.equals(s.panel(ANA, a, panel("p" + i, "y".repeat(1000) + i)).get("accepted"))) {
                sent++;
            }
        }
        assertThat(sent).isPositive();
        GenUiStreams.Ops ops = s.ops(ANA, a, 0);
        assertThat(ops.from()).as("the oldest were dropped and the reader is told").isPositive();
        assertThat(s.keptBytes()).isLessThanOrEqualTo(GenUiStreamsAccess.maxStreamBytes());
    }

    @Test
    void finishedStreamsGiveWayBeforeAnOpenOneLosesOps() {
        GenUiStreams s = streams(2, true);                              // the node's budget full of finished streams
        inflate.set(400);
        for (int k = 0; k < 10; k++) {
            String id = String.valueOf(s.begin(ANA, head()).get("board"));
            for (int i = 0; i < 10; i++) {
                s.panel(ANA, id, panel("p" + i, "z".repeat(1000) + k + "-" + i));
            }
            s.end(ANA, id);
        }
        assertThat(s.openCount()).isZero();
        String fresh = String.valueOf(s.begin(ANA, head()).get("board"));
        for (int i = 0; i < 3; i++) {
            s.panel(ANA, fresh, panel("q" + i, "w".repeat(1000) + i));
        }
        GenUiStreams.Ops ops = s.ops(ANA, fresh, 0);
        assertThat(ops.from()).as("the open stream kept every op").isZero();
        assertThat(ops.ops()).hasSize((int) ops.next());
        assertThat(s.keptBytes()).isLessThanOrEqualTo(32L * 1024 * 1024);
    }

    /** The bounds the tests read (package-private constants of the tools package). */
    static final class GenUiStreamsAccess {
        static long keepEndedMs() {
            return 60_000;
        }

        static long maxStreamBytes() {
            return 4L * 1024 * 1024;
        }
    }
}
