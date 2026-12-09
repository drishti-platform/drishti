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
package com.ash.drishtiplatform.framework.module.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ash.drishtiplatform.api.kernel.api.ledger.StampedDocument;
import com.ash.drishtiplatform.framework.module.runtime.ModuleSet.Offered;
import com.ash.drishtiplatform.framework.module.runtime.ModuleSet.Status;
import com.ash.drishtiplatform.framework.module.runtime.ModuleSetDocument.State;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The module set: distribution plus documents, merge by (stamp, node), required modules, hash selection, requirements, the fingerprint. */
@Tag("kernel")
class ModuleSetTest {

    private static final String H1 = "a".repeat(64);
    private static final String H2 = "b".repeat(64);
    private static final String S1 = "c".repeat(64);

    private static Offered pkg(String id, String version, String hash, String... requires) {
        return new Offered(id, version, hash, List.of(requires));
    }

    /** A ledger row as the identity module's store would hand it over. */
    private record Row(String scope, String name, String document, boolean removed, long version, long stamp, String node, String actor,
            String reason, Instant at) implements StampedDocument {}

    private static Row row(String id, ModuleSetDocument d, long stamp, String node) {
        return new Row(StampedDocument.MODULE_SCOPE, id, d.toJson(), false, 1, stamp, node, "a", "r", Instant.EPOCH);
    }

    private static Row gone(String id, long stamp, String node) {
        return new Row(StampedDocument.MODULE_SCOPE, id, "", true, 1, stamp, node, "a", "r", Instant.EPOCH);
    }

    private static ModuleSetDocument doc(String id, State s, String hash) {
        return new ModuleSetDocument(id, "1.0.0", hash, hash.isEmpty() ? "" : S1, s, "admins", "why", "ash");
    }

    private static final List<Offered> OFFER = List.of(pkg("geo", "1.0.0", H1), pkg("risk", "1.0.0", H1), pkg("news", "1.0.0", H1));

    @Test
    void noDistributionEveryOfferedPackageIsInstalled() {
        ModuleSet s = ModuleSet.of(null, null, null, OFFER);
        assertEquals(List.of("geo", "news", "risk"), s.installed());
        assertFalse(s.hasDistribution());
        assertTrue(s.available().isEmpty());
        assertTrue(s.problems().isEmpty());
        assertEquals(Status.INSTALLED, s.state("geo"));
        assertEquals(Status.ABSENT, s.state("nothing"));
    }

    @Test
    void baseOnlyTheFoldersOnlyOffer() {
        ModuleSet s = ModuleSet.of(List.of("geo"), null, List.of(), OFFER);
        assertEquals(List.of("geo"), s.installed());
        assertEquals(List.of("news", "risk"), s.available().stream().map(Offered::id).toList());
        assertEquals(Status.AVAILABLE, s.state("risk"));
        assertTrue(s.problems().isEmpty());
        assertEquals(H1, s.packageOf("geo").orElseThrow().contentHash());
    }

    @Test
    void anActiveDocumentAddsAnOfferedModule() {
        ModuleSet s = ModuleSet.of(List.of("geo"), null, List.of(row("risk", doc("risk", State.ACTIVE, ""), 5, "n1")), OFFER);
        assertEquals(List.of("geo", "risk"), s.installed());
        assertEquals(Status.INSTALLED, s.state("risk"));
        assertEquals("admins", s.document("risk").orElseThrow().entitle());
    }

    @Test
    void aStagedDocumentAddsNothingYetAndIsNotAvailable() {
        ModuleSet s = ModuleSet.of(List.of("geo"), null, List.of(row("risk", doc("risk", State.STAGED, H1), 5, "n1")), OFFER);
        assertEquals(List.of("geo"), s.installed());
        assertEquals(Status.STAGED, s.state("risk"));
        assertEquals(List.of("news"), s.available().stream().map(Offered::id).toList());
    }

    @Test
    void withNoDistributionAStagedPackageDoesNotLoadUntilGo() {
        ModuleSet s = ModuleSet.of(null, null, List.of(row("risk", doc("risk", State.STAGED, H1), 5, "n1")), OFFER);
        assertEquals(List.of("geo", "news"), s.installed());
        assertEquals(Status.STAGED, s.state("risk"));
        ModuleSet go = ModuleSet.of(null, null, List.of(row("risk", doc("risk", State.ACTIVE, H1), 6, "n1")), OFFER);
        assertEquals(List.of("geo", "news", "risk"), go.installed());
    }

    @Test
    void aStagedDocumentOfAMemberChangesNothing() {
        ModuleSet s = ModuleSet.of(List.of("geo"), null, List.of(row("geo", doc("geo", State.STAGED, H2), 5, "n1")),
                List.of(pkg("geo", "1.0.0", H1), pkg("geo", "2.0.0", H2)));
        assertEquals(Status.INSTALLED, s.state("geo"));
        // two packages and the set names none (the staged one is not yet the choice): refused in words
        assertTrue(s.problems().get(0).contains("offered by 2 packages"), s.problems().toString());
    }

    @Test
    void aLeavingOrRemovedDocumentTakesABaseModuleOut() {
        ModuleSet leaving = ModuleSet.of(List.of("geo", "news"), null, List.of(row("news", doc("news", State.LEAVING, ""), 5, "n1")), OFFER);
        assertEquals(List.of("geo"), leaving.installed());
        assertEquals(Status.LEAVING, leaving.state("news"));
        assertTrue(leaving.available().stream().noneMatch(o -> o.id().equals("news")) || leaving.state("news") == Status.LEAVING);
        ModuleSet removed = ModuleSet.of(List.of("geo", "news"), null, List.of(gone("news", 5, "n1")), OFFER);
        assertEquals(List.of("geo"), removed.installed());
        assertEquals(Status.AVAILABLE, removed.state("news"));
    }

    @Test
    void removingARequiredModuleIsRefusedInWords() {
        ModuleSet s = ModuleSet.of(List.of("geo", "news"), List.of("geo"), List.of(gone("geo", 5, "n1"), row("news", doc("news", State.LEAVING, ""), 5, "n1")), OFFER);
        assertEquals(List.of("geo"), s.installed());
        assertEquals(List.of("`geo` is required by the distribution: it cannot be removed, so it stays."), s.problems());
        assertEquals(Status.INSTALLED, s.state("geo"));
    }

    @Test
    void aRequiredModuleIsInTheBaseEvenWhenTheDistributionListForgotIt() {
        ModuleSet s = ModuleSet.of(List.of("news"), List.of("geo"), null, OFFER);
        assertEquals(List.of("geo", "news"), s.installed());
    }

    @Test
    void theNewerByStampThenNodeWinsInEitherOrder() {
        Row add = row("risk", doc("risk", State.ACTIVE, ""), 5, "n1");
        Row rem = gone("risk", 7, "n1");
        assertEquals(List.of("geo"), ModuleSet.of(List.of("geo"), null, List.of(add, rem), OFFER).installed());
        assertEquals(List.of("geo"), ModuleSet.of(List.of("geo"), null, List.of(rem, add), OFFER).installed());
        // same stamp: the greater node id wins
        Row addB = row("risk", doc("risk", State.ACTIVE, ""), 9, "n2");
        Row remA = gone("risk", 9, "n1");
        assertEquals(List.of("geo", "risk"), ModuleSet.of(List.of("geo"), null, List.of(addB, remA), OFFER).installed());
        assertEquals(List.of("geo", "risk"), ModuleSet.of(List.of("geo"), null, List.of(remA, addB), OFFER).installed());
        // a full tie is settled by the text, not by the order
        Row t1 = row("risk", doc("risk", State.ACTIVE, ""), 9, "n1");
        Row t2 = gone("risk", 9, "n1");
        assertEquals(ModuleSet.of(List.of("geo"), null, List.of(t1, t2), OFFER).fingerprint(), ModuleSet.of(List.of("geo"), null, List.of(t2, t1), OFFER).fingerprint());
    }

    @Test
    void anyOrderOfManyDocumentsGivesOneAnswer() {
        List<Row> rows = new ArrayList<>();
        Random r = new Random(7);
        String[] ids = {"geo", "risk", "news"};
        for (int i = 0; i < 30; i++) {
            String id = ids[r.nextInt(3)];
            rows.add(r.nextBoolean() ? row(id, doc(id, State.values()[r.nextInt(3)] == State.STAGED ? State.ACTIVE : State.LEAVING, ""), r.nextInt(6), "n" + r.nextInt(3))
                    : gone(id, r.nextInt(6), "n" + r.nextInt(3)));
        }
        String want = ModuleSet.of(List.of("geo"), List.of(), rows, OFFER).fingerprint();
        for (int k = 0; k < 40; k++) {
            Collections.shuffle(rows, r);
            assertEquals(want, ModuleSet.of(List.of("geo"), List.of(), rows, OFFER).fingerprint());
        }
    }

    @Test
    void aContentHashSelectsThePackageAndTheOtherIsAvailable() {
        List<Offered> two = List.of(pkg("geo", "1.0.0", H1), pkg("geo", "2.0.0", H2));
        ModuleSet s = ModuleSet.of(List.of("geo"), null, List.of(row("geo", doc("geo", State.ACTIVE, H2), 5, "n1")), two);
        assertEquals("2.0.0", s.packageOf("geo").orElseThrow().version());
        assertEquals(List.of("1.0.0"), s.available().stream().map(Offered::version).toList());
        assertTrue(s.problems().isEmpty());
        // without the document the two are refused in words and none is chosen
        ModuleSet none = ModuleSet.of(List.of("geo"), null, List.of(), two);
        assertTrue(none.packageOf("geo").isEmpty());
        assertTrue(none.problems().get(0).contains("offered by 2 packages"));
    }

    @Test
    void aHashNoFolderOffersIsWaitingForTheFile() {
        ModuleSet s = ModuleSet.of(List.of("geo"), null, List.of(row("geo", doc("geo", State.ACTIVE, H2), 5, "n1")), List.of(pkg("geo", "1.0.0", H1)));
        assertTrue(s.packageOf("geo").isEmpty());
        assertEquals(Status.INSTALLED, s.state("geo"));
        assertTrue(s.problems().get(0).contains("waiting for its file"));
        assertEquals(List.of("1.0.0"), s.available().stream().map(Offered::version).toList());
    }

    @Test
    void aMemberWithNoOfferedPackageIsReported() {
        ModuleSet s = ModuleSet.of(List.of("ghost"), null, null, OFFER);
        assertTrue(s.problems().get(0).contains("no folder offers its package"));
    }

    @Test
    void aMissingRequirementIsNamedAndNotAdded() {
        List<Offered> o = List.of(pkg("geo", "1.0.0", H1, "base"), pkg("base", "1.0.0", H1));
        ModuleSet s = ModuleSet.of(List.of("geo"), null, null, o);
        assertEquals(List.of("geo"), s.installed());
        assertEquals(List.of("`geo` requires `base`, which is not in the module set; add `base` first."), s.problems());
        assertTrue(ModuleSet.of(List.of("geo", "base"), null, null, o).problems().isEmpty());
    }

    @Test
    void anUnreadableOrMismatchedDocumentIsIgnoredWithAReason() {
        Row bad = new Row(StampedDocument.MODULE_SCOPE, "risk", "{\"id\":\"risk\",\"colour\":\"red\"}", false, 1, 5, "n1", "", "", Instant.EPOCH);
        Row wrong = row("news", doc("risk", State.ACTIVE, ""), 5, "n1");
        ModuleSet s = ModuleSet.of(List.of("geo"), null, List.of(bad, wrong), OFFER);
        assertEquals(List.of("geo"), s.installed());
        assertEquals(2, s.problems().size());
        assertTrue(s.problems().stream().anyMatch(p -> p.contains("no field colour")));
        // rows of another scope are not documents of the set
        Row other = new Row("setting", "risk", "x", false, 1, 5, "n1", "", "", Instant.EPOCH);
        assertTrue(ModuleSet.of(List.of("geo"), null, List.of(other), OFFER).problems().isEmpty());
    }

    @Test
    void theFingerprintIsStableAndSeesEveryDecision() {
        List<Row> rows = List.of(row("risk", doc("risk", State.ACTIVE, ""), 5, "n1"));
        String a = ModuleSet.of(List.of("geo"), null, rows, OFFER).fingerprint();
        // a second node: other stamp and node, same decision; offers and distribution listed in another order
        String b = ModuleSet.of(List.of("geo"), null, List.of(row("risk", doc("risk", State.ACTIVE, ""), 99, "n9")), List.of(OFFER.get(2), OFFER.get(1), OFFER.get(0))).fingerprint();
        assertEquals(a, b);
        assertEquals(64, a.length());
        assertTrue(!a.equals(ModuleSet.of(List.of("geo"), null, null, OFFER).fingerprint()));
        assertTrue(!a.equals(ModuleSet.of(List.of("geo", "news"), null, rows, OFFER).fingerprint()));
        assertTrue(!a.equals(ModuleSet.of(List.of("geo"), null, List.of(row("risk", doc("risk", State.LEAVING, ""), 5, "n1")), OFFER).fingerprint()));
        assertTrue(!a.equals(ModuleSet.of(List.of("geo"), null, rows, List.of(pkg("geo", "1.0.0", H2), pkg("risk", "1.0.0", H1), pkg("news", "1.0.0", H1))).fingerprint()));
    }

    @Test
    void theDocumentIsClosedJsonAndRoundTrips() {
        ModuleSetDocument d = doc("geo", State.ACTIVE, H1);
        assertEquals(d, ModuleSetDocument.read(d.toJson()));
        assertEquals(d.toJson(), ModuleSetDocument.read(d.toJson()).toJson());
        assertThrows(IllegalArgumentException.class, () -> ModuleSetDocument.read("{\"id\":\"geo\",\"state\":\"active\",\"extra\":\"x\"}"));
        assertThrows(IllegalArgumentException.class, () -> ModuleSetDocument.read("[]"));
        assertThrows(IllegalArgumentException.class, () -> ModuleSetDocument.read("not json"));
        assertThrows(IllegalArgumentException.class, () -> ModuleSetDocument.read("{\"id\":\"geo\",\"state\":\"paused\"}"));
        assertThrows(IllegalArgumentException.class, () -> ModuleSetDocument.read("{\"id\":\"Geo!\",\"state\":\"active\"}"));
        assertThrows(IllegalArgumentException.class, () -> ModuleSetDocument.read("{\"id\":\"geo\"}"));
        assertThrows(IllegalArgumentException.class, () -> ModuleSetDocument.read("{\"id\":\"geo\",\"state\":\"active\",\"contentHash\":\"zz\"}"));
        assertThrows(IllegalArgumentException.class, () -> ModuleSetDocument.read("{\"id\":\"geo\",\"state\":\"staged\"}"));
        assertThrows(IllegalArgumentException.class, () -> ModuleSetDocument.read("{\"id\":\"geo\",\"state\":\"active\",\"version\":3}"));
    }

    /** A ledger over a list, with the stamp and node of one node; a merge keeps the newer row of each name. */
    private static final class FakeLedger implements ModuleSetStore.Ledger {
        private final java.util.Map<String, Row> rows = new java.util.TreeMap<>();
        private final String node;
        private long clock;

        FakeLedger(String node) {
            this.node = node;
        }

        @Override
        public List<Row> entries() {
            return List.copyOf(rows.values());
        }

        @Override
        public Row set(String scope, String name, String document, boolean removed, String reason, String actor) {
            Row r = new Row(scope, name, document, removed, 1, ++clock, node, actor, reason, Instant.EPOCH);
            rows.put(scope + ":" + name, r);
            return r;
        }

        void merge(List<Row> theirs) {
            theirs.forEach(t -> rows.merge(t.scope() + ":" + t.name(), t, (a, b) -> b.newerThan(a) ? b : a));
        }
    }

    @Test
    void theStoreAdapterRoundTripsThroughTheLedgerAndRestartsStable() {
        FakeLedger store = new FakeLedger("n1");
        ModuleSetStore a = new ModuleSetStore(store);
        a.put(doc("risk", State.ACTIVE, ""), "add", "ash");
        a.put(doc("news", State.ACTIVE, ""), "add", "ash");
        a.remove("news", "no more", "ash");
        ModuleSet s = a.set(List.of("geo"), null, OFFER);
        assertEquals(List.of("geo", "risk"), s.installed());
        // a restart: the same rows re-read give the same fingerprint
        FakeLedger other = new FakeLedger("n2");
        other.merge(store.entries());
        assertEquals(s.fingerprint(), new ModuleSetStore(other).set(List.of("geo"), null, OFFER).fingerprint());
        assertThrows(IllegalArgumentException.class, () -> a.put(new ModuleSetDocument("Bad id", "", "", "", State.ACTIVE, "", "", ""), "x", "y"));
    }
}
