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
package com.ash.drishtiplatform.framework.server.modules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The one module-off answer: a request under the {@code api.prefix} of a module that is off here, or whose package is offered but not installed,
 * answers {@code 404 DRS-1025} in words; a path under the same prefix that the kernel itself answers (the model-query and run facades) goes on.
 */
@Tag("kernel")
class ModuleOffAnswerTest {

    private static final String WORDS = "the sample module is off on this site: ask an administrator to turn it on";

    private static ModuleGateFilter filter(AccessRegistry registry, Predicate<String> loaded, Predicate<jakarta.servlet.http.HttpServletRequest> kernel,
            Map<String, String> offered) {
        return new ModuleGateFilter(registry, loaded, () -> null, ModuleGateFilterTest.SUBJECT, () -> null, new ModuleTraffic(), kernel, () -> offered);
    }

    @Test
    void aModuleThatIsNotInstalledAnswersInWordsAndThePlatformPathsUnderItsPrefixStayOn() throws Exception {
        AccessRegistry registry = mock(AccessRegistry.class);
        when(registry.moduleOfApi(anyString())).thenReturn(Optional.empty());
        when(registry.functionOfApi(anyString())).thenReturn(Optional.empty());
        ModuleGateFilter f = filter(registry, id -> true, req -> req.getRequestURI().startsWith("/api/v1/sample/facade"), Map.of("/api/v1/sample", "sample"));

        MockHttpServletResponse product = run(f, "/api/v1/sample/reports/1", new int[1]);
        assertThat(product.getStatus()).isEqualTo(404);
        assertThat(product.getContentType()).startsWith("application/problem+json");
        assertThat(product.getContentAsString()).contains("\"code\":\"DRS-1025\"", WORDS, "\"module\":\"sample\"");

        int[] calls = new int[1];
        MockHttpServletResponse facade = run(f, "/api/v1/sample/facade/query", calls);
        assertThat(facade.getStatus()).isEqualTo(204);
        assertThat(calls[0]).as("the kernel's own path under the prefix was reached").isEqualTo(1);

        calls[0] = 0;
        assertThat(run(f, "/api/v1/samples/x", calls).getStatus()).as("a prefix is held at a segment boundary").isEqualTo(204);
        assertThat(run(f, "/api/v1/elsewhere/x", calls).getStatus()).isEqualTo(204);
    }

    @Test
    void aModuleInstalledButOffAnswersInWordsAndItsPlatformPathsStayOn() throws Exception {
        AccessRegistry registry = mock(AccessRegistry.class);
        when(registry.moduleOfApi(anyString())).thenAnswer(a -> ((String) a.getArgument(0)).startsWith("/api/v1/sample") ? Optional.of("sample") : Optional.empty());
        when(registry.functionOfApi(anyString())).thenReturn(Optional.empty());
        when(registry.module(anyString())).thenReturn(Optional.empty());
        ModuleGateFilter f = filter(registry, id -> false, req -> req.getRequestURI().startsWith("/api/v1/sample/facade"), Map.of());

        MockHttpServletResponse product = run(f, "/api/v1/sample/reports/1", new int[1]);
        assertThat(product.getStatus()).isEqualTo(404);
        assertThat(product.getContentAsString()).contains("\"code\":\"DRS-1025\"", "sample", "not installed");

        int[] calls = new int[1];
        assertThat(run(f, "/api/v1/sample/facade/runs", calls).getStatus()).isEqualTo(204);
        assertThat(calls[0]).isEqualTo(1);
    }

    @Test
    void aModuleThatIsOnIsNotTouched() throws Exception {
        AccessRegistry registry = mock(AccessRegistry.class);
        when(registry.moduleOfApi(anyString())).thenReturn(Optional.empty());
        when(registry.functionOfApi(anyString())).thenReturn(Optional.empty());
        ModuleGateFilter f = filter(registry, id -> true, req -> false, Map.of());
        int[] calls = new int[1];
        assertThat(run(f, "/api/v1/sample/reports/1", calls).getStatus()).isEqualTo(204);
        assertThat(calls[0]).isEqualTo(1);
    }

    private static MockHttpServletResponse run(ModuleGateFilter f, String path, int[] calls) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", path);
        req.setRequestURI(path);
        req.setServletPath(path);
        MockHttpServletResponse res = new MockHttpServletResponse();
        f.doFilter(req, res, (rq, rs) -> {
            calls[0]++;
            ((MockHttpServletResponse) rs).setStatus(204);
        });
        return res;
    }
}
