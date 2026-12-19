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
import org.junit.jupiter.api.Test;

/** The one alias table (Fable ruling 4): disjoint from the retired set, one row each, and the mapping rules. */
class HotKeyAliasesTest {

    private static HotConfig read(Map<String, String> settings, List<String> log) {
        return HotConfig.from(HotKeyAliases.apply(settings::get, log::add), Path.of("data"));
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
    void keepOnShutdownIsTrueIfEitherOldKeyIsTrue() {
        assertThat(read(Map.of("drishti.var.tier.keep-on-shutdown", "false", "DRISHTI_EXPOSURE_KEEP_HOT_FILES", "true"), new ArrayList<>()).keepOnShutdown()).isTrue();
        assertThat(read(Map.of("drishti.var.tier.keep-on-shutdown", "false"), new ArrayList<>()).keepOnShutdown()).isFalse();
        assertThat(read(Map.of("drishti.var.tier.keep-on-shutdown", "true", "drishti.hot.keep-on-shutdown", "false"), new ArrayList<>()).keepOnShutdown()).isFalse();
    }

    @Test
    void hotDatesMapToTheWindowTheLargerWinsTheNewKeyWinsAndItNeverFallsBelowResident() {
        List<String> log = new ArrayList<>();
        assertThat(read(Map.of("drishti.module.banking.var.hot-dates", "8", "DRISHTI_EXPOSURE_HOT_DATES", "10"), log).windowDates()).isEqualTo(10);
        assertThat(log).anyMatch(m -> m.contains("drishti.hot.window-dates=10"));
        assertThat(read(Map.of("drishti.module.banking.var.hot-dates", "4"), new ArrayList<>()).windowDates()).isEqualTo(5);
        assertThat(read(Map.of("drishti.ccr.exposure.hot-dates", "10", "drishti.hot.window-dates", "20"), new ArrayList<>()).windowDates()).isEqualTo(20);
    }

    @Test
    void ignoredKeysAreLoggedWithTheirReplacement() {
        List<String> log = new ArrayList<>();
        read(Map.of("drishti.var.tier.disk-dates", "60", "drishti.ccr.exposure.version-check", "30s", "DRISHTI_VAR_HOT_DIR", "/x"), log);
        assertThat(log).anyMatch(m -> m.contains("disk-dates") && m.contains("drishti.hot.window-dates"))
                .anyMatch(m -> m.contains("version-check") && m.contains("drishti.hot.freshness.interval"))
                .anyMatch(m -> m.contains("DRISHTI_VAR_HOT_DIR") || m.contains("drishti.var.tier.dir"));
    }
}
