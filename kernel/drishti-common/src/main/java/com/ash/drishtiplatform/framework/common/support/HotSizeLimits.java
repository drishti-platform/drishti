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

import java.util.List;

/**
 * A hot view that can say which of its cold notes ({@code HotView.coldNotes()}) no setting and no more memory changes: the size of the data alone
 * makes that part cold. The hot memory shows these and stays UP; every other cold note is an operator's to act on and reads DEGRADED.
 */
public interface HotSizeLimits {

    /** Those of the view's cold notes, word for word, that nobody can change; empty when there is none. */
    List<String> sizeLimits();
}
