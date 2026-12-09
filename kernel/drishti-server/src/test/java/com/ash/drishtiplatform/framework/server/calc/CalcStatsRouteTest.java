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
package com.ash.drishtiplatform.framework.server.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.engine.search.ColumnRead;
import com.ash.drishtiplatform.framework.identity.PreferenceStore;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@code POST /calc/stats/{fn}}: Calc must be on and the caller's role must have it (403), an unknown name or a bad body is a 400. */
@Tag("kernel")
class CalcStatsRouteTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Principal P = new Principal("ash", List.of("analyst"));

    private static CalcController controller(boolean enabled, Entitlements e) {
        return new CalcController(new CalcProperties(enabled, null, null, null), e, mock(PreferenceStore.class), mock(ColumnRead.class));
    }

    @Test
    void aRoleWithCalcGetsTheNumber() throws Exception {
        Map<String, Object> out = controller(true, mock(Entitlements.class)).stats("hhi", JSON.readTree("{\"amounts\":[5,-5]}"), P);
        assertEquals(0.5, ((Number) out.get("value")).doubleValue(), 1e-15);
    }

    @Test
    void aRoleWithoutCalcIsRefused403AndNothingIsComputed() throws Exception {
        Entitlements e = mock(Entitlements.class);
        doThrow(new DrishtiException(ErrorCode.FORBIDDEN, "ash may not use Calc")).when(e).requireCalc(any());
        DrishtiException x = assertThrows(DrishtiException.class, () -> controller(true, e).stats("hhi", JSON.readTree("{\"amounts\":[1]}"), P));
        assertEquals(ErrorCode.FORBIDDEN, x.errorCode());
    }

    @Test
    void calcSwitchedOffIsRefused403() {
        DrishtiException x = assertThrows(DrishtiException.class, () -> controller(false, mock(Entitlements.class)).stats("hhi", JSON.readTree("{}"), P));
        assertEquals(ErrorCode.FORBIDDEN, x.errorCode());
    }

    @Test
    void anUnknownStatisticAndABadElementAre400WithWords() {
        DrishtiException x = assertThrows(DrishtiException.class, () -> controller(true, mock(Entitlements.class)).stats("undefined", JSON.readTree("{}"), P));
        assertEquals(ErrorCode.BAD_REQUEST, x.errorCode());
        x = assertThrows(DrishtiException.class, () -> controller(true, mock(Entitlements.class)).stats("hhi", JSON.readTree("{\"amounts\":[1,null]}"), P));
        assertEquals(ErrorCode.BAD_REQUEST, x.errorCode());
    }
}
