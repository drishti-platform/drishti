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

import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import com.ash.drishtiplatform.framework.server.security.TokenScopes;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.bind.PropertySourcesPlaceholdersResolver;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;

/**
 * No API token decides a service-action request (KG-P fix 1; owner ruling: no unattended API-token admin action): the last approval runs the
 * change, so {@code POST /api/v1/approvals/action/**} is token-never whatever {@code [approve]} allows; record changes stay a token's to decide.
 * Also the person-only routes of service actions and reads.
 */
@Tag("kernel")
class TokenNeverActionDecisionsTest {

    static TokenScopes scopes() throws Exception {
        var sources = new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yaml"));
        Binder b = new Binder(ConfigurationPropertySources.from(sources), new PropertySourcesPlaceholdersResolver(sources));
        return new TokenScopes(b.bind("drishti.security", SecurityProperties.class).get());
    }

    @Test
    void anApproveTokenDecidesRecordChangesButNeverAnActionRequest() throws Exception {
        TokenScopes s = scopes();
        List<String> approve = List.of("approve");
        for (String decision : List.of("approve", "reject", "withdraw")) {
            assertThat(s.check(approve, "POST", "/api/v1/approvals/action/a-0123456789abcdef/" + decision)).as(decision).isEqualTo(TokenScopes.Verdict.NEVER);
        }
        assertThat(s.check(approve, "POST", "/api/v1/approvals/change/chg-1/approve")).isEqualTo(TokenScopes.Verdict.ALLOWED);
        assertThat(s.check(List.of("genui:use"), "POST", "/api/v1/genui/actions/kernel.users.set-roles/confirm")).isEqualTo(TokenScopes.Verdict.NEVER);
        assertThat(s.check(List.of("genui:use"), "POST", "/api/v1/genui/actions/kernel.users.set-roles")).isEqualTo(TokenScopes.Verdict.NEVER);
        assertThat(s.check(List.of(), "GET", "/api/v1/genui/reads/kernel.users")).isEqualTo(TokenScopes.Verdict.NEVER);
        assertThat(s.check(List.of(), "GET", "/api/v1/genui/reads")).isEqualTo(TokenScopes.Verdict.NEVER);
    }

    @Test
    void noTokenMakesAToken() throws Exception {
        TokenScopes s = scopes();
        List<String> every = new java.util.ArrayList<>(List.of("approve", "genui:use", "design:write", "admin", "sources:upload"));
        for (String path : List.of("/api/v1/genui/actions/kernel.tokens.issue", "/api/v1/genui/actions/kernel.tokens.issue/confirm")) {
            assertThat(s.check(every, "POST", path)).as(path).isEqualTo(TokenScopes.Verdict.NEVER);
            assertThat(s.check(List.of(), "POST", path)).as(path).isEqualTo(TokenScopes.Verdict.NEVER);
        }
    }
}
