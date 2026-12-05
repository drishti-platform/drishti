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
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ash.drishti.kernel.api.security.Principal;
import java.time.LocalDate;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A report run's backtest is the series of stored official VaR and desk P&amp;L per date: on the consumers' engine path a period end
 * before the newest official date (a closed period's run of record) is read from the stored records exactly as the in-tree run reads
 * them, so the engine never opens a past date's session for a report (the 2026-10-30 backtest that built a past date in the i9a
 * mini-drill); the newest official date stays the engine's backtest (the backtesting route's own path, the date the engine keeps prepared).
 */
@Tag("module")
@Tag("module-banking")
class VarReportBacktestTest {

    static final LocalDate OCT30 = LocalDate.parse("2026-10-30");
    static final LocalDate NOV06 = LocalDate.parse("2026-11-06");

    private static VarReports reports(VarBacktesting bt, VarEnginePath engine) {
        VarOfficialStore store = mock(VarOfficialStore.class);
        when(store.dates()).thenReturn(new TreeSet<>(java.util.List.of(OCT30, NOV06)));
        return new VarReports(store, null, bt, null, engine, 12);
    }

    @Test
    void aClosedPeriodsBacktestIsTheStoredRecordsOnBothPathsAndNeverAsksTheEngine() {
        Map<String, Object> stored = Map.of("node", "MGMT~BANK", "days", 250, "zone", "green");
        VarBacktesting bt = mock(VarBacktesting.class);
        when(bt.answer("MGMT~BANK", LocalDate.parse("2026-10-31"), false)).thenReturn(stored);
        VarEnginePath engine = mock(VarEnginePath.class);
        when(engine.consumers()).thenReturn(true);
        Principal who = mock(Principal.class);
        Map<String, Object> onEngine = reports(bt, engine).backtest(who, "MGMT~BANK", LocalDate.parse("2026-10-31"));
        VarEnginePath inTreeSwitch = mock(VarEnginePath.class);
        when(inTreeSwitch.consumers()).thenReturn(false);
        Map<String, Object> inTree = reports(bt, inTreeSwitch).backtest(who, "MGMT~BANK", LocalDate.parse("2026-10-31"));
        assertThat(onEngine).as("the engine path's run of record is the in-tree run's figures").isEqualTo(inTree).isSameAs(stored);
        verify(bt, never()).answer(anyString(), any(), anyBoolean(), any());
        verify(engine, never()).backtesting(any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void theNewestOfficialDateStaysTheEnginesBacktest() {
        VarBacktesting bt = mock(VarBacktesting.class);
        when(bt.answer(eq("MGMT~BANK"), eq(NOV06), eq(false), any())).thenReturn(Map.of("node", "MGMT~BANK"));
        VarEnginePath engine = mock(VarEnginePath.class);
        when(engine.consumers()).thenReturn(true);
        reports(bt, engine).backtest(mock(Principal.class), "MGMT~BANK", LocalDate.parse("2026-11-08"));
        verify(bt).answer(eq("MGMT~BANK"), eq(LocalDate.parse("2026-11-08")), eq(false), any());
        verify(bt, never()).answer("MGMT~BANK", LocalDate.parse("2026-11-08"), false);
    }
}
