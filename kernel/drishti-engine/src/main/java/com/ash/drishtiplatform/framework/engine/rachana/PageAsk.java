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
package com.ash.drishtiplatform.framework.engine.rachana;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.rachana.control.ArgValues;
import java.util.Map;

/**
 * What a request asks of a page beyond its Sutra (Rachana language level 1.4, SPEC 2.11): the chrome ({@code ?chrome=embed}), the overlay
 * ({@code ?overlay=<id>}) and the page's arguments ({@code ?args.<id>=<text>}). It travels with the reader ({@code ViewerContext.withAsk}), is
 * read from the address by the routes and handed to Core's {@code ViewBuilder} by the one request builder of the pipeline
 * ({@link HostAnswers#request}); the host keeps the last word (the brand is the installation's, never the request's).
 *
 * @param asked the chrome and overlay asked for
 * @param args the page arguments the address gave
 */
public record PageAsk(HostAnswers.Asked asked, ArgValues args) {

    /** Nothing asked: the Sutra's chrome, no overlay, no arguments. */
    public static final PageAsk NONE = new PageAsk(HostAnswers.Asked.NONE, ArgValues.NONE);

    public PageAsk {
        asked = asked == null ? HostAnswers.Asked.NONE : asked;
        args = args == null ? ArgValues.NONE : args;
    }

    /**
     * Reads {@code chrome=}, {@code overlay=} and {@code args.<id>=} from a request's parameters.
     *
     * @throws DrishtiException {@code BAD_REQUEST} a chrome that is none of the four modes, or an overlay that is not an id
     */
    public static PageAsk of(Map<String, String[]> params) {
        if (params == null || params.isEmpty()) {
            return NONE;
        }
        try {
            HostAnswers.Asked asked = new HostAnswers.Asked(first(params, "chrome"), first(params, "overlay"), null);
            ArgValues args = ArgValues.of(params);
            return asked.equals(HostAnswers.Asked.NONE) && args.raw().isEmpty() ? NONE : new PageAsk(asked, args);
        } catch (IllegalArgumentException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, e.getMessage());
        }
    }

    private static String first(Map<String, String[]> params, String name) {
        String[] v = params.get(name);
        return v == null || v.length == 0 ? null : v[0];
    }
}
