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
package com.ash.drishtiplatform.framework.server;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.lifecycle.PackReloader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * A pack the site names that no layer has (i9b item 12, BrokenPartsStartTest's {@code zz-nowhere}): the start reports it (Health:
 * {@code packsNotLoaded}), and so does every reconcile after it: the pack retry, Admin's "Retry now", the folder watch. It was dropped at the
 * first reconcile (no layer, never loaded: nothing put back), so a Health read after the first retry of another refused pack missed it; and
 * the problems were cleared before they were put back, so a read in between saw none at all.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.packs.dir=${drishti.test.dir}/pack-nowhere/packs",
        "drishti.packs.installed-dir=${drishti.test.dir}/pack-nowhere/installed",
        "drishti.packs.overlay=${drishti.test.dir}/pack-nowhere/added.yaml",
        "drishti.sources.connectors-dir=${drishti.test.dir}/pack-nowhere/connectors",
        "drishti.packs.samples-file=${drishti.test.dir}/pack-nowhere/samples-mode",
        "drishti.sources.plugins.demo.settings.ticking=false", "drishti.packs.enabled=alpha,zz-nowhere",
        "drishti.packs.watch=poll", "drishti.packs.poll=200ms", "drishti.packs.reload-debounce=100ms",
        "drishti.retry.packs.initial=300ms", "drishti.retry.packs.max=1s", "drishti.retry.packs.jitter=0",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/packnowhere-${random.uuid}/identity.db"})
class PackNoLayerHasTest {

    static {
        try {
            Path root = com.ash.drishtiplatform.framework.server.TestRun.dir("pack-nowhere");   // its own folder, named in the properties above
            Path pack = Files.createDirectories(root.resolve("packs").resolve("alpha"));
            Files.writeString(pack.resolve("pack.yaml"), "pack: alpha\nversion: 1.0.0\ntitle: Alpha\nkinds: [thing]\n"
                    + "mnemonics:\n  ALP: {kind: thing, label: Alpha}\n");
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @Autowired PackRegistry registry;
    @Autowired PackReloader reloader;

    @Test
    void aPackNoLayerHasStaysReportedAfterEveryReconcileAndNeverBlinks() throws Exception {
        assertThat(registry.problems()).as("the start reports it").containsKey("zz-nowhere");
        AtomicBoolean stop = new AtomicBoolean();
        AtomicInteger blinks = new AtomicInteger();
        Thread reader = Thread.ofPlatform().name("health-reader").start(() -> {      // as Health reads: a copy of the map, any time
            while (!stop.get()) {
                if (!java.util.Map.copyOf(registry.problems()).containsKey("zz-nowhere")) {
                    blinks.incrementAndGet();
                }
            }
        });
        try {
            for (int i = 0; i < 25; i++) {
                reloader.retryNow("test");                                     // a reconcile, as the retry and the watch run one
                assertThat(registry.problems()).as("after reconcile " + i).containsKey("zz-nowhere");
            }
        } finally {
            stop.set(true);
            reader.join();
        }
        assertThat(blinks.get()).as("reads that saw no zz-nowhere while reconciles ran").isZero();
        assertThat(registry.problems().get("zz-nowhere")).as("the words name where it was looked for").contains("zz-nowhere").contains("DRS-1041");
        assertThat(registry.packs().stream().map(com.ash.drishtiplatform.framework.packs.Pack::name)).contains("alpha").doesNotContain("zz-nowhere");
    }
}
