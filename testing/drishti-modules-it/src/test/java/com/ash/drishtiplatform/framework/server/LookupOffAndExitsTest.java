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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The live lookup as a server ships it (docs/guides/WORLD_DATA_GUIDE.md, "Live lookup"), over the public packs' lakes. It is off: the
 * offer and the lookup say so in the server's words (after the permission: an analyst does not hold data:lookup). Without the terms acknowledgement (DRISHTI_NEWS_LOOKUP_INTERNAL_OK), the cache kinds
 * lookup-quote and lookup-news never leave: an API copy and a Data view download are refused in the server's words. The live answer, its
 * write-behind and its order before the snapshot are proved over the real server and worker (drishti-console/tests/test_lookup_browser.py).
 */
@Tag("kernel")
class LookupOffAndExitsTest extends PublicPacksOnLakes {

    private MockHttpServletResponse call(org.springframework.test.web.servlet.RequestBuilder req) throws Exception {
        return mvc.perform(req).andReturn().getResponse();
    }

    @Test
    void theOfferAndTheLookupSayItIsOffAndNothingIsFetched() throws Exception {
        var offer = json.readTree(call(get("/api/v1/lookup/offer").param("id", "QUOTE-ACME").header("Authorization", auth()))
                .getContentAsString(StandardCharsets.UTF_8));
        assertThat(offer.path("lookup").asBoolean(true)).isFalse();
        assertThat(offer.path("why").asText()).contains("DRISHTI_NEWS_LOOKUP_ENABLED");
        var typed = json.readTree(call(get("/api/v1/lookup/offer").param("id", "QUOTE-ACME").param("kind", "quote").header("Authorization", auth()))
                .getContentAsString(StandardCharsets.UTF_8));
        assertThat(typed.path("why").asText()).startsWith("Live lookup is off on this site for quote");
        MockHttpServletResponse r = call(post("/api/v1/lookup/quote/QUOTE-ACME").header("Authorization", auth()));
        assertThat(r.getStatus()).isEqualTo(403);                    // an analyst: the permission is asked first (administrators as shipped)
        assertThat(r.getContentAsString(StandardCharsets.UTF_8)).contains("does not hold the permission data:lookup");
        r = call(post("/api/v1/lookup/quote/QUOTE-ACME").header("Authorization", "Bearer " + tokens.mint("u-admin", java.util.List.of("admin"), 300)));
        assertThat(r.getStatus()).isEqualTo(404);
        assertThat(r.getContentAsString(StandardCharsets.UTF_8)).contains("live lookup is off on this site for kind quote");
    }

    @Test
    void theCacheKindsNeverLeaveWithoutTheAcknowledgement() throws Exception {
        for (String kind : new String[] {"lookup-quote", "lookup-news"}) {
            MockHttpServletResponse raw = call(get("/api/v1/entities/" + kind + "/X/raw").header("Authorization", auth()));
            assertThat(raw.getStatus()).as(kind + " raw").isEqualTo(403);
            assertThat(raw.getContentAsString(StandardCharsets.UTF_8)).as(kind + " raw").contains("marked internal only").contains("an API copy")
                    .contains("DRISHTI_NEWS_LOOKUP_INTERNAL_OK=true");
            MockHttpServletResponse rows = call(get("/api/v1/data/" + kind + "/rows").header("Authorization", auth()));
            assertThat(rows.getStatus()).as(kind + " rows").isEqualTo(403);
            assertThat(rows.getContentAsString(StandardCharsets.UTF_8)).as(kind + " rows").contains("marked internal only");
        }
    }
}
