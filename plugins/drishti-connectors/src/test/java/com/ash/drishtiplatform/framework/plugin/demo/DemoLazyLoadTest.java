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
package com.ash.drishtiplatform.framework.plugin.demo;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import com.ash.drishtiplatform.lake.tck.TestRoots;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Minimal heap: start-up parses no demo document (the search index is the catalogue); the first use of a kind reads that kind. */
@Tag("kernel")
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
        assertThat(plugin.fetch(EntityRef.of("trade", "IRS-48213"))).isPresent();
        assertThat(plugin.loaded("trade")).isTrue();
        assertThat(plugin.loaded("netting-set")).isFalse();                       // only the asked kind
        assertThat(parsed.get()).isGreaterThan(atStart);
    }

    @Test
    void aCatalogueEntryWithoutADocumentStaysOutOfSearch(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        java.nio.file.Files.writeString(dir.resolve("catalog.jsonl"),
                "{\"kind\":\"thing\",\"id\":\"T-1\",\"title\":\"T-1\",\"subtitle\":\"has a document\"}\n"
                + "{\"kind\":\"thing\",\"id\":\"T-2\",\"title\":\"T-2\",\"subtitle\":\"has none\"}\n");
        java.nio.file.Files.writeString(dir.resolve("thing.jsonl"),
                "{\"id\":\"T-1\",\"_meta\":{\"source\":\"s\",\"generation\":1,\"live\":false}}\n");
        JsonCodec codec = new JsonCodec();
        DemoSourcePlugin plugin = new DemoSourcePlugin();
        plugin.start(new SourceContext() {
            public Map<String, String> settings() {
                return Map.of("dirs", dir.toString(), "ticking", "false");
            }

            public DataNode parseJson(InputStream in) throws IOException {
                return codec.read(in);
            }

            public ScheduledExecutorService scheduler() {
                return Executors.newSingleThreadScheduledExecutor();
            }
        });
        assertThat(plugin.loaded("thing")).isFalse();
        assertThat(plugin.search("thing", "", 10)).extracting(h -> h.ref().id()).containsExactly("T-1");
        assertThat(plugin.search(null, "T-", 10)).extracting(h -> h.ref().id()).containsExactly("T-1");
    }
}
