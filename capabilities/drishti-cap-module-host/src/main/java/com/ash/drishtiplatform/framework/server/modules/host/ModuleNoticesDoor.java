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
package com.ash.drishtiplatform.framework.server.modules.host;

import com.ash.drishtiplatform.api.kernel.preview.Notices;

/**
 * Where the module host gets each started Java module's own {@link Notices} (KV-D1 D1-12): the kernel's one notice service, bound to the module's
 * id, so the module raises only the kinds its manifest declares. One bean in the kernel's context (the notices capability's); the module sees only
 * its own {@code Notices}, a bean of its child context ({@link ModuleWiring#preparing}).
 */
public interface ModuleNoticesDoor {

    /** The notices of {@code module}: its raises are checked against its own manifest's {@code notices:}. */
    Notices forModule(String module);
}
