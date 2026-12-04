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
package com.ash.drishti.engine.rachana;

import com.ash.rachana.view.ViewModel;
import java.util.List;

/**
 * The one way the host copies a built view when it retouches part of it (a link the reader may not follow, the node that answered, an edit note, a
 * column filter): every other member of the view travels as Core built it. A copy that named the old thirteen members dropped what Core added since
 * (datasets, state, mask reasons, the point read, page arguments, the page, overlays, a whole-page state), which then never reached the reader.
 */
public final class ViewCopies {

    private ViewCopies() {}

    /** {@code v} with its title, panels and keys replaced and everything else as built. */
    public static ViewModel retouched(ViewModel v, ViewModel.TitleView title, List<ViewModel.PanelView> panels, List<ViewModel.KeyView> keys) {
        return new ViewModel(v.ref(), v.mnemonic(), title, v.strip(), panels, keys, v.provenance(), v.timings(), v.controls(), v.selects(), v.layout(),
                v.contract(), v.phone(), v.datasets(), v.state(), v.maskReasons(), v.asOf(), v.historical(), v.args(), v.page(), v.overlays(), v.pageState());
    }

    /** {@code v} with its panels replaced. */
    public static ViewModel withPanels(ViewModel v, List<ViewModel.PanelView> panels) {
        return retouched(v, v.title(), panels, v.keys());
    }
}
