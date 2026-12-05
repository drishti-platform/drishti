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
package com.ash.drishti.banking.var;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishti.api.error.DrishtiException;
import com.ash.drishti.api.error.ErrorCode;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The engine path lists a scope's parts by the host's keys, looked up in the engine's index of the date asked. The host answers a date
 * whose inputs it refuses (DRS-5203: the i9c drill's speed lake held scenario-PV rows of a stress set the date's scenario sets no longer
 * named) from the day before, with a warning: its positions of that day were looked up in the engine's index of the date asked and one
 * that had matured in between was "not in the engine" (DRS-1022 on {@code NODE:MGMT~BANK-COMM-1}). The host's other date is refused with
 * its own reason; the asked date's own data is listed as before.
 */
@Tag("module")
@Tag("module-banking")
class VarEngineHostDateTest {

    private static final LocalDate ASKED = LocalDate.of(2026, 11, 6);
    private static final LocalDate BEFORE = LocalDate.of(2026, 11, 5);
    private static final String WHY = "DRS-5203 the VaR inputs of 2026-11-06 are not loaded: vectors of the scenario set HS-STRESS-2008 "
            + "beside the date's set HS-509; answered from 2026-11-05 instead";

    private static VarService.Scoped scoped(LocalDate answered, List<String> warnings) {
        VarDate d = new VarDate(answered, null, null, "v", null, 0, 0, null, null, warnings, null, null);
        return new VarService.Scoped(d, null, null, null, 0, null, null, "node", "BOOK-COMM-1", 0, false, null);
    }

    @Test
    void theHostsDayBeforeIsRefusedWithItsReasonNeverLookedUpInTheEnginesDate() {
        VarService svc = mock(VarService.class);
        when(svc.scoped(null, "MGMT~BOOK-COMM-1", ASKED, VarDate.USD)).thenReturn(scoped(BEFORE, List.of(WHY)));
        assertThatThrownBy(() -> VarEngineHeadline.hostScoped(svc, null, "MGMT~BOOK-COMM-1", ASKED, VarDate.USD))
                .isInstanceOfSatisfying(DrishtiException.class, e -> {
                    assertThat(e.errorCode()).isEqualTo(ErrorCode.VAR_INCONSISTENT_DATE);
                    assertThat(e.getMessage()).contains("on 2026-11-06", "from 2026-11-05", "HS-STRESS-2008", VarEnginePath.ENGINE);
                });
    }

    @Test
    void theAskedDatesOwnDataIsListed() {
        VarService svc = mock(VarService.class);
        VarService.Scoped same = scoped(ASKED, List.of());
        when(svc.scoped(null, "MGMT~BOOK-COMM-1", ASKED, VarDate.USD)).thenReturn(same);
        assertThat(VarEngineHeadline.hostScoped(svc, null, "MGMT~BOOK-COMM-1", ASKED, VarDate.USD)).isSameAs(same);
    }
}
