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
package com.ash.drishti.engine.source.derived;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * HEAP-vs-DISK parity (i9b D2) on the kernel's own fixtures ({@code src/test/resources/derived-parity}: two derived connectors over stress-result
 * rows, with groups, sums, nested rows, derived fields and sorts): {@code store: heap} and {@code store: disk} serve the same pages, ids and search
 * hits. The same check over every shipped pack lives with the modules' tests ({@code ShippedDerivedStoreParityTest}, drishti-modules-it).
 */
@Tag("module")
@Tag("module-banking")
class DerivedStoreParityTest {

    @Test
    void theFixtureConnectorsServeTheSamePagesFromHeapAndDisk(@TempDir Path tmp) throws Exception {
        Path fixtures = fixtures();
        DerivedParityKit.Committed reader = new DerivedParityKit.Committed(fixtures.resolve("contracts"), fixtures.resolve("data"));
        Set<String> checked = new LinkedHashSet<>();
        List<String> differing = DerivedParityKit.sweep(List.of(fixtures.resolve("pack.yaml")), reader, tmp, checked);
        assertThat(checked).as("derived kinds compared").containsExactlyInAnyOrder("fx-derived/scenario-pnl", "fx-derived/desk-pnl");
        assertThat(differing).as("kinds whose pages differ between store: heap and store: disk").isEmpty();
    }

    private static Path fixtures() throws URISyntaxException {
        return Path.of(DerivedStoreParityTest.class.getResource("/derived-parity/pack.yaml").toURI()).getParent();
    }
}
