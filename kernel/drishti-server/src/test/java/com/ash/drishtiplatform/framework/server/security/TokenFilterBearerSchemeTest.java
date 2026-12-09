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

import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The token filter's other bearer kinds (i9f W03 C5): a {@link BearerScheme} (the embed token) is asked before the filter's own token kinds, and
 * its three refusal forms (401, 403, 429 with Retry-After) are written byte for byte as the embed path wrote them before the port.
 */
@Tag("kernel")
class TokenFilterBearerSchemeTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef-token-filter-test";

    private static TokenFilter filter(BearerScheme... schemes) {
        SecurityProperties props = new SecurityProperties(true, SECRET, null, null, null, null, null, null, null, null, null, null, null);
        return new TokenFilter(props, new TokenVerifier(SECRET, 30)).withSchemes(List.of(schemes));
    }

    /** The body the embed path wrote before the port (TokenFilter.embedCall at f3e4ffcbbc), for an EmbedException of these parts. */
    private static String before(int status, String code, String detail) {
        return "{\"title\":\"embed\",\"status\":" + status + ",\"code\":\"" + code + "\",\"detail\":\"" + detail.replace("\"", "'") + "\"}";
    }

    private static BearerScheme refusing(BearerScheme.Refusal r) {
        return new BearerScheme() {
            @Override
            public boolean claims(String bearer) {
                return bearer.startsWith("emb.");
            }

            @Override
            public Admitted admit(String bearer, String origin, String method, String routedPath) {
                throw r;
            }
        };
    }

    private static MockHttpServletResponse call(TokenFilter f, String bearer) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/views/trade/T1");
        req.setServletPath("/api/v1/views/trade/T1");
        req.addHeader("Authorization", "Bearer " + bearer);
        req.addHeader("Origin", "https://crm.example");
        MockHttpServletResponse res = new MockHttpServletResponse();
        f.doFilter(req, res, new MockFilterChain());
        return res;
    }

    @Test
    void theThreeRefusalFormsAreWrittenAsBefore() throws Exception {
        Object[][] forms = {
            {401, "DRS-8001", "embed token \"x\" expired", 0L},
            {403, "DRS-8002", "this origin is not one of the host application's origins", 0L},
            {429, "DRS-8004", "too many calls: the application's rate", 17L}};
        for (Object[] f : forms) {
            int status = (int) f[0];
            String code = (String) f[1];
            String detail = (String) f[2];
            long retry = (long) f[3];
            MockHttpServletResponse res = call(filter(refusing(new BearerScheme.Refusal("embed", status, code, detail, retry))), "emb.a.b");
            assertThat(res.getStatus()).isEqualTo(status);
            assertThat(res.getContentType()).isEqualTo("application/problem+json");
            assertThat(res.getContentAsByteArray()).as(code).isEqualTo(before(status, code, detail).getBytes(res.getCharacterEncoding()));
            assertThat(res.getHeader("Retry-After")).isEqualTo(retry > 0 ? Long.toString(retry) : null);
        }
    }

    @Test
    void anAdmittedCallCarriesItsPrincipalAndGrant() throws Exception {
        Object grant = new Object();
        List<String> seen = new ArrayList<>();
        BearerScheme ok = new BearerScheme() {
            @Override
            public boolean claims(String bearer) {
                return bearer.startsWith("emb.");
            }

            @Override
            public Admitted admit(String bearer, String origin, String method, String routedPath) {
                seen.add(origin + " " + method + " " + routedPath);
                return new Admitted(new Principal("ann", List.of("viewer")), "drishti.embed.grant", grant);
            }
        };
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/views/trade/T1");
        req.setServletPath("/api/v1/views/trade/T1");
        req.addHeader("Authorization", "Bearer emb.a.b");
        req.addHeader("Origin", "https://crm.example");
        MockFilterChain chain = new MockFilterChain();
        filter(ok).doFilter(req, new MockHttpServletResponse(), chain);
        assertThat(chain.getRequest()).isNotNull();
        assertThat(((Principal) req.getAttribute(Principal.ATTRIBUTE)).user()).isEqualTo("ann");
        assertThat(req.getAttribute("drishti.embed.grant")).isSameAs(grant);
        assertThat(seen).containsExactly("https://crm.example GET /api/v1/views/trade/T1");
    }

    @Test
    void aBearerNoSchemeClaimsIsTheFiltersOwn() throws Exception {
        MockHttpServletResponse res = call(filter(refusing(new BearerScheme.Refusal("embed", 403, "DRS-8002", "never", 0))), "a.b.c");
        assertThat(res.getStatus()).isEqualTo(401);
        assertThat(res.getContentAsString()).contains("\"title\":\"unauthenticated\"").doesNotContain("never");
        assertThat(call(filter(), "emb.a.b").getStatus()).as("without schemes the bearer is refused as before").isEqualTo(401);
    }
}
