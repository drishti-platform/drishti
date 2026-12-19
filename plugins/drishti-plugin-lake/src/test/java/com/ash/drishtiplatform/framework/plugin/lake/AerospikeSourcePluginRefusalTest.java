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

import com.ash.drishtiplatform.framework.testkit.DatedSourceContract;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The older Aerospike connector keys (hosts and namespace in the connector file, no lake) are refused in words, not read. */
@Tag("kernel")
class AerospikeSourcePluginRefusalTest {

    @Test
    void aConnectorWithHostsAndNoLakeIsRefusedInWords() {
        Map<String, String> s = new HashMap<>(Map.of("hosts", "localhost:3000", "namespace", "test", "domain", "trading", "kinds", "trade"));
        LakeSourcePlugin p = LakeSourcePlugin.of("aerospike");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> p.start(DatedSourceContract.context(s)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("give the connector lake: <name>").hasMessageContaining("database: block");
    }

    /** ConnectorLake removes {@code lake} and sets {@code lake-name}, with the lake file's database: block as hosts and namespace: that is not the older form. */
    @Test
    void aConnectorExpandedFromALakeFileIsNotRefused() {
        Map<String, String> s = new HashMap<>(Map.of("hosts", "127.0.0.1:1", "namespace", "test", "lake-name", "demo", "domain", "trading", "kinds", "trade"));
        LakeSourcePlugin p = LakeSourcePlugin.of("aerospike");
        Throwable t = org.junit.jupiter.api.Assertions.assertThrows(Throwable.class, () -> p.start(DatedSourceContract.context(s)));
        org.assertj.core.api.Assertions.assertThat(String.valueOf(t.getMessage())).doesNotContain("give the connector lake: <name>");
    }
}
