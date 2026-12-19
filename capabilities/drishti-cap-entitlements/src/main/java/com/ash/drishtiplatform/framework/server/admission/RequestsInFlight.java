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
package com.ash.drishtiplatform.framework.server.admission;

import com.ash.drishtiplatform.api.hot.HotScope;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The requests being answered now, for busy protection's "request handlers busy" (docs/guides/OPERATIONS_GUIDE.md, "Busy protection"). A
 * streamed answer (an event stream) leaves the count when its handler returns, so a long-lived stream does not count as busy.
 *
 * <p>It is also where a request's hot reader scope opens ({@link HotScope}, i12 H8-4): every open hot book the request reads is counted on it
 * and given back when the request ends; a streamed answer's scope ends with the stream ({@link AsyncListener}).
 */
public final class RequestsInFlight extends OncePerRequestFilter {

    private final AtomicInteger inFlight = new AtomicInteger();

    public AtomicInteger counter() {
        return inFlight;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        inFlight.incrementAndGet();
        HotScope scope = HotScope.open(req.getMethod() + " " + req.getRequestURI());
        boolean async = false;
        try {
            chain.doFilter(req, res);
            if (req.isAsyncStarted()) {
                // a streamed answer reads on after the handler returns: its reader scope ends with the stream (complete, error, timeout)
                HotScope later = scope.detach();
                req.getAsyncContext().addListener(new Ends(later));
                async = true;
            }
        } finally {
            inFlight.decrementAndGet();
            if (!async) {
                scope.close();
            }
        }
    }

    /** Closes a streamed request's reader scope when the stream ends, whichever way. */
    private record Ends(HotScope scope) implements AsyncListener {
        @Override
        public void onComplete(AsyncEvent e) {
            scope.close();
        }

        @Override
        public void onTimeout(AsyncEvent e) {
            scope.close();
        }

        @Override
        public void onError(AsyncEvent e) {
            scope.close();
        }

        @Override
        public void onStartAsync(AsyncEvent e) {
            e.getAsyncContext().addListener(this);                 // a re-started async request keeps the same end
        }
    }
}
