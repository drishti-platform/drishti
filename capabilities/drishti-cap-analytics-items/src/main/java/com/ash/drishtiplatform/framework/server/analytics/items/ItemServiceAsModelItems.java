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
package com.ash.drishtiplatform.framework.server.analytics.items;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.items.ItemStore;
import com.ash.drishtiplatform.framework.server.items.ItemService;
import com.ash.drishtiplatform.framework.server.model.mq.ModelItems;
import java.util.List;
import java.util.Optional;

/** The model layer's view of the item store (its ModelItems port), answered by the item service: the store itself names no model class. */
public final class ItemServiceAsModelItems implements ModelItems {

    private final ItemService items;

    public ItemServiceAsModelItems(ItemService items) {
        this.items = items;
    }

    @Override
    public List<ItemStore.Item> allDatasets() {
        return items.allDatasets();
    }

    @Override
    public boolean personalWorkspace(String workspaceId) {
        return items.personalWorkspace(workspaceId);
    }

    @Override
    public ItemStore.Item readableItem(Principal p, String id) {
        return items.readableItem(p, id);
    }

    @Override
    public String bodyFor(Principal p, ItemStore.Item i) {
        return items.bodyFor(p, i);
    }

    @Override
    public String publishedBody(ItemStore.Item i) {
        return items.publishedBody(i);
    }

    @Override
    public List<String> publishedBodies(ItemStore.Item i) {
        return items.publishedBodies(i);
    }

    @Override
    public List<ItemStore.Item> datasetItems(Principal p) {
        return items.datasetItems(p);
    }

    @Override
    public List<ItemStore.Item> draftDatasets(Principal p) {
        return items.draftDatasets(p);
    }

    @Override
    public Optional<ItemStore.Item> datasetNamed(String ref) {
        return items.datasetNamed(ref);
    }

    @Override
    public List<ItemStore.Item> publishedOfKind(String kind) {
        return items.publishedOfKind(kind);
    }

    @Override
    public List<ItemStore.Item> draftsOfKind(Principal p, String kind) {
        return items.draftsOfKind(p, kind);
    }

    @Override
    public List<ItemStore.Item> allItems() {
        return items.allItems();
    }
}
