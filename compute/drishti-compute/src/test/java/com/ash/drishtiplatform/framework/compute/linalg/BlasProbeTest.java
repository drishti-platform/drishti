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

import com.ash.drishtiplatform.math.spi.ArrayBlas;
import com.ash.drishtiplatform.math.spi.DrishtiMath;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** MK-7: the probe child's product check and the key a verdict is for. */
@Tag("kernel")
class BlasProbeTest {

    @Test
    void theProductCheckPassesJavaAgainstItselfAndRefusesAWrongAnswer() {
        assertThat(BlasProbe.product(DrishtiMath.javaArrayBlas())).isNull();
        ArrayBlas lying = new ArrayBlas() {
            @Override
            public void dgemm(boolean ta, boolean tb, int m, int n, int k, double alpha, double[] a, int aOff, int lda, double[] b, int bOff, int ldb,
                    double beta, double[] c, int cOff, int ldc) {
                DrishtiMath.javaArrayBlas().dgemm(ta, tb, m, n, k, alpha, a, aOff, lda, b, bOff, ldb, beta, c, cOff, ldc);
                c[7] += 1e-6;
            }

            @Override
            public void dgemv(boolean t, int m, int n, double alpha, double[] a, int aOff, int lda, double[] x, int xOff, double beta, double[] y, int yOff) {
                throw new UnsupportedOperationException();
            }

            @Override
            public double ddot(int n, double[] x, int xOff, double[] y, int yOff) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void daxpy(int n, double alpha, double[] x, int xOff, double[] y, int yOff) {
                throw new UnsupportedOperationException();
            }

            @Override
            public String name() {
                return "lying";
            }

            @Override
            public boolean isNative() {
                return false;
            }
        };
        assertThat(BlasProbe.product(lying)).contains("differs from Java at element 7");
    }

    @Test
    void theKeyIsStableAndChangesWithTheThreadsAndCallSettings() {
        Blas.Settings a = new Blas.Settings(Blas.Mode.AUTO, Path.of("x"), 256L << 20, 1024L << 20);
        assertThat(BlasProbe.key(a)).isEqualTo(BlasProbe.key(a)).hasSize(32);
        assertThat(BlasProbe.key(new Blas.Settings(Blas.Mode.AUTO, Path.of("x"), 128L << 20, 1024L << 20))).isNotEqualTo(BlasProbe.key(a));
    }
}
