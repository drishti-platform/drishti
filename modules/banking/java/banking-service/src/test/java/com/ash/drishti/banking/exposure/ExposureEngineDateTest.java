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
package com.ash.drishti.banking.exposure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ash.drishti.kernel.api.security.Principal;
import com.ash.drishti.kernel.api.services.EngineAnswer;
import com.ash.drishti.kernel.api.services.Engines;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/**
 * i9a drill (test_exposure_explorer_browser, every morning before the end-of-day load): the engine path reads the date as the in-tree
 * route does ({@code ExposureService.date}): no asOf, or one after the newest date the lake holds (business today), asks the ccr engine
 * for the newest; an earlier date is asked as it is; no exposure paths at all is said in the in-tree words.
 */
@Tag("module")
@Tag("module-banking")
class ExposureEngineDateTest {

    private static final LocalDate NEWEST = LocalDate.of(2026, 11, 6);

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> provider(T t) {
        ObjectProvider<T> p = mock(ObjectProvider.class);
        when(p.getIfAvailable()).thenReturn(t);
        when(p.getObject()).thenReturn(t);
        return p;
    }

    @Test
    void noDateAndADateAfterTheNewestAskTheNewest() {
        ExposureService es = mock(ExposureService.class);
        ExposureLoader loader = mock(ExposureLoader.class);
        when(es.loader()).thenReturn(loader);
        when(loader.latest()).thenReturn(NEWEST);
        Engines engines = mock(Engines.class);
        when(engines.running("ccr")).thenReturn(true);
        EngineAnswer empty = mock(EngineAnswer.class);                 // no table: the route's own "no counterparty exposure on <date>"
        when(engines.ask(org.mockito.ArgumentMatchers.<Principal>any(), eq("ccr"), any(), any(), any(), any())).thenReturn(empty);
        ExposureEnginePath path = new ExposureEnginePath(provider(engines), new org.springframework.mock.env.MockEnvironment(), provider(es),
                provider(mock(ExposureViews.class)));

        assertThat(path.dateOf(null)).isEqualTo(NEWEST);
        assertThat(path.dateOf(LocalDate.of(2026, 11, 30))).isEqualTo(NEWEST);
        assertThat(path.dateOf(LocalDate.of(2026, 11, 4))).as("an earlier date is the one asked").isEqualTo(LocalDate.of(2026, 11, 4));

        for (LocalDate asked : new LocalDate[] {null, LocalDate.of(2026, 11, 30)}) {
            assertThatThrownBy(() -> path.counterparties(null, asked, new ExposureEnginePath.Measures(null, null)))
                    .hasMessageContaining("on " + NEWEST);
        }
        verify(engines, org.mockito.Mockito.times(2)).ask(org.mockito.ArgumentMatchers.<Principal>any(), eq("ccr"), eq(List.of("counterparty-summary")),
                any(), eq(Map.of("date", NEWEST.toString())), any());
    }

    @Test
    void noExposurePathsAtAllIsSaidInTheInTreeWords() {
        ExposureService es = mock(ExposureService.class);
        ExposureLoader loader = mock(ExposureLoader.class);
        when(es.loader()).thenReturn(loader);
        when(es.props()).thenReturn(mock(ExposureProperties.class, org.mockito.Mockito.RETURNS_DEEP_STUBS));
        Engines engines = mock(Engines.class);
        when(engines.running("ccr")).thenReturn(true);
        ExposureEnginePath path = new ExposureEnginePath(provider(engines), new org.springframework.mock.env.MockEnvironment(),
                provider(es), provider(mock(ExposureViews.class)));
        assertThatThrownBy(() -> path.dateOf(LocalDate.of(2026, 11, 30))).hasMessageContaining("no exposure paths in any connector");
    }

    /** RiskOffTest (the SimmRouteShapeTest rule): without the engine its absence is named first, before the lake's dates are looked at. */
    @Test
    void theEnginesAbsenceIsNamedBeforeTheDate() {
        ExposureService es = mock(ExposureService.class);
        ExposureLoader loader = mock(ExposureLoader.class);
        when(es.loader()).thenReturn(loader);                          // no exposure paths either: the engine is still named first
        when(es.props()).thenReturn(mock(ExposureProperties.class, org.mockito.Mockito.RETURNS_DEEP_STUBS));
        for (Engines engines : new Engines[] {mock(Engines.class), null}) {
            ExposureEnginePath path = new ExposureEnginePath(provider(engines), new org.springframework.mock.env.MockEnvironment(),
                    provider(es), provider(mock(ExposureViews.class)));
            assertThatThrownBy(() -> path.scope(null, "CPTY:C1", null, new ExposureEnginePath.Measures(null, null)))
                    .isInstanceOfSatisfying(com.ash.drishti.api.error.DrishtiException.class,
                            x -> assertThat(x.errorCode()).isEqualTo(com.ash.drishti.api.error.ErrorCode.ENGINE_BLOCKED))
                    .hasMessageContaining("the engine ccr is not running here");
            assertThatThrownBy(() -> path.counterparties(null, null, new ExposureEnginePath.Measures(null, null)))
                    .hasMessageContaining("the engine ccr is not running here");
        }
        org.mockito.Mockito.verifyNoInteractions(loader);
    }

    /** i9c item 11 b: a wholly unknown scope name is a 404 in words even when the engine refuses the resolution ask itself, never a 503. */
    @Test
    void aWhollyUnknownScopeIsA404EvenWhenTheEngineRefusesTheResolutionAsk() {
        ExposureService es = mock(ExposureService.class);
        ExposureLoader loader = mock(ExposureLoader.class);
        when(es.loader()).thenReturn(loader);
        when(loader.latest()).thenReturn(NEWEST);
        ExposureProperties props = mock(ExposureProperties.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
        when(props.limitConfidence()).thenReturn(0.95);
        when(props.collateralModel()).thenReturn("none");
        when(es.props()).thenReturn(props);
        Engines engines = mock(Engines.class);
        when(engines.running("ccr")).thenReturn(true);
        when(engines.ask(org.mockito.ArgumentMatchers.<Principal>any(), eq("ccr"), any(), any(), any(), any()))
                .thenThrow(new com.ash.drishti.kernel.api.services.Kernel.Refused(503, "RSK-3101", "the scope names nothing the date holds"));
        ExposureEnginePath path = new ExposureEnginePath(provider(engines), new org.springframework.mock.env.MockEnvironment(), provider(es),
                provider(mock(ExposureViews.class)));
        assertThatThrownBy(() -> path.figures(null, "CPTY:ZZ-NOWHERE", null))
                .isInstanceOfSatisfying(com.ash.drishti.api.error.DrishtiException.class,
                        x -> assertThat(x.errorCode()).isEqualTo(com.ash.drishti.api.error.ErrorCode.ENTITY_NOT_FOUND))
                .hasMessageContaining("ZZ-NOWHERE").hasMessageContaining(NEWEST.toString());
    }
}
