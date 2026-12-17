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
package com.ash.drishtiplatform.framework.server.hot;

import java.io.IOException;

/** A hot file could not be built (disk full after one clean-up and one retry, or a build failure): the caller serves the date COLD, reading through the lake. */
public final class HotUnavailable extends IOException {
    public HotUnavailable(String message, Throwable cause) {
        super(message, cause);
    }
}
