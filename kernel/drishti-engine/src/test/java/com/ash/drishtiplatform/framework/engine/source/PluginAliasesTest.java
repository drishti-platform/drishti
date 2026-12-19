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
package com.ash.drishtiplatform.framework.engine.source;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The older connector names are the one lake plugin over one store (i12 S2). */
@Tag("kernel")
class PluginAliasesTest {

    @Test
    void eachAliasGivesLakeAndItsFormat() {
        for (String a : new String[] {"delta", "iceberg", "files", "postgres", "aerospike"}) {
            assertThat(PluginAliases.isAlias(a)).isTrue();
            assertThat(PluginAliases.target(a)).isEqualTo("lake");
            assertThat(PluginAliases.format(a)).contains(a);
            assertThat(PluginAliases.withFormat(a, Map.of("lake", "x"))).containsEntry("format", a).containsEntry("lake", "x");
        }
        assertThat(PluginAliases.names()).containsExactly("delta", "postgres", "aerospike", "iceberg", "files", "memory");
    }

    @Test
    void memoryIsTheDeltaStoreOverAnInMemoryLakeAndFileStaysTheJsonlConnector() {
        assertThat(PluginAliases.target("memory")).isEqualTo("lake");
        assertThat(PluginAliases.withFormat("memory", Map.of("lake", "x"))).containsEntry("format", "delta");
        assertThat(PluginAliases.isAlias("file")).isFalse();
    }

    @Test
    void lakeAndOtherPluginsAreNotAliasesAndKeepTheirSettings() {
        Map<String, String> s = Map.of("root", "r");
        for (String p : new String[] {"lake", "file", "jdbc", "iceberg-external"}) {
            assertThat(PluginAliases.isAlias(p)).isFalse();
            assertThat(PluginAliases.target(p)).isEqualTo(p);
            assertThat(PluginAliases.format(p)).isEmpty();
            assertThat(PluginAliases.withFormat(p, s)).isSameAs(s);
        }
    }

    @Test
    void aFormatTheConnectorGaveWins() {
        Map<String, String> s = Map.of("format", "iceberg");
        assertThat(PluginAliases.withFormat("delta", s)).isSameAs(s);
    }
}
