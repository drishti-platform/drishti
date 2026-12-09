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
package com.ash.drishtiplatform.framework.packs;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.engine.Health;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * H-T4: a pack's health ({@link PackHealth}): its lifecycle state, its file problem, the packs, connectors and engines it needs (the
 * dependency graph), and one named reason per fact the kernel already holds: a data need no binding resolves, a bound table that is absent,
 * an engine it uses whose prepared date is not ready. No I/O: every fact is a field the host keeps. A connector whose only reason is "live
 * updates paused" is skipped by the roll-up (owner ruling B4).
 */
@Tag("kernel")
class PackHealthTest {

    static final Pack CORE = PackLifecyclesTest.pack("core", List.of("book"), List.of(), List.of("ref-lake"), null);
    static final Pack RISK = PackLifecyclesTest.pack("sample-pack", List.of("var-result", "scenario-pv"), List.of("core"),
            List.of("scenario-lake", "ref-lake", "trades-live"), Map.of("engines", List.of(Map.of("engine", "var", "outputs", List.of("headline")))));

    final PackRegistry registry = PackRegistry.of(List.of(CORE, RISK));
    final PackLifecyclesTest.Recorded actions = new PackLifecyclesTest.Recorded(registry);
    final Map<String, Health> connectorHealth = new ConcurrentHashMap<>();
    final Map<String, Health> engineHealth = new ConcurrentHashMap<>();
    final Map<String, Map<String, String>> unresolved = new ConcurrentHashMap<>();
    final Map<String, Map<String, String>> absent = new ConcurrentHashMap<>();
    final Map<String, String> preparing = new ConcurrentHashMap<>();
    final PackLifecycles lc = new PackLifecycles(registry);

    PackHealthTest() {
        List.of(CORE, RISK).forEach(p -> actions.disk.put(p.name(), p));
        Set<String> connectors = new LinkedHashSet<>(Set.of("ref-lake", "scenario-lake", "trades-live"));
        PackHealth.Facts facts = new PackHealth.Facts() {
            @Override
            public Map<String, String> unresolved(Pack pack) {
                return unresolved.getOrDefault(pack.name(), Map.of());
            }

            @Override
            public Map<String, String> tablesAbsent(Pack pack) {
                return absent.getOrDefault(pack.name(), Map.of());
            }

            @Override
            public Optional<String> preparing(String engine) {
                return Optional.ofNullable(preparing.get(engine));
            }
        };
        lc.wire(actions, new PackLifecycles.World(() -> connectors, () -> Set.of("var"), Map::of, Map::of,
                c -> connectorHealth.getOrDefault(c, Health.up(Instant.now())), e -> engineHealth.getOrDefault(e, Health.up(Instant.now())), facts));
        lc.sync("system");
    }

    @Test
    void aPackWithEverythingItNeedsIsUp() {
        assertThat(lc.health("sample-pack").state()).isEqualTo(Health.State.UP);
        assertThat(lc.health("sample-pack").reasons()).isEmpty();
    }

    @Test
    void eachFactTheKernelHoldsIsANamedReason() {
        unresolved.put("sample-pack", Map.of("scenario-pv", "nothing serves it"));
        absent.put("sample-pack", Map.of("var-result", "bound to var-lake, none of which is running"));
        preparing.put("var", "2026-11-27 (prepared through 2026-11-26)");
        engineHealth.put("var", Health.down(Instant.now(), "off"));
        Health h = lc.health("sample-pack");
        assertThat(h.state()).isEqualTo(Health.State.DEGRADED);
        assertThat(h.reasons()).contains("binding scenario-pv: not resolved (nothing serves it)",
                "table var-result: absent (bound to var-lake, none of which is running)",
                "engine var: preparing 2026-11-27 (prepared through 2026-11-26)",
                "needs engine:var, which is down (off)");
        assertThat(lc.health("core").state()).as("the facts are the pack's own: core needs none of them").isEqualTo(Health.State.UP);
    }

    @Test
    void aConnectorWhoseOnlyReasonIsLiveUpdatesPausedDoesNotDegradeThePack() {
        connectorHealth.put("trades-live", Health.livePaused(Instant.now(), "broker not reachable at h:9092; retrying"));
        assertThat(lc.health("sample-pack").state()).as("a site with no broker is green (owner ruling B4)").isEqualTo(Health.State.UP);
        connectorHealth.put("trades-live", Health.down(Instant.now(), "connection refused"));
        assertThat(lc.health("sample-pack").state()).isEqualTo(Health.State.DEGRADED);
    }

    @Test
    void aSuspendedPackStaysSuspendedWithItsReasons() {
        lc.suspend("sample-pack", "ops");
        assertThat(lc.health("sample-pack").state()).isEqualTo(Health.State.SUSPENDED);
    }
}
