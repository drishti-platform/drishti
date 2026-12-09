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
package com.ash.drishtiplatform.framework.server.modules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.identity.OverrideStore;
import com.ash.drishtiplatform.framework.module.runtime.ModuleSet;
import com.ash.drishtiplatform.framework.module.runtime.ModuleSetDocument;
import com.ash.drishtiplatform.framework.module.runtime.ModuleSetDocument.State;
import com.ash.drishtiplatform.framework.module.runtime.ModuleSetStore;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/** The module set's store wired over the real override store: rows of scope module round-trip, merge between nodes, and the bean is made. */
@Tag("kernel")
class OverrideModuleLedgerTest {

    private static ModuleSetDocument doc(String id, State s) {
        return new ModuleSetDocument(id, "1.0.0", "", "", s, "admins", "why", "ash");
    }

    @Test
    void theModuleSetRoundTripsThroughTheRealOverrideStoreAndMergesToAnotherNode() {
        OverrideStore store = OverrideStore.inMemory("n1");
        ModuleSetStore a = new ModuleSetStore(new OverrideModuleLedger(store));
        a.put(doc("risk", State.ACTIVE), "add", "ash");
        a.put(doc("news", State.ACTIVE), "add", "ash");
        a.remove("news", "no more", "ash");
        assertThat(store.entries()).as("the rows are the override store's own, scope module").allMatch(d -> OverrideStore.MODULE.equals(d.scope()));
        ModuleSet s = a.set(List.of("geo"), null, List.of());
        assertThat(s.installed()).containsExactly("geo", "risk");
        OverrideStore other = OverrideStore.inMemory("n2");
        other.merge(store.entries());
        assertThat(new ModuleSetStore(new OverrideModuleLedger(other)).set(List.of("geo"), null, List.of()).fingerprint()).isEqualTo(s.fingerprint());
        assertThatThrownBy(() -> a.put(new ModuleSetDocument("Bad id", "", "", "", State.ACTIVE, "", "", ""), "x", "y")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theBeanIsMadeOverTheOverrideStoreAndAbsentWithoutOne() {
        ModuleConfiguration c = new ModuleConfiguration();
        assertThat(c.moduleSetStore(provider(OverrideStore.inMemory("n1")))).isNotNull();
        assertThat(c.moduleSetStore(provider(null))).isNull();
    }

    @SuppressWarnings("unchecked")
    private static ObjectProvider<OverrideStore> provider(OverrideStore o) {
        ObjectProvider<OverrideStore> p = org.mockito.Mockito.mock(ObjectProvider.class);
        org.mockito.Mockito.when(p.getIfAvailable()).thenReturn(o);
        return p;
    }
}
