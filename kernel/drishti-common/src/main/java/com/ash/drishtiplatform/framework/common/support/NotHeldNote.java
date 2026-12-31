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
package com.ash.drishtiplatform.framework.common.support;

import java.util.Optional;

/**
 * A connector that can say why an entity is not held (docs/guides/WORLD_DATA_GUIDE.md, "Live lookup"): when no source holds an entity,
 * the router's DRS-1001 words carry one line from each connector of the kind that implements this, such as "Live lookup is off on this
 * site" or "the quote service knows no XYZ". Cheap, no remote call, never throws; empty when it has nothing to add.
 */
public interface NotHeldNote {

    /** The line for {@code id} of {@code kind}, as the person asking reads it; empty when there is nothing to say. */
    Optional<String> whyNotHeld(String kind, String id);
}
