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
package com.ash.drishtiplatform.framework.server.hot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.hot.HotScope;
import com.ash.drishtiplatform.framework.server.admission.RequestsInFlight;
import jakarta.servlet.ServletException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockAsyncContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The request's hot reader scope (i12 H8-4) opens in the outermost once-per-request filter: every hold a handler makes is given back when the
 * request ends, normally, by an exception, or, for a streamed answer, when the stream ends (its async listener).
 */
@Tag("kernel")
class HotScopeRequestTest {

    private static java.util.function.Supplier<Runnable> count(AtomicInteger readers) {
        return () -> {
            readers.incrementAndGet();
            return readers::decrementAndGet;
        };
    }

    @Test
    void aRequestGivesItsHoldsBackWhenItEnds() throws Exception {
        AtomicInteger readers = new AtomicInteger();
        Object book = new Object();
        RequestsInFlight f = new RequestsInFlight();
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/var/summary");
        f.doFilter(req, new MockHttpServletResponse(), (rq, rs) -> {
            assertThat(HotScope.currentName()).isEqualTo("GET /api/v1/var/summary");
            HotScope.hold(book, "test", count(readers));
            assertThat(HotScope.readers(book)).hasSize(1);
        });
        assertThat(readers.get()).isZero();
        assertThat(HotScope.active()).isFalse();
        assertThat(f.counter().get()).isZero();
    }

    @Test
    void aFailingRequestGivesItsHoldsBackToo() {
        AtomicInteger readers = new AtomicInteger();
        RequestsInFlight f = new RequestsInFlight();
        assertThatThrownBy(() -> f.doFilter(new MockHttpServletRequest("GET", "/api/v1/var"), new MockHttpServletResponse(), (rq, rs) -> {
            HotScope.hold(new Object(), "test", count(readers));
            throw new ServletException("the handler failed");
        })).isInstanceOf(ServletException.class);
        assertThat(readers.get()).isZero();
        assertThat(HotScope.active()).isFalse();
    }

    @Test
    void aStreamedRequestKeepsItsReadersUntilTheStreamEnds() throws Exception {
        AtomicInteger readers = new AtomicInteger();
        Object book = new Object();
        RequestsInFlight f = new RequestsInFlight();
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/var/playground/stream");
        req.setAsyncSupported(true);
        f.doFilter(req, new MockHttpServletResponse(), (rq, rs) -> {
            HotScope.hold(book, "test", count(readers));
            rq.startAsync();                                           // the handler returns; the stream goes on
        });
        assertThat(HotScope.active()).as("the request thread is free again").isFalse();
        assertThat(f.counter().get()).as("a stream does not count as busy").isZero();
        assertThat(readers.get()).as("the stream still reads").isEqualTo(1);
        assertThat(HotScope.readers(book)).extracting(HotScope.Reader::scope).containsExactly("GET /api/v1/var/playground/stream");
        ((MockAsyncContext) req.getAsyncContext()).complete();       // the stream ends: its async listener closes the scope
        assertThat(readers.get()).isZero();
        assertThat(HotScope.readers(book)).isEmpty();
    }
}
