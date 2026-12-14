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
package com.ash.drishtiplatform.framework.server.items;
package com.ash.drishtiplatform.framework.server.items;

import com.ash.drishtiplatform.framework.identity.items.ItemStore;
import java.util.Collection;
import java.util.Optional;

/**
 * The rules of the kinds the model layer owns (datasets, tables, models), as the item store asks for them: a port, so the store names no model class.
 * The model capability implements it; with none, every answer is "nothing to check".
 */
public interface ItemRules {

    /** No model layer: nothing is checked. */
    ItemRules NONE = new ItemRules() { };

    /** Refuses an item whose name another item of the workspace already holds (a model is referred to by its name). */
    default void requireUniqueInWorkspace(Collection<ItemStore.Item> items, String workspace, String id, String kind, String body) {
    }

    /** True when the body of an item of this kind is a definition of the table layer. */
    default boolean isTableLayer(String kind, String body) {
        return false;
    }

    /** True when a dataset body is a definition of the table layer (a table written as a dataset). */
    default boolean isTableDefinition(String body) {
        return false;
    }

    /** The name a dataset body declares; null when it declares none. */
    default String declaredName(String body) {
        return null;
    }

    /** The first error of a dataset body that cannot be published; empty when it is fine. */
    default Optional<String> datasetError(String body) {
        return Optional.empty();
    }
}
