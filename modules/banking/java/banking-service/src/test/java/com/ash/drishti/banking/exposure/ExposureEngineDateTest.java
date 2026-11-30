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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/**
 * i9a drill (test_exposure_explorer_browser, every morning before the end-of-day load): the engine path reads the date as the in-tree
 * route does ({@code ExposureService.date}): no asOf, or one after the newest date the lake holds (business today), asks the ccr engine
 * for the newest; an earlier date is asked as it is; no exposure paths at all is said in the in-tree words.
 */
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
        ExposureEnginePath path = new ExposureEnginePath(provider(mock(Engines.class)), new org.springframework.mock.env.MockEnvironment(),
                provider(es), provider(mock(ExposureViews.class)));
        assertThatThrownBy(() -> path.dateOf(LocalDate.of(2026, 11, 30))).hasMessageContaining("no exposure paths in any connector");
    }
}
