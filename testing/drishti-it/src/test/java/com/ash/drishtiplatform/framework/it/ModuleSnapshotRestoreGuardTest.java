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
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Test isolation of the live module snapshot (i9f MM05b review, fix 4; KERNEL_AND_MODULES.md 4.2): the holder is one per JVM and every
 * Spring context of a test fork reads it, so a test that boots modules in the JVM on the process's holder (a {@code bootModules}, a
 * {@code ModuleBoot.remember}, the process's writer {@code ModuleSnapshots.process()}) carries {@code @ExtendWith(ModuleSnapshotRestore.class)},
 * which restores the holder after each test. A test on its own {@code new ModuleHomes.Holder()} needs nothing. A Spring context's own start
 * is not such a boot: its cached context keeps reading the holder, so it is never restored under it.
 */
@Tag("kernel")
class ModuleSnapshotRestoreGuardTest {

    static final Pattern BOOTS = Pattern.compile("\\bbootModules\\s*\\(|\\bModuleBoot\\s*\\.\\s*remember\\s*\\(|\\bModuleSnapshots\\s*\\.\\s*process\\s*\\(");

    static final Pattern CARRIES = Pattern.compile("@ExtendWith\\s*\\([^)]*\\bModuleSnapshotRestore\\s*\\.\\s*class");

    /** The extension itself. */
    static final String EXTENSION = "kernel/drishti-module-runtime/src/test/java/com/ash/drishtiplatform/framework/module/runtime/ModuleSnapshotRestore.java";

    @Test
    void everyTestThatBootsModulesInTheJvmRestoresTheSnapshot() {
        List<String> missing = new ArrayList<>();
        int boots = 0;
        for (GuardSources.Source s : GuardSources.text(".java", r -> r.contains("/src/test/java/") && !r.equals(EXTENSION))) {
            String code = GuardSources.blankComments(s.code());
            if (BOOTS.matcher(code).find()) {
                boots++;
                if (!CARRIES.matcher(code).find()) {
                    missing.add(s.rel() + ": boots modules in the JVM; add @ExtendWith(ModuleSnapshotRestore.class) (drishti-module-runtime test-jar)");
                }
            }
        }
        assertThat(boots).as("the guard sees the tests that boot modules").isPositive();
        assertThat(missing).as("tests that boot modules on the process's holder without restoring it").isEmpty();
    }
}
