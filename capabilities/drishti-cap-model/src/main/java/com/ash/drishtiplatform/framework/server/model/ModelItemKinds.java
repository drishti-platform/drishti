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
package com.ash.drishtiplatform.framework.server.model;

import com.ash.drishtiplatform.framework.server.items.ItemKinds;

/** The kinds of item the model layer owns, registered with the item store: dataset, model and table (the platform's own; reports and the like are the product's). */
public final class ModelItemKinds {

    private ModelItemKinds() {
    }

    /** Registers dataset and model (the first of the kinds' order; the table follows the product's kinds: {@link #registerTable}). */
    public static ItemKinds register(ItemKinds kinds) {
        return kinds
                .register(ItemKinds.DATASET, null, null, ItemKinds.DATA, ItemKinds.TITLED, ItemKinds.TESTED)
                .register(ItemKinds.MODEL, null, ".model.yaml", ItemKinds.TITLED, ItemKinds.TESTED, ItemKinds.LAYER);
    }

    /** Registers table: last in the order the kinds are listed in (the order of the i10b release). */
    public static ItemKinds registerTable(ItemKinds kinds) {
        return kinds.register(ItemKinds.TABLE, null, ".table.yaml", ItemKinds.DATA, ItemKinds.TESTED, ItemKinds.LAYER);
    }
}
