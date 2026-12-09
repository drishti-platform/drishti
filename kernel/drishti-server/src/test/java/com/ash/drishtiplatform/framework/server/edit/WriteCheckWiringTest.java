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
package com.ash.drishtiplatform.framework.server.edit;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.packs.ConnectorFiles;
import com.ash.drishtiplatform.framework.server.connectors.WriteCheck;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The edit module gives the connectors their {@code writes:} check as a bean, so the write warnings stay as before the capability cut. */
@Tag("kernel")
class WriteCheckWiringTest {

    @Test
    void theEditModuleGivesTheSameCheckAsConnectorWrites() {
        WriteCheck check = new EditConfiguration().writeCheck();
        ConnectorFiles.Definition d = new ConnectorFiles.Definition("trade-murex", "fake", "true", List.of("trade"), "", Map.of(), "", "", null,
                Map.of(), Map.of(), Map.of("Bad Name", "not a mapping"));
        assertThat(check.problems(d, Optional.empty())).isNotEmpty().isEqualTo(ConnectorWrites.problems(d, Optional.empty()));
    }
}
