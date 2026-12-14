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
package com.ash.drishtiplatform.framework.plugin.jdbc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.testkit.DatedSourceContract;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The jdbc connector's table mode (setting {@code table}) is gone: a PostgreSQL table of entities is a Drishti Lake table, loaded by the Lake loader and read by
 * {@code plugin: postgres}. A connector that still sets it is refused at start, in words that say where to go; query mode and a missing url keep their own words.
 */
@Tag("kernel")
class JdbcTableModeRefusedTest {

    @Test
    void aTableSettingIsRefusedAtStartWithWhereToGo() {
        JdbcSourcePlugin p = new JdbcSourcePlugin();
        assertThatThrownBy(() -> p.start(DatedSourceContract.context(Map.of("url", "jdbc:postgresql://h/db", "table", "trading.entities"))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("table mode").hasMessageContaining("settings.table")
                .hasMessageContaining("Lake loader").hasMessageContaining("plugin: postgres").hasMessageContaining("query.<kind>");
    }

    @Test
    void aBlankTableSettingIsNotTableMode() throws Exception {
        JdbcSourcePlugin p = new JdbcSourcePlugin();
        p.start(DatedSourceContract.context(Map.of("url", "jdbc:postgresql://localhost:1/none", "table", " ", "query.trade", "select 1", "pool-size", "1")));
        try {
            assertThat(p.manifest().name()).isEqualTo("jdbc");
        } finally {
            p.close();
        }
    }
}
