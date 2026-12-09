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
package com.ash.drishtiplatform.framework.server.modules.host;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import com.ash.drishtiplatform.framework.rachana.LiveCompiler;
import com.ash.drishtiplatform.framework.rachana.RachanaProperties;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Studio preview path ({@code SutraRegistry.check}, which {@code POST /studio/preview} calls) accepts the kernel's host kinds: the registry is
 * built before the kinds join, as in a running server (a bean is made before KernelHostKinds starts, and a module starts later still), so it must
 * read the instance now and not the one it was made on.
 */
@Tag("kernel")
class StudioSeesKernelHostKindsTest {

    private static final String SUTRA = """
            rachana: 1.4
            sutra: tool-surface
            version: 1
            match: { kind: trade, priority: 1 }
            title: { id: "'Tool'" }
            panels:
              - { id: r, kind: bi.report, report: daily }
              - { id: d, kind: bi.designer }
              - { id: w, kind: pivot.workbench, table: trades, rows: [ DESK ] }
            """;

    private boolean heldBefore;

    /** {@code DrishtiRachana.reset()} wipes the JVM's host kinds: a server of an earlier test (a cached Spring context) holds them, so they go back after. */
    @BeforeEach
    void noteTheKinds() {
        heldBefore = DrishtiRachana.hostKinds().stream().anyMatch(k -> k.kind().equals("bi.report"));
    }

    @AfterEach
    void putTheKindsBack() {
        if (heldBefore && DrishtiRachana.hostKinds().stream().noneMatch(k -> k.kind().equals("bi.report"))) {
            new KernelHostKinds().join();                     // absent: joins afresh as one holder, the cached server's own; its leave takes them out as before
        }
    }

    @Test
    void aRegistryMadeBeforeTheKindsJoinPreviewsThem(@TempDir Path dir) {
        DrishtiRachana.reset();
        RachanaProperties props = new RachanaProperties(List.of(dir.toString()), false, Duration.ofMillis(50), null, null, null, null, null, null, null);
        try (SutraRegistry registry = new SutraRegistry(props, LiveCompiler.of(new com.ash.drishtiplatform.rachana.el.ElCompiler()))) {
            KernelHostKinds kinds = new KernelHostKinds();
            kinds.join();
            try {
                assertThat(registry.check(SUTRA).panels()).hasSize(3);
            } finally {
                kinds.leave();
            }
        }
    }

    @Test
    void aStoredSutraThatPlacesAKernelKindParsesOnceTheKindsJoin(@TempDir Path dir) throws Exception {
        DrishtiRachana.reset();
        java.nio.file.Files.writeString(dir.resolve("tool-surface.v1.sutra.yaml"), SUTRA);
        RachanaProperties props = new RachanaProperties(List.of(dir.toString()), false, Duration.ofMillis(50), null, null, null, null, null, null, null);
        try (SutraRegistry registry = new SutraRegistry(props, LiveCompiler.of(new com.ash.drishtiplatform.rachana.el.ElCompiler()))) {
            assertThat(registry.problems()).as("the initial load runs before the kinds join").isNotEmpty();
            assertThat(registry.get("tool-surface", 1)).isEmpty();
            KernelHostKinds kinds = new KernelHostKinds();
            kinds.join();
            try {
                assertThat(registry.problems()).isEmpty();
                assertThat(registry.get("tool-surface", 1)).isPresent();
            } finally {
                kinds.leave();
            }
            assertThat(registry.problems()).as("and a problem again when the kinds leave (the last good Sutra stays served)").isNotEmpty();
        }
    }
}
