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
import java.util.Map;

/**
 * Lineage and impact of the model layer's items (a model, a {@code rachana: 2} dataset, a report on a model), as a port: the governance acts of BI
 * call it, the model layer's runtime half implements it. Each answers null for an item it does not answer.
 */
public interface Layered {

    /** The lineage of the item; null when it is not a layer item. */
    Map<String, Object> lineage(Principal p, ItemStore.Item i);

    /** What breaks if the names in {@code remove} go (or, when null, if the draft is published); null when it is not a layer item. */
    Map<String, Object> impact(Principal p, ItemStore.Item i, List<String> remove);
}
