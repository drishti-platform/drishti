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
 */
package com.ash.drishtiplatform.framework.common.sources;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("kernel")
class PathWordsTest {

    @Test
    void aServerPathInAnEngineMessageIsNeverShown() {
        String m = "the pivot's query failed: IO Error: Could not read enough bytes from file \"/srv/drishti/data/columnar-cache/ab12/cd34.parquet\"\n\nLINE 1: SELECT";
        assertThat(PathWords.hide(m)).isEqualTo("the pivot's query failed: IO Error: Could not read enough bytes from file \"<path>\"");
        assertThat(PathWords.hide("No such file C:\\data\\lakes\\x.parquet here")).isEqualTo("No such file <path> here");
        assertThat(PathWords.hide(null)).isEmpty();
    }
}
