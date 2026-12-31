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
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** The guard: every endpoint that changes anything must say what a personal API token may do with it (read POST, a scope, or never). */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.genui.enabled=true", "drishti.ai.enabled=true", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db"})
class TokenScopeGuardTest {

    @Autowired @org.springframework.beans.factory.annotation.Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings;
    @Autowired SecurityProperties props;
    @Autowired TokenScopes scopes;

    @Test
    void everyNonGetEndpointDeclaresItsTokenScope() {
        List<String> undeclared = new ArrayList<>();
        int checked = 0;
        for (RequestMappingInfo info : mappings.getHandlerMethods().keySet()) {
            Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
            var patterns = info.getPathPatternsCondition() == null ? Set.<String>of() : info.getPathPatternsCondition().getPatternValues();
            for (String pattern : patterns) {
                if (!pattern.startsWith("/api/v1/")) {
                    continue;
                }
                String path = pattern.replaceAll("\\{[^}]*}", "x");
                for (RequestMethod m : methods) {
                    if (m == RequestMethod.GET || m == RequestMethod.HEAD || m == RequestMethod.OPTIONS) {
                        continue;
                    }
                    checked++;
                    if (!scopes.declared(m.name(), path)) {
                        undeclared.add(m + " " + pattern);
                    }
                }
            }
        }
        assertThat(checked).as("non-GET endpoints found").isGreaterThan(50);
        assertThat(undeclared).as("add each to token-read-posts, a token-scopes entry or token-never in application.yaml").isEmpty();
        assertThat(props.tokenScopes()).containsKeys("design:write", "design:approve", "packs:admin", "bi:write", "bi:approve", "bi:admin");
        assertThat(scopes.all()).as("no module's scope without the module").containsKey("compute:write").doesNotContainKey("risk:write");
        assertThat(mappings.getHandlerMethods().keySet().stream().flatMap(i -> i.getPathPatternsCondition().getPatternValues().stream()))
                .as("the GenUI controllers are conditional: this guard runs with them on").contains("/api/v1/genui/boards", "/api/v1/genui/ask");
        assertThat(props.tokenNever()).noneMatch(p -> p.matches("\\S+ /api/v1/\\*\\*"));   // no blanket never
        // a stream's ops are never a token's (a GET in token-never is refused, whatever the scopes)
        assertThat(scopes.check(List.of("read", "genui:use"), "GET", "/api/v1/genui/streams/s1/ops")).isEqualTo(TokenScopes.Verdict.NEVER);
        assertThat(scopes.check(List.of("genui:use"), "GET", "/api/v1/genui/language")).isEqualTo(TokenScopes.Verdict.ALLOWED);
        assertThat(scopes.check(List.of("read"), "POST", "/api/v1/genui/apps/check")).as("the application check is a read POST: a person or a token")
                .isEqualTo(TokenScopes.Verdict.ALLOWED);
        assertThat(scopes.check(List.of("read", "genui:use"), "POST", "/api/v1/events/ticket")).as("an Events ticket is never a token's").isEqualTo(TokenScopes.Verdict.NEVER);
        for (String route : List.of("mount", "bridge", "confirm", "bundles")) {   // the code sandbox's four calls are a person's in the console
            assertThat(scopes.check(List.of("read", "genui:use"), "POST", "/api/v1/genui/sandbox/" + route)).as(route).isEqualTo(TokenScopes.Verdict.NEVER);
        }
        assertThat(scopes.check(List.of("read"), "GET", "/api/v1/genui/language")).as("the card is genui:use's").isEqualTo(TokenScopes.Verdict.NEEDS_SCOPE);
        assertThat(scopes.check(List.of("read"), "GET", "/api/v1/me/settings")).as("a never of every method keeps its meaning for writes only")
                .isEqualTo(TokenScopes.Verdict.ALLOWED);
    }
}
