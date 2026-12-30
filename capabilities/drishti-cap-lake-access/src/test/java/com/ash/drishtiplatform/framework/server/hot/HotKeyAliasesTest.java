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
package com.ash.drishtiplatform.framework.server.hot;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.server.profile.ProductionProfile;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The one alias table (review ruling 4): disjoint from the retired set, one row each, and the mapping rules. */
@Tag("kernel")
class HotKeyAliasesTest {

    private static HotConfig read(Map<String, String> settings, List<String> log) {
        return HotConfig.from(HotKeyAliases.apply(settings::get, log::add), Path.of(System.getProperty("lake.module.root"), "target", "data"));
    }

    @Test
    void theAliasSetAndTheRetiredSetAreDisjointAndEachAliasHasADocRow() {
        Set<String> retired = new HashSet<>(ProductionProfile.RETIRED_NAMES.keySet());
        retired.addAll(ProductionProfile.RETIRED_NAMES.values());
        Set<String> seen = new HashSet<>();
        for (HotKeyAliases.Alias a : HotKeyAliases.ALL) {
            assertThat(seen.add(a.oldKey())).as("duplicate " + a.oldKey()).isTrue();
            assertThat(retired).doesNotContain(a.oldKey(), a.newKey());
            if (a.oldEnv() != null) {
                assertThat(retired).doesNotContain(a.oldEnv());
            }
            assertThat(a.newKey()).startsWith("drishti.hot.");
            assertThat(a.removedIn()).isNotBlank();
        }
        assertThat(HotKeyAliases.markdownRows()).hasSameSizeAs(HotKeyAliases.ALL);
        assertThat(String.join("\n", HotKeyAliases.markdownRows())).contains("drishti.var.tier.max-disk-gb", "DRISHTI_EXPOSURE_KEEP_HOT_FILES");
    }

    @Test
    void twoOldDiskKeysAddAndTheNewKeyWins() {
        List<String> log = new ArrayList<>();
        assertThat(read(Map.of("drishti.var.tier.max-disk-gb", "20", "drishti.ccr.exposure.max-disk-gb", "5"), log).diskMaxGb()).isEqualTo(25.0);
        assertThat(log).anyMatch(m -> m.contains("drishti.hot.disk.max-gb=25"));
        log.clear();
        assertThat(read(Map.of("drishti.var.tier.max-disk-gb", "20", "drishti.hot.disk.max-gb", "7"), log).diskMaxGb()).isEqualTo(7.0);
        assertThat(log).anyMatch(m -> m.contains("wins over the old"));
    }

    @Test
    void zeroOnAnOldKeyIsNotSetAndZeroOnTheNewKeyIsNoCap() {
        List<String> log = new ArrayList<>();
        assertThat(read(Map.of("DRISHTI_VAR_MAX_DISK_GB", "0"), log).diskMaxGb()).isEqualTo(50.0);
        assertThat(log).anyMatch(m -> m.contains("not set"));
        assertThat(read(Map.of("drishti.hot.disk.max-gb", "0"), new ArrayList<>()).diskMaxGb()).isZero();
    }

    @Test
    void theKeepOnShutdownKeysAreOldWordsWarnedOnceEachWithNoEffect() {
        List<String> log = new ArrayList<>();
        HotConfig set = read(Map.of("drishti.var.tier.keep-on-shutdown", "false", "DRISHTI_EXPOSURE_KEEP_HOT_FILES", "true", "drishti.hot.keep-on-shutdown", "false"), log);
        assertThat(set).as("nothing else changes").isEqualTo(read(Map.of(), new ArrayList<>()));
        assertThat(log).hasSize(3).allMatch(m -> m.contains("no longer read") && m.contains("files always stay"));
        for (String key : List.of("drishti.var.tier.keep-on-shutdown", "drishti.ccr.exposure.keep-on-shutdown", "drishti.hot.keep-on-shutdown")) {
            assertThat(log).filteredOn(m -> m.startsWith(key + " ")).hasSize(1);
        }
    }

    @Test
    void ignoredKeysAreLoggedWithTheirReplacement() {
        List<String> log = new ArrayList<>();
        read(Map.of("drishti.var.tier.disk-dates", "60", "drishti.ccr.exposure.close-grace-seconds", "60", "DRISHTI_VAR_HOT_DIR", "/x"), log);
        assertThat(log).anyMatch(m -> m.contains("disk-dates") && m.contains("drishti.hot.window-dates"))
                .anyMatch(m -> m.contains("close-grace-seconds") && m.contains("drishti.hot.cleanup.grace"))
                .anyMatch(m -> m.contains("DRISHTI_VAR_HOT_DIR") || m.contains("drishti.var.tier.dir"));
    }

    @Test
    void aKeyStillInUseIsNotAnOldWord() {                                 // the exposure version watch reads it: 30 s, 0 is off
        List<String> log = new ArrayList<>();
        read(Map.of("drishti.ccr.exposure.version-check", "30s", "DRISHTI_EXPOSURE_VERSION_CHECK", "30s"), log);
        assertThat(log).isEmpty();
    }
}
