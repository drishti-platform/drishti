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
package com.ash.drishtiplatform.framework.plugin.delta;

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
        AerospikeSourcePlugin p = new AerospikeSourcePlugin();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> p.start(DatedSourceContract.context(s)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("give the connector lake: <name>").hasMessageContaining("database: block");
    }
}
