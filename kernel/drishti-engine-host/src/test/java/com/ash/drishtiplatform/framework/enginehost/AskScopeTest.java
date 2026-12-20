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
package com.ash.drishtiplatform.framework.enginehost;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.engine.Control;
import com.ash.drishtiplatform.api.engine.RequestClass;
import com.ash.drishtiplatform.api.engine.Status;
import com.ash.drishtiplatform.api.engine.host.HostControl;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The ask's bindings as scoped values (i12, Java 25): {@link LakeInputs#CURRENT} and the {@code ASKING*} values of {@link HostedEngine}. The
 * engine's read of an input runs on the engine's ask thread, handed off from the caller's: the host re-binds the request's control, key,
 * class and session there, and nothing is left bound on either thread after the ask. A thread started inside a binding does not inherit it,
 * and a nested binding restores the outer one on leaving.
 */
@Tag("kernel")
class AskScopeTest {

    private static final HostedEngine.Ask TOTALS = new HostedEngine.Ask(List.of("totals"), Map.of(), Map.of(), null, false);
    private static final ViewerAccess ANN = Fixtures.viewer("ann", Map.of(), Set.of());

    /** What a read of the kind saw on its thread. */
    record Seen(String thread, boolean control, boolean key, RequestClass requestClass, boolean session) {}

    /** The four items, recording the bindings each column read sees. */
    static final class Watching extends Fixtures.Kinds {
        final List<Seen> seen = new CopyOnWriteArrayList<>();

        @Override
        public Optional<ColumnSet> columns(String kind, Collection<String> paths, LocalDate date) {
            seen.add(new Seen(Thread.currentThread().getName(), LakeInputs.CURRENT.isBound() && LakeInputs.CURRENT.get() != null,
                    HostedEngine.ASKING.isBound() && HostedEngine.ASKING.get() != null,
                    HostedEngine.ASKING_CLASS.isBound() ? HostedEngine.ASKING_CLASS.get() : null,
                    HostedEngine.ASKING_SESSION.isBound() && HostedEngine.ASKING_SESSION.get() != null));
            return super.columns(kind, paths, date);
        }
    }

    /** An engine's read that asks again, once, on its own ask thread: what was bound there before the inner ask and after it. */
    static final class AsksAgain extends Fixtures.Kinds {
        volatile java.util.concurrent.Callable<Status> inner;
        volatile List<Object> before;
        volatile List<Object> after;
        volatile Status innerStatus;

        @Override
        public Optional<ColumnSet> columns(String kind, Collection<String> paths, LocalDate date) {
            java.util.concurrent.Callable<Status> ask = inner;
            if (ask != null) {
                inner = null;
                before = bindings();
                try {
                    innerStatus = ask.call();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
                after = bindings();
            }
            return super.columns(kind, paths, date);
        }

        private static List<Object> bindings() {
            return List.of(LakeInputs.CURRENT.get(), HostedEngine.ASKING.get(), HostedEngine.ASKING_CLASS.get(), HostedEngine.ASKING_SESSION.get());
        }
    }

    @Test
    void anAskInsideAnAskLeavesTheOuterItsOwnControlKeyAndSession(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        AsksAgain data = new AsksAgain();
        data.put("item", Fixtures.items().sets.get("item"));
        ViewerAccess bob = Fixtures.viewer("bob", Map.of("item", Fixtures.eq("GROUP", "A")), Set.of());
        try (EngineHost host = Fixtures.host(s, data)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            data.inner = () -> gt.ask(TOTALS, bob).status();
            assertThat(gt.ask(TOTALS, ANN).status()).isEqualTo(Status.COMPLETE);
            assertThat(data.innerStatus).as("bob's ask, inside ann's").isEqualTo(Status.COMPLETE);
            assertThat(data.after).as("ann's control, key, class and session, the same objects").hasSameSizeAs(data.before);
            for (int i = 0; i < data.before.size(); i++) {
                assertThat(data.after.get(i)).isSameAs(data.before.get(i));
            }
            assertThat(anyBound()).isFalse();
        }
    }

    private static boolean anyBound() {
        return LakeInputs.CURRENT.isBound() || HostedEngine.ASKING.isBound() || HostedEngine.ASKING_CLASS.isBound() || HostedEngine.ASKING_SESSION.isBound();
    }

    @Test
    void theAskThreadSeesTheRequestsBindingsAndNothingIsLeftBoundAfter(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        Watching data = new Watching();
        data.put("item", Fixtures.items().sets.get("item"));
        try (EngineHost host = Fixtures.host(s, data)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            assertThat(gt.ask(TOTALS, ANN).status()).isEqualTo(Status.COMPLETE);
            assertThat(data.seen).as("the engine read its input").isNotEmpty();
            Thread caller = Thread.currentThread();
            assertThat(data.seen).as("every read ran on an ask thread of the engine, not the caller's: " + data.seen)
                    .allSatisfy(r -> assertThat(r.thread()).isNotEqualTo(caller.getName()).contains("-ask-"));
            assertThat(data.seen).as("the read on the ask thread sees the request's control, key, class and session: " + data.seen)
                    .allSatisfy(r -> {
                        assertThat(r.control()).isTrue();
                        assertThat(r.key()).isTrue();
                        assertThat(r.requestClass()).isEqualTo(TOTALS.requestClass());
                        assertThat(r.session()).isTrue();
                    });
            assertThat(anyBound()).as("nothing bound on the caller after the ask").isFalse();

            // the ask thread is pooled: another viewer's ask (a session of its own) reads with its own bindings, nothing left over
            data.seen.clear();
            ViewerAccess bob = Fixtures.viewer("bob", Map.of("item", Fixtures.eq("GROUP", "A")), Set.of());
            assertThat(gt.ask(TOTALS, bob).status()).isEqualTo(Status.COMPLETE);
            assertThat(data.seen).as("bob's session read its input").isNotEmpty();
            assertThat(data.seen).allSatisfy(r -> {
                assertThat(r.control()).isTrue();
                assertThat(r.key()).isTrue();
            });
            assertThat(anyBound()).isFalse();
        }
    }

    @Test
    void aBuildWaiterReportsToTheBoundControlOnlyAndANestedBindingRestoresTheOuter() throws Exception {
        HostControl outer = new HostControl(Instant.now().plusSeconds(60), Clock.systemUTC(), false);
        HostControl inner = new HostControl(Instant.now().plusSeconds(60), Clock.systemUTC(), false);
        AtomicReference<Boolean> sibling = new AtomicReference<>();
        AtomicReference<Control> handedOff = new AtomicReference<>();
        ScopedValue.where(LakeInputs.CURRENT, outer).run(() -> {
            EngineBuilds.waiter("e", RequestClass.INTERACTIVE, java.time.Duration.ZERO, "latest").words().accept("building outer");
            ScopedValue.where(LakeInputs.CURRENT, inner).run(() ->
                    EngineBuilds.waiter("e", RequestClass.INTERACTIVE, java.time.Duration.ZERO, "latest").words().accept("building inner"));
            assertThat(LakeInputs.CURRENT.get()).as("the outer control after a nested binding").isSameAs(outer);
            try {
                Thread.ofVirtual().start(() -> sibling.set(LakeInputs.CURRENT.isBound())).join();
                Thread.ofVirtual().start(() -> ScopedValue.where(LakeInputs.CURRENT, outer).run(() -> handedOff.set(LakeInputs.CURRENT.get()))).join();
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
        });
        assertThat(outer.words()).isEqualTo("building outer");
        assertThat(inner.words()).isEqualTo("building inner");
        assertThat(sibling.get()).as("a thread started inside does not inherit the control").isFalse();
        assertThat(handedOff.get()).as("a hand-off that binds the control").isSameAs(outer);
        assertThat(LakeInputs.CURRENT.isBound()).as("gone after").isFalse();
        // no control bound: the waiter's words go nowhere, as before
        EngineBuilds.waiter("e", RequestClass.INTERACTIVE, java.time.Duration.ZERO, "latest").words().accept("nobody asks");
    }
}
