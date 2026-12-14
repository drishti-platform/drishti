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
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A retouched copy keeps every member Core built. Each record is filled through its canonical constructor with a non-default value for every component
 * ({@link FilledRecords}), so a member Core adds later is covered with no edit here, and the test goes red, naming the member, only when a copy drops it.
 */
@Tag("kernel")
class ViewCopiesTest {

    /** Every component of {@code a} and {@code b} equal, except the named ones (which the copy replaced). */
    private static void sameExcept(Record a, Record b, String... except) throws Exception {
        List<String> skip = List.of(except);
        for (RecordComponent c : a.getClass().getRecordComponents()) {
            if (!skip.contains(c.getName())) {
                assertThat(c.getAccessor().invoke(b)).as(a.getClass().getSimpleName() + "." + c.getName()).isEqualTo(c.getAccessor().invoke(a));
            }
        }
    }

    @Test
    void aRetouchedRowKeepsEveryMemberButTheCellsAndChildren() throws Exception {
        PanelData.Row row = FilledRecords.of(PanelData.Row.class);
        List<ViewModel.Cell> cells = List.of(FilledRecords.of(ViewModel.Cell.class), FilledRecords.of(ViewModel.Cell.class));
        PanelData.Row copy = ViewCopies.retouched(row, cells, List.of());
        assertThat(copy.cells()).isEqualTo(cells);
        assertThat(copy.children()).isEmpty();
        sameExcept(row, copy, "cells", "children");
    }

    @Test
    void aRetouchedCellKeepsEveryMemberButToneAndLink() throws Exception {
        ViewModel.Cell cell = FilledRecords.of(ViewModel.Cell.class);
        ViewModel.Cell copy = ViewCopies.retouched(cell, "inactive", null);
        assertThat(copy.tone()).isEqualTo("inactive");
        assertThat(copy.link()).isNull();
        sameExcept(cell, copy, "tone", "link");
    }

    @Test
    void aDeniedPanelKeepsEveryMemberButTheDenial() throws Exception {
        ViewModel.PanelView pv = FilledRecords.of(ViewModel.PanelView.class);
        ViewModel.PanelView copy = ViewCopies.withDenied(pv, "not active");
        assertThat(copy.denied()).isEqualTo("not active");
        sameExcept(pv, copy, "denied");
    }

    @Test
    void aRetouchedViewKeepsEveryMemberButTitlePanelsAndKeys() throws Exception {
        ViewModel v = FilledRecords.of(ViewModel.class);
        ViewModel.TitleView title = FilledRecords.of(ViewModel.TitleView.class);
        List<ViewModel.PanelView> panels = List.of(FilledRecords.of(ViewModel.PanelView.class));
        ViewModel copy = ViewCopies.retouched(v, title, panels, List.of());
        assertThat(copy.title()).isEqualTo(title);
        assertThat(copy.panels()).isEqualTo(panels);
        assertThat(copy.keys()).isEmpty();
        sameExcept(v, copy, "title", "panels", "keys");
    }

    @Test
    void aViewWithOtherPanelsKeepsEveryMemberButThePanels() throws Exception {
        ViewModel v = FilledRecords.of(ViewModel.class);
        ViewModel copy = ViewCopies.withPanels(v, List.of());
        assertThat(copy.panels()).isEmpty();
        sameExcept(v, copy, "panels");
    }

    @Test
    void aTableCopiedForItsRowsKeepsEveryMemberButTheRows() throws Exception {
        PanelData.Table t = FilledRecords.of(PanelData.Table.class);
        PanelData.Table copy = ViewCopies.withRows(t, List.of());
        assertThat(copy.rows()).isEmpty();
        sameExcept(t, copy, "rows");
    }

    @Test
    void aTabCopiedForItsPanelsKeepsEveryMemberButThePanels() throws Exception {
        PanelData.Tab t = FilledRecords.of(PanelData.Tab.class);
        PanelData.Tab copy = ViewCopies.withPanels(t, List.of());
        assertThat(copy.panels()).isEmpty();
        sameExcept(t, copy, "panels");
    }

    @Test
    void aFieldsBlockCopiedForItsCellsKeepsEveryMemberButTheCells() throws Exception {
        PanelData.Fields f = FilledRecords.of(PanelData.Fields.class);
        PanelData.Fields copy = ViewCopies.withFields(f, List.of());
        assertThat(copy.fields()).isEmpty();
        sameExcept(f, copy, "fields");
    }
}
