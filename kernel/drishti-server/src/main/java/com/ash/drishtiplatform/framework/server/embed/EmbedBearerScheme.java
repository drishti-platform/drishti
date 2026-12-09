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
package com.ash.drishtiplatform.framework.server.embed;

import com.ash.drishtiplatform.framework.server.security.BearerScheme;

/** The embed token as a bearer scheme of the token filter: every check of {@link EmbedTokenService#authorize}, on every call. */
public final class EmbedBearerScheme implements BearerScheme {

    private final EmbedTokenService embed;

    public EmbedBearerScheme(EmbedTokenService embed) {
        this.embed = embed;
    }

    @Override
    public boolean claims(String bearer) {
        return EmbedTokenService.looksLikeEmbed(bearer);
    }

    @Override
    public Admitted admit(String bearer, String origin, String method, String routedPath) {
        EmbedTokenService.Authorized a;
        try {
            a = embed.authorize(bearer, origin, method, routedPath);
        } catch (EmbedException e) {
            throw new Refusal("embed", e.status(), e.errorCode().code(), e.getMessage(), e.retryAfter());
        }
        return new Admitted(a.principal(), EmbedTokenService.GRANT_ATTRIBUTE, a);
    }
}
