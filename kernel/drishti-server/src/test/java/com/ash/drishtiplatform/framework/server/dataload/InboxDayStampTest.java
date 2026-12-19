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
package com.ash.drishtiplatform.framework.server.dataload;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.server.loads.LoadForwarding;
import com.ash.drishtiplatform.framework.server.loads.LoadRecord;
import com.ash.drishtiplatform.framework.server.loads.LoadService;
import com.ash.drishtiplatform.framework.server.loads.LoadStore;
import com.ash.drishtiplatform.lake.inbox.Signal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * One door: a load announced by the inbox (the one loader; PackDataLoader stages JSONL and announces the same way) reaches the load
 * record carrying the day stamp of the lake's summary, which hot memory and the caches refresh from.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.packs.enabled=finance", "drishti.loads.scheduler=false", "drishti.loads.dir=${drishti.test.dir}/loads-${random.uuid}",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.sources.plugins.demo.settings.ticking=false", "drishti.identity.iterations=1000",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db"})
class InboxDayStampTest {

    @Autowired ObjectProvider<LoadService> loads;
    @Autowired LoadStore store;

    @Test
    void theDayStampOfTheLakesSummaryArrivesOnTheLoadRecordThroughTheInbox() {
        String batch = "ds-" + UUID.randomUUID();
        LocalDate day = LocalDate.parse("2026-09-28");
        Signal signal = DataLoadConfiguration.signal(loads, new LoadForwarding(null), LoadForwarding.node("test"));
        signal.landed(new Signal.Landed("finance", "trade", day, 5L, 0L, batch, List.of("trade.jsonl"), "stamp-" + batch));
        LoadRecord r = store.list("finance", "trade", day, null, 50).stream().filter(x -> batch.equals(x.batchId())).findFirst().orElseThrow();
        assertThat(r.dayStamp()).isEqualTo("stamp-" + batch);
    }
}
