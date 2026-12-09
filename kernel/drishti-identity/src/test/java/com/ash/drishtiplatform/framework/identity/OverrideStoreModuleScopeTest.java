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
package com.ash.drishtiplatform.framework.identity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The scope {@code module} of the override store: put, gossip merge, log, removed (no schema change: the scope is a text column). */
@Tag("kernel")
class OverrideStoreModuleScopeTest {

    @Test
    void putIsReadBackAndLogged() {
        OverrideStore s = OverrideStore.inMemory("n1");
        OverrideStore.Doc d = s.set(OverrideStore.MODULE, "geo", "{\"id\":\"geo\"}", false, "add", "ash");
        assertEquals("module:geo", d.key());
        assertEquals(1, d.version());
        assertEquals(List.of("geo"), List.copyOf(s.active(OverrideStore.MODULE).keySet()));
        s.set(OverrideStore.MODULE, "geo", "{\"id\":\"geo\",\"v\":2}", false, "edit", "ash");
        assertEquals(2, s.history(OverrideStore.MODULE, "geo").size());
        assertEquals(2, s.find(OverrideStore.MODULE, "geo").orElseThrow().version());
    }

    @Test
    void aPeersNewerDocumentMergesAndAnOlderOneDoesNot() {
        OverrideStore a = OverrideStore.inMemory("n1");
        OverrideStore b = OverrideStore.inMemory("n2");
        a.set(OverrideStore.MODULE, "geo", "A", false, "r", "x");
        List<OverrideStore.Doc> applied = b.merge(a.entries());
        assertEquals(1, applied.size());
        assertEquals("A", b.find(OverrideStore.MODULE, "geo").orElseThrow().document());
        assertEquals(a.hash(), b.hash());
        assertTrue(a.merge(b.entries()).isEmpty());
        b.set(OverrideStore.MODULE, "geo", "B", false, "r", "x");
        assertEquals(1, a.merge(b.entries()).size());
        assertEquals("B", a.find(OverrideStore.MODULE, "geo").orElseThrow().document());
        assertEquals(2, a.history(OverrideStore.MODULE, "geo").size());
    }

    @Test
    void removedLeavesTheActiveListButStaysAsARow() {
        OverrideStore s = OverrideStore.inMemory("n1");
        s.set(OverrideStore.MODULE, "geo", "A", false, "add", "x");
        s.set(OverrideStore.MODULE, "geo", "", true, "remove", "x");
        assertTrue(s.active(OverrideStore.MODULE).isEmpty());
        assertTrue(s.find(OverrideStore.MODULE, "geo").orElseThrow().removed());
        assertEquals(2, s.history(OverrideStore.MODULE, "geo").size());
    }

    @Test
    void scopesDoNotMix() {
        OverrideStore s = OverrideStore.inMemory("n1");
        s.set(OverrideStore.MODULE, "x", "m", false, "r", "a");
        s.set(OverrideStore.CONNECTOR, "x", "c", false, "r", "a");
        assertEquals("m", s.active(OverrideStore.MODULE).get("x").document());
        assertEquals("c", s.active(OverrideStore.CONNECTOR).get("x").document());
    }
}
