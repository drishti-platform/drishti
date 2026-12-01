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
package com.ash.drishti.it;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Microkernel guards MK-G4, MK-G7 and MK-G12 (docs/plans/I9B_MICROKERNEL_REVIEW.md section 3): one launcher, one mapper and one budget,
 * one discovery. Each has a shrinking baseline ({@code guards/<id>.baseline}, see {@link GuardBaseline}).
 */
class MicrokernelLauncherAndMemoryGuardsTest {

    /** Where the one launcher will live (step 7): com.ash.engine.host.process. */
    private static boolean supervisor(String rel) {
        return rel.contains("/com/ash/engine/host/process/");
    }

    /** MK-G4: a process starts only in the one supervisor; the Python and Java settings are read only where they are resolved. */
    @Test
    void g4OneLauncher() {
        Map<String, Pattern> kinds = Map.of(
                "ProcessBuilder.<init>", Pattern.compile("\\bnew\\s+ProcessBuilder\\s*\\("),
                "Runtime.exec", Pattern.compile("\\bRuntime\\s*\\.\\s*getRuntime\\s*\\(\\s*\\)\\s*\\.\\s*exec\\s*\\("));
        Set<String> found = new TreeSet<>(GuardSources.hits(GuardSources.main(r -> true), kinds, MicrokernelLauncherAndMemoryGuardsTest::supervisor));
        Map<String, Pattern> settings = Map.of(
                "drishti.python", Pattern.compile("\"drishti\\.python\""),
                "DRISHTI_PYTHON", Pattern.compile("\"DRISHTI_PYTHON\""),
                "JAVA_HOME", Pattern.compile("\"JAVA_HOME\""));
        found.addAll(GuardSources.hits(GuardSources.main(r -> true), settings,
                r -> supervisor(r) || GuardSources.name(r).equals("PythonSetting.java")));
        // tools: find_java, find_jar, find_python only in javacmd.py
        Pattern finder = Pattern.compile("(?m)^\\s*def\\s+(find_java|find_jar|find_python)\\b");
        for (GuardSources.Source s : GuardSources.text(".py", r -> r.startsWith("tools/") && !r.equals("tools/javacmd.py")
                && !r.contains("/tests/") && !GuardSources.name(r).startsWith("test_") && !GuardSources.name(r).equals("conftest.py"))) {
            Matcher m = finder.matcher(s.code());
            while (m.find()) {
                found.add(s.rel() + " : def " + m.group(1));
            }
        }
        GuardBaseline.check("mk-g4", "a process is started only by the one supervisor; the Python and Java settings are read only in PythonSetting and the supervisor; find_java/find_jar/find_python only in tools/javacmd.py", found);
    }

    /** MK-G7: files are mapped only by FileMaps; the heap is read only by MemoryBudget. */
    @Test
    void g7OneMapperOneBudget() {
        Map<String, Pattern> mapping = Map.of(
                "FileChannel.map", Pattern.compile("\\bMapMode\\b"),
                "invokeCleaner", Pattern.compile("\\binvokeCleaner\\b"),
                "Arena", Pattern.compile("\\bArena\\b"));
        Set<String> found = new TreeSet<>(GuardSources.hits(GuardSources.main(r -> true), mapping,
                r -> GuardSources.name(r).equals("FileMaps.java") || GuardSources.name(r).equals("KeptImage.java")));
        Map<String, Pattern> budget = Map.of("Runtime.maxMemory", Pattern.compile("\\.\\s*maxMemory\\s*\\(\\s*\\)"));
        found.addAll(GuardSources.hits(GuardSources.main(r -> true), budget, r -> GuardSources.name(r).equals("MemoryBudget.java")));
        GuardBaseline.check("mk-g7", "a file is mapped only in FileMaps and the image file class; the heap size is read only in MemoryBudget", found);
    }

    /** MK-G12: one discovery: an engine's registration and class loading only in EngineJar, module finding only in ModuleDiscovery. */
    @Test
    void g12OneDiscovery() {
        Map<String, Pattern> engines = Map.of(
                "engine service file", Pattern.compile("META-INF/services/com\\.ash\\.engine\\.Engine"),
                "ServiceLoader<Engine>", Pattern.compile("\\bServiceLoader\\s*\\.\\s*load\\s*\\(\\s*(?:com\\.ash\\.engine\\.)?Engine\\.class"));
        Set<String> found = new TreeSet<>(GuardSources.hits(GuardSources.main(r -> true), engines, r -> GuardSources.name(r).equals("EngineJar.java")));
        Map<String, Pattern> modules = Map.of(
                "ServiceLoader<DrishtiModule>", Pattern.compile("\\bServiceLoader\\s*\\.\\s*load\\s*\\(\\s*DrishtiModule\\.class"),
                "module.yaml", Pattern.compile("\"module\\.yaml\""));
        found.addAll(GuardSources.hits(GuardSources.main(r -> true), modules, r -> GuardSources.name(r).equals("ModuleDiscovery.java")));
        GuardBaseline.check("mk-g12", "an engine is found and loaded only in EngineJar, a module is found only in ModuleDiscovery", found);
    }
}
