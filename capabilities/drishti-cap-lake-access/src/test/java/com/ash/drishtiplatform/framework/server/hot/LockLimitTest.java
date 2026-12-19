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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.OptionalLong;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The limit a page lock has to fit in: what is read from {@code /proc}, and what {@code lock} and {@code auto} do with it. */
@Tag("kernel")
class LockLimitTest {
    private static final long MB = 1 << 20;

    private static String limits(String soft) {
        return String.format("%-25s %-20s %-20s %-10s%n", "Limit", "Soft Limit", "Hard Limit", "Units")
                + String.format("%-25s %-20s %-20s %-10s%n", "Max open files", "1024", "1048576", "files")
                + String.format("%-25s %-20s %-20s %-10s%n", "Max locked memory", soft, "unlimited", "bytes")
                + String.format("%-25s %-20s %-20s %-10s%n", "Max address space", "unlimited", "unlimited", "bytes");
    }

    private static String status(String capEff) {
        return "Name:\tjava\nCapPrm:\t0000000000004000\nCapEff:\t" + capEff + "\nCapBnd:\t000001ffffffffff\n";
    }

    private static final String NO_CAP = status("0000000000000000");

    @Test
    void theSoftLimitIsReadUnlessTheProcessHoldsTheCapability() {
        assertThat(LockLimit.of(limits("8388608"), NO_CAP)).hasValue(8 * MB);
        assertThat(LockLimit.of(limits("unlimited"), NO_CAP)).hasValue(LockLimit.NO_LIMIT);
        assertThat(LockLimit.of(limits("8388608"), status("0000000000004000"))).as("CAP_IPC_LOCK, bit 14").hasValue(LockLimit.NO_LIMIT);
        assertThat(LockLimit.of(limits("8388608"), status("000001ffffffffff"))).as("root").hasValue(LockLimit.NO_LIMIT);
        assertThat(LockLimit.of(limits("8388608"), status("ffffffffffffbfff"))).as("every bit but 14").hasValue(8 * MB);
    }

    @Test
    void withoutProcNothingIsKnown(@TempDir Path tmp) throws Exception {
        assertThat(LockLimit.of(tmp.resolve("limits"), tmp.resolve("status"))).isEmpty();
        assertThat(LockLimit.of("", "")).isEmpty();
        Files.writeString(tmp.resolve("limits"), limits("65536"));
        assertThat(LockLimit.of(tmp.resolve("limits"), tmp.resolve("status"))).as("a readable limits file alone").hasValue(65536);
    }

    @Test
    void theLimitMustCoverResidentMaxMb() {
        assertThat(LockLimit.tooLow(OptionalLong.of(64 * MB - 1), 64)).hasValueSatisfying(w -> assertThat(w).contains("63 MB").contains("resident.max-mb needs 64 MB"));
        assertThat(LockLimit.tooLow(OptionalLong.of(64 * MB), 64)).as("equal is enough").isEmpty();
        assertThat(LockLimit.tooLow(OptionalLong.of(LockLimit.NO_LIMIT), 1 << 20)).isEmpty();
        assertThat(LockLimit.tooLow(OptionalLong.empty(), 64)).as("not known: the OS answers at run time").isEmpty();
        assertThat(LockLimit.tooLow(OptionalLong.of(65536), 64)).hasValueSatisfying(w -> assertThat(w).contains("64 KB"));
    }

    @Test
    void lockIsRefusedAndAutoIsTouchWhenTheLimitIsTooLow() {
        OptionalLong low = OptionalLong.of(8 * MB);
        if (PageResidency.Lock.probe().refusal != null) {                     // no mlock on this OS: refused whatever the limit
            assertThatThrownBy(() -> PageResidency.choose("lock", 2048, OptionalLong.of(LockLimit.NO_LIMIT))).hasMessageContaining("cannot be used");
            assertThat(PageResidency.choose("auto", 2048, OptionalLong.of(LockLimit.NO_LIMIT)).mode()).isEqualTo("touch");
            return;
        }
        assertThatThrownBy(() -> PageResidency.choose("lock", 2048, low)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("resident.mode=lock cannot be used").hasMessageContaining("is 8 MB").hasMessageContaining("needs 2048 MB").hasMessageContaining("LimitMEMLOCK");
        PageResidency auto = PageResidency.choose("auto", 2048, low);
        assertThat(auto.mode()).isEqualTo("touch");
        assertThat(auto.note()).hasValueSatisfying(n -> assertThat(n).startsWith("lock not used: the memory-lock limit (ulimit -l) is 8 MB"));
        for (OptionalLong enough : new OptionalLong[] {OptionalLong.of(2048 * MB), OptionalLong.of(LockLimit.NO_LIMIT), OptionalLong.empty()}) {
            assertThat(PageResidency.choose("lock", 2048, enough).mode()).isEqualTo("lock");
            assertThat(PageResidency.choose("auto", 2048, enough).mode()).isEqualTo("lock");
        }
        assertThat(PageResidency.choose("touch", 2048, low).note()).isEmpty();
    }
}
