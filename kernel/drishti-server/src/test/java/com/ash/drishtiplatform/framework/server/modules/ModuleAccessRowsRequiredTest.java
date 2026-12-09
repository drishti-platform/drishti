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
package com.ash.drishtiplatform.framework.server.modules;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.SwitchLedger;
import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A deny row on a module the application requires is refused in words and writes nothing; a grant is not refused. */
@Tag("kernel")
class ModuleAccessRowsRequiredTest {

    @Test
    void aDenyOnARequiredModuleIsRefusedInWordsAndNothingIsWritten() {
        AccessRegistry registry = mock(AccessRegistry.class);
        SwitchLedger ledger = mock(SwitchLedger.class);
        ModuleAccessRows rows = new ModuleAccessRows(registry, () -> ledger, mock(AuditLog.class), () -> null, () -> null)
                .required(new RequiredModules(() -> Set.of("market_data"), registry, () -> "Acme Risk"));
        assertThatThrownBy(() -> rows.write("market_data", "role:analyst", false, "tidy", "root", List.of()))
                .hasMessageContaining("market_data is part of Acme Risk and is for everyone");
        verifyNoInteractions(ledger);
    }
}
