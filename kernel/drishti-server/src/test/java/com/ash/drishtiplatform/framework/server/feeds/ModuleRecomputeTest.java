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
package com.ash.drishtiplatform.framework.server.feeds;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.compute.ComputeEngine;
import com.ash.drishtiplatform.api.compute.EngineInputs;
import com.ash.drishtiplatform.api.compute.EngineManifest;
import com.ash.drishtiplatform.api.compute.EngineProgress;
import com.ash.drishtiplatform.api.compute.EngineRequest;
import com.ash.drishtiplatform.api.compute.EngineResult;
import com.ash.drishtiplatform.api.compute.Viewer;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.RequestClass;
import com.ash.drishtiplatform.framework.compute.reactive.JavaRunner;
import com.ash.drishtiplatform.framework.compute.reactive.ReactiveConnector;
import com.ash.drishtiplatform.framework.compute.reactive.ReactiveHost;
import com.ash.drishtiplatform.framework.compute.reactive.ReactiveHub;
import com.ash.drishtiplatform.framework.compute.reactive.ReactiveSpec;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The real recompute of a module's scheduled refresh ({@code feeds.refresh}), driven end to end through {@link ModuleFeedRefresh#fire}: the module's own
 * connector is recomputed (its engine runs again), another module's is not touched, the ledger says {@code ok} only after the recompute and
 * {@code failed} with the engine's words when it failed, (the gauge behind the alert {@code data-feed-failed} reads a failed row as failing).
 */
@Tag("kernel")
class ModuleRecomputeTest {

    static final LocalDate TODAY = LocalDate.of(2026, 10, 23);
    static final Viewer ANN = new Viewer("ann", List.of("risk"), "vs");

    /** Counts its runs; can be told to fail. */
    public static class Mine implements ComputeEngine {
        static final AtomicInteger RUNS = new AtomicInteger();
        static volatile boolean fail;

        @Override
        public EngineManifest manifest() {
            return new EngineManifest("mine", "1", List.of("price-profile"), Set.of("price-profile"));
        }

        @Override
        public EngineResult compute(EngineRequest req, EngineInputs inputs, EngineProgress progress) {
            RUNS.incrementAndGet();
            if (fail) {
                throw new IllegalStateException("the price source is empty");
            }
            return new EngineResult(List.of(Map.of("N", 1)), Map.of(), Map.of());
        }
    }

    /** The engine of another module. */
    public static class Other implements ComputeEngine {
        static final AtomicInteger RUNS = new AtomicInteger();

        @Override
        public EngineManifest manifest() {
            return new EngineManifest("other", "1", List.of("mix-share"), Set.of("mix-share"));
        }

        @Override
        public EngineResult compute(EngineRequest req, EngineInputs inputs, EngineProgress progress) {
            RUNS.incrementAndGet();
            return new EngineResult(List.of(Map.of("N", 1)), Map.of(), Map.of());
        }
    }

    private static String spec(String kind, Class<?> engine) {
        return "{\"mode\":\"reactive\",\"kinds\":{\"" + kind + "\":{\"params\":{},\"result\":{\"required\":[],\"types\":{}}}},\"reads\":[],"
                + "\"engine\":{\"type\":\"java\",\"class\":\"" + engine.getName() + "\"},\"triggers\":[],\"limits\":{\"wait\":\"5s\"}}";
    }

    @TempDir
    Path tmp;

    private ScheduledExecutorService pool;
    private ReactiveConnector mine;
    private ReactiveConnector other;
    private ModuleFeedRefresh refresh;

    @BeforeEach
    void setUp() {
        Mine.RUNS.set(0);
        Mine.fail = false;
        Other.RUNS.set(0);
        ReactiveHub hub = new ReactiveHub();
        hub.install(new Host(), tmp);
        pool = Executors.newScheduledThreadPool(2);
        mine = new ReactiveConnector("energy-profile", ReactiveSpec.parse(spec("price-profile", Mine.class), "e.yaml", v -> v),
                JavaRunner.of(Mine.class.getName(), true, "energy-profile"), hub, pool, Clock.systemUTC()).start();
        other = new ReactiveConnector("mix", ReactiveSpec.parse(spec("mix-share", Other.class), "m.yaml", v -> v),
                JavaRunner.of(Other.class.getName(), true, "mix"), hub, pool, Clock.systemUTC()).start();
        refresh = new ModuleFeedRefresh(tmp.resolve("datafeeds/ledger.jsonl"), null, Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneOffset.UTC),
                () -> ZoneId.of("UTC"), () -> TODAY, m -> true, m -> true, new ModuleRecompute(() -> List.of(mine, other), () -> null));
    }

    @AfterEach
    void tearDown() {
        mine.close();
        other.close();
        pool.shutdownNow();
    }

    private void read(ReactiveConnector c, String kind) {
        assertThat(c.answer(new ReactiveConnector.Ask(kind, "hub-1", AsOf.LATEST, ANN, RequestClass.INTERACTIVE, Duration.ofSeconds(5))).state()).isEqualTo("ready");
    }

    private static ModuleFeedRefresh.Spec spec() {
        return new ModuleFeedRefresh.Spec("energy_analytics_py", "Energy analytics", "06:30", "daily", List.of("price-profile"), true,
                List.of(new ModuleFeedRefresh.Engine("PriceProfile", Mine.class.getName(), "price-profile")));
    }

    private List<String> ledger() throws Exception {
        Path p = tmp.resolve("datafeeds/ledger.jsonl");
        return Files.exists(p) ? Files.readAllLines(p) : List.of();
    }

    @Test
    void theTimerRecomputesTheModulesOwnEngineAndNoOtherModules() throws Exception {
        read(mine, "price-profile");
        read(other, "mix-share");
        assertThat(Mine.RUNS.get()).isEqualTo(1);
        assertThat(refresh.fire(spec(), "schedule")).isEqualTo("ok");
        assertThat(Mine.RUNS.get()).as("the module's producer ran again").isEqualTo(2);
        assertThat(Other.RUNS.get()).as("another module's engine is not touched").isEqualTo(1);
        assertThat(ledger()).singleElement().asString().contains("\"status\":\"ok\"", "\"trigger\":\"schedule\"", "1 recomputed");
    }

    @Test
    void aFailingProducerIsLedgeredFailedWithItsWords() throws Exception {
        read(mine, "price-profile");
        Mine.fail = true;
        assertThat(refresh.fire(spec(), "admin")).isEqualTo("failed");
        assertThat(ledger()).singleElement().asString().contains("\"status\":\"failed\"", "\"exit\":1", "price-profile", "the price source is empty");
    }

    @Test
    void aKindNoEngineOfTheModuleProducesFails() throws Exception {
        ModuleFeedRefresh.Spec s = new ModuleFeedRefresh.Spec("energy_analytics_py", "Energy analytics", "06:30", "daily", List.of("price-profile"), true, List.of());
        assertThat(refresh.fire(s, "admin")).isEqualTo("failed");
        assertThat(ledger()).singleElement().asString().contains("\"status\":\"failed\"", "no engine of energy_analytics_py produces it");
    }

    @Test
    void anEngineThatIsNotRunningHereFails() throws Exception {
        ModuleFeedRefresh.Spec s = new ModuleFeedRefresh.Spec("energy_analytics_py", "Energy analytics", "06:30", "daily", List.of("price-profile"), true,
                List.of(new ModuleFeedRefresh.Engine("PriceProfile", "energy_analytics.engines:PriceProfile", "price-profile")));
        assertThat(refresh.fire(s, "admin")).isEqualTo("failed");
        assertThat(ledger()).singleElement().asString().contains("is not running here");
    }

    /** A host with no inputs. */
    private static final class Host implements ReactiveHost {
        @Override
        public Optional<Viewer> viewer() {
            return Optional.of(ANN);
        }

        @Override
        public Optional<String> refusal(Viewer viewer, String connector, String kind) {
            return Optional.empty();
        }

        @Override
        public List<DataNode> read(Viewer viewer, String kind, List<String> ids, AsOf asOf, int limit) {
            return List.of();
        }

        @Override
        public Optional<String> dataVersion(String kind, AsOf asOf) {
            return Optional.of("v1");
        }

        @Override
        public LocalDate today() {
            return TODAY;
        }

        @Override
        public ComputeService compute() {
            return null;
        }

        @Override
        public boolean inProcessJava() {
            return true;
        }

        @Override
        public void audit(String actor, String action, String subject, String detail) {
        }

        @Override
        public Optional<Instant> nextCron(String cron, String zone, Instant after) {
            return Optional.empty();
        }
    }
}
