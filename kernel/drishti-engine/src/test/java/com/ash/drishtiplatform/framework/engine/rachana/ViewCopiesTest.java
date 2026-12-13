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
package com.ash.drishtiplatform.framework.engine.rachana;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.rachana.view.PanelData;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A retouched copy keeps every member Core built: a row's actions, its state writes and effect list, a cell's second line, event key and mask, a
 * panel's actions, notices and icon, a view's whole-page state. The record sizes are pinned: a member Core adds fails here until the copy names it.
 */
@Tag("kernel")
class ViewCopiesTest {

    private static final Map<String, Object> SET = Map.of("selected", "x");
    private static final Map<String, Object> ON = Map.of("row-click", List.of(Map.of("kind", "go")));
    private static final List<Map<String, Object>> ACTIONS = List.of(Map.of("id", "open", "label", "Open"));

    /** Every component of {@code a} and {@code b} equal, except the named ones. */
    private static void sameExcept(Record a, Record b, String... except) throws Exception {
        List<String> skip = List.of(except);
        for (RecordComponent c : a.getClass().getRecordComponents()) {
            if (!skip.contains(c.getName())) {
                assertThat(c.getAccessor().invoke(b)).as(a.getClass().getSimpleName() + "." + c.getName()).isEqualTo(c.getAccessor().invoke(a));
            }
        }
    }

    @Test
    void theRecordsAreAsTheCopiesKnowThem() {
        assertThat(PanelData.Row.class.getRecordComponents()).hasSize(11);
        assertThat(PanelData.Table.class.getRecordComponents()).hasSize(13);
        assertThat(ViewModel.Cell.class.getRecordComponents()).hasSize(15);
        assertThat(ViewModel.PanelView.class.getRecordComponents()).hasSize(25);
        assertThat(ViewModel.class.getRecordComponents()).hasSize(23);
    }

    @Test
    void aRetouchedRowKeepsItsActionsItsStateWritesAndItsEffects() throws Exception {
        ViewModel.Cell cell = ViewModel.Cell.of("A", "1").withSub("second line").withMark("ev1", SET, ON);
        PanelData.Row total = new PanelData.Row(List.of(cell), false, null);
        PanelData.Row row = new PanelData.Row(List.of(cell), true, "$.a[0]", List.of(), "pick", "crumb", total, "ev0", SET, ON, ACTIONS);
        PanelData.Row copy = ViewCopies.retouched(row, List.of(cell, cell), List.of());
        assertThat(copy.actions()).isEqualTo(ACTIONS);
        assertThat(copy.set()).isEqualTo(SET);
        assertThat(copy.on()).isEqualTo(ON);
        assertThat(copy.cells()).hasSize(2);
        sameExcept(row, copy, "cells");
    }

    @Test
    void aRetouchedCellKeepsItsSubItsMarkAndItsMask() throws Exception {
        ViewModel.Cell cell = new ViewModel.Cell("L", "T", "good", null, true, "$.p", "ev", SET, ON, new ViewModel.Masked("why"), "sub", null, 0.5, 0.25, "up");
        ViewModel.Cell copy = ViewCopies.retouched(cell, "inactive", null);
        assertThat(copy.tone()).isEqualTo("inactive");
        assertThat(copy.sub()).isEqualTo("sub");
        sameExcept(cell, copy, "tone");
    }

    @Test
    void aDeniedPanelKeepsItsActionsAndTheRestOfItsHeader() throws Exception {
        ViewModel.PanelView pv = new ViewModel.PanelView("p", "table", "T", null, null, null, false, null, null, null, false, 2, 3, null, null, null, null,
                null, null, ACTIONS, null, "load", "select", "icon", Map.of("role", "navigation", "label", "Pages"));
        ViewModel.PanelView copy = ViewCopies.withDenied(pv, "not active");
        assertThat(copy.denied()).isEqualTo("not active");
        assertThat(copy.landmark()).isEqualTo(pv.landmark());
        sameExcept(pv, copy, "denied");
    }

    @Test
    void aRetouchedViewKeepsItsPageState() throws Exception {
        ViewModel v = new ViewModel(new ViewModel.Ref("k", "i"), null, new ViewModel.TitleView(null, "i", null), new ArrayList<>(), List.of(), List.of(), null,
                null, null, null, null, "1.5", null, null, null, null, null, false, null, null, null, new PanelData.Alert("alert", "warn", null, "t", null, null, null, null),
                List.of(Map.of("label", "Search")));
        ViewModel copy = ViewCopies.withPanels(v, List.of());
        assertThat(copy.pageState()).isNotNull();
        assertThat(copy.submit()).isEqualTo(List.of(Map.of("label", "Search")));
        sameExcept(v, copy, "panels");
    }

    @Test
    void aTableCopiedForItsRowsKeepsItsCaptionAndItsDeclaredRowActions() throws Exception {
        PanelData.Table t = new PanelData.Table(List.of("A"), List.of(false), List.of(), null, null, true, null, null, null, null, null, "Users", true);
        PanelData.Table copy = ViewCopies.withRows(t, List.of());
        assertThat(copy.caption()).isEqualTo("Users");
        assertThat(copy.rowActions()).isTrue();
        sameExcept(t, copy, "rows");
    }
}
