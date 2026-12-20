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

import java.time.LocalDate;
import java.util.Collection;
import java.util.Optional;

/**
 * A hot builder that can say which business dates its data holds: the hot memory keeps the newest of them warm (the window) and lets the older ones
 * go. A builder without this keeps its own dates: the window neither warms nor drops them.
 */
public interface HotHeld {

    /** The dates that can be hot, none when its data is read cold by design; empty when that cannot be told now: the window then stays as it is. */
    Optional<? extends Collection<LocalDate>> heldDates();
}
