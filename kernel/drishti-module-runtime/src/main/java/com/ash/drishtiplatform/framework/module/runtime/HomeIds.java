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
package com.ash.drishtiplatform.framework.module.runtime;

import java.util.regex.Pattern;

/**
 * The one rule for the name of a Home and of a lens: lower case {@code a-z}, digits, {@code _} and {@code -}, starting with a letter, 2 to 64
 * characters. It holds both families of names: a role Home or lens ({@code risk-manager}, {@code world}) and a module's own Home or lens, which is
 * named like its module ({@code market_data}, {@code sa_cva_py}; {@link ModuleIds}). Every place that loads, stores, accepts or compares a Home or lens
 * name uses this class; the console mirrors it once ({@code core/ids.HOME_ID}, compared by {@code tests/test_home_id_rule_console.py}), and
 * {@code tools/test_home_id_rule.py} refuses any other id pattern for these names in the server or console sources.
 */
public final class HomeIds {

    /** The characters and length of a Home or lens name. */
    public static final Pattern PATTERN = Pattern.compile("[a-z][a-z0-9_-]{1,63}");
    /** The words a refusal carries, one text for every place. */
    public static final String MESSAGE = "lower-case letters, digits, underscores and hyphens, starting with a letter, 2 to 64 characters "
            + "(a module's Home is named like its module, market_data)";

    private HomeIds() {
    }

    /** True when {@code name} is a valid Home or lens name. */
    public static boolean isValid(String name) {
        return name != null && PATTERN.matcher(name).matches();
    }
}
