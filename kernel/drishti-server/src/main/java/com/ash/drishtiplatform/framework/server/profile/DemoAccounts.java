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
package com.ash.drishtiplatform.framework.server.profile;

import java.util.List;

/**
 * The demo accounts of the demo profile (docs/guides/ADMIN_GUIDE.md, "Demo users"): name, password (published, so the default-password
 * warning stays until it is changed), role and the packs the role and the user are given: the stock modules' packs only (an application
 * seeds its own users and roles). Never in production.
 */
public final class DemoAccounts {

    /** One account and its role: the role opens every kind of its packs; the user is given the same packs. */
    public record Account(String user, String display, String password, String role, String roleDescription, List<String> packs, List<String> bi) {
    }

    public static final List<Account> ALL = List.of(
            new Account("drishti-dev-analyst", "Demo Analyst", "drishti-dev-analyst123", "data-analyst", "Reference data, market data and news",
                    List.of("core", "gleif", "market_data", "news-and-markets"), List.of("bi")),
            new Account("drishti-dev-market", "Demo Market", "drishti-dev-market123", "market-data-reader", "Market data only",
                    List.of("market_data"), List.of()));

    private DemoAccounts() {
    }
}
