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
package com.ash.drishtiplatform.framework.engine.source;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.common.Branding;

/**
 * Write-back's corrections of a kind could not be read (the Drishti database did not answer): a read that would compute on the kind's
 * columns, vectors, files or whole set of documents is refused with this, never answered with the source's uncorrected values (a pivot,
 * a table or a VaR run would otherwise show wrong numbers with no sign). Only a single record's read may fall back to the source's
 * values, and its <i>How this view was built</i> says so. A caller that catches failures to try another route passes this one on.
 */
public final class CorrectionsUnreadable extends DrishtiException {

    private static final long serialVersionUID = 1L;

    public CorrectionsUnreadable(String kind, RuntimeException cause) {
        super(ErrorCode.SOURCE_FAILED, "the write-back corrections of " + kind + " could not be read (" + cause.getMessage() + "): the read is "
                + "refused rather than computed on the source's uncorrected values; try again when the " + Branding.current().feature("database")
                + " answers", cause);
    }
}
