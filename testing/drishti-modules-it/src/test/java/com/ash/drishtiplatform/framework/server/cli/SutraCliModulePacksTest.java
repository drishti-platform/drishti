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
package com.ash.drishtiplatform.framework.server.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.lake.tck.TestRoots;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The shipped modules' packs, through the {@code sutra} command line (a test that opens the modules folder lives here, not in the kernel's own tests). */
@Tag("kernel")
class SutraCliModulePacksTest {
    private static final Path ROOT = Path.of(TestRoots.repo());

    /**
     * The shipped External Data module's packs lint clean, through one launch (the command line names the packs, so the launcher loads it with its
     * own formats and fragments: the test's context holds only the workplan pack). Last, like the other launcher tests.
     */
    @Test
    void launcherLintsEveryExternalDataPack() throws IOException {
        List<Path> packs;
        try (Stream<Path> s = Files.list(ROOT.resolve("modules/external_data/packs"))) {
            packs = s.filter(p -> Files.isRegularFile(p.resolve("pack.yaml"))).sorted().toList();
        }
        assertThat(packs).as("External Data packs").hasSizeGreaterThanOrEqualTo(5);
        List<String> args = new ArrayList<>(List.of("sutra", "lint"));       // one launch for all: the launcher loads every pack the command line names
        packs.forEach(p -> args.add(p.toString()));
        // the build's test JVM enables the finance pack (surefire: drishti.packs.enabled=finance) and the launcher adds the packs of the command line to the enabled
        // ones; finance and us-equities both define the IDX mnemonic, so us-equities (and its formats margin1, growth1) did not load. The real command line has
        // no finance pack on: the launch here starts from none too.
        String packsWas = System.getProperty("drishti.packs.enabled");
        System.setProperty("drishti.packs.enabled", "");
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try {
            assertThat(CliLauncher.launch(com.ash.drishtiplatform.framework.server.SutraCliApplication.class, args.toArray(String[]::new), new PrintStream(o, true), new PrintStream(o, true)))
                    .as(o.toString()).isZero();
        } finally {
            if (packsWas == null) {
                System.clearProperty("drishti.packs.enabled");
            } else {
                System.setProperty("drishti.packs.enabled", packsWas);
            }
        }
    }
}
