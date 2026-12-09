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
package com.ash.drishtiplatform.framework.server.connectors;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.engine.Health;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The words every screen and the CLI show for a connector: a connector that runs but is down is never "running". */
@Tag("kernel")
class ConnectorBadgeTest {

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");

    @Test
    void aRunningConnectorIsRunningOnlyWhenItIsHealthy() {
        assertThat(ConnectorManager.shown("RUNNING", Health.up(NOW), false)).containsExactly("ok", "running");
        assertThat(ConnectorManager.shown("RUNNING", Health.down(NOW, "no directory /x"), false)).containsExactly("down", "down");
        assertThat(ConnectorManager.shown("RUNNING", Health.up(NOW), true)).containsExactly("down", "down, retrying");
        assertThat(ConnectorManager.shown("RUNNING", new Health(Health.State.UP, List.of("2 unreadable lines in a.jsonl (line 1: no id)"), NOW), false)).containsExactly("warn", "running, with a warning");
        assertThat(ConnectorManager.shown("RUNNING", new Health(Health.State.UP, List.of("0 rows served for 2026-10-12: 'note' holds 2099-01-05, none on or before it"), NOW), false))
                .containsExactly("warn", "running, with a warning");
        // QA3B-03: a connector some of whose tables cannot be read is never "running"
        assertThat(ConnectorManager.shown("RUNNING", Health.degraded(NOW, "cannot read credit-limit: its metadata names files under /a/ice1/credit/credit-limit"), false))
                .containsExactly("warn", "degraded");
    }

    @Test
    void theOtherStatesKeepTheirOwnWords() {
        assertThat(ConnectorManager.shown("DISABLED", null, false)).containsExactly("off", "disabled");
        assertThat(ConnectorManager.shown("FAILED", null, true)).containsExactly("down", "failed, retrying");
        assertThat(ConnectorManager.shown("FAILED", null, false)).containsExactly("down", "failed");
        assertThat(ConnectorManager.shown("NOT_LOADED", null, false)).containsExactly("warn", "not started");
        assertThat(ConnectorManager.shown("IDLE", null, false)).containsExactly("ok", "not configured");
        // a stream connector waiting for its broker: the state Health's row shows (DEGRADED, live updates paused), never "ok"
        assertThat(ConnectorManager.shown("RUNNING", com.ash.drishtiplatform.framework.common.support.BrokerWaiting.waiting(NOW, "h:9092"), false)).containsExactly("warn", "degraded (live updates paused)");
    }

    @Test
    void anInternetConnectorSwitchedOffWhoseKindsAStoreServesSaysSo() {
        assertThat(ConnectorManager.shown("DISABLED", null, false, java.util.List.of("news-store"))).containsExactly("off", "off (served from the snapshot)");
        assertThat(ConnectorManager.shown("DISABLED", null, false, java.util.List.of())).containsExactly("off", "disabled");
        assertThat(ConnectorManager.shown("OFFLINE", null, false, java.util.List.of("news-store"))).containsExactly("off", "off (offline mode)");
    }
}
