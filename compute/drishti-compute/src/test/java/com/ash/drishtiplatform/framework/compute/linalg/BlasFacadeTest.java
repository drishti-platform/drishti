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
package com.ash.drishtiplatform.framework.compute.linalg;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ash.drishtiplatform.math.spi.ArrayBlas;
import com.ash.drishtiplatform.math.spi.DrishtiMath;
import com.ash.drishtiplatform.math.spi.JavaArrayBlas;
import com.ash.drishtiplatform.api.engine.Health;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The host side of the BLAS seam: modes, status words, the Administrator's switch, the cluster's agreement, the health adapter. The kernels are drishti-math's. */
@Tag("kernel")
class BlasFacadeTest {

    private static Blas.Settings settings(Blas.Mode mode) {
        return new Blas.Settings(mode, Path.of(System.getProperty("org.bytedeco.javacpp.cachedir", "target/native-cache")), 256L << 20, 1024L << 20);
    }

    @BeforeEach
    @AfterEach
    void clean() {
        Blas.resetForTest();
    }

    @Test
    void modesAreAutoAndJavaAndAnUnknownWordIsAuto() {
        assertThat(Blas.Mode.of("java")).isEqualTo(Blas.Mode.JAVA);
        assertThat(Blas.Mode.of(" JAVA ")).isEqualTo(Blas.Mode.JAVA);
        assertThat(Blas.Mode.of("auto")).isEqualTo(Blas.Mode.AUTO);
        assertThat(Blas.Mode.of("turbo")).isEqualTo(Blas.Mode.AUTO);
        assertThat(Blas.Mode.known("turbo")).isFalse();
        assertThat(Blas.Mode.known("")).isTrue();
    }

    @Test
    void javaModeServesJavaWithoutAWarningAndTouchesNothingNative() {
        Blas.Status s = Blas.bind(settings(Blas.Mode.JAVA));
        assertThat(s.isNative()).isFalse();
        assertThat(s.degraded()).isFalse();
        assertThat(s.banner()).isEmpty();
        assertThat(s.summary()).isEqualTo("java (drishti.native.blas.mode is java)");
        assertThat(Blas.get()).isSameAs(JavaArrayBlas.INSTANCE);
        assertThat(Blas.health(Instant.now()).state()).isEqualTo(Health.State.UP);
        assertThat(Blas.switchToNative()).contains("drishti.native.blas.mode is java");
    }

    @Test
    void aSecondBindInAnotherModeChangesNothingAndSaysSo() {
        Blas.bind(settings(Blas.Mode.JAVA));
        Blas.Status s = Blas.bind(settings(Blas.Mode.AUTO));
        assertThat(s.mode()).isEqualTo(Blas.Mode.JAVA);
        assertThat(s.reason()).contains("already bound in mode java").contains("restart");
    }

    @Test
    void autoBindsTheBundledLibraryOrFallsBackLoudlyAndNeverThrows() {
        Blas.Status s = Blas.bind(settings(Blas.Mode.AUTO));
        assertThat(s.mode()).isEqualTo(Blas.Mode.AUTO);
        if (s.isNative()) {
            assertThat(Blas.get().isNative()).isTrue();
            assertThat(s.version()).isNotBlank();
            assertThat(s.threads()).isEqualTo(1);
            assertThat(s.health()).isEqualTo("UP");
        } else {
            assertThat(s.degraded()).isTrue();
            assertThat(s.banner()).isNotEmpty();
            assertThat(s.reason()).isNotBlank();
            assertThat(Blas.health(Instant.now()).state()).isEqualTo(Health.State.DEGRADED);
        }
    }

    @Test
    void anAdministratorSwitchesToJavaAndBackLive() {
        Blas.Status s = Blas.bind(settings(Blas.Mode.AUTO));
        assumeTrue(s.isNative(), "the bundled OpenBLAS cannot load here");
        ArrayBlas kept = Blas.get();                                   // a reference kept by a caller follows the switch
        Blas.switchToJava("switched off in a test");
        assertThat(Blas.adminJava()).contains("switched off in a test");
        assertThat(Blas.status().summary()).startsWith("java (chosen by admin");
        assertThat(Blas.status().degraded()).isFalse();
        assertThat(Blas.get()).isSameAs(JavaArrayBlas.INSTANCE);
        assertThat(kept.isNative()).isFalse();
        assertThat(Blas.switchToNative()).isNull();
        assertThat(Blas.adminJava()).isNull();
        assertThat(Blas.status().isNative()).isTrue();
        assertThat(kept.isNative()).isTrue();
    }

    @Test
    void javaHeldForAReasonLoadsNothingUntilTheCheckPassesAndSwitchToNativeLiftsIt() {
        Blas.Settings st = settings(Blas.Mode.AUTO);
        Blas.Status s = Blas.javaBecause(st, "the native library is being checked");
        assertThat(s.isNative()).isFalse();
        assertThat(s.degraded()).isTrue();
        assertThat(s.reason()).isEqualTo("the native library is being checked");
        assertThat(Blas.get()).isSameAs(JavaArrayBlas.INSTANCE);
        String refused = Blas.switchToNative();
        if (refused == null) {
            assertThat(Blas.status().isNative()).isTrue();
        } else {
            assertThat(refused).contains("the pure-Java path stays");
            assertThat(Blas.get().isNative()).isFalse();
        }
    }

    @Test
    void theClusterSumsOnJavaWhileAMemberRunsJavaAndBackWhenItDoesNot() {
        Blas.bind(settings(Blas.Mode.JAVA));
        Blas.clusterOnJava("member node-b runs BLAS on Java");
        assertThat(Blas.clusterJava()).contains("node-b");
        assertThat(Blas.forClusterSums()).isSameAs(JavaArrayBlas.INSTANCE);
        Blas.clusterOnJava(null);
        assertThat(Blas.forClusterSums()).isSameAs(Blas.get());
    }

    @Test
    void theCanaryIntervalIsNamedInWholeHoursAndAtLeastOne() {
        assertThat(Blas.canaryHours(java.time.Duration.ofMinutes(5))).isEqualTo("1");
        assertThat(Blas.canaryHours(java.time.Duration.ofMinutes(61))).isEqualTo("2");
        assertThat(Blas.canaryHours(java.time.Duration.ofHours(6))).isEqualTo("6");
        assertThat(Blas.canaryHours(java.time.Duration.ZERO)).isEqualTo("0");
        assertThat(Blas.canaryHours(null)).isEqualTo("0");
    }
}
