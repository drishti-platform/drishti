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
package com.ash.drishtiplatform.framework.server.net;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import java.util.Map;

/**
 * A peer's share of a scattered search, answered on this node for the person the peer names (a port: the search controller answers it). The share is
 * exactly what {@code GET /api/v1/search} answers here, asking no other node, with the ids of every match.
 */
public interface PeerSearch {

    /** This node's share of the search {@code query} at {@code asOf}, as {@code person} may see it. */
    Map<String, Object> share(String query, AsOf asOf, Principal person);
}
