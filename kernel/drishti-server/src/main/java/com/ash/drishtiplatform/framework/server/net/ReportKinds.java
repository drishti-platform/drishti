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

import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import java.util.Set;

/**
 * The kinds a BI report reads, for the person asking (a port: the BI reports answer it). View forwarding sends a report's query to a node that holds
 * those kinds; without an answer here, a report is answered where it is asked.
 */
public interface ReportKinds {

    /** The kinds the report reads for {@code person}; empty when the report is unknown here. */
    Set<String> kinds(Principal person, String reportId);
}
