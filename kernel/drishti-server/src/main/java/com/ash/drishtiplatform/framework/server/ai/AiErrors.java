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
package com.ash.drishtiplatform.framework.server.ai;

import com.ash.drishtiplatform.framework.ai.LlmException;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;

/** An LLM provider's failure as the error the API answers with. */
public final class AiErrors {

    private AiErrors() {
    }

    public static DrishtiException map(LlmException e) {
        ErrorCode code = switch (e.kind()) {
            case TIMEOUT -> ErrorCode.AI_TIMEOUT;
            case RATE_LIMITED -> ErrorCode.AI_RATE_LIMITED;
            case POLICY -> ErrorCode.AI_POLICY;
            case NOT_FOUND -> ErrorCode.AI_NOT_FOUND;
            case UNSUPPORTED, CONFIG -> ErrorCode.BAD_REQUEST;
            default -> ErrorCode.AI_FAILED;
        };
        return new DrishtiException(code, e.getMessage());
    }
}
