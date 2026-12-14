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

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.framework.engine.time.BusinessDateProperties;
import com.ash.drishtiplatform.framework.engine.time.BusinessDates;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryProperties;
import com.ash.drishtiplatform.framework.server.analytics.host.query.ServerSourceGateway;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The BI engine reads a dated source at the date it asks, never rolled to a business day of the server's calendar: a source whose newest data
 * is dated on a holiday (2026-11-26, Thanksgiving on USNY), five days back across a month end and inside any lookback, gives its rows for that
 * date (the World economics report drew nothing on 2026-12-01: the date the source said it held was rolled to 2026-11-25, where it holds none).
 */
@Tag("kernel")
class ServerSourceGatewayDatesTest {

    private static final LocalDate THANKSGIVING = LocalDate.of(2026, 11, 26);
    private static final EntityRef AUS = EntityRef.of("economy", "ECON-AUS");

    /** A dated source in effective mode: one line per entity, first seen on {@link #THANKSGIVING}; a date before it holds nothing. */
    private static final class Economies implements SourcePlugin {
        @Override
        public PluginManifest manifest() {
            return new PluginManifest("macro-store", "1", Set.of("economy"), new SourceCapabilities(false, false, true, true));
        }

        @Override
        public void start(SourceContext context) {}

        @Override
        public Optional<EntityDocument> fetch(EntityRef ref) {
            return fetch(ref, AsOf.LATEST);
        }

        @Override
        public Optional<EntityDocument> fetch(EntityRef ref, AsOf asOf) {
            if (!ref.equals(AUS) || asOf.businessDate() == null || asOf.businessDate().isBefore(THANKSGIVING)) {
                return Optional.empty();
            }
            return Optional.of(new EntityDocument(ref, DataNode.of(Map.of("ECONOMY_ID", "ECON-AUS", "ISO3", "AUS")),
                    new Provenance("macro-store", 1, Instant.now(), false, THANKSGIVING)));
        }

        @Override
        public List<EntityHit> search(String kind, String text, int limit, AsOf asOf) {
            return asOf.businessDate() == null || asOf.businessDate().isBefore(THANKSGIVING) ? List.of() : List.of(new EntityHit(AUS, "ECON-AUS", "economy"));
        }
    }

    private final BusinessDates dates = new BusinessDates(new BusinessDateProperties("USNY", "UTC", null, "2026-12-01"),
            Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC));
    private final ServerSourceGateway gateway = new ServerSourceGateway(null, null, dates, QueryProperties.defaults("target/none"));
    private final List<SourcePlugin> named = List.of(new Economies());

    @Test
    void dataDatedOnAHolidayFiveDaysBackAcrossAMonthEndIsReadAtItsOwnDate() {
        assertThat(dates.calendar().isBusinessDay(THANKSGIVING)).as("the date is a USNY holiday").isFalse();
        List<EntityRef> ids = gateway.ids(named, "economy", THANKSGIVING, 10);
        assertThat(ids).containsExactly(AUS);
        Map<EntityRef, EntityDocument> docs = gateway.read(named, ids, THANKSGIVING);
        assertThat(docs).containsKey(AUS);
        assertThat(docs.get(AUS).provenance().businessDate()).isEqualTo(THANKSGIVING);
    }

    @Test
    void liveStillReadsTodaysBusinessDateAndAFutureDateIsStillRefused() {
        assertThat(gateway.ids(named, "economy", null, 10)).containsExactly(AUS);          // live: 2026-12-01, on or after the line
        assertThat(gateway.ids(named, "economy", THANKSGIVING.minusDays(1), 10)).isEmpty();  // the day before: nothing held yet
        assertThatThrownBy(() -> gateway.ids(named, "economy", LocalDate.of(2026, 12, 2), 10)).isInstanceOf(DrishtiException.class)
                .hasMessageContaining("in the future");
    }
}
