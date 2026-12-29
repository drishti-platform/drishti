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

/** The hot memory's answer for a date before it is leased: whether it is outside the window, so the reader goes to the lake and no file is written for it. */
public interface HotColdDates {

    /** True when the date is neither in the target's window, nor pinned, nor hot already. */
    boolean cold(String target, LocalDate date);

    /** True when the date's file is built and held now: a lease of it builds nothing. */
    boolean built(String target, LocalDate date);
}
