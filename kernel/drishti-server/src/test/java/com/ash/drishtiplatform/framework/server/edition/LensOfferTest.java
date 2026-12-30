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
package com.ash.drishtiplatform.framework.server.edition;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The lenses offered follow the modules that are on ({@code drishti.lenses=default}), and a lens named that cannot be offered never stops
 * the start: it is left out with a problem in words (the ERROR line and Health's red line).
 */
@Tag("kernel")
class LensOfferTest {

    /**
     * As a server of shipped .dmod modules sees it: the kernel declares world, markets, research, cio, publicsector (the registry offers
     * a declared lens while its modules are on); banking's risk, trading and market are known by their lens files only
     * (config/lenses/banking/); markets is marked offered-by-default: false; mysite is a site's own lens file at the top of the folder.
     */
    private static LensOffer.Catalogue catalogue(boolean sampleOn, boolean bankingOn) {
        List<String> offered = sampleOn ? List.of("world", "markets", "research", "cio", "publicsector") : List.of("world", "markets", "cio", "publicsector");
        Set<String> declared = Set.of("world", "markets", "research", "cio", "publicsector");
        java.util.Map<String, String> files = new java.util.TreeMap<>(java.util.Map.of("market", "banking", "risk", "banking", "trading", "banking",
                "markets", "capitalmarkets", "world", "economy", "research", "sample", "mysite", ""));
        return new LensOffer.Catalogue() {
            @Override
            public List<String> offered() {
                return offered;
            }

            @Override
            public boolean declared(String name) {
                return declared.contains(name);
            }

            @Override
            public List<String> files() {
                return List.copyOf(files.keySet());
            }

            @Override
            public boolean fileModuleOn(String name) {
                String m = files.get(name);
                return m == null || m.isEmpty() || !m.equals("banking") && !m.equals("sample") || m.equals("banking") && bankingOn || m.equals("sample") && sampleOn;
            }

            @Override
            public boolean offDefault(String name) {
                return name.equals("markets");
            }
        };
    }

    private static LensOffer.Catalogue catalogue(boolean sampleOn) {
        return catalogue(sampleOn, true);
    }

    @Test
    void theDefaultIsEveryLensOfTheModulesThatAreOn() {
        LensOffer on = LensOffer.of(List.of("default"), catalogue(true));
        assertThat(on.names()).containsExactlyInAnyOrder("world", "research", "risk", "trading", "market", "mysite");   // no file: cio; off by default: markets
        assertThat(on.problems()).isEmpty();
        LensOffer off = LensOffer.of(List.of("default"), catalogue(false));
        assertThat(off.names()).containsExactlyInAnyOrder("world", "risk", "trading", "market", "mysite");     // sample off: no Research
        assertThat(LensOffer.of(List.of("default"), catalogue(true, false)).names()).doesNotContain("risk", "trading", "market");   // banking off
        assertThat(off.problems()).isEmpty();
    }

    @Test
    void aListMayHoldTheDefaultWordAndNamesALensOffByDefault() {
        assertThat(LensOffer.of(List.of("default", "markets"), catalogue(true)).names()).contains("research", "markets");
        assertThat(LensOffer.of(List.of("risk", "mysite"), catalogue(true)).names()).containsExactly("risk", "mysite");   // a site's own lens file
        assertThat(LensOffer.of(List.of(), catalogue(true)).names()).isEmpty();                                          // DRISHTI_LENSES= offers none
    }

    @Test
    void aLensThatCannotBeOfferedIsLeftOutWithAProblemNeverAFailure() {
        LensOffer o = LensOffer.of(List.of("risk", "research", "nosuch"), catalogue(false));
        assertThat(o.names()).containsExactly("risk");
        assertThat(o.problems()).hasSize(2);
        assertThat(LensOffer.of(List.of("risk"), catalogue(true, false)).problems()).singleElement().asString().contains("module it needs is off");
        assertThat(LensOffer.of(List.of("publicsector"), catalogue(true)).names()).containsExactly("publicsector");   // declared, no file: offered
        assertThat(o.problems().get(0)).contains("lens 'research' is not offered", "module it needs is off", "Fix:");
        assertThat(o.problems().get(1)).contains("lens 'nosuch' is not offered", "no lens file", "Fix:");
    }

    /** A module's own lens (sa_cva_py's sa_cva_py.yaml) comes with the module, even when the list (a distribution written before) names others. */
    @Test
    void aModulesOwnLensIsOfferedWhileTheModuleIsOn() {
        java.util.Map<String, String> files = java.util.Map.of("risk", "banking", "sa_cva_py", "sa_cva_py", "sa_ccr_py", "sa_ccr_py", "other", "sa_cva_py");
        java.util.function.Function<Set<String>, LensOffer.Catalogue> cat = on -> new LensOffer.Catalogue() {
            public List<String> offered() { return List.of(); }
            public boolean declared(String name) { return false; }
            public List<String> files() { return new java.util.TreeSet<>(files.keySet()).stream().toList(); }
            public boolean fileModuleOn(String name) { return on.contains(files.get(name)); }
            public boolean offDefault(String name) { return name.equals("sa_ccr_py"); }
            public String owner(String name) { return files.getOrDefault(name, ""); }
        };
        assertThat(LensOffer.of(List.of("risk"), cat.apply(Set.of("banking", "sa_cva_py", "sa_ccr_py"))).names())
                .containsExactly("risk", "sa_cva_py");          // not "other" (named unlike its module), not sa_ccr_py (offered-by-default: false)
        assertThat(LensOffer.of(List.of("risk"), cat.apply(Set.of("banking"))).names()).containsExactly("risk");
    }
}
