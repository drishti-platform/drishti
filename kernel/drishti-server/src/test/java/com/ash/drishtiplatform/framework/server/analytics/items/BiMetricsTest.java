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
package com.ash.drishtiplatform.framework.server.analytics.items;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.server.model.dataset.Masks;
import com.ash.drishtiplatform.framework.server.model.mq.LoadedDataset;
import com.ash.drishtiplatform.framework.server.model.mq.QueryCaller;

import com.ash.drishtiplatform.api.analytics.ModelQuery;
import com.ash.drishtiplatform.framework.server.analytics.host.mq.MqService;
import com.ash.drishtiplatform.framework.server.analytics.host.query.DuckDbEngine;
import com.ash.drishtiplatform.framework.server.analytics.host.query.Layers;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryContext;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryProperties;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryService;
import com.ash.drishtiplatform.framework.server.analytics.host.query.TestLake;
import com.ash.drishtiplatform.framework.server.model.mq.MqProperties;
import com.ash.drishtiplatform.framework.server.security.UserAttributes;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The metrics of section 6.8 are registered and move: query time and rows by model and layer, admission waits, refusals by code, cache requests. */
@Tag("kernel")
class BiMetricsTest {

    @TempDir Path store;

    @Test
    void aQueryAndARefusalMoveTheirMeters() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        QueryProperties props = QueryProperties.defaults(store.toString());
        try (QueryService service = new QueryService(props, new DuckDbEngine(props), new TestLake(true), Clock.systemUTC())) {
            BiMetrics.attach(registry, service, new MqService(MqProperties.defaults()), null);
            LoadedDataset ds = new LoadedDataset("file:dataset:m", Layers.key("file:dataset:m"), TestLake.dataset().dataset(), "h");
            QueryCaller rita = new QueryCaller("rita", Set.of("risk"), true, UserAttributes.of("rita", List.of("risk"), "", null), Masks.NONE);
            ModelQuery q = new ModelQuery(List.of("trades.desk"), List.of("Notional"), List.of(), TestLake.DAY2, TestLake.DAY2, List.of(), null, "columns");
            service.query(ds, q, rita, false);
            assertThatThrownBy(() -> QueryContext.with(new QueryContext.Ctx(QueryContext.WorkClass.INTERACTIVE, 1L, null),
                    () -> service.query(ds, new ModelQuery(List.of("trades.cpty"), List.of("Notional"), List.of(), TestLake.DAY2, TestLake.DAY2, List.of(), null, "columns"),
                            rita, false))).hasMessageContaining("DRS-9029");
        }
        assertThat(registry.find("drishti.bi.query").tag("layer", "columns").timer()).isNotNull();
        assertThat(registry.find("drishti.bi.query").timer().count()).isEqualTo(1);
        assertThat(registry.find("drishti.bi.query.rows").summary().totalAmount()).isEqualTo(3);
        assertThat(registry.find("drishti.bi.admission.wait").timer().count()).isEqualTo(2);
        assertThat(registry.find("drishti.bi.refusals").tag("code", "DRS-9029").counter().count()).isEqualTo(1);
        assertThat(registry.find("drishti.bi.cache.requests").tag("result", "hit").functionCounter()).isNotNull();
    }
}
