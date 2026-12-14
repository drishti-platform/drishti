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
package com.ash.drishtiplatform.framework.compute.functions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.api.engine.FunctionResult;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("kernel")
class FunctionCatalogueTest {

    private static FunctionInfo info(String ref, FunctionInfo.State state, String reason) {
        return new FunctionInfo(ref, ref.substring(0, ref.indexOf('/')), "t", "d", Map.of(), Map.of(), null, "table", false, true, state, reason);
    }

    private static class Fake implements FunctionSource {
        final String kind;
        final List<FunctionInfo> infos;

        Fake(String kind, FunctionInfo... infos) {
            this.kind = kind;
            this.infos = List.of(infos);
        }

        @Override
        public String kind() {
            return kind;
        }

        @Override
        public List<FunctionInfo> list() {
            return infos;
        }

        @Override
        public FunctionResult call(FunctionCall c) throws EngineException {
            return FunctionResult.ofValue(c.params().get("echo"));
        }
    }

    private static final class Gate implements FunctionGate {
        final List<String> audit = Collections.synchronizedList(new ArrayList<>());

        @Override
        public boolean may(ComputeRequest.Viewer v, FunctionInfo f) {
            return v.user().equals("a");
        }

        @Override
        public void audit(ComputeRequest.Viewer v, String ref, String outcome, long millis) {
            audit.add(v.user() + " " + ref + " " + outcome);
        }
    }

    private static ComputeRequest.Viewer viewer(String user) {
        return new ComputeRequest.Viewer(user, List.of(), "");
    }

    private static FunctionCall call(String ref, String user, Object echo) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("echo", echo);
        return new FunctionCall(ref, Map.of(), p, viewer(user), null);
    }

    @Test
    void theLaterOfTwoWithOneReferenceIsOff() {
        FunctionCatalogue c = new FunctionCatalogue(new Gate());
        c.add(new Fake("python", info("p/f@1", FunctionInfo.State.AVAILABLE, null)));
        c.add(new Fake("engine", info("p/f@1", FunctionInfo.State.AVAILABLE, null)));
        List<FunctionInfo> l = c.list();
        assertThat(l).hasSize(2);
        assertThat(l.stream().filter(f -> f.state() == FunctionInfo.State.OFF).count()).isEqualTo(1);
        assertThat(l.stream().filter(f -> f.state() == FunctionInfo.State.OFF).findFirst().orElseThrow().reason()).contains("p/f@1");
    }

    @Test
    void anOffFunctionIsRefusedEng3006() {
        FunctionCatalogue c = new FunctionCatalogue(new Gate());
        c.add(new Fake("python", info("p/f@1", FunctionInfo.State.OFF, "compute is off (compute.enabled)")));
        assertThatThrownBy(() -> c.call(call("p/f@1", "a", 1))).isInstanceOf(EngineException.class).hasMessageContaining("compute is off")
                .extracting(e -> ((EngineException) e).code()).isEqualTo("ENG-3006");
        assertThatThrownBy(() -> c.call(call("p/none@1", "a", 1))).extracting(e -> ((EngineException) e).code()).isEqualTo("ENG-3006");
    }

    @Test
    void aRefusalIsAuditedOnceAndASuccessOnce() throws Exception {
        Gate g = new Gate();
        FunctionCatalogue c = new FunctionCatalogue(g);
        c.add(new Fake("python", info("p/f@1", FunctionInfo.State.AVAILABLE, null)));
        assertThatThrownBy(() -> c.call(call("p/f@1", "b", 1))).extracting(e -> ((EngineException) e).code()).isEqualTo("ENG-3008");
        assertThat(g.audit).containsExactly("b p/f@1 refused ENG-3008");
        g.audit.clear();
        try (FunctionResult r = c.call(call("p/f@1", "a", 7))) {
            assertThat(r.value()).isEqualTo(7);
        }
        assertThat(g.audit).hasSize(1);
        assertThat(g.audit.get(0)).startsWith("a p/f@1 ok");
    }

    @Test
    void twoUsersAtOnceNeverCrossTheirResultsOrAudit() throws Exception {
        Gate g = new Gate();
        FunctionCatalogue c = new FunctionCatalogue(g);
        c.add(new Fake("python", info("p/f@1", FunctionInfo.State.AVAILABLE, null)));
        ExecutorService ex = Executors.newFixedThreadPool(8);
        List<Future<String>> out = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            final int n = i;
            out.add(ex.submit(() -> {
                try (FunctionResult r = c.call(call("p/f@1", "a", "a" + n))) {
                    return r.value().equals("a" + n) ? "ok" : "WRONG " + r.value();
                }
            }));
            out.add(ex.submit(() -> {
                try {
                    c.call(call("p/f@1", "b", "b" + n)).close();
                    return "B ALLOWED";
                } catch (EngineException e) {
                    return e.code();
                }
            }));
        }
        int a = 0;
        int b = 0;
        for (int i = 0; i < out.size(); i++) {
            String s = out.get(i).get(30, TimeUnit.SECONDS);
            if (i % 2 == 0) {
                assertThat(s).isEqualTo("ok");
                a++;
            } else {
                assertThat(s).isEqualTo("ENG-3008");
                b++;
            }
        }
        ex.shutdown();
        assertThat(a).isEqualTo(200);
        assertThat(b).isEqualTo(200);
        assertThat(g.audit.stream().filter(s -> s.startsWith("a ") && s.contains(" ok")).count()).isEqualTo(200);
        assertThat(g.audit.stream().filter(s -> s.equals("b p/f@1 refused ENG-3008")).count()).isEqualTo(200);
        assertThat(g.audit).hasSize(400);
        assertThat(c.stats().row("p/f@1").calls()).isEqualTo(400);
        assertThat(c.stats().row("p/f@1").failures()).isZero();
    }

    @Test
    void forEngineRefusesARequestNotInFlight() throws Exception {
        FunctionCatalogue c = new FunctionCatalogue(new Gate());
        c.add(new Fake("python", info("p/f@1", FunctionInfo.State.AVAILABLE, null)));
        var fns = c.forEngine("eng", id -> java.util.Optional.empty());
        assertThat(fns.list()).hasSize(1);
        var req = com.ash.drishtiplatform.api.engine.Request.class;
        assertThat(req).isNotNull();
        assertThatThrownBy(() -> fns.function("p/f@1").call()).extracting(e -> ((EngineException) e).code()).isEqualTo("ENG-3008");
    }

    @Test
    void theOutcomeWordsAndTheCountersAgreeWithTheAuditOneForOne() throws Exception {
        Gate g = new Gate();
        FunctionCatalogue c = new FunctionCatalogue(g);
        c.add(new Fake("python", info("p/f@1", FunctionInfo.State.AVAILABLE, null)) {
            @Override
            public FunctionResult call(FunctionCall call) throws EngineException {
                Object echo = call.params().get("echo");
                if ("retry-ok".equals(echo)) {
                    call.retried().accept(1);
                    return FunctionResult.ofValue(1);
                }
                if ("retry-fail".equals(echo)) {
                    call.retried().accept(1);
                    throw new EngineException("ENG-7001", EngineException.Kind.UNAVAILABLE, "the worker died");
                }
                if ("fail".equals(echo)) {
                    throw new EngineException("ENG-7001", EngineException.Kind.UNAVAILABLE, "the worker died");
                }
                return super.call(call);
            }
        });
        c.call(call("p/f@1", "a", 1)).close();
        c.call(call("p/f@1", "a", "retry-ok")).close();
        for (String what : new String[] {"retry-fail", "fail"}) {
            assertThatThrownBy(() -> c.call(call("p/f@1", "a", what))).isInstanceOf(EngineException.class);
        }
        assertThatThrownBy(() -> c.call(call("p/f@1", "b", 1))).isInstanceOf(EngineException.class);
        assertThat(g.audit).hasSize(5);
        assertThat(g.audit.get(1)).contains("ok retried");
        assertThat(g.audit.get(2)).endsWith("failed ENG-7001 retried");
        assertThat(g.audit.get(3)).endsWith("failed ENG-7001");
        FunctionStats.Row r = c.stats().row("p/f@1");
        assertThat(r.calls()).isEqualTo(5);
        assertThat(r.failures()).isEqualTo(2);
        assertThat(r.retries()).isEqualTo(2);
        assertThat(r.lastError()).isEqualTo("failed ENG-7001");
    }
}
