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
package com.ash.drishtiplatform.framework.server.governance;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Sutra governance (W19).
 *
 * @param enabled a Studio save becomes a proposal that an approver must approve before it goes live
 * @param fourEyes an author may not approve their own proposal (applies when security is on; with security off
 *     everyone is the same anonymous user)
 * @param dir where proposals and their history are kept
 */
@ConfigurationProperties("drishti.governance")
public record GovernanceProperties(Boolean enabled, Boolean fourEyes, String dir) {

    public GovernanceProperties {
        enabled = enabled == null || enabled;
        fourEyes = fourEyes == null || fourEyes;
        dir = dir == null || dir.isBlank() ? com.ash.drishtiplatform.framework.common.support.DataDir.under("governance") : dir;
    }
}
