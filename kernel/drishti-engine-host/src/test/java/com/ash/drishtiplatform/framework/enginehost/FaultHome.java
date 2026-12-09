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
package com.ash.drishtiplatform.framework.enginehost;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.testkit.EngineFaultJar;
import com.ash.drishtiplatform.api.engine.Answer;
import com.ash.drishtiplatform.api.engine.Tables;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * What the fault-engine tests of the host share: a home holding the test-only fault engines' JAR ({@link EngineFaultJar}) and their engine
 * files, a host over it, asks of the neighbour and of the faulty engine, and bounded waits (a test that proves a hang never hangs itself).
 */
final class FaultHome {

    static final ViewerAccess ANN = Fixtures.viewer("ann", Map.of(), Set.of());

    private FaultHome() {
    }

    /** A home with the fault JAR and the engine files of both engines, each with start bound {@code startTimeoutSeconds}. */
    static EngineHostSettings home(Path root, int startTimeoutSeconds) throws IOException {
        EngineFaultJar.build(Files.createDirectories(root.resolve("lib/engines")));
        Path config = Files.createDirectories(root.resolve("config/engines"));
        for (String id : List.of(EngineFaultJar.FAULTY, EngineFaultJar.NEIGHBOUR)) {
            Files.writeString(config.resolve(id + ".yaml"), EngineFaultJar.engineFile(id, startTimeoutSeconds));
        }
        return EngineHostSettings.of(k -> null, root, root.resolve("config"), root.resolve("data"));
    }

    static EngineHost host(EngineHostSettings s) {
        return Fixtures.host(s, Fixtures.items());
    }

    /** The ask of the fault engines' one output with {@code fault}. */
    static HostedEngine.Ask ask(String fault) {
        return new HostedEngine.Ask(List.of("result"), Map.of("fault", fault), Map.of(), null, false);
    }

    /** The one row's WHAT of an answer of the fault engines. */
    static String what(Answer a) {
        return String.valueOf(Tables.rows(a.table("result")).get(0)[0]);
    }

    /** A daemon thread pool: a hung call of a red test never keeps the JVM alive. */
    static ExecutorService daemons() {
        return Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "fault-test");
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * Waits {@code seconds} for {@code call}; a red test fails here in words instead of hanging. The error says what the bound
     * proved ({@code because}).
     */
    static <T> T within(ExecutorService pool, int seconds, String because, java.util.concurrent.Callable<T> call) throws Exception {
        Future<T> f = pool.submit(call);
        try {
            return f.get(seconds, TimeUnit.SECONDS);
        } catch (TimeoutException late) {
            throw new AssertionError("still running after " + seconds + " s: " + because);
        } catch (ExecutionException e) {
            Throwable c = e.getCause();
            if (c instanceof Exception x) {
                throw x;
            }
            throw e;
        }
    }

    /**
     * Ends a test's pool (the one interrupt a late hung thread gets frees an engine's hang) and closes the host on a thread of its own, bounded:
     * a red test's host may still hold its lock.
     */
    static void end(ExecutorService pool, EngineHost host) {
        pool.shutdownNow();
        Thread closer = new Thread(host::close, "fault-test-close");
        closer.setDaemon(true);
        closer.start();
        try {
            closer.join(20_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    static void assertRunning(HostedEngine h) {
        assertThat(h.state()).as(h.id() + ": " + h.words()).isEqualTo("running");
    }
}
