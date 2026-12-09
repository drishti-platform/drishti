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

import com.ash.drishtiplatform.framework.module.runtime.Contributions;

/**
 * An extension type a package above the module host gives to modules: a bean of this record, and the bridge collects the type live
 * ({@code Extensions}) like the kernel's own. The type stays where it is; the module host names none of the packages that own them.
 *
 * @param type    the extension type a module's provider bean implements
 * @param surface the contribution surface it is counted under
 */
public record ModuleSpi(Class<?> type, Contributions.Surface surface) {}
