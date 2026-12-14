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
package com.ash.drishtiplatform.framework.server.model;

import com.ash.drishtiplatform.framework.identity.items.ItemStore;
import com.ash.drishtiplatform.framework.server.items.ItemRules;
import com.ash.drishtiplatform.framework.server.model.dataset.DatasetParser;
import com.ash.drishtiplatform.framework.server.model.layer.DatasetDefParser;
import com.ash.drishtiplatform.framework.server.model.layer.LayerBodies;
import java.util.Collection;
import java.util.Optional;

/** The item store's rules of datasets, tables and models, answered by the model layer (the ItemRules port). */
public final class ModelItemRules implements ItemRules {

    @Override
    public void requireUniqueInWorkspace(Collection<ItemStore.Item> items, String workspace, String id, String kind, String body) {
        ModelNames.requireUniqueInWorkspace(items, workspace, id, kind, body);
    }

    @Override
    public boolean isTableLayer(String kind, String body) {
        return LayerBodies.tableLayer(kind, body);
    }

    @Override
    public boolean isTableDefinition(String body) {
        return DatasetDefParser.isTable(body);
    }

    @Override
    public String declaredName(String body) {
        return DatasetDefParser.declaredName(body);
    }

    @Override
    public Optional<String> datasetError(String body) {
        DatasetParser.Result r = DatasetParser.parse(body);
        return r.ok() ? Optional.empty() : Optional.of(r.firstError());
    }
}
