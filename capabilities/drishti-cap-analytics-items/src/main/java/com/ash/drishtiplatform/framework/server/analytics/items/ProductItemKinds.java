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
package com.ash.drishtiplatform.framework.server.analytics.items;

import com.ash.drishtiplatform.framework.server.items.ItemKinds;

/** The kinds of item the Analytics product owns, with the folders their authored files come from (module rupaka/ folder and the site's). */
public final class ProductItemKinds {

    private ProductItemKinds() {
    }

    /** Registers report, board, notebook, python and theme. */
    public static ItemKinds register(ItemKinds kinds) {
        return kinds
                .register(ItemKinds.REPORT, "reports", null, ItemKinds.TITLED, ItemKinds.TESTED)
                .register(ItemKinds.BOARD, "boards", null, ItemKinds.TITLED)
                .register(ItemKinds.NOTEBOOK, "notebooks", null, ItemKinds.TITLED)
                .register(ItemKinds.PYTHON, "python", null)
                .register(ItemKinds.THEME, "themes", null, ItemKinds.TITLED);
    }

    /** Every kind, in the order of the i10b release: dataset, model, the product's, then table (what a server has when both are on). */
    public static ItemKinds all() {
        return com.ash.drishtiplatform.framework.server.model.ModelItemKinds.registerTable(register(com.ash.drishtiplatform.framework.server.model.ModelItemKinds.register(new ItemKinds())));
    }
}
