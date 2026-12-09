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

import com.ash.drishtiplatform.api.kernel.api.security.Principal;

/**
 * A kind of bearer token the token filter does not know itself (the embed token of Drishti Elements). The filter asks the schemes in bean order
 * before its own token kinds; the first that claims a bearer answers it, and the filter then never tries a token kind of its own on it.
 */
public interface BearerScheme {

    /** Whether the bearer is this scheme's (by its form, never by verifying it). */
    boolean claims(String bearer);

    /**
     * Every check of the scheme, on every call.
     *
     * @param origin the request's {@code Origin} header, or null
     * @param routedPath the path that is served ({@link RequestPaths#routed})
     * @throws Refusal with the status, code, words and Retry-After the filter writes
     */
    Admitted admit(String bearer, String origin, String method, String routedPath);

    /** Who the call is for, and what the filter puts on the request beside the principal: {@code grant} under {@code attribute} ("" for none). */
    record Admitted(Principal principal, String attribute, Object grant) {}

    /** A refused call: the filter answers {@code status} with a problem+json of this title, code and detail, and Retry-After when it is above 0. */
    final class Refusal extends RuntimeException {

        private final String title;
        private final int status;
        private final String code;
        private final long retryAfterSeconds;

        public Refusal(String title, int status, String code, String detail, long retryAfterSeconds) {
            super(detail, null, false, false);
            this.title = title;
            this.status = status;
            this.code = code;
            this.retryAfterSeconds = retryAfterSeconds;
        }

        public String title() {
            return title;
        }

        public int status() {
            return status;
        }

        public String code() {
            return code;
        }

        public long retryAfterSeconds() {
            return retryAfterSeconds;
        }
    }
}
