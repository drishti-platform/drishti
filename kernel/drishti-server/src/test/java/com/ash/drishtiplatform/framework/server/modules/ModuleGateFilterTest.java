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
import com.ash.drishtiplatform.framework.server.modules.host.ModuleCallGuard;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** A function waiting for data answers 409 DRS-1035 with what it needs; a function switched off still answers 404 DRS-1026. */
@Tag("kernel")
class ModuleGateFilterTest {

    static final java.util.function.Function<com.ash.drishtiplatform.api.kernel.security.Principal, com.ash.drishtiplatform.framework.registry.Subject> SUBJECT =
            p -> new com.ash.drishtiplatform.framework.registry.Subject(p.user(), java.util.Set.of(), java.util.Set.copyOf(p.roles()), false);

    @Test
    void aFunctionWaitingForDataExplainsItselfAndOneSwitchedOffIsGone() throws Exception {
        AccessRegistry registry = mock(AccessRegistry.class);
        when(registry.moduleOfApi(anyString())).thenReturn(Optional.of("sample"));
        when(registry.functionOfApi("/api/v1/risk/exposure/scope")).thenReturn(Optional.of("EXP"));
        when(registry.functionOfApi("/api/v1/risk/frtb/run")).thenReturn(Optional.of("FRSA"));
        String need = "EXP needs data: exposure-path is not bound; ask your data administrator";
        when(registry.functionOffReason("EXP")).thenReturn(Optional.of(need));
        when(registry.dataGateReason("EXP")).thenReturn(Optional.of(need));
        when(registry.functionOffReason("FRSA")).thenReturn(Optional.of("an administrator switched it off (Admin -> Functions)"));
        when(registry.dataGateReason("FRSA")).thenReturn(Optional.empty());
        ModuleGateFilter f = new ModuleGateFilter(registry, id -> true, SUBJECT);

        MockHttpServletResponse exp = run(f, "/api/v1/risk/exposure/scope");
        assertThat(exp.getStatus()).isEqualTo(409);
        assertThat(exp.getContentAsString()).contains("\"code\":\"DRS-1035\"", "exposure-path is not bound", "Data bindings");

        MockHttpServletResponse frtb = run(f, "/api/v1/risk/frtb/run");
        assertThat(frtb.getStatus()).isEqualTo(404);
        assertThat(frtb.getContentAsString()).contains("DRS-1026");
    }

    @Test
    void aRouteThatFaultsIsAnsweredAndAFailedModuleIsRefusedBeforeItsCodeRuns() throws Exception {
        AccessRegistry registry = mock(AccessRegistry.class);
        when(registry.moduleOfApi(anyString())).thenReturn(Optional.of("m"));
        ModuleCallGuard guard = new ModuleCallGuard(ModuleCallGuard.Settings.defaults());
        try {
            guard.routes("m", "/api/v1/m");
            ModuleGateFilter f = new ModuleGateFilter(registry, id -> true, () -> guard, SUBJECT, () -> null);
            int[] calls = {0};
            jakarta.servlet.FilterChain faulty = (rq, rs) -> {
                calls[0]++;
                throw new jakarta.servlet.ServletException(new NoClassDefFoundError("x"));
            };
            for (int i = 0; i < 3; i++) {
                MockHttpServletResponse r = run(f, "/api/v1/m/call", faulty);
                assertThat(r.getStatus()).isEqualTo(500);
                assertThat(r.getContentType()).startsWith("application/problem+json");
                assertThat(r.getContentAsString()).contains("\"code\":\"DRS-1039\"", "\"module\":\"m\"");
            }
            MockHttpServletResponse out = run(f, "/api/v1/m/call", faulty);
            assertThat(out.getStatus()).isEqualTo(503);
            assertThat(out.getContentAsString()).contains("\"code\":\"DRS-1050\"", "the module 'm' is failed: its routes are out since");
            assertThat(calls[0]).as("the chain was not called again").isEqualTo(3);
            assertThat(f.verdictOfModule("m")).isPresent().get().extracting(ModuleGateFilter.Refusal::code).isEqualTo("DRS-1050");
            assertThat(f.verdict("/api/v1/m/call", null)).isPresent();

            MockHttpServletResponse other = run(f, "/api/v1/elsewhere/x", (rq, rs) -> ((MockHttpServletResponse) rs).setStatus(204));
            assertThat(other.getStatus()).isEqualTo(204);

            ModuleGateFilter plain = new ModuleGateFilter(registry, id -> true, SUBJECT);
            assertThat(plain.verdictOfModule("m")).isEmpty();
        } finally {
            guard.close();
        }
    }

    /**
     * Review S2: between a swap and the unload the registry has forgotten a module whose routes are still mounted (the call guard owns its
     * prefix): its API answers {@code 404 DRS-1025}, never passes without the entitlement check.
     */
    @Test
    void aMountedRouteOfAModuleTheRegistryForgotFailsClosed() throws Exception {
        AccessRegistry registry = mock(AccessRegistry.class);
        when(registry.moduleOfApi(anyString())).thenReturn(Optional.empty());
        when(registry.functionOfApi(anyString())).thenReturn(Optional.empty());
        when(registry.module(anyString())).thenReturn(Optional.empty());
        ModuleCallGuard guard = new ModuleCallGuard(ModuleCallGuard.Settings.defaults());
        try {
            guard.routes("ghost", "/api/v1/ghost");
            ModuleGateFilter f = new ModuleGateFilter(registry, id -> true, () -> guard, SUBJECT, () -> null);
            int[] calls = {0};
            MockHttpServletResponse r = run(f, "/api/v1/ghost/data", (rq, rs) -> calls[0]++);
            assertThat(r.getStatus()).isEqualTo(404);
            assertThat(r.getContentAsString()).contains("\"code\":\"DRS-1025\"", "ghost");
            assertThat(calls[0]).as("the module's route was not reached").isZero();
            assertThat(run(f, "/api/v1/elsewhere/x", (rq, rs) -> ((MockHttpServletResponse) rs).setStatus(204)).getStatus()).isEqualTo(204);
        } finally {
            guard.close();
        }
    }

    private static MockHttpServletResponse run(ModuleGateFilter f, String path, jakarta.servlet.FilterChain chain) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", path);
        req.setRequestURI(path);
        req.setServletPath(path);
        MockHttpServletResponse res = new MockHttpServletResponse();
        f.doFilter(req, res, chain);
        return res;
    }

    private static MockHttpServletResponse run(ModuleGateFilter f, String path) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", path);
        req.setRequestURI(path);
        req.setServletPath(path);
        MockHttpServletResponse res = new MockHttpServletResponse();
        f.doFilter(req, res, new MockFilterChain());
        return res;
    }
}
