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
package com.ash.drishtiplatform.framework.server;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.rachana.view.PanelData;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * A view passes the reader's entitlements (links the reader may not follow taken away) with everything else of its rows and cells as built: the
 * row's actions, its state writes and effect list, a cell's second line, event key and mask. A copy that named the members one by one dropped them,
 * and no row action or row click reached any view.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.packs.enabled=trading,counterparty-risk", "drishti.security.enabled=false"})
class RowDataSurvivesEntitlementsTest {

    @Autowired Entitlements entitlements;

    @Test
    void rowActionsSetOnAndSubReachTheReader() {
        Map<String, Object> set = Map.of("selected", "T-1");
        Map<String, Object> on = Map.of("row-click", List.of(Map.of("kind", "go")));
        List<Map<String, Object>> actions = List.of(Map.of("id", "open", "label", "Open"));
        ViewModel.Cell cell = ViewModel.Cell.of("Trade", "T-1").withSub("second line").withMark("ev1", set, on);
        PanelData.Row child = new PanelData.Row(List.of(cell), false, "$.t[0].c", null, null, null, null, "ev2", set, on, actions);
        PanelData.Row row = new PanelData.Row(List.of(cell), true, "$.t[0]", List.of(child), "pick", "crumb", null, "ev0", set, on, actions);
        PanelData.Table table = new PanelData.Table(List.of("Trade"), List.of(false), List.of(row), null, null, true, null, null, null, null, null, "Trades of the book", true);
        ViewModel.PanelView pv = new ViewModel.PanelView("t", "table", "Trades", null, null, null, false, null, table, null, false, null, null, null, null,
                null, null, null, null, actions, null, null, null, null, Map.of("role", "region", "label", "Trades"));
        ViewModel v = new ViewModel(new ViewModel.Ref("trade", "T-1"), null, new ViewModel.TitleView(null, "T-1", null), List.of(), List.of(pv), List.of(),
                null, null, null, null, null, "1.5", null, null, null, null, null, false, null, null, null, null, List.of(Map.of("label", "Filter")));

        ViewModel out = entitlements.restrict(new Principal("someone", List.of("*"), null), v);

        PanelData.Table t = (PanelData.Table) out.panels().get(0).data();
        PanelData.Row r = t.rows().get(0);
        assertThat(r.actions()).isEqualTo(actions);
        assertThat(r.set()).isEqualTo(set);
        assertThat(r.on()).isEqualTo(on);
        assertThat(r.ev()).isEqualTo("ev0");
        assertThat(r.cells().get(0).sub()).isEqualTo("second line");
        assertThat(r.cells().get(0).ev()).isEqualTo("ev1");
        assertThat(r.children().get(0).actions()).isEqualTo(actions);
        assertThat(out.panels().get(0).actions()).isEqualTo(actions);
        assertThat(out.panels().get(0).landmark()).isEqualTo(Map.of("role", "region", "label", "Trades"));   // a landmark, a caption, the declared row actions and the submit buttons survive too
        assertThat(t.caption()).isEqualTo("Trades of the book");
        assertThat(t.rowActions()).isTrue();
        assertThat(out.submit()).isEqualTo(List.of(Map.of("label", "Filter")));
    }
}
