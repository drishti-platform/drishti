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

import com.ash.drishtiplatform.rachana.view.PanelData;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import java.util.List;

/**
 * The one way the host copies a built view when it retouches part of it (a link the reader may not follow, the node that answered, an edit note, a
 * column filter): every other member of the view travels as Core built it. A copy that named the old thirteen members dropped what Core added since
 * (datasets, state, mask reasons, the point read, page arguments, the page, overlays, a whole-page state, the submit buttons), which then never reached the reader.
 */
public final class ViewCopies {

    private ViewCopies() {}

    /** {@code v} with its title, panels and keys replaced and everything else as built. */
    public static ViewModel retouched(ViewModel v, ViewModel.TitleView title, List<ViewModel.PanelView> panels, List<ViewModel.KeyView> keys) {
        return new ViewModel(v.ref(), v.mnemonic(), title, v.strip(), panels, keys, v.provenance(), v.timings(), v.controls(), v.selects(), v.layout(),
                v.contract(), v.phone(), v.datasets(), v.state(), v.maskReasons(), v.asOf(), v.historical(), v.args(), v.page(), v.overlays(), v.pageState(), v.submit(),
                v.app(), v.on(), v.elements());
    }

    /** {@code v} with its panels replaced. */
    public static ViewModel withPanels(ViewModel v, List<ViewModel.PanelView> panels) {
        return retouched(v, v.title(), panels, v.keys());
    }

    /**
     * {@code r} with its cells and children replaced and everything else as Core built it (path, pick, crumb, kids total, event key, state writes,
     * the effect list of a click, the row actions and the row's key). A copy that named the members one by one dropped what Core added since.
     */
    public static PanelData.Row retouched(PanelData.Row r, List<ViewModel.Cell> cells, List<PanelData.Row> children) {
        return new PanelData.Row(cells, r.highlight(), r.path(), children, r.pick(), r.crumb(), r.kidsTotal(), r.ev(), r.set(), r.on(), r.actions(), r.key());
    }

    /** {@code c} with its tone and link replaced and everything else as built (label, text, emphasis, path, event key, set, on, mask, sub, route, bar, colour level, icon). */
    public static ViewModel.Cell retouched(ViewModel.Cell c, String tone, ViewModel.LinkView link) {
        return new ViewModel.Cell(c.label(), c.text(), tone, link, c.emphasis(), c.path(), c.ev(), c.set(), c.on(), c.masked(), c.sub(), c.route(), c.bar(), c.level(), c.icon());
    }

    /**
     * {@code pv} with its denial replaced and everything else as built (actions, notices, load, select, icon, landmark, interact, page clock, entry,
     * source line, scenario, and the move, drag and drop switches and effects included).
     */
    public static ViewModel.PanelView withDenied(ViewModel.PanelView pv, String denied) {
        return new ViewModel.PanelView(pv.id(), pv.kind(), pv.title(), pv.code(), pv.key(), pv.area(), pv.inferred(), pv.explanation(), pv.data(),
                pv.error(), pv.empty(), pv.span(), pv.height(), denied, pv.wire(), pv.refresh(), pv.form(), pv.provenance(), pv.compute(), pv.actions(),
                pv.notices(), pv.load(), pv.select(), pv.icon(), pv.landmark(), pv.interact(), pv.asOf(), pv.entry(), pv.srcLine(), pv.scenario(),
                pv.reorder(), pv.reparent(), pv.drag(), pv.drop(), pv.on());
    }

    /** {@code t} with other rows and everything else as built: the one place a table is copied for its rows. */
    public static PanelData.Table withRows(PanelData.Table t, List<PanelData.Row> rows) {
        return new PanelData.Table(t.columns(), t.numeric(), rows, t.total(), t.more(), t.search(), t.pivot(), t.expand(), t.levels(), t.root(),
                t.emptyLabel(), t.caption(), t.rowActions());
    }

    /** {@code t} without its way to the pivot and everything else as built. */
    public static PanelData.Table withoutPivot(PanelData.Table t) {
        return new PanelData.Table(t.columns(), t.numeric(), t.rows(), t.total(), t.more(), t.search(), null, t.expand(), t.levels(), t.root(),
                t.emptyLabel(), t.caption(), t.rowActions());
    }

    /** {@code t} with its panels replaced and everything else as built (title, fields, icon). */
    public static PanelData.Tab withPanels(PanelData.Tab t, List<ViewModel.PanelView> panels) {
        return new PanelData.Tab(t.title(), t.fields(), panels, t.icon());
    }

    /** {@code f} with its cells replaced and everything else as built (event key, state writes, effect list). */
    public static PanelData.Fields withFields(PanelData.Fields f, List<ViewModel.Cell> cells) {
        return new PanelData.Fields(cells, f.ev(), f.set(), f.on());
    }
}
