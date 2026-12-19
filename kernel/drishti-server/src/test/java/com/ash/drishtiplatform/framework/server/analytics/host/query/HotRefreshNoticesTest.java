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
package com.ash.drishtiplatform.framework.server.analytics.host.query;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.hot.HotStamp;
import com.ash.drishtiplatform.framework.server.hot.HotRefreshed;
import com.ash.drishtiplatform.framework.server.model.mq.LoadedDataset;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The freshness push of hot memory (i12 L7): {@code hot.refreshed} becomes one generation-bus notice per key that reads a changed table, for that date. */
@Tag("kernel")
class HotRefreshNoticesTest {

    GenerationBus bus;
    final List<GenerationBus.Notice> heard = new CopyOnWriteArrayList<>();
    HotRefreshNotices notices;

    @BeforeEach
    void setUp() {
        bus = new GenerationBus();
        bus.listen(heard::add);
        LoadedDataset reads = new LoadedDataset("m1", "key-m1", TestLake.dataset().dataset(), "h");    // reads the kinds trade and desk
        notices = new HotRefreshNotices(bus, () -> List.of(reads), key -> 7L);
    }

    @AfterEach
    void tearDown() {
        bus.close();
    }

    static HotRefreshed refreshed(LocalDate date, String... tables) {
        Instant now = Instant.now();
        return new HotRefreshed("lake", "lake:" + tables[0], date, new HotStamp("s", now, now, now, "d"), List.of(tables));
    }

    @Test
    void aRefreshedDateMovesOnlyThatDatesStandingQueries() {
        LocalDate d1 = LocalDate.parse("2026-12-15");
        LocalDate d2 = LocalDate.parse("2026-12-16");
        assertThat(notices.onRefreshed(refreshed(d1, "trade"))).containsExactly("key-m1");
        assertThat(notices.onRefreshed(refreshed(d2, "desk"))).containsExactly("key-m1");
        assertThat(bus.drained(5_000)).isTrue();
        assertThat(heard).extracting(GenerationBus.Notice::date).containsExactly(d1, d2);
        assertThat(heard).allSatisfy(n -> {
            assertThat(n.key()).isEqualTo("key-m1");
            assertThat(n.cause()).isEqualTo("refresh");
            assertThat(n.generation()).isEqualTo(7L);
            assertThat(n.change()).isNull();
        });
    }

    @Test
    void aRefreshOfAnUnreadTableNotifiesNobody() {
        assertThat(notices.onRefreshed(refreshed(LocalDate.parse("2026-12-15"), "position"))).isEmpty();
        assertThat(notices.onRefreshed(new HotRefreshed("lake", "lake:trade", LocalDate.parse("2026-12-15"), null, List.of()))).isEmpty();
        assertThat(bus.drained(5_000)).isTrue();
        assertThat(heard).isEmpty();
    }
}
