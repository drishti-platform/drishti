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
package com.ash.drishtiplatform.framework.compute.functions;

import com.ash.drishtiplatform.api.engine.MappedInput;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.ash.drishtiplatform.framework.compute.arrow.ArrowTable;
import java.time.Instant;
import java.util.Map;

/**
 * One call of the catalogue as its sources see it: the inputs as tables, the parameters as JSON values, the person, the latest end (null: the
 * function's own), the host files it maps instead of copies ({@code mapped}; {@code masked}: the caller's view masks columns, so a map is refused;
 * {@code rowRule}: the caller's rows are cut by a row rule, so a map is the viewer's row subset), and where a source reports that it ran the call once more ({@code retried}, null: nobody listens).
 */
public record FunctionCall(String ref, Map<String, ArrowTable> inputs, Map<String, Object> params, ComputeRequest.Viewer viewer, Instant deadline,
        java.util.function.IntConsumer retried, Map<String, MappedInput> mapped, boolean masked, boolean rowRule) {

    /** As before M8: no mapped inputs. */
    public FunctionCall(String ref, Map<String, ArrowTable> inputs, Map<String, Object> params, ComputeRequest.Viewer viewer, Instant deadline,
            java.util.function.IntConsumer retried) {
        this(ref, inputs, params, viewer, deadline, retried, null, false, false);
    }

    public FunctionCall(String ref, Map<String, ArrowTable> inputs, Map<String, Object> params, ComputeRequest.Viewer viewer, Instant deadline) {
        this(ref, inputs, params, viewer, deadline, null, null, false, false);
    }

    public FunctionCall {
        inputs = inputs == null ? Map.of() : Map.copyOf(inputs);
        mapped = mapped == null ? Map.of() : Map.copyOf(mapped);
        params = params == null ? Map.of() : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(params));
    }
}
