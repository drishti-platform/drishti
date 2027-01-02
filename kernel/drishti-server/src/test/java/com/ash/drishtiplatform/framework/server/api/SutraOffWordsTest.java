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
        return new ApiExceptionHandler(sutras, new RefusalLog(LoggerFactory.getLogger(SutraOffWordsTest.class), System::currentTimeMillis, 60_000), rules);
    }

    static String detail(String message, Principal who) {
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        request.setAttribute(Principal.ATTRIBUTE, who);
        return handler().sutra(new SutraException(List.of(new SutraProblem("RCH-2101", message, null))), request).getDetail();
    }

    static void stoppedModule() {
        DrishtiRachana.addFunctions(MODULE, new com.ash.drishtiplatform.rachana.el.FunctionProvider() {
            @Override
            public String source() {
                return "module " + MODULE;
            }

            @Override
            public List<Provided> functions() {
                return List.of(new Provided(FUNCTION, 2, 2, "a, b", "scalar", "a module's function", "", (args, ctx) -> 1));
            }
        }).run();                                                           // started, then stopped: remembered as off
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
}
