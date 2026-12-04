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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishti.api.AsOf;
import com.ash.drishti.api.error.DrishtiException;
import com.ash.drishti.api.error.ErrorCode;
import com.ash.drishti.kernel.api.security.Principal;
import com.ash.drishti.kernel.api.services.Engines;
import com.ash.drishti.kernel.api.services.Kernel;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.env.MockEnvironment;

/**
 * A date whose vector rows belong to another scenario set is refused by the market-risk engine (ENG-3006, Drishti Risk 0.2.3) and the
 * engine path answers it as the in-tree path does (DRS-5203 VAR_INCONSISTENT_DATE): the host answers the newest date before it, the
 * reason a warning, and the engine route's headline is that date's, the figures the in-tree route gives for it.
 */
class VarEngineInconsistentDateTest {

    private static final LocalDate ASKED = LocalDate.of(2026, 11, 6);
    private static final LocalDate BEFORE = LocalDate.of(2026, 11, 5);
    private static final String ENGINE_WORDS = "the inputs of 2026-11-06 are inconsistent: vectors of the scenario set HS-STRESS-2008 beside the date's set HS-509";
    private static final String HOST_WHY = "DRS-5203 the VaR inputs of 2026-11-06 are not loaded: vectors of the scenario set HS-STRESS-2008 "
            + "beside the date's set HS-509; answered from 2026-11-05 instead";

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> provider(T value) {
        ObjectProvider<T> p = mock(ObjectProvider.class);
        when(p.getIfAvailable()).thenReturn(value);
        return p;
    }

    @Test
    void theEnginesRefusalOfADateIsTheHostsDrs5203() {
        Engines engines = mock(Engines.class);
        when(engines.running(VarEngineAsk.ENGINE)).thenReturn(true);
        Principal p = mock(Principal.class);
        when(engines.ask(eq(p), eq(VarEngineAsk.ENGINE), any(), any(), any())).thenThrow(new Kernel.Refused(409, "ENG-3006", ENGINE_WORDS));
        VarEnginePath path = new VarEnginePath(provider(engines), new MockEnvironment(), provider(null), provider(null));
        assertThatThrownBy(() -> path.ask(p, List.of("headline"), Map.of(), Map.of("date", ASKED.toString())))
                .isInstanceOfSatisfying(DrishtiException.class, e -> {
                    assertThat(e.errorCode()).isEqualTo(ErrorCode.VAR_INCONSISTENT_DATE);
                    assertThat(e.getMessage()).contains("HS-STRESS-2008", "HS-509");
                });
    }

    private static VarController controller(VarService svc, VarEnginePath path) {
        return new VarController(svc, mock(VarViews.class), mock(VarOfficial.class), null, path, provider(null), provider(null));
    }

    private static VarDate held(LocalDate answered, List<String> warnings) {
        return new VarDate(answered, null, null, "v", null, 0, 0, null, null, warnings, null, null);
    }

    @Test
    void theEnginePathAnswersTheDateBeforeWithTheHostsWarningLikeInTree() {
        VarService svc = mock(VarService.class);
        VarEnginePath path = mock(VarEnginePath.class);
        Principal p = mock(Principal.class);
        when(path.engine(null)).thenReturn(true);
        when(path.headline(p, "BANK", ASKED, null, (String) null)).thenThrow(new DrishtiException(ErrorCode.VAR_INCONSISTENT_DATE, ENGINE_WORDS));
        when(path.headline(p, "BANK", BEFORE, null, (String) null)).thenReturn(new java.util.LinkedHashMap<>(Map.of("var", 1234.5, "asOf", BEFORE.toString())));
        when(svc.date(ASKED)).thenReturn(held(BEFORE, List.of(HOST_WHY)));
        Map<String, Object> a = controller(svc, path).headline("BANK", null, null, null, null, null, null, null, null, new AsOf(ASKED, null, false),
                false, false, null, false, p);
        assertThat(a.get("asOf")).isEqualTo(BEFORE.toString());
        assertThat(a.get("var")).isEqualTo(1234.5);
        assertThat(a.get("warnings")).isEqualTo(List.of(HOST_WHY));
    }

    @Test
    void aDateTheHostCannotAnswerFromAnotherStaysRefused() {
        VarService svc = mock(VarService.class);
        VarEnginePath path = mock(VarEnginePath.class);
        Principal p = mock(Principal.class);
        when(path.engine(null)).thenReturn(true);
        when(path.headline(p, "BANK", ASKED, null, (String) null)).thenThrow(new DrishtiException(ErrorCode.VAR_INCONSISTENT_DATE, ENGINE_WORDS));
        when(svc.date(ASKED)).thenReturn(held(ASKED, List.of()));
        assertThatThrownBy(() -> controller(svc, path).headline("BANK", null, null, null, null, null, null, null, null, new AsOf(ASKED, null, false),
                false, false, null, false, p)).isInstanceOfSatisfying(DrishtiException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.VAR_INCONSISTENT_DATE));
    }
}
