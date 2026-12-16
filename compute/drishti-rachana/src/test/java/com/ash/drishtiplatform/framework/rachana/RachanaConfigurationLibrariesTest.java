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

package com.ash.drishtiplatform.framework.rachana;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A13 (R2, E2 to E4): the ONE writer of the Rachana library set resolves the names the installed modules list, re-resolves only when the
 * names changed, keeps the previous set when a re-resolve fails, warns once per unresolved name, and lets go of its listener.
 */
@Tag("kernel")
class RachanaConfigurationLibrariesTest {

    /** A module host's names, changed by the test. */
    static final class Names implements ModuleLibraryNames {
        volatile List<String> names;
        final List<Runnable> listeners = new CopyOnWriteArrayList<>();

        Names(String... n) {
            names = List.of(n);
        }

        @Override
        public Collection<String> names() {
            return names;
        }

        @Override
        public AutoCloseable onChange(Runnable r) {
            listeners.add(r);
            return () -> listeners.remove(r);
        }

        void fire() {
            listeners.forEach(Runnable::run);
        }
    }

    @AfterEach
    void back() {
        DrishtiRachana.libraries(null);
    }

    private static boolean resolves(String name) {
        return DrishtiRachana.libraries().resolver().resolve(name, "").isPresent();
    }

    @Test
    void theNamesTheModulesListResolveAtStart() {
        try (LibraryResolution r = new LibraryResolution(LibraryProperties.defaults(), new Names("market-risk"))) {
            assertThat(resolves("market-risk")).isTrue();
            assertThat(resolves("finance")).isFalse();
        }
    }

    @Test
    void aChangedNameSetIsResolvedAgainAndTheSameSetKeepsTheInstance() {
        Names n = new Names("market-risk");
        try (LibraryResolution r = new LibraryResolution(LibraryProperties.defaults(), n)) {
            var first = DrishtiRachana.libraries();
            n.fire();
            assertThat(DrishtiRachana.libraries()).isSameAs(first);
            n.names = List.of("market-risk", "finance");
            n.fire();
            assertThat(DrishtiRachana.libraries()).isNotSameAs(first);
            assertThat(resolves("finance")).isTrue();
        }
    }

    @Test
    void anUnresolvedNameWarnsOnceAndNeverFails() {
        List<String> warned = new CopyOnWriteArrayList<>();
        try (LibraryResolution r = new LibraryResolution(LibraryProperties.defaults(), new Names("nope", "core"), warned::add)) {
            assertThat(warned).hasSize(1).allMatch(m -> m.contains("nope"));
        }
    }

    @Test
    void aFailedReResolveKeepsThePreviousSetAndTheFirstOneFailsLoudly(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        java.nio.file.Path lock = dir.resolve("rachana.lock");
        java.nio.file.Files.writeString(lock, "lock: 1\n");
        LibraryProperties props = new LibraryProperties(true, List.of(), lock.toString(), List.of());
        Names n = new Names("market-risk");
        try (LibraryResolution r = new LibraryResolution(props, n)) {
            var kept = DrishtiRachana.libraries();
            java.nio.file.Files.delete(lock);                                       // the next resolve throws: the lock file is gone
            n.names = List.of("finance");
            n.fire();                                                               // never escapes into the registry's refresh
            assertThat(DrishtiRachana.libraries()).isSameAs(kept);
            assertThat(resolves("finance")).isFalse();
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> new LibraryResolution(props, null)).isInstanceOf(IllegalStateException.class);
            assertThat(DrishtiRachana.libraries()).isSameAs(kept);
        }
    }

    @Test
    void theListenerIsClosedWithTheHolderAndOneChangeAfterThatWritesNothing() {
        Names n = new Names("market-risk");
        LibraryResolution r = new LibraryResolution(LibraryProperties.defaults(), n);
        assertThat(n.listeners).hasSize(1);
        r.close();
        assertThat(n.listeners).isEmpty();
        var set = DrishtiRachana.libraries();
        n.names = List.of("finance");
        n.fire();
        assertThat(DrishtiRachana.libraries()).isSameAs(set);
    }

    @Test
    void twoListenersFiringAtOnceLeaveTheSetOfTheLastNames() throws Exception {
        Names n = new Names("market-risk");
        try (LibraryResolution r = new LibraryResolution(LibraryProperties.defaults(), n)) {
            for (int round = 0; round < 50; round++) {
                List<String> a = round % 2 == 0 ? List.of("finance") : List.of("liquidity");
                List<String> b = round % 2 == 0 ? List.of("liquidity") : List.of("finance");
                CountDownLatch go = new CountDownLatch(1);
                Thread ta = new Thread(() -> { await(go); n.names = a; n.fire(); });
                Thread tb = new Thread(() -> { await(go); n.names = b; n.fire(); });
                ta.start();
                tb.start();
                go.countDown();
                ta.join();
                tb.join();
                List<String> last = n.names;
                assertThat(resolves(last.get(0))).as("round " + round + " " + last).isTrue();
                assertThat(resolves(last.get(0).equals("finance") ? "liquidity" : "finance")).isFalse();
            }
        }
    }

    private static void await(CountDownLatch l) {
        try {
            l.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void aCompileStartedBeforeAReResolveFinishesWithoutError() {
        Names n = new Names("market-risk");
        try (LibraryResolution r = new LibraryResolution(LibraryProperties.defaults(), n)) {
            var parser = DrishtiRachana.parser();                                   // the instance this request took
            n.names = List.of();
            n.fire();
            var s = parser.parse("rachana: 1.8\nsutra: probe\nversion: 1\nlibraries: [core@1]\nmatch: { kind: trade }\ntitle: { id: $.ID }\n"
                    + "panels:\n  - use: core/record-card@1\n    with:\n      record: \"{name: $.NAME, subtitle: $.SECTOR, status: $.STATE}\"\n"
                    + "      facts: [ { label: Staff, bind: \"@.STAFF\" } ]\n", "probe.v1.sutra.yaml", "x");
            assertThat(s.panels()).isNotEmpty();
            assertThat(DrishtiRachana.parser().parse("rachana: 1.8\nsutra: probe-two\nversion: 1\nmatch: { kind: trade }\ntitle: { id: $.ID }\npanels: []\n",
                    "probe-two.v1.sutra.yaml", "x")).isNotNull();
        }
    }
}
