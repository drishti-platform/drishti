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
package com.ash.drishtiplatform.framework.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Guard (i10 W3, API split item 1): the host core (the engine jar loader, the sessions, the budgets, admission, the watchdog, the answer cache) is
 * ONE: {@code engine-host} of the drishti-api repository ({@code com.ash.drishtiplatform.api.engine.host}). The framework's
 * {@code kernel/drishti-engine-host} holds binding code only: the lake inputs, the row rules and masks, the output store, the engine files'
 * wiring to the kernel's data. It declares no loader, no session and no budget of its own, and no class loader.
 */
@Tag("kernel")
class EngineHostBindingOnlyTest {

    private static final String MODULE = "kernel/drishti-engine-host/src/main/java/";
    /** A type declared here whose name says it is the host core's work (a second loader, session or budget). */
    private static final Pattern CORE_TYPE = Pattern.compile("(?m)\\b(?:class|interface|record|enum)\\s+(\\w*(?:Loader|Session|Budget|Admission|Watchdog)\\w*)\\b");
    /** A class loader of our own. */
    private static final Pattern OWN_LOADER = Pattern.compile("\\bextends\\s+(?:java\\.net\\.)?(?:URLClassLoader|ClassLoader|SecureClassLoader)\\b");

    /** The offences in one source: a declared core type, or a class loader subclass. */
    static List<String> offences(String rel, String code) {
        List<String> out = new ArrayList<>();
        Matcher m = CORE_TYPE.matcher(code);
        while (m.find()) {
            out.add(rel + " declares " + m.group(1) + ": the loader, session and budget code is engine-host's (drishti-api)");
        }
        if (OWN_LOADER.matcher(code).find()) {
            out.add(rel + " defines a class loader: opening engine jars is engine-host's (drishti-api)");
        }
        return out;
    }

    @Test
    void theEngineHostModuleHoldsBindingCodeOnly() {
        List<String> out = new ArrayList<>();
        var sources = GuardSources.main(rel -> rel.startsWith(MODULE));
        assertThat(sources).as("the module's sources are found").isNotEmpty();
        for (GuardSources.Source s : sources) {
            out.addAll(offences(s.rel(), s.code()));
        }
        assertThat(out).isEmpty();
    }

    @Test
    void theScanSeesWhatItShould() {
        assertThat(offences("A.java", "final class EngineSessionPool {")).hasSize(1);
        assertThat(offences("A.java", "class MyBudget implements Runnable {")).hasSize(1);
        assertThat(offences("A.java", "final class L extends URLClassLoader {")).hasSize(1);
        assertThat(offences("A.java", "final class LakeInputs {  Budget b; }")).isEmpty();
    }
}
