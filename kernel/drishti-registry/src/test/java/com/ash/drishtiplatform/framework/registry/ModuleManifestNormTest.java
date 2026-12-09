/*
 * Project Drishti · Any data. Any domain. One grammar.
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL.
 */
package com.ash.drishtiplatform.framework.registry;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** G-BC S5: only module ids are mapped from the old hyphen form; domains, lens ids and role action keys are names of their own. */
@Tag("kernel")
class ModuleManifestNormTest {

    @Test
    void aModuleIdIsMappedAndANameIsOnlyStrippedAndLowerCased() {
        assertThat(ModuleManifest.id(" Market-Data ")).isEqualTo("market_data");
        assertThat(ModuleManifest.norm(" Market-Data ")).isEqualTo("market-data");
    }

    @Test
    void aLensThatSharesANameWithAnOldModuleIdKeepsItsName() {
        Lens l = new Lens("market-data", "t", List.of(), List.of(), "", List.of(), List.of(), List.of(), List.of(), "x");
        assertThat(l.id()).isEqualTo("market-data");
    }

    @Test
    void aLicenceFileThatNamesAnOldHyphenIdLicencesTheCurrentModule() {
        Licence l = new Licence("c", java.util.Set.of("market-data", "risk"), java.util.Map.of(), null, null, false, false, "licence.yaml");
        assertThat(l.refusal("market_data", java.time.LocalDate.of(2026, 12, 7))).isNull();
        assertThat(l.refusal("reference_data", java.time.LocalDate.of(2026, 12, 7))).contains("reference_data");
    }
}
