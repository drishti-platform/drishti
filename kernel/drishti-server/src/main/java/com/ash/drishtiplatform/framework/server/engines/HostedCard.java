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
package com.ash.drishtiplatform.framework.server.engines;

import java.util.Map;
import java.util.Optional;

/** An engine of the engine host as Admin shows it, given by the engine host as a bean; without it an engine has no hosted card. */
public interface HostedCard {

    /** The card of {@code engineId}, or empty when the host does not hold it. */
    Optional<Map<String, Object>> card(String engineId);
}
