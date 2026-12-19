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
import com.ash.drishtiplatform.framework.rachana.DrishtiLibraries;
import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import com.ash.drishtiplatform.framework.rachana.LibraryProperties;
import com.ash.drishtiplatform.framework.rachana.ModuleLibraryNames;
import com.ash.drishtiplatform.framework.server.api.LibraryOffer;
import java.util.Collection;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A13: the facade Rūpaka reaches: the names a person is offered (sorted, as the rule lists them), a library's files, and the module-named names that do not resolve. */
@Tag("kernel")
class LibraryOfferTest {

    private final GenUiVisibilityLibrariesTest.Fake fake = new GenUiVisibilityLibrariesTest.Fake();

    @BeforeEach
    void resolve() {
        DrishtiRachana.libraries(DrishtiLibraries.of(LibraryProperties.defaults(), List.of("market-risk", "finance")));
    }

    @AfterEach
    void back() {
        DrishtiRachana.libraries(null);
    }

    private static Principal who(String user) {
        return new Principal(user, List.of());
    }

    private LibraryOffer offer(String... named) {
        ModuleLibraryNames names = new ModuleLibraryNames() {
            @Override
            public Collection<String> names() {
                return List.of(named);
            }

            @Override
            public AutoCloseable onChange(Runnable r) {
                return () -> { };
            }
        };
        return new LibraryOffer(new GenUiVisibility(fake), names);
    }

    @Test
    void namesAreSortedAndFollowTheRule() {
        assertThat(offer().names(who("ana"))).containsExactly("ai", "core", "finance", "market-risk", "ops");
        assertThat(offer().names(who("bob"))).containsExactly("ai", "core", "ops");
    }

    @Test
    void aResolvedLibraryHasItsFilesAndAnUnresolvedOneIsEmpty() {
        assertThat(offer().bundle("core")).isPresent();
        assertThat(offer().bundle("core").orElseThrow().files()).isNotEmpty();
        assertThat(offer().bundle("liquidity")).isEmpty();
    }

    @Test
    void problemsListsAModuleNamedNameThatDoesNotResolve() {
        assertThat(offer("finance", "market-risk").problems()).isEmpty();
        assertThat(offer("finance", "nope", "market-risk", "liquidity").problems()).containsExactly("liquidity", "nope");
        assertThat(new LibraryOffer(new GenUiVisibility(fake), null).problems()).isEmpty();
    }
}
