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
package com.ash.drishtiplatform.framework.server.deploy;

import java.nio.file.Path;

/** One part of a pack the upload check summarises (BI items, ...): a bean of the module that knows the part; the summary is keyed by {@link #key()}. */
public interface PackPart {

    /** The key of the part in the upload check's answer. */
    String key();

    /** What the pack folder {@code root} carries of this part, for the upload check. */
    Object summary(Path root, String pack);
}
