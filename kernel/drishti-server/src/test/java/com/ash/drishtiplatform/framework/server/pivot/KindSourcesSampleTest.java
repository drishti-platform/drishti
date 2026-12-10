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
package com.ash.drishtiplatform.framework.server.pivot;

import com.ash.drishtiplatform.framework.server.analytics.host.pivot.KindSources;
import com.ash.drishtiplatform.framework.server.analytics.host.pivot.PivotProperties;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.framework.bicompute.sql.TabularSource;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.api.analytics.preview.Viewer;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.data.DataViewService;
import com.ash.drishtiplatform.framework.server.edition.EditionCommands;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The pivot field list's document sample (i9a: {@code /api/v1/pivot/catalogue?source=trade} timed out while the start's data-map build
 * read the same lake): the sample stops at {@link KindSources#SAMPLE} documents, never reading every document of the date; a catalogue
 * waits for it a bounded time, then answers from the source's metadata (the promoted columns) and says so, and the sample goes on, so
 * the next catalogue lists the document fields. A query (no bound) waits for the sample, as its fields need it.
 */
@Tag("kernel")
class KindSourcesSampleTest {

    private final AtomicInteger offered = new AtomicInteger();
    private final CountDownLatch slow = new CountDownLatch(1);

    private KindSources kinds() throws Exception {
        DataViewService data = mock(DataViewService.class);
        DataViewService.Dataset trade = new DataViewService.Dataset("trade", "trading", "TRD", "Trades", "", "transaction", "trade", "TRADE_ID",
                "trade-store", "Delta", "trade", false, false, List.of(new DataViewService.Column("TRADE_ID", "string", ""),
                        new DataViewService.Column("DESK", "string", "")));
        when(data.dataset("trade")).thenReturn(trade);
        when(data.walk(any(), any(), any(), any(), any(), anyBoolean(), anyLong(), any())).thenAnswer(inv -> {
            slow.await(20, TimeUnit.SECONDS);                           // the date's first read, slow while another job reads the lake
            DataViewService.RowSink sink = inv.getArgument(7);
            for (int i = 0; i < 5_000; i++) {                           // a date of 5,000 documents
                offered.incrementAndGet();
                Map<String, Object> doc = new LinkedHashMap<>();
                doc.put("TRADE_ID", "T-" + i);
                doc.put("DESK", "RATES");
                doc.put("BOOK", Map.of("NAME", "B-" + (i % 3)));
                if (!sink.row(Map.of(DataViewService.DOCUMENT, doc))) {
                    return new DataViewService.Walk(i + 1, i + 1, false, true, "documents");
                }
            }
            return new DataViewService.Walk(5_000, 5_000, false, false, "documents");
        });
        return new KindSources(data, mock(SourceRouter.class), mock(Entitlements.class), mock(EditionCommands.class), mock(PivotProperties.class),
                mock(com.ash.drishtiplatform.framework.engine.search.SearchProperties.class));
    }

    private static List<String> names(TabularSource s) {
        return s.fields().stream().map(f -> f.name()).toList();
    }

    @Test
    void aCatalogueAnswersFromMetadataWithinItsBoundAndTheSampleStopsAtItsSize() throws Exception {
        KindSources kinds = kinds();
        Viewer v = new Viewer("ann", new Principal("ann", List.of("admin")));
        long t0 = System.nanoTime();
        TabularSource first = kinds.catalogueWithin(Duration.ofMillis(300), () -> kinds.open(v, "trade", null));
        assertThat((System.nanoTime() - t0) / 1_000_000).as("bounded: never the sample's whole read").isLessThan(5_000);
        assertThat(names(first)).as("the promoted columns, from the metadata").containsExactly("TRADE_ID", "DESK");
        assertThat(String.valueOf(first.notes().get("documentFields"))).contains("being sampled").contains("ask again");

        slow.countDown();                                               // the sample goes on and keeps its fields
        TabularSource query = kinds.open(v, "trade", null);              // no bound (a query): waits for the sample
        assertThat(names(query)).as("the document fields once sampled").hasSizeGreaterThan(2).anyMatch(n -> n.contains("BOOK"));
        assertThat(String.valueOf(query.notes().get("documentFields"))).startsWith(KindSources.SAMPLE + " documents sampled");
        assertThat(offered.get()).as("stopped at the sample, never every document of the date").isEqualTo(KindSources.SAMPLE);

        TabularSource again = kinds.catalogueWithin(Duration.ofMillis(300), () -> kinds.open(v, "trade", null));
        assertThat(names(again)).as("the next catalogue lists them, from the kept sample").containsExactlyElementsOf(names(query));
        assertThat(offered.get()).as("sampled once").isEqualTo(KindSources.SAMPLE);
    }
}
