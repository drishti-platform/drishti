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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ash.drishti.kernel.api.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * i9a mini-drill gap 5: on the engine path a role Home asks the engine only for the dates the loader holds; a date it does not hold is
 * not asked (the engine refused each such date, DRS-1001, half a second apiece: the page walk's Home took 18 s), its panels empty as before.
 */
@Tag("module")
@Tag("module-banking")
class VarHomeMeasuresTest {

    private static final LocalDate HELD = LocalDate.of(2026, 9, 30);
    private static final LocalDate NOT_HELD = LocalDate.of(2026, 9, 27);

    @Test
    void aDateTheLoaderDoesNotHoldIsNotAskedOfTheEngine() {
        VarService svc = mock(VarService.class);
        VarLoader loader = mock(VarLoader.class);
        VarEnginePath engine = mock(VarEnginePath.class);
        when(svc.loader()).thenReturn(loader);
        when(loader.holds(HELD)).thenReturn(true);
        when(loader.holds(NOT_HELD)).thenReturn(false);
        when(engine.consumers()).thenReturn(true);
        when(engine.nodes(any(), any())).thenReturn(List.of(Map.of("id", "BANK", "level", "root", "var", 5.0)));
        when(engine.headline(any(), any(), any(), any(), (String) any())).thenReturn(Map.of("var", 5.0));
        Principal p = new Principal("rita", List.of("risk"), null);
        VarHomeMeasures home = new VarHomeMeasures(svc, mock(VarViews.class), engine);

        // the Home's one check (HomeSources.Held, proven in the kernel's RoleHomesTest) asks MeasureSource.holds first: VaR's says the loader's
        assertThat(home.holds(NOT_HELD)).isFalse();
        assertThat(home.holds(HELD)).isTrue();
        verify(engine, never()).nodes(any(), any());
        verify(engine, never()).headline(any(), any(), any(), any(), (String) any());

        assertThat(home.kpi(p, "VAR", Map.of(), HELD)).hasValue(5.0);
        assertThat(home.values(p, "VAR", "root", HELD)).hasSize(1);
        verify(engine).nodes(p, HELD);
    }

    /**
     * i9a /homes/view over 15 s in the drill's sweep: one request asks the engine one headline for VAR, ES and LIM_USE and one node tree for
     * every followed measure and limit table, never another person's; a refusal is kept for the request too; a new request asks again.
     */
    @Test
    void oneRequestAsksOneHeadlineAndOneTreeOfADayPerPerson() {
        VarService svc = mock(VarService.class);
        VarEnginePath engine = mock(VarEnginePath.class);
        when(engine.consumers()).thenReturn(true);
        when(engine.headline(any(), any(), any(), any(), (String) any())).thenReturn(Map.of("var", 5.0, "es", 7.0, "limitUse", 0.5));
        when(engine.nodes(any(), any())).thenReturn(List.of(Map.of("id", "BANK", "level", "root", "var", 5.0, "limitUse", 0.5)));
        Principal rita = new Principal("rita", List.of("risk"), null);
        Principal tom = new Principal("tom", List.of("trader"), null);
        VarHomeMeasures home = new VarHomeMeasures(svc, mock(VarViews.class), engine);
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
                new org.springframework.web.context.request.ServletRequestAttributes(new org.springframework.mock.web.MockHttpServletRequest()));
        try {
            assertThat(home.kpi(rita, "VAR", Map.of(), HELD)).hasValue(5.0);
            assertThat(home.kpi(rita, "ES", Map.of(), HELD)).hasValue(7.0);
            assertThat(home.kpi(rita, "LIM_USE", Map.of(), HELD)).hasValue(0.5);
            verify(engine, times(1)).headline(rita, "BANK", HELD, null, (String) null);
            assertThat(home.kpi(tom, "VAR", Map.of(), HELD)).hasValue(5.0);
            verify(engine, times(1)).headline(tom, "BANK", HELD, null, (String) null);      // another person: their own ask
            assertThat(home.values(rita, "VAR", "root", HELD)).hasSize(1);
            assertThat(home.values(rita, "LIM_USE", "root", HELD)).hasSize(1);
            assertThat(home.limits(rita, "VAR", "root", HELD)).hasSize(1);
            verify(engine, times(1)).nodes(rita, HELD);
            when(engine.headline(any(), any(), any(), any(), (String) any())).thenThrow(new IllegalStateException("busy"));
            assertThat(home.kpi(rita, "VAR", Map.of(), NOT_HELD)).isEmpty();
            assertThat(home.kpi(rita, "ES", Map.of(), NOT_HELD)).isEmpty();
            verify(engine, times(1)).headline(rita, "BANK", NOT_HELD, null, (String) null);   // the refusal kept for the request
        } finally {
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        }
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
                new org.springframework.web.context.request.ServletRequestAttributes(new org.springframework.mock.web.MockHttpServletRequest()));
        try {
            org.mockito.Mockito.doReturn(Map.of("var", 6.0)).when(engine).headline(any(), any(), any(), any(), (String) any());
            assertThat(home.kpi(rita, "VAR", Map.of(), HELD)).as("a new request asks again").hasValue(6.0);
            verify(engine, times(2)).headline(rita, "BANK", HELD, null, (String) null);
        } finally {
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        }
    }
}
