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
import static org.mockito.Mockito.mock;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.rachana.DrishtiLibraries;
import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import com.ash.drishtiplatform.framework.rachana.LibraryProperties;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import com.ash.drishtiplatform.framework.server.api.SutraLibraryController;
import com.ash.drishtiplatform.framework.server.api.UiKitController;
import com.ash.drishtiplatform.framework.server.uikit.UiKit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A13 (R2, E1): the four listers of a library fragment apply the one rule. A person not entitled to the module that names {@code market-risk}
 * finds no such fragment in the library listing, by name, in the UI kit listing or in the GenUI catalogue; an entitled person finds all.
 * A library from a site folder that no module names is everyone's.
 */
@Tag("kernel")
class LibraryListersTest {

    @TempDir Path dir;

    private final GenUiVisibilityLibrariesTest.Fake fake = new GenUiVisibilityLibrariesTest.Fake();

    @BeforeEach
    void resolve() {
        DrishtiRachana.libraries(DrishtiLibraries.of(LibraryProperties.defaults(), List.of("market-risk")));
    }

    @AfterEach
    void back() {
        DrishtiRachana.libraries(null);
    }

    private static Principal who(String user) {
        return new Principal(user, List.of());
    }

    private SutraLibraryController library() {
        return new SutraLibraryController(mock(SutraRegistry.class), new GenUiVisibility(fake));
    }

    @SuppressWarnings("unchecked")
    private static List<String> refs(Object listing, String key) {
        return ((List<Map<String, Object>>) ((Map<String, Object>) listing).get(key)).stream().map(m -> String.valueOf(m.get("ref"))).toList();
    }

    @Test
    void theLibraryListingFollowsTheRule() {
        assertThat(refs(library().library(false, who("bob")), "fragments")).noneMatch(r -> r.startsWith("market-risk/")).anyMatch(r -> r.startsWith("core/"));
        assertThat(refs(library().library(false, who("ana")), "fragments")).anyMatch(r -> r.startsWith("market-risk/")).anyMatch(r -> r.startsWith("core/"));
    }

    @Test
    void aFragmentByNameIsNotFoundForAPersonNotEntitled() {
        assertThatThrownBy(() -> library().fragment("market-risk/var-trend-chart", 1, who("bob"))).isInstanceOf(DrishtiException.class);
        assertThat(library().fragment("market-risk/var-trend-chart", 1, who("ana"))).containsEntry("ref", "market-risk/var-trend-chart@1");
        assertThat(library().fragment("core/data-table", 1, who("bob"))).containsEntry("ref", "core/data-table@1");
    }

    @Test
    void theUiKitListingFollowsTheRule() {
        UiKit kit = mock(UiKit.class);
        UiKitController c = new UiKitController(kit, library());
        assertThat(refs(c.summary(who("bob")), "libraryFragments")).noneMatch(r -> r.startsWith("market-risk/")).anyMatch(r -> r.startsWith("core/"));
        assertThat(refs(c.summary(who("ana")), "libraryFragments")).anyMatch(r -> r.startsWith("market-risk/"));
    }

    @SuppressWarnings("unchecked")
    private static List<String> libs(GenUiCatalogue.Found f) {
        return f.results().stream().map(m -> String.valueOf(m.get("library"))).distinct().toList();
    }

    @Test
    void theGenUiCatalogueSearchAndGetFollowTheRule() {
        GenUiCatalogue catalogue = new GenUiCatalogue(GenUiSource.live(pk -> null));
        GenUiVisibility v = new GenUiVisibility(fake);
        GenUiCatalogue.Query q = GenUiCatalogue.Query.of(Map.of("query", "var trend limit", "limit", 50));
        assertThat(libs(catalogue.search(q, v.of(who("bob"))))).doesNotContain("market-risk");
        assertThat(libs(catalogue.search(q, v.of(who("ana"))))).contains("market-risk");
        assertThat(catalogue.get("market-risk", "var-trend-chart", null, null, v.ofCall(who("bob")))).isEmpty();
        assertThat(catalogue.get("market-risk", "var-trend-chart", null, null, v.ofCall(who("ana")))).isPresent();
        // a call by an entitled person who has the module switched off in their own Drishti still finds it, the listing does not
        fake.active = java.util.Set.of();
        assertThat(catalogue.get("market-risk", "var-trend-chart", null, null, v.ofCall(who("ana")))).isPresent();
        assertThat(libs(catalogue.search(q, v.of(who("ana"))))).doesNotContain("market-risk");
    }

    /** E1: a folder library that no module names is listed and fetched by an ordinary user. */
    @Test
    void aFolderLibraryNoModuleNamesIsListedAndFetchedByAnOrdinaryUser() throws Exception {
        Path folder = Files.createDirectories(dir.resolve("libs/market-risk"));
        var mr = DrishtiLibraries.of(LibraryProperties.defaults(), List.of("market-risk")).resolver().resolve("market-risk", "").orElseThrow();
        for (var f : mr.files().entrySet()) {
            Path to = folder.resolve(f.getKey());
            Files.createDirectories(to.getParent());
            Files.write(to, f.getValue());
        }
        LibraryProperties props = new LibraryProperties(true, List.of(dir.resolve("libs").toString()), null, List.of());
        DrishtiRachana.libraries(DrishtiLibraries.of(props, List.of()));                     // no module names it; market-risk is not a bundled name
        GenUiVisibilityLibrariesTest.Fake open = new GenUiVisibilityLibrariesTest.Fake() {
            @Override
            public List<String> modulesOfLibrary(String library) {
                return List.of();                                                          // the folder library is named by no module
            }
        };
        SutraLibraryController c = new SutraLibraryController(mock(SutraRegistry.class), new GenUiVisibility(open));
        assertThat(refs(c.library(false, who("bob")), "fragments")).anyMatch(r -> r.startsWith("market-risk/"));
        assertThat(c.fragment("market-risk/var-trend-chart", 1, who("bob"))).containsEntry("ref", "market-risk/var-trend-chart@1");
    }
}
