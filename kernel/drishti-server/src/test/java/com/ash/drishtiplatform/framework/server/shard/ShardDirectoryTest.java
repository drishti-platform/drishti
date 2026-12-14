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
package com.ash.drishtiplatform.framework.server.shard;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The owners of fixed keys, pinned (i9f W03 M7): {@link ShardDirectory} moved from {@code model.mq} to {@code shard} and hashes with
 * {@code Hashes.sha256Hex} where it called {@code SecuritySignature.sha}, which did only that. The weights below are the first 15 hex digits of
 * SHA-256 of {@code node|key}, computed outside Java, so every node of a mixed-version cluster still agrees on every owner.
 */
@Tag("kernel")
class ShardDirectoryTest {

    private static final List<String> NODES = List.of("java-1", "java-2", "java-3");

    @Test
    void theWeightsAreTheSha256OfNodeAndKey() {
        assertThat(ShardDirectory.weight("java-1", "risk.var")).isEqualTo(188199766753385565L);
        assertThat(ShardDirectory.weight("java-2", "trades|desk=FX")).isEqualTo(702473443832177921L);
        assertThat(ShardDirectory.weight("java-3", "bi.sales")).isEqualTo(969517697460503550L);
    }

    @Test
    void everyNodeAgreesOnTheOwnersOfFixedKeys() {
        Map<String, String> owners = Map.of("risk.var", "java-1", "bi.sales", "java-3", "model-7", "java-1", "trades|desk=FX", "java-2",
                "sales.orders", "java-1");
        for (String self : NODES) {
            ShardDirectory d = new ShardDirectory(self, NODES, n -> true);
            owners.forEach((key, owner) -> assertThat(d.owner(key)).as("%s on %s", key, self).isEqualTo(owner));
            owners.forEach((key, owner) -> assertThat(d.owns(key)).isEqualTo(owner.equals(self)));
        }
    }

    @Test
    void aDeadNodeOwnsNothingAndOnlyItsShardsMove() {
        ShardDirectory d = new ShardDirectory("java-2", NODES, n -> !n.equals("java-1"));
        assertThat(d.owner("risk.var")).isEqualTo("java-3");
        assertThat(d.owner("model-7")).isEqualTo("java-2");
        assertThat(d.owner("sales.orders")).isEqualTo("java-3");
        assertThat(d.owner("bi.sales")).isEqualTo("java-3");
        assertThat(d.owner("trades|desk=FX")).isEqualTo("java-2");
    }
}
