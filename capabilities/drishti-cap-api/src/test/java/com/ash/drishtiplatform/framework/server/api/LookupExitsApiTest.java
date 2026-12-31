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
package com.ash.drishtiplatform.framework.server.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.engine.history.HistoryService;
import com.ash.drishtiplatform.framework.engine.search.StructuredSearch;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.engine.time.BusinessDates;
import com.ash.drishtiplatform.framework.rachana.LiveCompiler;
import com.ash.drishtiplatform.framework.server.data.InternalOnlyExits;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** The API copy (the raw record, Records.raw) and the search exports refuse a live lookup's answer without the terms acknowledgement. */
@Tag("kernel")
class LookupExitsApiTest {

    static final Principal ADA = new Principal("ada", List.of("admin"));
    static final EntityRef TSLA = EntityRef.of("quote", "QUOTE-TSLA");

    static RecordReads reads(boolean ok, Map<String, Object> data) {
        SourceRouter router = Mockito.mock(SourceRouter.class);
        Mockito.when(router.fetch(Mockito.any(EntityRef.class), Mockito.any(AsOf.class))).thenAnswer(i -> CompletableFuture.completedFuture(
                new EntityDocument(i.getArgument(0), DataNode.of(data), new Provenance("news-lookup", 1, Instant.now(), false))));
        Entitlements ent = Mockito.mock(Entitlements.class);
        Mockito.when(ent.redact(Mockito.any(), Mockito.any())).thenAnswer(i -> i.getArgument(1));
        return new RecordReads(router, Mockito.mock(BusinessDates.class), ent, Mockito.mock(LiveCompiler.class),
                Mockito.mock(com.ash.drishtiplatform.rachana.format.Formats.class), Mockito.mock(HistoryService.class),
                new InternalOnlyExits(ok, List.of("lookup-news", "lookup-quote")));
    }

    static final Map<String, Object> LOOKED_UP = Map.of("QUOTE_ID", "QUOTE-TSLA", "PROVENANCE", Map.of("VIA", "lookup", "INTERNAL_ONLY", true));

    @Test
    void theApiCopyOfALookedUpAnswerIsRefusedInWordsAndASnapshotIsNot() {
        assertThatThrownBy(() -> reads(false, LOOKED_UP).raw("quote", "QUOTE-TSLA", AsOf.LATEST, ADA)).isInstanceOf(DrishtiException.class)
                .hasMessageContaining("quote QUOTE-TSLA is a live lookup's answer").hasMessageContaining("through an API copy");
        assertThatThrownBy(() -> reads(false, Map.of("QUOTE_ID", "QUOTE-TSLA")).raw("lookup-quote", "QUOTE-TSLA", AsOf.LATEST, ADA))
                .hasMessageContaining("lookup-quote holds live lookup answers");
        assertThat(reads(false, Map.of("QUOTE_ID", "QUOTE-MSFT")).raw("quote", "QUOTE-MSFT", AsOf.LATEST, ADA)).isNotNull();
        assertThat(reads(true, LOOKED_UP).raw("quote", "QUOTE-TSLA", AsOf.LATEST, ADA)).isNotNull();
    }

    @Test
    void aSearchExportThatWouldCarryACacheKindIsRefusedWhole() {
        Searches searches = Mockito.mock(Searches.class);
        Mockito.when(searches.search(Mockito.anyString(), Mockito.any(), Mockito.any())).thenReturn(Map.of("columns", List.of("PRICE"), "labels", Map.of(),
                "rows", List.of(new StructuredSearch.Row(EntityRef.of("quote", "QUOTE-MSFT"), "Microsoft", Map.of("PRICE", 1)),
                        new StructuredSearch.Row(EntityRef.of("lookup-quote", "QUOTE-TSLA"), "Tesla", Map.of("PRICE", 2)))));
        SearchController c = new SearchController(searches);
        c.exits(new InternalOnlyExits(false, List.of("lookup-news", "lookup-quote")));
        assertThatThrownBy(() -> c.csv("QUOTE TSLA", AsOf.LATEST, ADA)).hasMessageContaining("through a search export");
        assertThatThrownBy(() -> c.jsonl("QUOTE TSLA", AsOf.LATEST, ADA)).hasMessageContaining("through a search export");
        c.exits(new InternalOnlyExits(true, List.of("lookup-news", "lookup-quote")));
        assertThat(c.csv("QUOTE TSLA", AsOf.LATEST, ADA)).contains("QUOTE-TSLA");
    }
}
