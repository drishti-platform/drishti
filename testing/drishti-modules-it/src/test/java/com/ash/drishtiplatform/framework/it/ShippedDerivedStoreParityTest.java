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

import com.ash.drishtiplatform.framework.engine.source.derived.DerivedParityKit;
import com.ash.drishtiplatform.lake.tck.TestRoots;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * HEAP-vs-DISK parity (i9b D2) of every derived connector the shipped packs declare, built over the committed test data once with
 * {@code store: heap} and once with {@code store: disk}: the same pages, ids and search hits. The kernel's own check, on fixtures, is
 * {@code DerivedStoreParityTest} (drishti-engine); this one reads the modules and so lives with the modules' tests.
 */
@Tag("kernel")
class ShippedDerivedStoreParityTest {

    @Test
    void everyShippedDerivedConnectorServesTheSamePagesFromHeapAndDisk(@TempDir Path tmp) throws Exception {
        Path repo = repo();
        DerivedParityKit.Committed reader = new DerivedParityKit.Committed(repo.resolve("modules"), repo.resolve("data/testdata"));
        Set<String> checked = new LinkedHashSet<>();
        List<String> differing = DerivedParityKit.sweep(packFiles(repo), reader, tmp, checked);
        // the stock modules' four (us-equities, world-economy, gleif x2); the banking packs' derived connectors left with the banking module
        assertThat(checked).as("derived connectors with committed rows").hasSizeGreaterThanOrEqualTo(4);
        assertThat(differing).as("kinds whose pages differ between store: heap and store: disk").isEmpty();
    }

    /** The repository: the first folder up from the lake test root with {@code data/testdata}. */
    private static Path repo() {
        Path p = Path.of(TestRoots.repo()).toAbsolutePath();
        while (p != null && !Files.isDirectory(p.resolve("data/testdata"))) {
            p = p.getParent();
        }
        assertThat(p).as("the repository with data/testdata").isNotNull();
        return p;
    }

    private static List<Path> packFiles(Path repo) throws Exception {
        List<Path> out = new ArrayList<>();
        try (Stream<Path> s = Files.walk(repo.resolve("modules"), 4)) {
            s.filter(f -> f.getFileName().toString().equals("pack.yaml") && f.getParent().getParent().getFileName().toString().equals("packs")).forEach(out::add);
        }
        out.add(repo.resolve("examples/packs/finance/pack.yaml"));
        return out.stream().sorted().toList();
    }
}
