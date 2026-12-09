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
package com.ash.drishtiplatform.framework.server.edit;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.engine.source.SourcesProperties;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Write-back routing when several trading systems feed one kind (DATA_LAKE_GUIDE.md, "Several source systems"): a blotter edit goes to the
 * write path of the system the record came from (its connector's where or set), never another system's.
 */
@Tag("kernel")
class SourceRoutingTest {

    /** One shared table: two Alpha trades, one Beta trade, one Delta trade without SOURCE_SYSTEM (its connector stamps it). */
    public static final class Shared implements SourcePlugin {
        private String table;

        @Override
        public PluginManifest manifest() {
            return new PluginManifest("shared", "t", Set.of("trade"), new SourceCapabilities(false, false, true));
        }

        @Override
        public void start(SourceContext c) {
            table = c.setting("table", "trades");
        }

        @Override
        public Optional<EntityDocument> fetch(EntityRef ref) {
            Map<String, Object> row = switch (table + "/" + ref.id()) {
                case "trades/E1" -> Map.of("TRADE_ID", "E1", "SOURCE_SYSTEM", "ALPHA");
                case "trades/C1" -> Map.of("TRADE_ID", "C1", "SOURCE_SYSTEM", "BETA");
                case "delta/S1" -> Map.of("TRADE_ID", "S1");
                default -> null;
            };
            return row == null ? Optional.empty() : Optional.of(new EntityDocument(ref, DataNode.of(row), new Provenance("x", 1, Instant.now(), false)));
        }
    }

    private static SourceRouter router() {
        var cfg = new LinkedHashMap<String, SourcesProperties.ConnectorSettings>();
        cfg.put("trade-alpha", new SourcesProperties.ConnectorSettings("shared", true, List.of("trade"), Map.of("where", "SOURCE_SYSTEM = 'ALPHA'")));
        cfg.put("trade-alpha-api", new SourcesProperties.ConnectorSettings("shared", true, List.of("trade"), Map.of("table", "none",
                "set.SOURCE_SYSTEM", "ALPHA")));
        cfg.put("trade-beta", new SourcesProperties.ConnectorSettings("shared", true, List.of("trade"), Map.of("where", "SOURCE_SYSTEM = 'BETA'")));
        cfg.put("trade-delta", new SourcesProperties.ConnectorSettings("shared", true, List.of("trade"), Map.of("table", "delta",
                "set.SOURCE_SYSTEM", "DELTA")));
        var props = new SourcesProperties(Map.of(), null, Map.of(), Duration.ofSeconds(2), null, cfg);
        SourceRouter r = new SourceRouter(new SourceRegistry(List.of(new Shared()), props, new JsonCodec()), props, Executors.newVirtualThreadPerTaskExecutor());
        r.bind(Map.of("trade", List.of("trade-alpha", "trade-beta", "trade-delta")));
        return r;
    }

    @Test
    void anEditGoesToTheSystemTheRecordCameFromNeverAnother() {
        SourceRoute route = EditConfiguration.sourceRoute(router(), () -> null);
        assertThat(route.systemOf("trade", "E1")).contains("ALPHA");
        assertThat(route.systemOf("trade", "C1")).contains("BETA");
        assertThat(route.systemOf("trade", "S1")).as("stamped by its connector's set").contains("DELTA");
        assertThat(route.connectorsOf("ALPHA")).containsExactly("trade-alpha", "trade-alpha-api");

        // only trade-alpha-api and trade-beta carry the command amend-trade
        EditService.Commands commands = (c, cmd, kind) -> Set.of("trade-alpha-api", "trade-beta").contains(c) ? Optional.empty()
                : Optional.of(c + " has no command " + cmd);
        assertThat(EditService.routed(route, commands, "trade", "ALPHA", "trade-beta", "amend-trade"))
                .as("a form naming another system's connector is routed to the record's own").isEqualTo("trade-alpha-api");
        assertThat(EditService.routed(route, commands, "trade", "BETA", null, "amend-trade")).isEqualTo("trade-beta");
        assertThat(EditService.routed(route, commands, "trade", "ALPHA", "trade-alpha", "amend-trade"))
                .as("the form's connector when it is the record's system's").isEqualTo("trade-alpha");
        assertThat(EditService.routed(route, commands, "trade", "DELTA", "trade-beta", "amend-trade"))
                .as("no write path of its own: refused, never another system's").isNull();
    }
}
