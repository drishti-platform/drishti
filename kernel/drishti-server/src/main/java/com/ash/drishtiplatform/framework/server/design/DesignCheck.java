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
package com.ash.drishtiplatform.framework.server.design;

import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;

/** The check of a Design's Sutra against all its samples, given by the Design API; shipping a Design asks it before it proposes. */
public interface DesignCheck {

    /** The matrix of every cell (ok, empty, error or noAccess, with counts) plus the {@code rev} it checked; the Design is marked checked on green. */
    JsonNode check(String id, Principal who) throws IOException;
}
