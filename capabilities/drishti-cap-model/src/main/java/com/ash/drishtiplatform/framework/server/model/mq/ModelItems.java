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
package com.ash.drishtiplatform.framework.server.model.mq;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.items.ItemStore;
import java.util.List;
import java.util.Optional;

/**
 * The BI item store as the model layer reads it (a port: the model capability does not depend on the BI service). Models, datasets and the items that read
 * them (reports, boards, notebooks) are items; their texts are the draft the caller may edit or the published version readers see.
 */
public interface ModelItems {

    /** The tag a shipped file with {@code sample: true} carries; the sample-visibility setting hides tagged items from those who may not see samples. */
    String SAMPLE_TAG = com.ash.drishtiplatform.framework.server.items.ItemFolder.SAMPLE_TAG;

    /** True for an item shipped as a file (its id starts {@code file:}). */
    static boolean isShipped(String id) {
        return com.ash.drishtiplatform.framework.server.items.ItemFolder.isShipped(id);
    }

    /** Every published dataset and table, whoever may read it (no caller): what a data-load signal concerns. */
    List<ItemStore.Item> allDatasets();

    /** True when the workspace is a person's own (not a shared one). */
    boolean personalWorkspace(String workspaceId);

    /** The item the caller may read; {@code DrishtiException} when there is none or it is not theirs to read. */
    ItemStore.Item readableItem(Principal p, String id);

    /** The text the caller works on: their draft, or the published text when they have none. */
    String bodyFor(Principal p, ItemStore.Item i);

    /** The published text of an item; null when it is not published. */
    String publishedBody(ItemStore.Item i);

    /** The text of every published version of an item. */
    List<String> publishedBodies(ItemStore.Item i);

    /** The dataset items the caller may read. */
    List<ItemStore.Item> datasetItems(Principal p);

    /** The caller's own draft datasets. */
    List<ItemStore.Item> draftDatasets(Principal p);

    /** The dataset item a report's {@code dataset:} reference names. */
    Optional<ItemStore.Item> datasetNamed(String ref);

    /** The published items of a kind. */
    List<ItemStore.Item> publishedOfKind(String kind);

    /** The caller's own draft items of a kind. */
    List<ItemStore.Item> draftsOfKind(Principal p, String kind);

    /** Every item, stored and shipped. */
    List<ItemStore.Item> allItems();
}
