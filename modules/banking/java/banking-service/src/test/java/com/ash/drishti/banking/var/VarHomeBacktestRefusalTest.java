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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishti.api.error.DrishtiException;
import com.ash.drishti.api.error.ErrorCode;
import com.ash.drishti.kernel.api.home.HomeTable;
import com.ash.drishti.kernel.api.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The Home backtest carries the engine's refusal (DRS-1022) to the caller; "nothing for the day" stays an empty table. */
@Tag("module")
@Tag("module-banking")
class VarHomeBacktestRefusalTest {

    private final VarService svc = mock(VarService.class);
    private final VarEnginePath engine = mock(VarEnginePath.class);
    private final VarHomeBacktest backtest = new VarHomeBacktest(svc, mock(VarViews.class), engine);
    private final HomeTable.Context ctx = new HomeTable.Context(new Principal("rita", List.of("risk"), null), null, LocalDate.of(2026, 9, 30), LocalDate.of(2026, 9, 29));

    private void engineAnswers(Object outcome) {
        when(engine.consumers()).thenReturn(true);
        when(engine.running()).thenReturn(true);
        when(svc.props()).thenReturn(mock(VarProperties.class));
        if (outcome instanceof RuntimeException e) {
            when(engine.history(any(), any(), any(), any(), any())).thenThrow(e);
        }
    }

    @Test
    void anEngineRefusalReachesTheCallerCoded() {
        engineAnswers(new DrishtiException(ErrorCode.ENGINE_BLOCKED, "market-risk is not started"));
        assertThatThrownBy(() -> backtest.rows(ctx)).isInstanceOf(DrishtiException.class)
                .satisfies(e -> assertThat(((DrishtiException) e).errorCode()).isEqualTo(ErrorCode.ENGINE_BLOCKED));
        assertThatThrownBy(() -> new VarHomeBacktest.Summary(backtest).rows(ctx)).isInstanceOf(DrishtiException.class);
    }

    @Test
    void anUncodedFailureIsCarriedAsNotAvailableWithItsReason() {
        engineAnswers(new IllegalStateException("socket closed"));
        assertThatThrownBy(() -> backtest.rows(ctx)).isInstanceOf(DrishtiException.class)
                .hasMessageContaining("DRS-1022").hasMessageContaining("home backtest not available: socket closed");
    }

    @Test
    void noHistoryForTheDayOrNoRightToSeeItIsAnEmptyTable() {
        engineAnswers(new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no such date"));
        assertThat(backtest.rows(ctx)).isEmpty();
        engineAnswers(new DrishtiException(ErrorCode.FORBIDDEN, "not yours"));
        assertThat(backtest.rows(ctx)).isEmpty();
        assertThat(new VarHomeBacktest.Summary(backtest).rows(ctx)).isEmpty();
    }

    @Test
    void anEngineThatIsNotRunningIsAnEmptyTable() {
        when(engine.consumers()).thenReturn(true);
        when(engine.running()).thenReturn(false);
        assertThat(backtest.rows(ctx)).isEqualTo(List.<Map<String, Object>>of());
    }
}
