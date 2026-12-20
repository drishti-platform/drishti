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
package com.ash.drishtiplatform.framework.common.support;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Optional;

/**
 * A builder of a module's files, made from several tables, that tells which dates they can be built for: those every table it needs has been loaded
 * for. A date of which the first table has landed and the others have not is not built ahead, only to be built again for each of them.
 */
public interface HotReadyDates {

    /** The dates a file can be built for; empty when that cannot be told now: the window then stays as it is. */
    Optional<? extends Collection<LocalDate>> readyDates();
}
