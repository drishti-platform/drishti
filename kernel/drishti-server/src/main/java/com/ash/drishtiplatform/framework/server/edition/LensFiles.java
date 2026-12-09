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
package com.ash.drishtiplatform.framework.server.edition;

import java.util.Map;

/** The lens files of the one resolution, as a bean the console gives: without it the distribution has no lens files. */
public interface LensFiles {

    /** Every lens file: its name, to the module whose folder holds it (empty for none). */
    Map<String, String> files();

    /** A lens's file as the one resolution has it, or null. */
    Map<String, Object> lens(String name);
}
