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

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A connector with no settings gets an empty map, so reading a setting gives its fallback instead of a NullPointerException. */
@Tag("kernel")
class EngineSourceContextTest {

    @Test
    void noSettingsAreAnEmptyMapAndSettingGivesItsFallback() {
        var ctx = new EngineSourceContext(null, null, null, null);
        assertThat(ctx.settings()).isEmpty();
        assertThat(ctx.setting("lookback-days", "10")).isEqualTo("10");
    }
}
