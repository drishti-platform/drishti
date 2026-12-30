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
package com.ash.drishtiplatform.framework.server.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The one unauthenticated path of the code sandbox (GenUI L3 contract addendum A2, Q3): GET, exactly {@code /api/v1/genui/sandbox/frame/<token>}
 * with the token's characters; nothing beside it, below it or with another method.
 */
@Tag("kernel")
class TokenFilterSandboxFrameTest {

    @Test
    void onlyAFrameDocumentGetIsLetThrough() {
        assertThat(TokenFilter.sandboxFrame("GET", "/api/v1/genui/sandbox/frame/eyJ2IjoxfQ.c2lnbmF0dXJl")).isTrue();
        assertThat(TokenFilter.sandboxFrame("GET", "/api/v1/genui/sandbox/frame/A-b_c.1")).isTrue();
        for (String path : new String[] {"/api/v1/genui/sandbox/frame/", "/api/v1/genui/sandbox/frame", "/api/v1/genui/sandbox/frame/a/b",
                "/api/v1/genui/sandbox/frame/a%2Fb", "/api/v1/genui/sandbox/bridge", "/api/v1/genui/sandbox/status", "/api/v1/genui/sandbox/framex/a",
                "/api/v1/genui/sandbox/frame/a b", "/api/v1/genui/sandbox/frame/" + "a".repeat(1025), "/api/v1/genui/apps",
                "/api/v1/genui/sandbox/frame/nodot", "/api/v1/genui/sandbox/frame/a..b", "/api/v1/genui/sandbox/frame/..", "/api/v1/genui/sandbox/frame/.a",
                "/api/v1/genui/sandbox/frame/a.", "/api/v1/genui/sandbox/frame/a.b.c", "/api/v1/genui/sandbox/frame/" + "a".repeat(600) + "." + "b".repeat(600)}) {
            assertThat(TokenFilter.sandboxFrame("GET", path)).as(path).isFalse();
        }
        for (String method : new String[] {"POST", "PUT", "DELETE", "HEAD", "OPTIONS", "get"}) {
            assertThat(TokenFilter.sandboxFrame(method, "/api/v1/genui/sandbox/frame/abc")).as(method).isFalse();
        }
    }
}
