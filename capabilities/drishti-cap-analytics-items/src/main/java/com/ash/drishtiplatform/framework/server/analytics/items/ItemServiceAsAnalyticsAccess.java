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
import com.ash.drishtiplatform.framework.server.analytics.host.AnalyticsAccess;
import com.ash.drishtiplatform.framework.server.items.ItemService;

/** The analytics host's view of the powers (its AnalyticsAccess port), answered by the item service: the store itself names no analytics class. */
public final class ItemServiceAsAnalyticsAccess implements AnalyticsAccess {

    private final ItemService items;

    public ItemServiceAsAnalyticsAccess(ItemService items) {
        this.items = items;
    }

    @Override
    public boolean has(Principal p, String power) {
        return items.has(p, power);
    }

    @Override
    public void requirePower(Principal p, String power) {
        items.requirePower(p, power);
    }

    @Override
    public boolean mayAuthor(Principal p) {
        return items.mayAuthor(p);
    }
}
