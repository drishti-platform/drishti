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
package com.ash.drishtiplatform.framework.plugin.lake;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.framework.engine.source.RowPredicate;
import java.util.BitSet;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Masks and entitlements are applied above the plugin, per request, over what it returns (the kernel's {@link RowPredicate}, see the S0 table); the
 * plugin's caches are shared by every caller. Two threads read the same table and date through one plugin, one with a row mask and one without,
 * many times: each sees only its own view, and the masked caller's rows never leak into the unmasked one's answer or the cache behind it.
 */
@Tag("kernel")
class LakeIsolationGuardTest {

    @Test
    void aMaskedCallerAndAnUnmaskedOneNeverSeeEachOthersView() throws Exception {
        for (String store : List.of("delta", "iceberg")) {
            LakeSourcePlugin p = LakeSourceParityTest.plugin(store);
            RowPredicate fxOnly = RowPredicate.parse("DESK = 'FX'");
            List<String> paths = List.of("DESK", "QTY", "NS");
            String whole = p.fetch(EntityRef.of(LakeSourceParityTest.KIND, "POS-02"), AsOf.of(LakeSourceParityTest.D3)).orElseThrow().data().toString();
            ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                Callable<String> masked = () -> {
                    for (int i = 0; i < 300; i++) {
                        ColumnSet c = p.columns(LakeSourceParityTest.KIND, paths, AsOf.of(LakeSourceParityTest.D3)).orElseThrow();
                        BitSet visible = fxOnly.visible(c);
                        assertThat(visible.cardinality()).as("the masked caller's rows").isEqualTo(5);
                        for (int r = visible.nextSetBit(0); r >= 0; r = visible.nextSetBit(r + 1)) {
                            assertThat(c.value("DESK", r)).isEqualTo("FX");
                        }
                    }
                    return "ok";
                };
                Callable<String> open = () -> {
                    for (int i = 0; i < 300; i++) {
                        ColumnSet c = p.columns(LakeSourceParityTest.KIND, paths, AsOf.of(LakeSourceParityTest.D3)).orElseThrow();
                        assertThat(c.size()).as("the unmasked caller's rows").isEqualTo(10);
                        int rates = 0;
                        for (int r = 0; r < c.size(); r++) {
                            rates += "RATES".equals(c.value("DESK", r)) ? 1 : 0;
                        }
                        assertThat(rates).isEqualTo(5);
                        assertThat(p.fetch(EntityRef.of(LakeSourceParityTest.KIND, "POS-02"), AsOf.of(LakeSourceParityTest.D3)).orElseThrow().data().toString()).isEqualTo(whole);
                    }
                    return "ok";
                };
                Future<String> a = pool.submit(masked);
                Future<String> b = pool.submit(open);
                assertThat(a.get()).isEqualTo("ok");
                assertThat(b.get()).isEqualTo("ok");
            } finally {
                pool.shutdownNow();
            }
        }
    }
}
