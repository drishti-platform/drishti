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
package com.ash.drishti.plugin.demo;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishti.api.DataNode;
import com.ash.drishti.api.EntityRef;
import com.ash.drishti.api.SourceContext;
import com.ash.drishti.common.JsonCodec;
import com.ash.lake.tck.TestRoots;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** Minimal heap: start-up parses no demo document (the search index is the catalogue); the first use of a kind reads that kind. */
class DemoLazyLoadTest {

    @Test
    void startReadsNoDocumentAndFirstUseReadsItsKind() throws Exception {
        JsonCodec codec = new JsonCodec();
        AtomicInteger parsed = new AtomicInteger();
        DemoSourcePlugin plugin = new DemoSourcePlugin();
        plugin.start(new SourceContext() {
            public Map<String, String> settings() {
                return Map.of("dirs", java.nio.file.Path.of(TestRoots.repo(), "examples", "packs", "finance", "samples").toAbsolutePath().toString(), "ticking", "false");
            }

            public DataNode parseJson(InputStream in) throws IOException {
                parsed.incrementAndGet();
                return codec.read(in);
            }

            public ScheduledExecutorService scheduler() {
                return Executors.newSingleThreadScheduledExecutor();
            }
        });
        int atStart = parsed.get();
        assertThat(plugin.loaded("trade")).isFalse();
        assertThat(plugin.loaded("netting-set")).isFalse();
        assertThat(plugin.search("trade", "IRS-48", 5)).isNotEmpty();             // search answers from the catalogue
        assertThat(parsed.get()).isEqualTo(atStart);
        assertThat(plugin.fetch(EntityRef.of("trade", "IRS-48213"))).isPresent();
        assertThat(plugin.loaded("trade")).isTrue();
        assertThat(plugin.loaded("netting-set")).isFalse();                       // only the asked kind
        assertThat(parsed.get()).isGreaterThan(atStart);
    }
}
