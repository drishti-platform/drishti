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
package com.ash.drishtiplatform.framework.common;

/**
 * The one place a message, a log line or a generated document takes the name of a future release from. No other source names a
 * release: a frozen old form says when it goes by naming {@link #OLD_FORMS_REMOVED_IN}, and the release codes of the project's own
 * planning never reach a reader (a guard test refuses a release code in a string of the server's sources).
 */
public final class ReleaseNames {

    /** The release that stops reading the frozen old forms (old setting keys, the old Python engine form, old folder parents). */
    public static final String OLD_FORMS_REMOVED_IN = "the next major release";

    private ReleaseNames() {
    }
}
