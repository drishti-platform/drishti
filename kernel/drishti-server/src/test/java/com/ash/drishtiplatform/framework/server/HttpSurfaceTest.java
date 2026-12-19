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
package com.ash.drishtiplatform.framework.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The rule of the HTTP surface guard ({@link HttpSurface#problems}) on made-up pins: the three ways a surface breaks, and what does not. */
@Tag("kernel")
class HttpSurfaceTest {
    private static final Map<String, HttpSurface.Line> PIN = HttpSurface.parse("""
            # a comment
            GET /api/v1/views/{kind}/{id}  stable
            POST /api/v1/views/{kind}/{id}/events  preview
            GET /api/v1/embed/jwks  console
            """);

    @Test
    void theServedSurfaceMatchingThePinHasNoProblem() {
        assertThat(HttpSurface.problems(PIN, List.of("GET /api/v1/views/{k}/{i}", "POST /api/v1/views/{kind}/{id}/events", "GET /api/v1/embed/jwks")))
                .as("a variable's name is not the wire").isEmpty();
        assertThat(HttpSurface.problems(PIN, List.of("GET /api/v1/views/{kind}/{id}"))).as("a preview or console route may go").isEmpty();
    }

    @Test
    void aRemovedStableRouteFails() {
        assertThat(HttpSurface.problems(PIN, List.of("POST /api/v1/views/{kind}/{id}/events", "GET /api/v1/embed/jwks")))
                .singleElement().asString().startsWith("REMOVED GET /api/v1/views/{kind}/{id}");
    }

    @Test
    void aRenamedStableRouteFailsTwice() {
        assertThat(HttpSurface.problems(PIN, List.of("GET /api/v1/pages/{kind}/{id}", "POST /api/v1/views/{kind}/{id}/events")))
                .containsExactly(
                        "REMOVED GET /api/v1/views/{kind}/{id}: a stable route of API 1.0 is no longer served (removed or renamed): a break, allowed only in 2.0",
                        "UNLISTED GET /api/v1/pages/{kind}/{id}: the server serves a route the published surface does not list: add it with a stability "
                                + "(python tools/api_surface.py --write, then release drishti-api)");
        assertThat(HttpSurface.problems(PIN, List.of("PUT /api/v1/views/{kind}/{id}", "POST /api/v1/views/{kind}/{id}/events")))
                .as("another method is another route").hasSize(2);
    }

    @Test
    void anUnlistedRouteFails() {
        assertThat(HttpSurface.problems(PIN, List.of("GET /api/v1/views/{kind}/{id}", "GET /api/v1/new-thing")))
                .singleElement().asString().startsWith("UNLISTED GET /api/v1/new-thing");
    }

    @Test
    void aMalformedPinIsRefusedWithItsLine() {
        assertThatThrownBy(() -> HttpSurface.parse("GET /api/v1/a  stable\nGET /api/v1/b  frozen\n")).hasMessageContaining("surface-1.0.txt:2");
        assertThatThrownBy(() -> HttpSurface.parse("GET /api/v1/a/{x}  stable\nGET /api/v1/a/{y}  preview\n")).hasMessageContaining("listed twice");
    }
}
