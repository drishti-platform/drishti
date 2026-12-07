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
package com.ash.drishti.api;

import java.util.regex.Pattern;

/**
 * The one character rule for a module id, shared by every validator that takes a module id or names something after one (the manifest, the
 * module-set document, the {@code api.prefix}, a compute pool). Lower case {@code a-z}, digits and {@code _}, starting with a letter or digit, at
 * most 64 characters, with at least one letter. A hyphen is not part of an id (retired in i9f: ids appear in URLs, folder names and Python module
 * names, where {@code _} works everywhere). {@code ModuleIds} in the module runtime adds the manifest-facing words and the API prefix.
 */
public final class ModuleIdRule {

    /** The characters and length of an id; the letter rule is added by {@link #isValid}. */
    public static final Pattern PATTERN = Pattern.compile("[a-z0-9][a-z0-9_]{0,63}");
    /** The words a refusal carries, one text for every place. */
    public static final String MESSAGE = "lower-case letters, digits and underscores (no hyphens), starting with a letter or digit, "
            + "at most 64 characters, with at least one letter";

    private ModuleIdRule() {
    }

    /** True when {@code id} is a valid module id. */
    public static boolean isValid(String id) {
        if (id == null || !PATTERN.matcher(id).matches()) {
            return false;
        }
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            if (c >= 'a' && c <= 'z') {
                return true;
            }
        }
        return false;
    }
}
