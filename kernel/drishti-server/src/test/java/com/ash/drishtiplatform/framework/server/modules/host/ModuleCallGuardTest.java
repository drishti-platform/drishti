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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.extension.Extensions;
import com.ash.drishtiplatform.api.kernel.api.health.HealthFigures;
import com.ash.drishtiplatform.api.kernel.api.pivot.PivotProvider;
import com.ash.drishtiplatform.api.kernel.api.pivot.PivotSourceProvider;
import com.ash.drishtiplatform.framework.module.runtime.Contributions.Surface;
import com.ash.drishtiplatform.framework.server.modules.host.ModuleCallGuard.Fault;
import com.ash.drishtiplatform.framework.server.modules.host.ModuleCallGuard.Refused;
import com.ash.drishtiplatform.api.engine.Health;
import jakarta.servlet.ServletException;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The module call guard: what is a fault, when a surface is out, the cool-down and the one trial call (MICROKERNEL.md section 3). */
@Tag("kernel")
class ModuleCallGuardTest {

    public interface Thing {
        String say();

        void close();
    }

    public interface Other {
        String other();
    }

    /** A module's object: throws what the test sets, counts its calls. */
    static class Target implements Thing, Other {
        volatile Throwable toThrow;
        volatile Runnable inside = () -> { };
        int calls;
        int closes;

        @Override
        public String say() {
            calls++;
            inside.run();
            if (toThrow != null) {
                Target.<RuntimeException>sneaky(toThrow);
            }
            return "said";
        }

        @Override
        public void close() {
            closes++;
        }

        @Override
        public String other() {
            return "other";
        }

        @SuppressWarnings("unchecked")
        static <T extends Throwable> void sneaky(Throwable t) throws T {
            throw (T) t;
        }
    }

    private final AtomicLong nanos = new AtomicLong(1_000_000_000L);
    private ModuleCallGuard guard;
    private final List<String> told = new ArrayList<>();

    @BeforeEach
    void start() {
        guard = new ModuleCallGuard(new ModuleCallGuard.Settings(3, Duration.ofSeconds(60), Duration.ofMinutes(5), Duration.ofSeconds(30)), nanos::get,
                Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC));
        guard.listen((m, w) -> told.add(m + "=" + w));
    }

    @AfterEach
    void stop() {
        guard.close();
    }

    private void advance(Duration d) {
        nanos.addAndGet(d.toNanos());
    }

    private Thing view(Target t) {
        return guard.guard("m", Surface.FUNCTION, Thing.class, t);
    }

    private static Refused refused(Runnable r) {
        return (Refused) catchThrowable(r);
    }

    private static Throwable catchThrowable(Runnable r) {
        try {
            r.run();
            return null;
        } catch (RuntimeException e) {
            return e;
        }
    }

    private void fault(Target t, Thing v, Throwable error) {
        t.toThrow = error;
        assertThatThrownBy(v::say).isInstanceOf(Refused.class);
    }

    @Test
    void aViewAnswersAsItsTargetAndUnwrapsToIt() {
        Target t = new Target();
        Thing v = view(t);
        assertThat(v.say()).isEqualTo("said");
        assertThat(v).isInstanceOf(Other.class);
        assertThat(((Other) v).other()).isEqualTo("other");
        assertThat(ModuleCallGuard.unwrap(v)).isSameAs(t);
        assertThat(ModuleCallGuard.unwrap(t)).isSameAs(t);
    }

    @Test
    void equalsHashCodeAndToStringNeverReachTheModule() {
        Target t = new Target() {
            @Override
            public boolean equals(Object o) {
                throw new AssertionError("equals reached the module");
            }

            @Override
            public int hashCode() {
                throw new AssertionError("hashCode reached the module");
            }

            @Override
            public String toString() {
                throw new AssertionError("toString reached the module");
            }
        };
        Thing v = view(t);
        assertThat(v.equals(v)).isTrue();
        assertThat(v.hashCode()).isEqualTo(System.identityHashCode(v));
        assertThat(v.toString()).startsWith("guarded ");
    }

    @Test
    void anExceptionIsNeverAFault() {
        Target t = new Target();
        Thing v = view(t);
        IllegalArgumentException same = new IllegalArgumentException("bad input");
        t.toThrow = same;
        for (int i = 0; i < 20; i++) {
            assertThatThrownBy(v::say).isSameAs(same);
        }
        assertThat(guard.refused("m", Surface.FUNCTION)).isEmpty();
        assertThat(guard.describe("m").get(0)).containsEntry("faults", 0L).containsEntry("state", "ok");
        assertThat(told).isEmpty();
    }

    @Test
    void oneLinkageErrorFailsThatCallOnly() {
        Target t = new Target();
        Thing v = view(t);
        NoClassDefFoundError e = new NoClassDefFoundError("x/Missing");
        t.toThrow = e;
        Refused r = refused(v::say);
        assertThat(r.fault().status()).isEqualTo(500);
        assertThat(r.fault().code()).isEqualTo("DRS-1039");
        assertThat(r.fault().words()).contains("the module 'm' failed in a call of its functions (Thing.say)").contains("NoClassDefFoundError");
        assertThat(r.getCause()).isSameAs(e);
        assertThat(guard.refused("m", Surface.FUNCTION)).isEmpty();
        assertThat(told).isEmpty();
    }

    @Test
    void threeFaultsInTheWindowTakeTheSurfaceOutAndTheTargetIsNotCalled() {
        Target t = new Target();
        Thing v = view(t);
        for (int i = 0; i < 3; i++) {
            fault(t, v, new NoClassDefFoundError("x/Missing"));
        }
        assertThat(told).hasSize(1);
        assertThat(told.get(0)).startsWith("m=functions failed: 3 faults in 60 s, the last java.lang.NoClassDefFoundError: x/Missing");
        int before = t.calls;
        Refused r = refused(v::say);
        assertThat(r.fault().code()).isEqualTo("DRS-1050");
        assertThat(r.fault().status()).isEqualTo(503);
        assertThat(r.fault().words()).contains("the module 'm' is failed: its functions are out since 12:00:00").contains("one call is tried again at 12:05:00");
        assertThat(t.calls).isEqualTo(before);
        assertThat(guard.refused("m", Surface.FUNCTION)).isPresent();
    }

    @Test
    void faultsOutsideTheWindowDoNotAdd() {
        Target t = new Target();
        Thing v = view(t);
        fault(t, v, new NoClassDefFoundError("a"));
        fault(t, v, new NoClassDefFoundError("b"));
        advance(Duration.ofSeconds(61));
        fault(t, v, new NoClassDefFoundError("c"));
        assertThat(guard.refused("m", Surface.FUNCTION)).isEmpty();
        assertThat(told).isEmpty();
    }

    @Test
    void anOutOfMemoryErrorTakesTheSurfaceOutAtOnce() {
        Target t = new Target();
        Thing v = view(t);
        t.toThrow = new OutOfMemoryError("thrown by the test");
        Refused r = refused(v::say);
        assertThat(r.fault().code()).isEqualTo("DRS-1050");
        assertThat(r.fault().words()).contains("out of memory in a call");
        assertThat(guard.refused("m", Surface.FUNCTION)).isPresent();
        Health h = guard.health("m", Instant.EPOCH);
        assertThat(h.reasons()).contains("out of memory met in a call of m; the cause may be elsewhere");
    }

    @Test
    void aStackOverflowIsCountedLikeAnyLinkageError() {
        Target t = new Target();
        Thing v = view(t);
        t.toThrow = new StackOverflowError();
        Refused r = refused(v::say);
        assertThat(r.fault().code()).isEqualTo("DRS-1039");
        assertThat(guard.refused("m", Surface.FUNCTION)).isEmpty();
    }

    @Test
    void afterTheCoolDownOneCallIsTriedAndAnyNonFaultEndRecovers() {
        for (boolean exception : new boolean[] {false, true}) {
            Target t = new Target();
            Thing v = view(t);
            for (int i = 0; i < 3; i++) {
                fault(t, v, new NoClassDefFoundError("x"));
            }
            told.clear();
            advance(Duration.ofMinutes(5).plusSeconds(1));
            assertThat(guard.refused("m", Surface.FUNCTION)).isEmpty();      // the trial is next
            t.toThrow = exception ? new IllegalArgumentException("bad") : null;
            if (exception) {
                assertThatThrownBy(v::say).isInstanceOf(IllegalArgumentException.class);
            } else {
                assertThat(v.say()).isEqualTo("said");
            }
            assertThat(told).containsExactly("m=null");
            assertThat(v.equals(v)).isTrue();
            t.toThrow = null;
            assertThat(v.say()).isEqualTo("said");
        }
    }

    @Test
    void aTrialThatFaultsFailsTheSurfaceForAFullCoolDownAgain() {
        Target t = new Target();
        Thing v = view(t);
        for (int i = 0; i < 3; i++) {
            fault(t, v, new NoClassDefFoundError("x"));
        }
        advance(Duration.ofMinutes(5).plusSeconds(1));
        fault(t, v, new NoClassDefFoundError("again"));
        assertThat(told).hasSize(2);
        assertThat(guard.refused("m", Surface.FUNCTION)).isPresent();
        advance(Duration.ofMinutes(4));
        assertThat(guard.refused("m", Surface.FUNCTION)).isPresent();
        advance(Duration.ofMinutes(2));
        assertThat(guard.refused("m", Surface.FUNCTION)).isEmpty();
    }

    @Test
    void whileATrialRunsTheOtherCallsAreRefused() throws Exception {
        Target t = new Target();
        Thing v = view(t);
        for (int i = 0; i < 3; i++) {
            fault(t, v, new NoClassDefFoundError("x"));
        }
        t.toThrow = null;
        advance(Duration.ofMinutes(6));
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        t.inside = () -> {
            inside.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        Thread trial = new Thread(v::say, "test-trial");
        trial.start();
        assertThat(inside.await(10, TimeUnit.SECONDS)).isTrue();
        int before = t.calls;
        Refused r = refused(v::say);
        assertThat(r.fault().code()).isEqualTo("DRS-1050");
        assertThat(t.calls).isEqualTo(before);
        release.countDown();
        trial.join(10_000);
        assertThat(guard.refused("m", Surface.FUNCTION)).isEmpty();
    }

    @Test
    void closeIsCalledOnAFailedSurface() {
        Target t = new Target();
        Thing v = view(t);
        for (int i = 0; i < 3; i++) {
            fault(t, v, new NoClassDefFoundError("x"));
        }
        v.close();
        assertThat(t.closes).isEqualTo(1);
        assertThat(guard.refused("m", Surface.FUNCTION)).isPresent();
    }

    @Test
    void surfacesAndModulesAreIndependent() {
        Target t = new Target();
        Thing fn = view(t);
        Target spi = new Target();
        Thing spiView = guard.guard("m", Surface.SPI, Thing.class, spi);
        Target other = new Target();
        Thing otherView = guard.guard("n", Surface.FUNCTION, Thing.class, other);
        for (int i = 0; i < 3; i++) {
            fault(t, fn, new NoClassDefFoundError("x"));
        }
        assertThat(spiView.say()).isEqualTo("said");
        assertThat(otherView.say()).isEqualTo("said");
        Health h = guard.health("m", Instant.EPOCH);
        assertThat(h.state()).isEqualTo(Health.State.DEGRADED);
        assertThat(h.reasons()).hasSize(1);
        assertThat(h.reasons().get(0)).startsWith("functions failed:");
        assertThat(guard.health("n", Instant.EPOCH)).isNull();
        for (int i = 0; i < 3; i++) {
            fault(spi, spiView, new NoClassDefFoundError("y"));
        }
        assertThat(guard.health("m", Instant.EPOCH).state()).isEqualTo(Health.State.DOWN);
    }

    @Test
    void aRouteCountsAnErrorInsideAServletExceptionAndNothingElse() throws Exception {
        Runnable withdraw = guard.routes("fault", "/api/v1/fault");
        Optional<Fault> f = guard.route("fault", "GET /api/v1/fault/call", () -> {
            throw new ServletException("Handler dispatch failed", new NoClassDefFoundError("x"));
        });
        assertThat(f).isPresent();
        assertThat(f.get().status()).isEqualTo(500);
        assertThat(f.get().code()).isEqualTo("DRS-1039");
        IOException io = new IOException("disk");
        ServletException plain = new ServletException("failed", io);
        assertThatThrownBy(() -> guard.route("fault", "GET x", () -> {
            throw plain;
        })).isSameAs(plain);
        assertThat(guard.describe("fault").get(0)).containsEntry("faults", 1L);
        assertThat(guard.moduleOfPath("/api/v1/fault/call")).contains("fault");
        assertThat(guard.moduleOfPath("/api/v1/fault")).contains("fault");
        assertThat(guard.moduleOfPath("/api/v1/fault.json")).contains("fault");
        guard.routes("faultok", "/api/v1/faultok");
        assertThat(guard.moduleOfPath("/api/v1/faultok/call")).contains("faultok");
        assertThat(guard.moduleOfPath("/api/v1/faulty/call")).isEmpty();
        withdraw.run();
        assertThat(guard.moduleOfPath("/api/v1/fault/call")).isEmpty();
    }

    @Test
    void aKernelApiResultIsItselfAView() {
        PivotProvider inner = (PivotProvider) Proxy.newProxyInstance(PivotProvider.class.getClassLoader(), new Class<?>[] {PivotProvider.class},
                (p, m, a) -> "id".equals(m.getName()) ? "inner" : null);
        PivotSourceProvider view = guard.guard("m", Surface.SPI, PivotSourceProvider.class, () -> inner);
        PivotProvider got = view.provider();
        assertThat(got).isNotSameAs(inner);
        assertThat(ModuleCallGuard.unwrap(got)).isSameAs(inner);
        assertThat(got.id()).isEqualTo("inner");
    }

    @Test
    void forgetRemovesStateAndPrefixes() {
        guard.routes("m", "/api/v1/m");
        Target t = new Target();
        Thing v = view(t);
        v.say();
        assertThat(guard.describe("m")).hasSize(2);
        assertThat(guard.describe("m").get(0)).containsKeys("surface", "state", "calls", "faults", "refused", "slow", "since", "until", "last");
        guard.forget("m");
        assertThat(guard.describe("m")).isEmpty();
        assertThat(guard.moduleOfPath("/api/v1/m/x")).isEmpty();
    }

    @Test
    void aSlowCallIsCountedAndNothingElse() {
        Target t = new Target();
        t.inside = () -> advance(Duration.ofSeconds(31));
        Thing v = view(t);
        assertThat(v.say()).isEqualTo("said");
        assertThat(guard.describe("m").get(0)).containsEntry("slow", 1L).containsEntry("faults", 0L).containsEntry("state", "ok");
    }

    @Test
    void aFailedSurfaceIsAbsentFromExtensionsUntilItAnswersAgain() {
        HealthFigures figures = new HealthFigures() {
            volatile boolean boom = true;

            @Override
            public String key() {
                return "k";
            }

            @Override
            public Object value() {
                if (boom) {
                    throw new NoClassDefFoundError("x");
                }
                return 1;
            }
        };
        HealthFigures view = guard.guard("m", Surface.SPI, HealthFigures.class, figures);
        Runnable withdraw = Extensions.add(HealthFigures.class, "m", view);
        try {
            assertThat(Extensions.of(HealthFigures.class)).contains(view);
            for (int i = 0; i < 3; i++) {
                assertThatThrownBy(view::value).isInstanceOf(Refused.class);
            }
            assertThat(Extensions.of(HealthFigures.class)).doesNotContain(view);
            advance(Duration.ofMinutes(6));
            assertThat(Extensions.of(HealthFigures.class)).contains(view);
        } finally {
            withdraw.run();
        }
    }
}
