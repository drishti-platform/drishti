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
package com.ash.drishtiplatform.framework.rachana;

import com.ash.drishtiplatform.lake.tck.TestRoots;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Every pack's Sutras load with no problems, each pack with the Drishti UI kit (config/ui-kit, loaded whatever packs are enabled) and
 * with the packs it extends (the loader's one rule: a pack comes with its parents, as a source-system pack comes with trading, whose
 * deal-ticket fragments it uses): grammar, expressions and unique name@version.
 */
@Tag("kernel")
class PackSutrasTest {

    static final Path KIT = Path.of(TestRoots.repo(), "config", "ui-kit");

    static Stream<Path> packs() throws Exception {
        try (Stream<Path> s = com.ash.drishtiplatform.framework.common.resolution.ConfigResolution.repository(Path.of(TestRoots.repo(), "config", "packs").toAbsolutePath().normalize().getParent().getParent()).packDirs().stream()) {
            return s.filter(p -> Files.isDirectory(p.resolve("sutras"))).sorted().toList().stream();
        }
    }

    /** The pack's own folder first, then the packs it extends, parents of parents included (pack.yaml: extends). */
    static List<Path> withParents(Path pack) throws Exception {
        java.util.Map<String, Path> byName = new java.util.LinkedHashMap<>();
        try (Stream<Path> all = com.ash.drishtiplatform.framework.common.resolution.ConfigResolution.repository(Path.of(TestRoots.repo(), "config", "packs").toAbsolutePath()
                .normalize().getParent().getParent()).packDirs().stream()) {
            all.forEach(p -> byName.put(p.getFileName().toString(), p));
        }
        List<Path> out = new java.util.ArrayList<>();
        java.util.ArrayDeque<Path> todo = new java.util.ArrayDeque<>(List.of(pack));
        while (!todo.isEmpty()) {
            Path p = todo.poll();
            if (out.contains(p)) {
                continue;
            }
            out.add(p);
            boolean in = false;
            for (String line : Files.readAllLines(p.resolve("pack.yaml"))) {
                String t = line.strip();
                if (line.startsWith("extends:")) {
                    in = true;
                    String inline = t.substring("extends:".length()).replaceAll("[\\[\\]]", "").strip();
                    for (String n : inline.split(",")) {
                        if (byName.containsKey(n.strip())) {
                            todo.add(byName.get(n.strip()));
                        }
                    }
                } else if (in && t.startsWith("- ")) {
                    if (byName.containsKey(t.substring(2).strip())) {
                        todo.add(byName.get(t.substring(2).strip()));
                    }
                } else if (in && !t.isEmpty() && !t.startsWith("#")) {
                    in = false;
                }
            }
        }
        return out;
    }

    @AfterEach
    void noKit() {
        com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().kit(null);
        com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().load(List.of());
        com.ash.drishtiplatform.framework.rachana.DrishtiRachana.prepareFormats(List.of()).run();
    }

    @ParameterizedTest
    @MethodSource("packs")
    void packSutrasLoadWithoutProblemsWithTheUiKitAndNoOtherPack(Path pack) throws Exception {
        List<Path> folders = withParents(pack).stream().map(p -> p.resolve("sutras")).filter(Files::isDirectory).toList();
        long files = 0;
        for (Path f : folders) {
            try (Stream<Path> s = Files.walk(f)) {
                files += s.filter(p -> p.toString().endsWith(".sutra.yaml")).count();
            }
        }
        com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().kit(KIT);
        // the packs' own format names (config/formats.yaml), as the server reads them: a Sutra at level 1.4 or later names only known formats
        com.ash.drishtiplatform.framework.rachana.DrishtiRachana.prepareFormats(withParents(pack).stream().map(p -> p.resolve("config").resolve("formats.yaml"))
                .filter(Files::isRegularFile).map(Path::toString).toList()).run();
        try (SutraRegistry r = new SutraRegistry(new RachanaProperties(folders.stream().map(Path::toString).toList(), false,
                null, null, null, null, null, null, null, null), com.ash.drishtiplatform.framework.rachana.LiveCompiler.current())) {
            assertThat(r.problems()).as(pack.getFileName() + " problems").isEmpty();
            assertThat(r.all()).hasSize((int) files);
            assertThat(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().find("series-line@1")).as("the kit's fragments load with " + pack.getFileName()).isPresent();
            assertThat(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().clashes()).as(pack.getFileName() + " names no block like a kit fragment").isEmpty();
        }
    }
}
