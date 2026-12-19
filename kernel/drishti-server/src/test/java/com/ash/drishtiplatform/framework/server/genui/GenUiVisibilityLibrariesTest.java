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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A13 (R2): who sees and who is listed the fragments of a Rachana library. A framework library is everyone's; a domain library follows the
 * modules that name it (on here, the person entitled, and for a listing also in their Drishti). Nothing per person is held.
 */
@Tag("kernel")
class GenUiVisibilityLibrariesTest {

    static final Set<String> BUNDLED = Set.of("core", "ai", "ops");
    static final List<String> MODULE_LIBRARIES = List.of("finance", "market-risk", "credit-risk", "liquidity", "treasury", "regulatory");

    /** A fake platform: the {@code sample} module names the six libraries; the switches are the test's. */
    static class Fake implements GenUiVisibility.Access {
        volatile boolean sampleOn = true;
        volatile Set<String> entitled = Set.of("ana");
        volatile Set<String> active = Set.of("ana");
        volatile Set<String> administrators = Set.of("root");

        @Override
        public boolean moduleOn(String module) {
            return !module.equals("sample") || sampleOn;
        }

        @Override
        public boolean moduleAllowed(Principal who, String module) {
            return moduleOn(module) && (administrators.contains(who.user()) || entitled.contains(who.user()));
        }

        @Override
        public boolean moduleActive(Principal who, String module) {
            return moduleAllowed(who, module) && (administrators.contains(who.user()) || active.contains(who.user()));
        }

        @Override
        public String moduleOfPack(String pack) {
            return null;
        }

        @Override
        public boolean packVisible(Principal who, String pack) {
            return true;
        }

        @Override
        public List<String> modulesOfLibrary(String library) {
            return MODULE_LIBRARIES.contains(library) ? List.of("sample") : List.of();
        }

        @Override
        public boolean libraryEveryones(String library) {
            return BUNDLED.contains(library) || modulesOfLibrary(library).isEmpty();
        }
    }

    private static Principal who(String user) {
        return new Principal(user, List.of());
    }

    private static List<String> seen(GenUiVisibility v, String user) {
        List<String> all = new ArrayList<>(BUNDLED);
        all.addAll(MODULE_LIBRARIES);
        return all.stream().filter(l -> v.seesLibrary(who(user), l)).sorted().toList();
    }

    private static List<String> listed(GenUiVisibility v, String user) {
        List<String> all = new ArrayList<>(BUNDLED);
        all.addAll(MODULE_LIBRARIES);
        return all.stream().filter(l -> v.listsLibrary(who(user), l)).sorted().toList();
    }

    private static final List<String> EVERYONE = List.of("ai", "core", "ops");
    private static final List<String> ALL = List.of("ai", "core", "credit-risk", "finance", "liquidity", "market-risk", "ops", "regulatory", "treasury");

    @Test
    void anEntitledPersonSeesAndIsListedTheSixPlusTheFrameworkOnes() {
        GenUiVisibility v = new GenUiVisibility(new Fake());
        assertThat(seen(v, "ana")).isEqualTo(ALL);
        assertThat(listed(v, "ana")).isEqualTo(ALL);
    }

    @Test
    void aPersonNotEntitledGetsTheFrameworkLibrariesOnly() {
        GenUiVisibility v = new GenUiVisibility(new Fake());
        assertThat(seen(v, "bob")).isEqualTo(EVERYONE);
        assertThat(listed(v, "bob")).isEqualTo(EVERYONE);
    }

    @Test
    void whenTheModuleIsOffNobodyGetsItsLibraries() {
        Fake f = new Fake();
        f.sampleOn = false;
        GenUiVisibility v = new GenUiVisibility(f);
        for (String user : List.of("ana", "bob", "root")) {
            assertThat(seen(v, user)).as(user).isEqualTo(EVERYONE);
            assertThat(listed(v, user)).as(user).isEqualTo(EVERYONE);
        }
    }

    @Test
    void anAdministratorGetsEveryLibraryOfTheModulesThatAreOn() {
        GenUiVisibility v = new GenUiVisibility(new Fake());
        assertThat(seen(v, "root")).isEqualTo(ALL);
        Fake off = new Fake();
        off.sampleOn = false;
        assertThat(seen(new GenUiVisibility(off), "root")).isEqualTo(EVERYONE);
    }

    @Test
    void entitledButNotActiveIsSeenAndFetchedButNotListed() {
        Fake f = new Fake();
        f.active = Set.of();                         // the person switched the module off in their own Drishti
        GenUiVisibility v = new GenUiVisibility(f);
        assertThat(v.seesLibrary(who("ana"), "market-risk")).isTrue();
        assertThat(v.listsLibrary(who("ana"), "market-risk")).isFalse();
        assertThat(listed(v, "ana")).isEqualTo(EVERYONE);
    }

    /** E1: a library from a site folder that no module names is everyone's, as platform and site vocabulary always was. */
    @Test
    void aLibraryNoModuleNamesIsEveryones() {
        GenUiVisibility v = new GenUiVisibility(new Fake());
        assertThat(v.seesLibrary(who("bob"), "my-site-library")).isTrue();
        assertThat(v.listsLibrary(who("bob"), "my-site-library")).isTrue();
    }

    @Test
    void twoPeopleOnEightThreadsEachGetTheirOwnAnswer() throws Exception {
        GenUiVisibility v = new GenUiVisibility(new Fake());
        ExecutorService pool = Executors.newFixedThreadPool(8);
        AtomicBoolean wrong = new AtomicBoolean();
        List<Future<?>> done = new ArrayList<>();
        for (int t = 0; t < 8; t++) {
            final int n = t;
            done.add(pool.submit(() -> {
                for (int i = 0; i < 200; i++) {
                    boolean ana = (n + i) % 2 == 0;
                    Principal p = who(ana ? "ana" : "bob");
                    if (v.seesLibrary(p, "market-risk") != ana || v.listsLibrary(p, "finance") != ana || !v.seesLibrary(p, "core")) {
                        wrong.set(true);
                    }
                }
            }));
        }
        for (Future<?> f : done) {
            f.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();
        assertThat(wrong).isFalse();
    }
}
