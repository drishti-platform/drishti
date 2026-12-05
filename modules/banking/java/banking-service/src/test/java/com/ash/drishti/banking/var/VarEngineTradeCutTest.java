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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * By trade on the engine path over more trades than {@code max-parts} (the drill's {@code NODE:MGMT~BANK&by=trade}): no refusal; the host
 * keeps the largest trades' labels and maps the engine's {@code TRADE} rows of {@code scope-contributions} (part-by trade, top) onto them,
 * a trade the engine ranked in that the host did not keep (a tie at the cut) labelled when it comes, never lost, never every trade.
 */
@Tag("module")
@Tag("module-banking")
class VarEngineTradeCutTest {

    private static VarViews.Part trade(int engineRow) {
        return new VarViews.Part("T" + engineRow, "TRD:T" + engineRow, "T" + engineRow, "trade", null, engineRow, Map.of());
    }

    @Test
    void theEnginesRowsMapOntoTheKeptTradesAndATieIsLabelledWhenItComes() {
        List<VarViews.Part> parts = new ArrayList<>(List.of(trade(7), trade(3), trade(11)));
        List<List<Integer>> rows = new ArrayList<>(List.of(List.of(7), List.of(3), List.of(11)));
        List<Integer> labelled = new ArrayList<>();
        VarEngineParts.TradeCut cut = new VarEngineParts.TradeCut(parts, rows, e -> {
            labelled.add(e);
            return trade(e);
        });
        assertThat(cut.at(3)).isEqualTo(1);
        assertThat(cut.at(11)).isEqualTo(2);
        assertThat(cut.at(7)).isEqualTo(0);
        assertThat(labelled).as("the kept trades are the host's labels, none asked again").isEmpty();
        int tie = cut.at(5);                                             // ranked in by the engine, not kept by the host
        assertThat(tie).isEqualTo(3);
        assertThat(parts.get(tie).key()).isEqualTo("T5");
        assertThat(rows.get(tie)).containsExactly(5);
        assertThat(cut.at(5)).as("labelled once").isEqualTo(3);
        assertThat(labelled).containsExactly(5);
        assertThat(parts).hasSize(4);
    }
}
