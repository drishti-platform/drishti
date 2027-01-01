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
package com.ash.drishtiplatform.framework.engine.source;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import com.ash.drishtiplatform.tools.concurrent.RetryPolicy;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A connector whose source is not there when it starts is started again on the retry schedule, and serves once it is. */
@Tag("kernel")
class SourceRegistryRetryTest {

    /** The stub "server": a switch the test flips; the plugin cannot start while it is off and reports DOWN when it goes off. */
    static final AtomicBoolean UP = new AtomicBoolean();
    static final List<String> LOG = new CopyOnWriteArrayList<>();
    static volatile java.util.concurrent.CountDownLatch HOLD;
    static volatile java.util.concurrent.CountDownLatch ENTERED = new java.util.concurrent.CountDownLatch(1);

    public static final class Stubbed implements SourcePlugin {
        public PluginManifest manifest() {
            return new PluginManifest("stubbed", "t", Set.of("trade"), SourceCapabilities.FETCH_ONLY);
        }

        public void start(SourceContext c) {
            java.util.concurrent.CountDownLatch hold = HOLD;
            if (hold != null) {                                       // a start that takes its time, so a test can look while it runs
                ENTERED.countDown();
                try {
                    hold.await(10, java.util.concurrent.TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            if (!UP.get()) {
                throw new IllegalStateException("connection refused: stub is down");
            }
            LOG.add("start");
        }

        public Optional<EntityDocument> fetch(EntityRef ref) {
            return Optional.empty();
        }

        @Override
        public com.ash.drishtiplatform.api.engine.Health health() {
            return UP.get() ? com.ash.drishtiplatform.api.engine.Health.up(java.time.Instant.now()) : com.ash.drishtiplatform.api.engine.Health.down(java.time.Instant.now(), "stub is down");
        }
    }

    private static SourceRegistry registry(Map<String, SourcesProperties.ConnectorSettings> initial) {
        LOG.clear();
        var props = new SourcesProperties(Map.of(), null, Map.of("stubbed", new SourcesProperties.PluginSettings(false, Map.of())), Duration.ofSeconds(1),
                null, initial, null, "off", null, Duration.ZERO);
        RetryPolicy fast = new RetryPolicy(true, Duration.ofMillis(100), 2.0, Duration.ofMillis(400), 0, 3);
        return new SourceRegistry(List.of(new Stubbed()), props, new JsonCodec(), fast)
                .healthCalls(new com.ash.drishtiplatform.framework.common.lifecycle.HealthCalls(Duration.ofSeconds(30)));   // never late on a loaded machine
    }

    private static SourcesProperties.ConnectorSettings cs() {
        return new SourcesProperties.ConnectorSettings("stubbed", true, List.of("trade"), Map.of());
    }

    private static void await(java.util.function.BooleanSupplier c) throws InterruptedException {
        for (int i = 0; i < 100 && !c.getAsBoolean(); i++) {
            Thread.sleep(100);
        }
    }

    @Test
    void aConnectorToAStubThatComesUpLaterStartsAndServes() throws Exception {
        UP.set(false);
        try (SourceRegistry r = registry(Map.of("lake", cs()))) {
            assertThat(r.connectorStatuses().get("lake").state()).isEqualTo("FAILED");
            var s = r.retryStatus("lake").orElseThrow();
            assertThat(s.attempt()).isGreaterThanOrEqualTo(1);
            assertThat(s.lastError()).contains("connection refused");
            assertThat(s.nextAt()).isNotNull();
            Thread.sleep(1500);                                                   // still down: it keeps trying, with a growing wait
            assertThat(r.retryStatus("lake").orElseThrow().attempt()).isGreaterThan(s.attempt());
            assertThat(r.plugin("lake")).isEmpty();
            UP.set(true);
            await(() -> r.plugin("lake").isPresent());
            assertThat(r.plugin("lake")).isPresent();
            assertThat(r.connectorStatuses().get("lake").state()).isEqualTo("RUNNING");
            assertThat(r.retryStatus("lake")).isEmpty();
            assertThat(r.failures()).doesNotContainKey("lake");
        }
    }

    @Test
    void aFailedConnectorBeingRetriedIsNotStillStarting() throws Exception {
        UP.set(false);
        try (SourceRegistry r = registry(Map.of("lake", cs()))) {
            ENTERED = new java.util.concurrent.CountDownLatch(1);
            var hold = new java.util.concurrent.CountDownLatch(1);
            HOLD = hold;
            try {
                assertThat(ENTERED.await(10, java.util.concurrent.TimeUnit.SECONDS)).as("the retry board starts it again").isTrue();
                assertThat(r.connectorsStarting()).as("readiness does not wait for a failed connector's retry").isEmpty();
            } finally {
                HOLD = null;
                hold.countDown();
            }
        }
    }

    @Test
    void retryNowTriesAtOnceAndANewFileStartsTheCountAgain() throws Exception {
        UP.set(false);
        var props = new SourcesProperties(Map.of(), null, Map.of("stubbed", new SourcesProperties.PluginSettings(false, Map.of())), Duration.ofSeconds(1),
                null, Map.of("lake", cs()), null, "off", null, Duration.ZERO);
        RetryPolicy slow = new RetryPolicy(true, Duration.ofMinutes(5), 2.0, Duration.ofMinutes(5), 0, 3);
        try (SourceRegistry r = new SourceRegistry(List.of(new Stubbed()), props, new JsonCodec(), slow)) {
            assertThat(r.retryStatus("lake").orElseThrow().nextInSeconds(java.time.Instant.now())).isGreaterThan(200);
            assertThat(r.retryNow("lake")).isEqualTo(1);
            assertThat(r.retryStatus("lake").orElseThrow().attempt()).isEqualTo(2);
            UP.set(true);
            assertThat(r.retryNow("lake")).isEqualTo(1);
            assertThat(r.plugin("lake")).isPresent();
            assertThat(r.retryNow("lake")).isZero();                              // nothing failing any more
        }
    }

    @Test
    void aLostConnectionIsListedAndRecoveryClearsIt() throws Exception {
        UP.set(true);
        try (SourceRegistry r = registry(Map.of("lake", cs()))) {
            assertThat(r.plugin("lake")).isPresent();
            UP.set(false);
            await(() -> r.retryStatus("lake").isPresent());
            assertThat(r.retryStatus("lake").orElseThrow().lastError()).contains("connection lost");
            UP.set(true);
            await(() -> r.retryStatus("lake").isEmpty());
            assertThat(r.retryStatus("lake")).isEmpty();
            assertThat(r.plugin("lake")).isPresent();
        }
    }

    @Test
    void retryingCanBeSwitchedOff() throws Exception {
        UP.set(false);
        var props = new SourcesProperties(Map.of(), null, Map.of("stubbed", new SourcesProperties.PluginSettings(false, Map.of())), Duration.ofSeconds(1),
                null, Map.of("lake", cs()), null, "off", null, Duration.ZERO);
        RetryPolicy off = new RetryPolicy(false, Duration.ofMillis(100), 2.0, Duration.ofMillis(400), 0, 3);
        try (SourceRegistry r = new SourceRegistry(List.of(new Stubbed()), props, new JsonCodec(), off)) {
            UP.set(true);
            Thread.sleep(1500);
            assertThat(r.plugin("lake")).isEmpty();
            assertThat(r.retryStatus("lake").orElseThrow().nextAt()).isNull();
        }
    }

    /** A module's computed kind (sample's var-system-baskets): the connector file naming it waits for the module, then serves. */
    public static final class Baskets implements com.ash.drishtiplatform.api.kernel.data.KindProvider {
        public String name() {
            return "baskets";
        }

        public Set<String> kinds() {
            return Set.of("system-basket");
        }

        public Optional<EntityDocument> fetch(EntityRef ref, com.ash.drishtiplatform.api.AsOf asOf) {
            return Optional.empty();
        }

        public boolean documents(String kind, com.ash.drishtiplatform.api.AsOf asOf, java.util.function.Consumer<EntityDocument> sink) {
            return true;
        }
    }

    @Test
    void aModulesComputedKindThatAConnectorFileNamesStartsThatConnectorAndLeavesWithTheModule() throws Exception {
        var file = new SourcesProperties.ConnectorSettings("baskets", true, List.of("system-basket"), Map.of());
        try (SourceRegistry r = registry(Map.of("var-baskets", file))) {
            assertThat(r.connectorStatuses().get("var-baskets").state()).isEqualTo("WAITING");   // no plugin named baskets: the module is not loaded yet
            Runnable unload = r.attachExtension(new ComputedKindSource(new Baskets()), Map.of());
            assertThat(r.plugin("var-baskets")).isPresent();
            assertThat(r.connectorStatuses().get("var-baskets").state()).isEqualTo("RUNNING");
            assertThat(r.plugin("baskets")).isEmpty();                                          // a type, not a source routed beside the file's
            unload.run();
            assertThat(r.plugin("var-baskets")).isEmpty();
        }
    }

    @Test
    void aConnectorWaitingForAModuleFailsInWordsOnceTheModulesHaveLoadedWithoutIt() throws Exception {
        var file = new SourcesProperties.ConnectorSettings("baskets", true, List.of("system-basket"), Map.of());
        try (SourceRegistry r = registry(Map.of("var-baskets", file))) {
            assertThat(r.connectorStatuses().get("var-baskets").state()).isEqualTo(SourceRegistry.WAITING);
            assertThat(r.connectorsStarting()).as("readiness waits for it").containsExactly("var-baskets");
            r.modulesLoaded();                                                                  // no module brought the type
            assertThat(r.connectorStatuses().get("var-baskets").state()).isEqualTo("FAILED");
            assertThat(r.connectorsStarting()).as("a failed connector is the retry board's, not starting").isEmpty();
            assertThat(r.connectorStatuses().get("var-baskets").problem()).contains("no plugin named 'baskets'");
        }
    }

    /** A module's connector type that runs only under a connector's settings (sample's var-pv-stream: a Kafka topic and brokers). */
    public static final class NeedsConnector implements SourcePlugin {
        public PluginManifest manifest() {
            return new PluginManifest("needs-connector", "t", Set.of("pv-update"), SourceCapabilities.FETCH_ONLY);
        }

        public void start(SourceContext c) {
            if (c.setting("topic", null) == null) {
                throw new com.ash.drishtiplatform.api.PluginNotConfigured("needs-connector needs settings.topic");
            }
            LOG.add("started on " + c.setting("topic", null));
        }

        public Optional<EntityDocument> fetch(EntityRef ref) {
            return Optional.empty();
        }
    }

    @Test
    void aModulesTypeThatNeedsAConnectorNeverFailsTheModuleWhateverArrivesFirst() throws Exception {
        // the module before the pack's connector file (the order that once refused the sample module): installed as a type, idle
        try (SourceRegistry r = registry(Map.of())) {
            Runnable unload = r.attachExtension(new NeedsConnector(), Map.of("module-dir", "/m"));
            assertThat(r.plugin("needs-connector")).isEmpty();
            assertThat(LOG).isEmpty();
            // the connector that configures it, switched off (no Kafka): off quietly
            r.apply("pv-updates", new SourcesProperties.ConnectorSettings("needs-connector", false, List.of("pv-update"), Map.of("topic", "t1")));
            assertThat(r.connectorStatuses().get("pv-updates").state()).isEqualTo("DISABLED");
            // switched on: it starts with the connector's settings
            r.apply("pv-updates", new SourcesProperties.ConnectorSettings("needs-connector", true, List.of("pv-update"), Map.of("topic", "t1")));
            assertThat(r.plugin("pv-updates")).isPresent();
            assertThat(LOG).containsExactly("started on t1");
            unload.run();
            assertThat(r.plugin("pv-updates")).isEmpty();
        }
        // the connector file first, off: a type the same way
        try (SourceRegistry r = registry(Map.of("pv-updates",
                new SourcesProperties.ConnectorSettings("needs-connector", false, List.of("pv-update"), Map.of("topic", "t1"))))) {
            Runnable unload = r.attachExtension(new NeedsConnector(), Map.of());
            assertThat(r.plugin("needs-connector")).isEmpty();
            assertThat(r.connectorStatuses().get("pv-updates").state()).isEqualTo("DISABLED");
            unload.run();
        }
    }

    /** A connector whose optional engine class belongs to a module that is not installed. */
    public static final class OptionalEngine implements SourcePlugin {
        public PluginManifest manifest() {
            return new PluginManifest("optional-engine", "t", Set.of("beta"), SourceCapabilities.FETCH_ONLY);
        }

        public void start(SourceContext c) {
            throw new com.ash.drishtiplatform.framework.common.support.OptionalAbsent("optional engine x.Y is not installed", new ClassNotFoundException("x.Y"));
        }

        public Optional<EntityDocument> fetch(EntityRef ref) {
            return Optional.empty();
        }
    }

    @Test
    void anOptionalClassMissingAfterTheModulesLoadedLeavesTheConnectorIdleNotFailed() throws Exception {
        var props = new SourcesProperties(Map.of(), null, Map.of("optional-engine", new SourcesProperties.PluginSettings(false, Map.of())),
                Duration.ofSeconds(1), null, Map.of("beta", new SourcesProperties.ConnectorSettings("optional-engine", true, List.of("beta"), Map.of())),
                null, "off", null, Duration.ZERO);
        RetryPolicy fast = new RetryPolicy(true, Duration.ofMillis(100), 2.0, Duration.ofMillis(400), 0, 3);
        try (SourceRegistry r = new SourceRegistry(List.of(new OptionalEngine()), props, new JsonCodec(), fast)) {
            assertThat(r.connectorStatuses().get("beta").state()).isEqualTo(SourceRegistry.WAITING);   // the module may still come
            r.modulesLoaded();
            assertThat(r.connectorStatuses().get("beta").state()).isEqualTo("IDLE");
            assertThat(r.connectorStatuses().get("beta").problem()).contains("not installed");
            assertThat(r.failures()).doesNotContainKey("beta");
            assertThat(r.retryStatus("beta")).isEmpty();
        }
    }

    /** A lake-like connector that lists its kind's folder once, at start (as the Delta plugin opens its tables): a folder made later stays unseen. */
    public static final class OpensAtStart implements SourcePlugin {
        private volatile boolean held;

        public PluginManifest manifest() {
            return new PluginManifest("opens-at-start", "t", Set.of("sample-official"), SourceCapabilities.FETCH_ONLY);
        }

        public void start(SourceContext c) {
            held = java.nio.file.Files.isDirectory(java.nio.file.Path.of(c.setting("dir", "")));
        }

        public Optional<EntityDocument> fetch(EntityRef ref) {
            return Optional.empty();
        }

        @Override
        public boolean holdsNone(String kind) {
            return !held;
        }
    }

    @Test
    void aConnectorOpenedBeforeItsFolderExistedIsStartedAgainWhenTheKindIsWritten(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp)
            throws Exception {
        java.nio.file.Path dir = tmp.resolve("risk-results").resolve("sample-official");
        var props = new SourcesProperties(Map.of(), null, Map.of("opens-at-start", new SourcesProperties.PluginSettings(false, Map.of())),
                Duration.ofSeconds(1), null, Map.of("var-results", new SourcesProperties.ConnectorSettings("opens-at-start", true,
                        List.of("sample-official"), Map.of("dir", dir.toString()))), null, "off", null, Duration.ZERO);
        RetryPolicy slow = new RetryPolicy(true, Duration.ofMinutes(5), 2.0, Duration.ofMinutes(5), 0, 3);
        try (SourceRegistry r = new SourceRegistry(List.of(new OpensAtStart()), props, new JsonCodec(), slow)) {
            assertThat(r.connectorStatuses().get("var-results").state()).isEqualTo("RUNNING");
            assertThat(r.plugin("var-results").orElseThrow().holdsNone("sample-official")).isTrue();     // started before the folder existed
            java.nio.file.Files.createDirectories(dir);
            java.nio.file.Files.writeString(dir.resolve("part-0.jsonl"), "{}\n");                     // the capture's publish
            assertThat(r.written("sample-official")).isEqualTo(1);
            assertThat(r.plugin("var-results").orElseThrow().holdsNone("sample-official")).isFalse();    // started again: it sees the table
            assertThat(r.connectorStatuses().get("var-results").state()).isEqualTo("RUNNING");
            assertThat(r.retryStatus("var-results")).isEmpty();
            assertThat(r.written("sample-official")).isEqualTo(1);                                       // holding it now: only refreshed
        }
    }

    /**
     * A lake-like connector that opens its table at start and says DOWN while it holds none (the Delta plugin's "no Delta tables under"):
     * opened before the capture's commit, it stays DOWN until it is started again.
     */
    public static final class DownUntilReopened implements SourcePlugin {
        private volatile boolean held;

        public PluginManifest manifest() {
            return new PluginManifest("down-until-reopened", "t", Set.of("sample-official"), SourceCapabilities.FETCH_ONLY);
        }

        public void start(SourceContext c) {
            held = java.nio.file.Files.isDirectory(java.nio.file.Path.of(c.setting("dir", "")));
        }

        public Optional<EntityDocument> fetch(EntityRef ref) {
            return Optional.empty();
        }

        @Override
        public boolean holdsNone(String kind) {
            return !held;
        }

        @Override
        public com.ash.drishtiplatform.api.engine.Health health() {
            return held ? com.ash.drishtiplatform.api.engine.Health.up(java.time.Instant.now()) : com.ash.drishtiplatform.api.engine.Health.down(java.time.Instant.now(), "no Delta tables");
        }
    }

    /**
     * The drill of 2026-12-04 (i9c drill 2): var-results opened before the official capture's commit was listed as lost (DOWN), and the
     * capture's write tried it at once (written -> retryNow) on a look that was not every third one: it was only looked at, stayed DOWN, and
     * the sample-pack engine's var-history read no official record (the Home backtest empty, the backtesting page "Window 0 days"). A try
     * asked now starts a lost connector afresh, whatever its count of looks.
     */
    @Test
    void aLostConnectorIsStartedAgainAtOnceWhenItsKindIsWrittenWhateverItsCountOfLooks(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp)
            throws Exception {
        java.nio.file.Path dir = tmp.resolve("risk-results").resolve("sample-official");
        var props = new SourcesProperties(Map.of(), null, Map.of("down-until-reopened", new SourcesProperties.PluginSettings(false, Map.of())),
                Duration.ofSeconds(1), null, Map.of("var-results", new SourcesProperties.ConnectorSettings("down-until-reopened", true,
                        List.of("sample-official"), Map.of("dir", dir.toString()))), null, "off", null, Duration.ZERO);
        RetryPolicy policy = new RetryPolicy(true, Duration.ofSeconds(3), 2.0, Duration.ofMinutes(5), 0, 3);   // health looked at every 3 s
        try (SourceRegistry r = new SourceRegistry(List.of(new DownUntilReopened()), props, new JsonCodec(), policy)
                .healthCalls(new com.ash.drishtiplatform.framework.common.lifecycle.HealthCalls(Duration.ofSeconds(30)))) {
            assertThat(r.plugin("var-results").orElseThrow().holdsNone("sample-official")).isTrue();     // opened before the folder existed
            for (int i = 0; i < 200 && r.retryStatus("var-results").isEmpty(); i++) {
                Thread.sleep(25);
            }
            var lost = r.retryStatus("var-results").orElseThrow();
            assertThat(lost.lastError()).contains("connection lost");
            assertThat(lost.attempt() % 3).as("a look that is not every third one: the schedule alone would not start it again").isNotZero();
            java.nio.file.Files.createDirectories(dir);
            java.nio.file.Files.writeString(dir.resolve("part-0.jsonl"), "{}\n");                     // the capture's commit
            r.written("sample-official");
            assertThat(r.plugin("var-results").orElseThrow().holdsNone("sample-official"))
                    .as("started again by the write: it holds the table the capture just committed").isFalse();
            assertThat(r.plugin("var-results").orElseThrow().health().state()).isEqualTo(com.ash.drishtiplatform.api.engine.Health.State.UP);
        }
    }
}
