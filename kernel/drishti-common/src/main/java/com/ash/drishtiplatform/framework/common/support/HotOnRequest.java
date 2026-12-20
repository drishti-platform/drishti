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

import com.ash.drishtiplatform.api.hot.HotBuilder;
import java.time.LocalDate;

/**
 * A hot builder some of whose files only a request can build: the inputs of such a file are known to the request that opens it (the book of a
 * currency, of a stress set, of a shard) and to nobody else. The hot memory neither checks nor builds such a file on its own; the request that
 * opens it compares it with its own inputs.
 */
public interface HotOnRequest extends HotBuilder {

    /** True when no request that knows the inputs of this file is waiting for it now. */
    boolean onRequest(LocalDate date, String variant);
}
