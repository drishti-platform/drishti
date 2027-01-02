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
package com.ash.drishtiplatform.framework.server.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import com.ash.drishtiplatform.framework.server.rachana.RachanaAsCaller;
import com.ash.drishtiplatform.rachana.SutraException;
import com.ash.drishtiplatform.rachana.SutraProblem;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

/**
 * A stopped module is named as off only to whom it is theirs (modules just work); to anyone else its functions are plain unknown functions,
 * as functions that never existed, whether the problem said "unknown function" or already said the module is off.
 */
@Tag("kernel")
class SutraOffWordsTest {

    static final String MODULE = "vaultmod";
    static final String FUNCTION = "vaultsecretfn";
    static final Principal OUTSIDER = new Principal("outsider", List.of());
    static final Principal INSIDER = new Principal("insider", List.of());

    @AfterEach
    void reset() {
        DrishtiRachana.reset();
    }

    static ApiExceptionHandler handler() {
        SutraRegistry sutras = mock(SutraRegistry.class);
        when(sutras.relative(anyList())).thenAnswer(i -> i.getArgument(0));
        RachanaAsCaller rules = mock(RachanaAsCaller.class);
        when(rules.entitledTo(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(i -> ((Principal) i.getArgument(0)).user().equals(INSIDER.user()) || !MODULE.equals(i.getArgument(1)));
        when(rules.usesModule(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(i -> ((Principal) i.getArgument(0)).user().equals(INSIDER.user()) || !MODULE.equals(i.getArgument(1)));
        return new ApiExceptionHandler(sutras, new RefusalLog(LoggerFactory.getLogger(SutraOffWordsTest.class), System::currentTimeMillis, 60_000), rules);
    }

    static String detail(String message, Principal who) {
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        request.setAttribute(Principal.ATTRIBUTE, who);
        return handler().sutra(new SutraException(List.of(new SutraProblem("RCH-2101", message, null))), request).getDetail();
    }

    static void stoppedModule() {
        startedModule().run();                                              // started, then stopped: remembered as off
    }

    static Runnable startedModule() {
        return DrishtiRachana.addFunctions(MODULE, new com.ash.drishtiplatform.rachana.el.FunctionProvider() {
            @Override
            public String source() {
                return "module " + MODULE;
            }

            @Override
            public List<Provided> functions() {
                return List.of(new Provided(FUNCTION, 2, 2, "a, b", "scalar", "a module's function", "", (args, ctx) -> 1));
            }
        });
    }

    @Test
    void theEntitledCallerReadsTheModuleAsOffAndAnyoneElseAsAnUnknownFunction() {
        String unknown = "expression '" + FUNCTION + "(1)': unknown function '" + FUNCTION + "'";
        String never = detail(unknown, OUTSIDER);                          // no module ever had it
        stoppedModule();
        String outsider = detail(unknown, OUTSIDER);
        assertThat(outsider).as("as a function that never existed").isEqualTo(never).doesNotContain(MODULE).doesNotContain("is off");
        assertThat(detail(unknown, INSIDER)).as("modules just work for whom it is theirs").contains("is off: its module '" + MODULE + "' is not running");
    }

    @Test
    void wordsThatAlreadyNameTheModuleAsOffAreSaidAsUnknownToAnyoneElse() {
        stoppedModule();
        String off = "expression '" + FUNCTION + "(1)': the function '" + FUNCTION + "' is off: its module '" + MODULE + "' is not running on this server";
        assertThat(detail(off, OUTSIDER)).doesNotContain(MODULE).contains("unknown function '" + FUNCTION + "'");
        assertThat(detail(off, INSIDER)).contains("is off: its module '" + MODULE + "'");
        var request = new org.springframework.mock.web.MockHttpServletRequest();                 // no caller: nobody is entitled
        assertThat(handler().sutra(new SutraException(List.of(new SutraProblem("RCH-2101", off, null))), request).getDetail()).doesNotContain(MODULE);
    }

    static String detail(SutraException e, Principal who) {
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        if (who != null) {
            request.setAttribute(Principal.ATTRIBUTE, who);
        }
        return handler().sutra(e, request).getDetail();
    }

    @Test
    void aListOfKnownNamesFromTheSharedCompilerNamesNoFunctionOfAModuleTheCallerMayNotUse() {
        Runnable stop = startedModule();
        try {
            SutraRegistry global = mock(SutraRegistry.class, org.mockito.Mockito.withSettings().defaultAnswer(org.mockito.Mockito.CALLS_REAL_METHODS));
            String yaml = "rachana: 1.9\nsutra: probe\nversion: 1\nmatch: { kind: pos }\npanels:\n  - { id: m, kind: metric, title: M, value: \"nosuchfn(1)\" }\n";
            SutraException e = org.assertj.core.api.Assertions.catchThrowableOfType(SutraException.class, () -> global.check(yaml, DrishtiRachana.current()));
            assertThat(e.getMessage()).as("the shared compiler lists every function").contains(FUNCTION);
            assertThat(detail(e, OUTSIDER)).contains("unknown function 'nosuchfn'").contains("abs").doesNotContain(FUNCTION);
            assertThat(detail(e, null)).as("no caller: closed").doesNotContain(FUNCTION);
            assertThat(detail(e, INSIDER)).contains(FUNCTION);
            String words = "unknown function 'vaultsecretfm'; did you mean vaultsecretfn?; known: abs, " + FUNCTION + ", zeta at 3";
            assertThat(detail(words, OUTSIDER)).isEqualTo(detail("unknown function 'vaultsecretfm'; known: abs, zeta at 3", OUTSIDER));
        } finally {
            stop.run();
        }
    }

    @Test
    void anExpressionRefusedByAnotherRouteListsNoFunctionOfAModuleTheCallerMayNotUse() {
        Runnable stop = startedModule();
        try {
            String words;
            try {
                com.ash.drishtiplatform.framework.rachana.LiveCompiler.current().compile("nosuchfn($.a)");
                throw new AssertionError("compiled");
            } catch (RuntimeException e) {
                words = "cannot read the path 'x': " + e.getMessage();        // as the history route says it
            }
            assertThat(words).as("the shared compiler lists every function").contains(FUNCTION);
            var d = new com.ash.drishtiplatform.api.error.DrishtiException(com.ash.drishtiplatform.api.error.ErrorCode.BAD_REQUEST, words);
            var outsider = new org.springframework.mock.web.MockHttpServletRequest();
            outsider.setAttribute(Principal.ATTRIBUTE, OUTSIDER);
            var insider = new org.springframework.mock.web.MockHttpServletRequest();
            insider.setAttribute(Principal.ATTRIBUTE, INSIDER);
            try {
                org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(new org.springframework.web.context.request.ServletRequestAttributes(outsider));
                assertThat(handler().drishti(d).getDetail()).contains("unknown function 'nosuchfn'").contains("abs").doesNotContain(FUNCTION);
                org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(new org.springframework.web.context.request.ServletRequestAttributes(insider));
                assertThat(handler().drishti(d).getDetail()).contains(FUNCTION);
            } finally {
                org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
            }
        } finally {
            stop.run();
        }
    }
}
