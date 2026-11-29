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
package com.ash.drishti.banking.var;

import com.ash.drishti.api.error.DrishtiException;
import com.ash.drishti.api.error.ErrorCode;

/**
 * A shape the engine path answers in-tree by design (docs/architecture/ENGINES_IN_DRISHTI.md, "answered in-tree by design"): the host's own
 * store holds what no engine reads (no official record yet, a synthetic demo history that is never published, records published before
 * contract 1.6). The engine path throws it; {@link VarEnginePath#orInTree} (the one router) answers the request from the in-tree code,
 * never with a sentence that sends the person to another path.
 */
final class InTreeShape extends DrishtiException {

    InTreeShape(String reason) {
        super(ErrorCode.BAD_REQUEST, reason);
    }
}
