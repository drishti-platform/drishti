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
package com.ash.drishtiplatform.framework.common.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.Worker;
import com.ash.drishtiplatform.api.engine.WorkerSpec;
import com.ash.drishtiplatform.api.engine.Workers;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The node's one cap on Python worker processes: sets reserve their maximum, are cut down to what is left, are refused with nothing left, and give it back. */
@Tag("kernel")
class WorkerCapTest {

    private static final class Fake implements Workers {
        final List<WorkerSpec> started = new ArrayList<>();
        final List<Boolean> closed = new ArrayList<>();

        @Override
        public Worker start(WorkerSpec spec) {
            started.add(spec);
            int i = closed.size();
            closed.add(false);
            return new Worker() {
                @Override
                public byte[] call(String requestId, String op, byte[] body, com.ash.drishtiplatform.api.engine.RequestClass c, com.ash.drishtiplatform.api.engine.Control control) {
                    return body;
                }

                @Override
                public byte[] call(String requestId, String op, byte[] body, com.ash.drishtiplatform.api.engine.RequestClass c, com.ash.drishtiplatform.api.engine.Control control,
                        Progress progress, HostCalls hostCalls) throws EngineException {
                    return hostCalls.call(op, body);
                }

                @Override
                public void cancel(String requestId) {}

                @Override
                public void kill(String why) {}

                @Override
                public Status status() {
                    return new Status(Status.RUNNING, "", 0, 0, 0, 0, null, 0);
                }

                @Override
                public void close() {
                    closed.set(i, true);
                }
            };
        }
    }

    private static WorkerSpec spec(String name, int min, int max) {
        return new WorkerSpec(name, WorkerSpec.Kind.PYTHON, "m", List.of(), List.of(), min, max, "auto", "standard", 0, 0, 0, null, null, 0.5);
    }

    @Test
    void aSetIsCutDownToWhatIsLeftAndRefusedWhenNothingIs() throws Exception {
        Fake inner = new Fake();
        WorkerCap cap = new WorkerCap(5);
        Workers w = cap.wrap(inner);
        w.start(spec("a", 0, 3));
        w.start(spec("b", 2, 4));                                       // only 2 are left: max 2, min 2
        assertThat(inner.started.get(1).max()).isEqualTo(2);
        assertThat(inner.started.get(1).min()).isEqualTo(2);
        assertThat(cap.reserved()).isEqualTo(5);
        assertThatThrownBy(() -> w.start(spec("c", 0, 1))).isInstanceOf(EngineException.class).hasMessageContaining("cap of 5")
                .hasMessageContaining("drishti.python-workers-max").extracting(e -> ((EngineException) e).code()).isEqualTo("ENG-7001");
    }

    @Test
    void aCappedSetStillAnswersTheWorkersCallsBackToTheHost() throws Exception {
        Worker w = new WorkerCap(5).wrap(new Fake()).start(spec("a", 0, 3));
        byte[] out = w.call("r1", "run", new byte[] {1}, com.ash.drishtiplatform.api.engine.RequestClass.INTERACTIVE, null, null, (name, body) -> new byte[] {42});
        assertThat(out).containsExactly(42);
    }

    @Test
    void aClosedSetGivesItsShareBackOnceAndZeroIsNoCap() throws Exception {
        Fake inner = new Fake();
        WorkerCap cap = new WorkerCap(3);
        Worker a = cap.wrap(inner).start(spec("a", 0, 3));
        a.close();
        a.close();
        assertThat(cap.reserved()).isZero();
        cap.wrap(inner).start(spec("b", 0, 3));
        assertThat(inner.started.get(1).max()).isEqualTo(3);
        Fake plain = new Fake();
        Workers none = new WorkerCap(0).wrap(plain);
        none.start(spec("x", 0, 500));
        assertThat(plain.started.get(0).max()).isEqualTo(500);
    }
}
