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
package com.ash.drishti.module.runtime;

import com.ash.drishti.api.ModuleIdRule;
import java.util.regex.Pattern;

/**
 * The module id as the module runtime applies it: the rule itself is {@link ModuleIdRule} (lower case {@code a-z}, digits and {@code _}, starting
 * with a letter or digit, at most 64 characters, at least one letter); this class adds the first segment of an {@code api.prefix}. Every place
 * that validates or parses a module id uses it. A hyphen is refused (retired in i9f).
 */
public final class ModuleIds {

    /** The characters and length of an id; the letter rule is added by {@link #isValid}. */
    public static final Pattern PATTERN = ModuleIdRule.PATTERN;
    /** A later segment of an {@code api.prefix}: the same characters. */
    public static final Pattern SEGMENT = Pattern.compile("[a-z0-9_]+");
    /** The words a refusal carries, one text for every place. */
    public static final String MESSAGE = ModuleIdRule.MESSAGE;

    private ModuleIds() {
    }

    /** True when {@code id} is a valid module id. */
    public static boolean isValid(String id) {
        return ModuleIdRule.isValid(id);
    }

    /** True when {@code prefix} is a plain path whose first segment is a module id-shaped name and whose later segments use the same characters. */
    public static boolean isValidPrefix(String prefix) {
        if (prefix == null || prefix.isEmpty()) {
            return false;
        }
        String[] parts = prefix.split("/", -1);
        if (!isValid(parts[0])) {
            return false;
        }
        for (int i = 1; i < parts.length; i++) {
            if (!SEGMENT.matcher(parts[i]).matches()) {
                return false;
            }
        }
        return true;
    }
}
