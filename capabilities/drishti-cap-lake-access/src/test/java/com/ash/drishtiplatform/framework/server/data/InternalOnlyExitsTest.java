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
package com.ash.drishtiplatform.framework.server.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.edition.EditionCommands;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** A live lookup's answer leaves by no download, API copy or GenUI read without the terms acknowledgement; the Data view's exits refuse in words. */
@Tag("kernel")
class InternalOnlyExitsTest {

    static final DataNode LOOKED_UP = DataNode.of(Map.of("QUOTE_ID", "QUOTE-TSLA", "PROVENANCE", Map.of("VIA", "lookup", "INTERNAL_ONLY", true)));
    static final DataNode SNAPSHOT = DataNode.of(Map.of("QUOTE_ID", "QUOTE-MSFT", "PROVENANCE", Map.of("FEED", "news-and-markets")));

    static InternalOnlyExits exits(boolean ok) {
        return new InternalOnlyExits(ok, List.of("lookup-news", " lookup-quote "));
    }

    @Test
    void aLookedUpAnswerIsMarkedAndASnapshotIsNot() {
        assertThat(InternalOnlyExits.marked(LOOKED_UP)).isTrue();
        assertThat(InternalOnlyExits.marked(DataNode.of(Map.of("PROVENANCE", Map.of("VIA", "lookup"))))).isTrue();
        assertThat(InternalOnlyExits.marked(SNAPSHOT)).isFalse();
        assertThat(InternalOnlyExits.marked(DataNode.of(Map.of("PRICE", 1)))).isFalse();
        assertThat(InternalOnlyExits.marked(null)).isFalse();
    }

    @Test
    void withoutTheAcknowledgementEveryExitRefusesInWords() {
        InternalOnlyExits x = exits(false);
        for (String exit : List.of(InternalOnlyExits.DOWNLOAD, InternalOnlyExits.FLIGHT, InternalOnlyExits.CHART, InternalOnlyExits.PIVOT_EXPORT,
                InternalOnlyExits.SEARCH_EXPORT, InternalOnlyExits.API_COPY, InternalOnlyExits.GENUI)) {
            assertThatThrownBy(() -> x.checkKind("lookup-quote", exit)).isInstanceOf(DrishtiException.class)
                    .satisfies(e -> assertThat(((DrishtiException) e).errorCode()).isEqualTo(ErrorCode.FORBIDDEN))
                    .hasMessageContaining("lookup-quote holds live lookup answers").hasMessageContaining("through " + exit)
                    .hasMessageContaining("DRISHTI_NEWS_LOOKUP_INTERNAL_OK=true");
            assertThatThrownBy(() -> x.checkDoc(EntityRef.of("quote", "QUOTE-TSLA"), LOOKED_UP, exit))
                    .hasMessageContaining("quote QUOTE-TSLA is a live lookup's answer, marked internal only");
        }
        assertThatCode(() -> x.checkKind("quote", InternalOnlyExits.DOWNLOAD)).doesNotThrowAnyException();
        assertThatCode(() -> x.checkDoc(EntityRef.of("quote", "QUOTE-MSFT"), SNAPSHOT, InternalOnlyExits.API_COPY)).doesNotThrowAnyException();
    }

    @Test
    void withTheAcknowledgementNothingIsRefused() {
        InternalOnlyExits x = exits(true);
        assertThat(x.open()).isTrue();
        assertThatCode(() -> x.checkKind("lookup-quote", InternalOnlyExits.DOWNLOAD)).doesNotThrowAnyException();
        assertThatCode(() -> x.checkDoc(EntityRef.of("quote", "QUOTE-TSLA"), LOOKED_UP, InternalOnlyExits.GENUI)).doesNotThrowAnyException();
        assertThat(x.refusalFor("tables: [lookup-quote]", InternalOnlyExits.GENUI)).isEmpty();
    }

    @Test
    void theGuardOfAWalkKeepsTheFastPathWhereNoAnswerCanBe() {
        UnaryOperator<DataNode> mask = d -> d;
        assertThat(exits(true).guard(null, true, InternalOnlyExits.DOWNLOAD)).isNull();               // acknowledged: the column scan stays
        assertThat(exits(false).guard(null, false, InternalOnlyExits.DOWNLOAD)).isNull();              // a kind not marked internal only
        assertThat(exits(false).guard(mask, false, InternalOnlyExits.DOWNLOAD)).isSameAs(mask);
        UnaryOperator<DataNode> g = exits(false).guard(null, true, InternalOnlyExits.DOWNLOAD);
        assertThat(g.apply(SNAPSHOT)).isSameAs(SNAPSHOT);
        assertThatThrownBy(() -> g.apply(LOOKED_UP)).hasMessageContaining("through a download");
    }

    @Test
    void aBoardThatNamesACacheKindIsFound() {
        InternalOnlyExits x = exits(false);
        assertThat(x.kindsNamed("tables: [lookup-quote, quote]\nkind: lookup-news")).containsExactly("lookup-news", "lookup-quote");
        assertThat(x.kindsNamed("tables: [my-lookup-quotes, lookup-quote-x]")).isEmpty();
        assertThat(x.refusalFor("rows: $.lookup-quote", InternalOnlyExits.GENUI)).hasValueSatisfying(w -> assertThat(w).contains("through a GenUI read"));
    }

    @Test
    void theDataViewRefusesACacheKindsDownloadAndFlightReadBeforeReadingAnything() throws Exception {
        DataViewService data = Mockito.mock(DataViewService.class);
        Mockito.when(data.dataset("lookup-quote")).thenReturn(new DataViewService.Dataset("lookup-quote", "news-and-markets", "LQ", "Lookup quotes", "",
                "reference", "entity", "QUOTE_ID", "news-lookup-cache", "delta", "news.lookup-quote", true, true, List.of()));
        EditionCommands edition = Mockito.mock(EditionCommands.class, Mockito.RETURNS_DEEP_STUBS);
        Mockito.when(edition.edition().wordOn(Mockito.anyString())).thenReturn(true);
        DataViewController c = new DataViewController(data, Mockito.mock(Entitlements.class), edition, Mockito.mock(AuditLog.class), exits(false),
                true, true, Duration.ofSeconds(5));
        Principal p = new Principal("ada", List.of("admin"));
        assertThatThrownBy(() -> c.flightSelection(p, "lookup-quote", null, List.of(), List.of())).isInstanceOf(DrishtiException.class)
                .hasMessageContaining("lookup-quote holds live lookup answers").hasMessageContaining("through a download");
        Mockito.verify(data, Mockito.never()).walk(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.anyBoolean(),
                Mockito.anyLong(), Mockito.any());
    }
}
