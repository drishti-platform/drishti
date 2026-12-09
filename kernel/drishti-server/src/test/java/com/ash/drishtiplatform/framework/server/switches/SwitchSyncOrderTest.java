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
package com.ash.drishtiplatform.framework.server.switches;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.framework.identity.OverrideStore;
import com.ash.drishtiplatform.framework.identity.SwitchLedger;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/**
 * What a peer sends is applied switches first, then documents: a module's entitlement rows (switches) are in place before its module-set
 * document (a document) takes effect, so a module is never installed on a node while its rows are still on the way.
 */
@Tag("kernel")
class SwitchSyncOrderTest {

    @Test
    void theSwitchesAreMergedBeforeTheDocuments() {
        SwitchLedger ledger = mock(SwitchLedger.class);
        OverrideStore documents = mock(OverrideStore.class);
        when(ledger.companion()).thenReturn(documents);
        SwitchLedger.Entry row = new SwitchLedger.Entry("module", "news", "role:*", false, "added at run time", "ann", 1L, "n-b", null);
        OverrideStore.Doc doc = new OverrideStore.Doc("module", "news", "{}", false, 1, 2L, "n-b", "ann", "", null);
        when(ledger.merge(anyCollection())).thenReturn(List.of(row));
        when(documents.merge(anyCollection())).thenReturn(List.of(doc));

        int applied = SwitchSync.apply(ledger, new SwitchSync.Wire(List.of(row), List.of(doc)), "n-b");

        InOrder order = inOrder(ledger, documents);
        order.verify(ledger).merge(List.of(row));
        order.verify(documents).merge(List.of(doc));
        assertThat(applied).isEqualTo(2);
    }

    @Test
    void aPeerWithNoDocumentsOrASingleServerWithNoStoreStillMergesTheSwitches() {
        SwitchLedger ledger = mock(SwitchLedger.class);
        SwitchLedger.Entry row = new SwitchLedger.Entry("command", "TRD", "*", false, "", "ann", 1L, "n-b", null);
        when(ledger.merge(anyCollection())).thenReturn(List.of(row));
        assertThat(SwitchSync.apply(ledger, new SwitchSync.Wire(List.of(row), List.of()), "n-b")).isEqualTo(1);
    }
}
