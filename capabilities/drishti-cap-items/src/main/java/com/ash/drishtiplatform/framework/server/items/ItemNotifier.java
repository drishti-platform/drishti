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
import java.util.Set;

/** What the item store needs of the notice board: who to ask for a review, and to tell people of a review, a decision or a revoked certification (a port; analytics-host implements it). */
public interface ItemNotifier {

    String REVIEW = "bi-review";
    String DECISION = "bi-decision";
    String CERTIFICATION = "bi-certification";

    /** The people who may review the item, the author left out. */
    Set<String> reviewers(ItemStore.Item i, String author);

    /** Tells the people (an inbox notice of a type, about an item); the number told. */
    int tell(Collection<String> to, String type, String itemId, String summary, String actor);
}
