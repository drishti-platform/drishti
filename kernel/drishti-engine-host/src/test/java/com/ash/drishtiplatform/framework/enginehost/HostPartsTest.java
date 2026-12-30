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
package com.ash.drishtiplatform.framework.enginehost;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.engine.Aggregate;
import com.ash.drishtiplatform.api.engine.Descriptor;
import com.ash.drishtiplatform.api.engine.Descriptors;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.Filter;
import com.ash.drishtiplatform.api.engine.GroupScan;
import com.ash.drishtiplatform.api.engine.InputTable;
import com.ash.drishtiplatform.api.engine.Scan;
import com.ash.drishtiplatform.api.engine.Visibility;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The host's parts on their own: the inputs over the read API, the grouped scan, the licence file, version ranges, pack uses. */
@Tag("kernel")
class HostPartsTest {

    private static final String DESCRIPTOR = """
            engine: 1
            id: probe
            version: 1.0.0
            title: Probe
            about: A descriptor for the host's tests.
            publisher: { id: test, name: Test }
            product: test
            api: "0.1"
            inputs:
              items:
                contract: sample/item@1
                about: items
                key: [ ID ]
                columns: [ ID, GROUP, QTY, AMOUNT, OWNER ]
                scope-columns: [ GROUP ]
            outputs:
              totals:
                title: Totals
                about: totals
                key: [ GROUP ]
                columns:
                  - { name: GROUP, type: string, nullable: false }
                  - { name: OWNER, type: string, nullable: true, passes: items.OWNER }
            """;

    private static LakeInputs inputs(ViewerAccess viewer, Map<String, RowRule> wheres, Fixtures.Kinds data) {
        Descriptor d = Descriptors.parse(DESCRIPTOR);
        Map<String, InputBinder.Bound> bound = Map.of("items", new InputBinder.Bound("items", "sample/item@1", List.of("item"), 1, "named",
                Map.of("GROUP", "TT_GROUP"), null));
        return inputs(viewer, wheres, data, null);
    }

    private static LakeInputs inputs(ViewerAccess viewer, Map<String, RowRule> wheres, Fixtures.Kinds data, Visibility.Grants grants) {
        Descriptor d = Descriptors.parse(DESCRIPTOR);
        Map<String, InputBinder.Bound> bound = Map.of("items", new InputBinder.Bound("items", "sample/item@1", List.of("item"), 1, "named",
                Map.of("GROUP", "TT_GROUP"), null));
        return new LakeInputs(d, bound, data, viewer, null, wheres, new AtomicLong(), grants, false);
    }

    private static Fixtures.Kinds owned() {
        Fixtures.Kinds k = new Fixtures.Kinds();
        k.put("item", new ColumnSet(new String[] {"i1", "i2", "i3"}, Map.of("QTY", new double[] {1, 2, 3}, "AMOUNT", new double[] {0.1, 0.2, 0.3}),
                Map.of("TT_GROUP", new String[] {"A", "B", "A"}, "OWNER", new String[] {"ann", "bob", "cy"}), LocalDate.of(2026, 11, 20)));
        return k;
    }

    @Test
    void anUnfilteredScanHandsTheReadersArraysOverAndTheColumnMapRenames() throws Exception {
        Fixtures.Kinds data = owned();
        InputTable t = inputs(Fixtures.viewer("ann", Map.of(), Set.of()), Map.of(), data).table("items");
        assertThat(t.present()).isTrue();
        assertThat(t.columns()).containsExactlyInAnyOrder("ID", "GROUP", "QTY", "AMOUNT", "OWNER");
        List<double[]> seen = new ArrayList<>();
        List<String> groups = new ArrayList<>();
        t.scan(new Scan(List.of("ID", "GROUP", "QTY"), Filter.ALL, 100), b -> {
            seen.add(b.numbers("QTY"));
            for (int i = 0; i < b.rows(); i++) {
                groups.add(b.texts("ID")[i] + ":" + b.texts("GROUP")[i] + ":" + b.integers("QTY")[i]);
            }
        });
        assertThat(seen.get(0)).as("by reference, not copied").isSameAs(data.sets.get("item").numbers().get("QTY"));
        assertThat(groups).containsExactly("i1:A:1", "i2:B:2", "i3:A:3");
        assertThat(data.reads.get()).as("read once per session").isEqualTo(1);
    }

    /**
     * ENGINE_SPEC 5.2 rules 8 and 9: a stamp is composed from the sources' data versions without reading a row and is fixed once taken;
     * the rows a scan read are released when it ends (the next scan reads the source again; the source's column cache is the one copy),
     * while what the read showed (present, columns, rows) is kept.
     */
    @Test
    void aStampIsNotAReadAndAScansRowsAreNotKept() throws Exception {
        Fixtures.Kinds data = owned();
        InputTable t = inputs(Fixtures.viewer("ann", Map.of(), Set.of()), Map.of(), data).table("items");
        assertThat(t.stamp()).isEqualTo("item=v1");
        assertThat(data.reads.get()).as("a stamp reads no row").isZero();
        t.scan(new Scan(List.of("ID"), Filter.ALL, 100), b -> { });
        assertThat(t.present()).isTrue();
        assertThat(t.rows()).isEqualTo(3);
        assertThat(data.reads.get()).isEqualTo(1);
        t.scan(new Scan(List.of("ID"), Filter.ALL, 100), b -> { });
        assertThat(data.reads.get()).as("released after the scan: read again").isEqualTo(2);
        assertThat(t.columns()).as("the outline is kept").contains("GROUP");
        assertThat(data.reads.get()).isEqualTo(2);
        // a commit after the stamp was fixed: the stamp stays, and a read of the new version is refused as "preparing", never served
        // under the old stamp (the host is told: the session is stale)
        data.stamps.put("item", "v2");
        assertThat(t.stamp()).as("fixed once taken").isEqualTo("item=v1");
        assertThatThrownBy(() -> t.scan(new Scan(List.of("ID"), Filter.ALL, 100), b -> { }))
                .isInstanceOfSatisfying(EngineException.class, e -> assertThat(e.code()).isEqualTo("ENG-5025")).hasMessageContaining("item=v2");
    }

    /** Two kinds of one figure, stamped together: the one that moved between the two reads is refused, so no figure is of two moments. */
    @Test
    void aSecondKindThatMovedBetweenTwoReadsOfOneSessionIsRefused() throws Exception {
        int from = DESCRIPTOR.indexOf("  items:\n");
        String input = DESCRIPTOR.substring(from, DESCRIPTOR.indexOf("outputs:"));
        Descriptor d = Descriptors.parse(DESCRIPTOR.replace("outputs:", input.replace("items", "others") + "outputs:"));
        Fixtures.Kinds data = owned();
        data.put("other", data.sets.get("item"));
        Map<String, InputBinder.Bound> bound = new java.util.HashMap<>();
        for (String name : List.of("items", "others")) {
            bound.put(name, new InputBinder.Bound(name, "sample/item@1", List.of(name.substring(0, name.length() - 1)), 1, "named", Map.of("GROUP", "TT_GROUP"), null));
        }
        LakeInputs in = new LakeInputs(d, bound, data, Fixtures.viewer("ann", Map.of(), Set.of()), null, Map.of(), new AtomicLong(), null, false);
        assertThat(in.table("items").stamp()).isEqualTo("item=v1");
        assertThat(in.table("others").stamp()).isEqualTo("other=v1");
        Scan ids = new Scan(List.of("ID"), Filter.ALL, 100);
        in.table("items").scan(ids, b -> { });
        data.stamps.put("other", "v2");
        assertThatThrownBy(() -> in.table("others").scan(ids, b -> { })).isInstanceOfSatisfying(EngineException.class, e -> assertThat(e.code()).isEqualTo("ENG-5025"))
                .hasMessageContaining("other=v2");
        in.table("items").scan(ids, b -> { });
    }

    /**
     * An input the engine declares {@code per: []} (not read per date: an official-records history) holds the rows of every date its
     * kind holds, oldest first, each date's read under the caller's rule; an input without {@code per} holds the snapshot date's rows.
     */
    @Test
    void anInputDeclaredPerNothingHoldsEveryDateTheKindHolds() throws Exception {
        String history = DESCRIPTOR.replace("    scope-columns: [ GROUP ]\n", "    scope-columns: [ GROUP ]\n    per: []\n");
        assertThat(history).contains("per: []");
        LocalDate d1 = LocalDate.of(2026, 9, 28);
        LocalDate d2 = LocalDate.of(2026, 9, 29);
        Fixtures.Kinds data = new Fixtures.Kinds() {
            @Override
            public java.util.Optional<java.util.NavigableSet<LocalDate>> dates(String kind) {
                return java.util.Optional.of(new java.util.TreeSet<>(Set.of(d2, d1)));
            }

            @Override
            public java.util.Optional<ColumnSet> columns(String kind, java.util.Collection<String> paths, LocalDate date) {
                reads.incrementAndGet();
                String day = date == null ? "latest" : date.toString();
                return java.util.Optional.of(new ColumnSet(new String[] {"r-" + day}, Map.of("QTY", new double[] {date == null ? 0 : date.getDayOfMonth()}),
                        Map.of("TT_GROUP", new String[] {"A"}, "OWNER", new String[] {day}), date));
            }
        };
        Map<String, InputBinder.Bound> bound = Map.of("items", new InputBinder.Bound("items", "sample/item@1", List.of("item"), 1, "named",
                Map.of("GROUP", "TT_GROUP"), null));
        List<String> rows = new ArrayList<>();
        new LakeInputs(Descriptors.parse(history), bound, data, Fixtures.viewer("ann", Map.of(), Set.of()), d1, Map.of(), new AtomicLong(), null, false)
                .table("items").scan(new Scan(List.of("OWNER", "QTY"), Filter.ALL, 10), b -> {
                    for (int i = 0; i < b.rows(); i++) {
                        rows.add(b.texts("OWNER")[i] + ":" + b.integers("QTY")[i]);
                    }
                });
        assertThat(rows).as("every held date, oldest first, whatever the snapshot date").containsExactly("2026-09-28:28", "2026-09-29:29");
        List<String> one = new ArrayList<>();
        new LakeInputs(Descriptors.parse(DESCRIPTOR), bound, data, Fixtures.viewer("ann", Map.of(), Set.of()), d1, Map.of(), new AtomicLong(), null, false)
                .table("items").scan(new Scan(List.of("OWNER"), Filter.ALL, 10), b -> one.add(b.texts("OWNER")[0]));
        assertThat(one).as("no per: the snapshot date's rows").containsExactly("2026-09-28");
    }

    /**
     * The host's own file is handed over only to a caller who sees every row and every asked field of one kind on one date; with a row
     * rule, a site {@code where}, a masked field, or no hot file there is none, and the engine gets a written copy of the caller's rows.
     */
    @Test
    void theHostFileIsGivenOnlyToACallerWhoSeesAllOfIt() throws Exception {
        List<String> released = new ArrayList<>();
        Fixtures.Kinds data = new Fixtures.Kinds() {
            @Override
            public java.util.Optional<KindData.HostFile> hostFile(String kind, List<String> paths, List<String> vectors, LocalDate date) {
                return java.util.Optional.of(new KindData.HostFile(java.nio.file.Path.of("/hot/items.arrow"), Set.of("QTY", "AMOUNT"),
                        Set.of("TT_GROUP", "OWNER"), Set.of("QTY", "AMOUNT", "TT_GROUP", "OWNER", "DESK", "PNL"), 3, LocalDate.of(2026, 9, 28),
                        () -> released.add(kind)));
            }
        };
        data.put("item", owned().sets.get("item"));
        List<String> asked = List.of("ID", "GROUP", "QTY", "AMOUNT", "OWNER");
        ViewerAccess ann = Fixtures.viewer("ann", Map.of(), Set.of());
        try (var file = inputs(ann, Map.of(), data).table("items").mapped(asked).orElseThrow()) {
            assertThat(file.fields()).containsExactly(Map.entry("ID", "$id"), Map.entry("GROUP", "t:TT_GROUP"), Map.entry("QTY", "n:QTY"),
                    Map.entry("AMOUNT", "n:AMOUNT"), Map.entry("OWNER", "t:OWNER"));
        }
        assertThat(released).as("closing the file lets go of it").containsExactly("item");
        assertThat(inputs(Fixtures.viewer("bob", Map.of("item", Fixtures.eq("TT_GROUP", "A")), Set.of()), Map.of(), data).table("items").mapped(asked))
                .as("a row rule").isEmpty();
        assertThat(inputs(Fixtures.viewer("bob", Map.of(), Set.of("OWNER")), Map.of(), data).table("items").mapped(asked)).as("a masked field").isEmpty();
        for (String unasked : List.of("DESK", "PNL")) {
            released.clear();
            assertThat(inputs(Fixtures.viewer("bob", Map.of(), Set.of(unasked)), Map.of(), data).table("items").mapped(asked))
                    .as("a masked field the file holds, not asked for: %s", unasked).isEmpty();
            assertThat(released).as("and the file is let go").containsExactly("item");
        }
        assertThat(inputs(ann, Map.of("items", Fixtures.eq("OWNER", "cy")), data).table("items").mapped(asked)).as("the site's where").isEmpty();
        assertThat(inputs(ann, Map.of(), owned()).table("items").mapped(asked)).as("no hot file").isEmpty();
    }

    /**
     * Node grants limit a caller as a row rule does: a caller with no row rule and no mask but grants on some nodes only is never handed the
     * host's whole file (it holds every node's rows); grants of every node, or an engine whose file names no grants, may be.
     */
    @Test
    void theHostFileIsNotGivenToACallerLimitedByNodeGrantsAlone() throws Exception {
        List<String> released = new ArrayList<>();
        List<LocalDate> asked = new ArrayList<>();
        Fixtures.Kinds data = new Fixtures.Kinds() {
            @Override
            public java.util.Optional<KindData.HostFile> hostFile(String kind, List<String> paths, List<String> vectors, LocalDate date) {
                asked.add(date);
                return java.util.Optional.of(new KindData.HostFile(java.nio.file.Path.of("/hot/items.arrow"), Set.of("QTY", "AMOUNT"),
                        Set.of("TT_GROUP", "OWNER"), Set.of("QTY", "AMOUNT", "TT_GROUP", "OWNER"), 3, LocalDate.of(2026, 9, 28),
                        () -> released.add(kind)));
            }
        };
        data.put("item", owned().sets.get("item"));
        List<String> cols = List.of("ID", "GROUP", "QTY", "AMOUNT", "OWNER");
        ViewerAccess ann = Fixtures.viewer("ann", Map.of(), Set.of());
        Visibility.Grants someNodes = new Visibility.Grants(false, new java.util.TreeMap<>(Map.of("DESK-A", "positions")));
        for (Visibility.Grants limited : List.of(someNodes, Visibility.Grants.NONE)) {
            assertThat(inputs(ann, Map.of(), data, limited).table("items").mapped(cols)).as("grants %s", limited.signature()).isEmpty();
        }
        assertThat(asked).as("no file is taken for a caller limited by grants").isEmpty();
        try (var file = inputs(ann, Map.of(), data, Visibility.Grants.ALL).table("items").mapped(cols).orElseThrow()) {
            assertThat(file.fields()).containsKey("QTY");
        }
        try (var file = inputs(ann, Map.of(), data, null).table("items").mapped(cols).orElseThrow()) {
            assertThat(file.fields()).containsKey("QTY");
        }
        try (var file = inputs(null, Map.of(), data, null).table("items").mapped(cols).orElseThrow()) {   // a shared session: no viewer, so no grants
            assertThat(file.fields()).as("a shared session reads every row; each request carries its caller's grants").containsKey("QTY");
        }
        assertThat(released).as("every lease let go").containsExactly("item", "item", "item");
    }

    /** {@code per: []} over three hot dates is three files, all or none; each with its own date and checked against every mask. */
    @Test
    void severalDatesAreOneFileEachAndAllOrNone() throws Exception {
        String history = DESCRIPTOR.replace("    scope-columns: [ GROUP ]\n", "    scope-columns: [ GROUP ]\n    per: []\n");
        List<LocalDate> days = List.of(LocalDate.of(2026, 9, 28), LocalDate.of(2026, 9, 29), LocalDate.of(2026, 9, 30));
        Map<String, InputBinder.Bound> bound = Map.of("items", new InputBinder.Bound("items", "sample/item@1", List.of("item"), 1, "named",
                Map.of("GROUP", "TT_GROUP"), null));
        for (String broken : java.util.Arrays.asList(null, "cold", "masked", "unbuilt", "switched-off")) {
            List<String> released = new ArrayList<>();
            List<LocalDate> asked = new ArrayList<>();
            Fixtures.Kinds data = new Fixtures.Kinds() {
                @Override
                public java.util.Optional<java.util.NavigableSet<LocalDate>> dates(String kind) {
                    return java.util.Optional.of(new java.util.TreeSet<>(days));
                }

                @Override
                public String datedBy(String kind) {
                    return "OWNER";
                }

                @Override
                public boolean hot(String kind, LocalDate date) {
                    return !("unbuilt".equals(broken) && date.equals(days.get(2)));
                }

                @Override
                public java.util.Optional<KindData.HostFile> hostFile(String kind, List<String> paths, List<String> vectors, LocalDate date) {
                    asked.add(date);
                    if ("cold".equals(broken) && date.equals(days.get(2))) {
                        return java.util.Optional.empty();
                    }
                    Set<String> held = "masked".equals(broken) && date.equals(days.get(2)) ? Set.of("QTY", "TT_GROUP", "DESK") : Set.of("QTY", "TT_GROUP");
                    return java.util.Optional.of(new KindData.HostFile(java.nio.file.Path.of("/hot/" + date + ".arrow"), Set.of("QTY"), Set.of("TT_GROUP"),
                            held, 2, date, () -> released.add(date.toString())));
                }
            };
            data.put("item", owned().sets.get("item"));
            LakeInputs in = new LakeInputs(Descriptors.parse(history), bound, data, Fixtures.viewer("ann", Map.of(), Set.of("DESK")), days.get(0), Map.of(),
                    new AtomicLong(), null, !"switched-off".equals(broken));
            var got = in.table("items").mapped(List.of("ID", "GROUP", "QTY", "OWNER"));
            if (broken == null) {
                try (var file = got.orElseThrow()) {
                    assertThat(file.more()).hasSize(2);
                    assertThat(java.util.stream.Stream.concat(java.util.stream.Stream.of(file), file.more().stream()).map(f -> f.constants().get("OWNER")))
                            .containsExactly("2026-09-28", "2026-09-29", "2026-09-30");
                    assertThat(released).isEmpty();
                }
                assertThat(released).containsExactly("2026-09-28", "2026-09-29", "2026-09-30");
            } else {
                assertThat(got).as(broken).isEmpty();
                if ("unbuilt".equals(broken) || "switched-off".equals(broken)) {
                    assertThat(asked).as("%s: no date is asked for its file", broken).isEmpty();
                    continue;
                }
                assertThat(released).as("every file taken is let go: %s", broken)
                        .containsExactlyInAnyOrder(broken.equals("cold") ? new String[] {"2026-09-28", "2026-09-29"}
                                : new String[] {"2026-09-28", "2026-09-29", "2026-09-30"});
            }
        }
    }

    /**
     * The column of the kind's dated-by field (here OWNER, not {@code business_date}) is the host's own: a lease with a constant. A column the
     * file does not keep, of a kind dated by another field or by none, means no lease.
     */
    @Test
    void theDatedByColumnIsSuppliedByTheHostAndAnotherColumnTheFileLacksIsNot() throws Exception {
        List<String> asked = List.of("ID", "GROUP", "QTY", "OWNER");
        for (String datedBy : java.util.Arrays.asList("OWNER", "AS_OF", null)) {
            List<List<String>> wanted = new ArrayList<>();
            Fixtures.Kinds data = new Fixtures.Kinds() {
                @Override
                public Set<String> columnar(String kind) {
                    return Set.of("TT_GROUP", "QTY");                 // OWNER is not kept as a column
                }

                @Override
                public String datedBy(String kind) {
                    return datedBy;
                }

                @Override
                public java.util.Optional<KindData.HostFile> hostFile(String kind, List<String> paths, List<String> vectors, LocalDate date) {
                    wanted.add(paths);
                    return java.util.Optional.of(new KindData.HostFile(java.nio.file.Path.of("/hot/items.arrow"), Set.of("QTY"), Set.of("TT_GROUP"),
                            Set.of("QTY", "TT_GROUP"), 3, LocalDate.of(2026, 9, 28), () -> { }));
                }
            };
            data.put("item", owned().sets.get("item"));
            var got = inputs(Fixtures.viewer("ann", Map.of(), Set.of()), Map.of(), data).table("items").mapped(asked);
            if ("OWNER".equals(datedBy)) {
                try (var file = got.orElseThrow()) {
                    assertThat(file.fields()).containsExactly(Map.entry("ID", "$id"), Map.entry("GROUP", "t:TT_GROUP"), Map.entry("QTY", "n:QTY"),
                            Map.entry("OWNER", "c:OWNER"));
                    assertThat(file.constants()).containsExactly(Map.entry("OWNER", "2026-09-28"));
                    assertThat(wanted.get(0)).doesNotContain("OWNER");
                }
            } else {
                assertThat(got).as("OWNER is not kept and the kind is dated by %s", datedBy).isEmpty();
            }
        }
    }

    @Test
    void rowRulesTheSitesWhereAndMasksAreAppliedBeforeDelivery() throws Exception {
        ViewerAccess bob = Fixtures.viewer("bob", Map.of("item", Fixtures.eq("TT_GROUP", "A")), Set.of("OWNER"));
        InputTable t = inputs(bob, Map.of("items", Fixtures.eq("OWNER", "cy")), owned()).table("items");
        List<String> rows = new ArrayList<>();
        t.scan(new Scan(List.of("ID", "OWNER"), Filter.ALL, 1), b -> {
            for (int i = 0; i < b.rows(); i++) {
                rows.add(b.texts("ID")[i] + ":" + b.texts("OWNER")[i] + ":" + b.isNull("OWNER", i));
            }
        });
        assertThat(rows).containsExactly("i3:null:true");
        assertThat(t.rows()).isEqualTo(1);
    }

    @Test
    void anUndeclaredColumnIsRefusedAndTheScopeFilterNarrows() throws Exception {
        InputTable t = inputs(Fixtures.viewer("ann", Map.of(), Set.of()), Map.of(), owned()).table("items");
        assertThatThrownBy(() -> t.scan(new Scan(List.of("SECRET"), Filter.ALL, 10), b -> { })).isInstanceOf(EngineException.class)
                .satisfies(e -> assertThat(((EngineException) e).code()).isEqualTo("ENG-2003"));
        List<String> ids = new ArrayList<>();
        t.scan(new Scan(List.of("ID"), new Filter.Eq("GROUP", "B"), 10), b -> {
            for (int i = 0; i < b.rows(); i++) {
                ids.add(b.texts("ID")[i]);
            }
        });
        assertThat(ids).containsExactly("i2");
    }

    @Test
    void theGroupedScanIsOfferedOnlyWhenExactAndAppliesTheRulesFirst() throws Exception {
        ViewerAccess bob = Fixtures.viewer("bob", Map.of("item", Fixtures.eq("TT_GROUP", "A")), Set.of());
        InputTable t = inputs(bob, Map.of(), owned()).table("items");
        GroupScan g = new GroupScan(List.of(List.of("GROUP")), List.of(new Aggregate("N", Aggregate.Fn.COUNT, null, null),
                new Aggregate("Q", Aggregate.Fn.SUM, "QTY", null), new Aggregate("A", Aggregate.Fn.SUM, "AMOUNT", null)), null, 10);
        assertThat(t.offers(g)).isTrue();
        assertThat(t.offers(new GroupScan(List.of(List.of("GROUP")), List.of(new Aggregate("Q", Aggregate.Fn.SUM, "QTY * 2", null)), null, 10)))
                .as("an expression is not pushed down").isFalse();
        List<String> out = new ArrayList<>();
        t.groups(g, b -> {
            for (int i = 0; i < b.rows(); i++) {
                out.add(b.texts("GROUP")[i] + ":" + b.integers("N")[i] + ":" + b.integers("Q")[i] + ":" + Math.round(b.numbers("A")[i] * 1e6));
            }
        });
        assertThat(out).containsExactly("A:2:4:400000");
    }

    @Test
    void theLicenceFileGrantsItsProductsAndNoFileIsTheDevelopmentLicence(@TempDir Path dir) throws Exception {
        FileLicence none = FileLicence.read(dir.resolve("licence.yaml"));
        assertThat(none.development()).isTrue();
        assertThat(none.grants("anything")).isTrue();
        Files.writeString(dir.resolve("licence.yaml"), "licence:\n  customer: Bank\n  products: [ drishti-sampleprod ]\n  limits: { drishti-sampleprod: { nodes: 3 } }\n");
        FileLicence l = FileLicence.read(dir.resolve("licence.yaml"));
        assertThat(l.grants("drishti-sampleprod")).isTrue();
        assertThat(l.grants("drishti-engine-samples")).isFalse();
        assertThat(l.limits()).containsKey("drishti-sampleprod");
        Files.writeString(dir.resolve("licence.yaml"), "licence:\n  customer: Bank\n");
        FileLicence bad = FileLicence.read(dir.resolve("licence.yaml"));
        assertThat(bad.grants("drishti-sampleprod")).isFalse();
        assertThat(bad.problem()).contains("lists no products");
    }

    @Test
    void versionRangesAndPackUses() {
        assertThat(VersionRange.contains(">=1.0 <2", "1.4.0")).isTrue();
        assertThat(VersionRange.contains(">=1.0 <2", "2.1.0")).isFalse();
        assertThat(VersionRange.contains("", "0.1.0")).isTrue();
        assertThat(VersionRange.contains("1.0.0", "1.0.0-SNAPSHOT")).isTrue();
        Map<String, Object> use = Map.of("engine", "group-totals", "version", ">=1.0 <2", "outputs", List.of("totals"),
                "as", Map.of("totals", Map.of("kind", "group-total", "mnemonic", "GTOT")));
        Map<String, Object> manifest = Map.of("uses", Map.of("engines", List.of(use)));
        PackUses u = PackUses.of(Map.of("shop", manifest));
        assertThat(u.of("group-totals")).singleElement().satisfies(x -> {
            assertThat(x.pack()).isEqualTo("shop");
            assertThat(x.as().get("totals")).containsEntry("mnemonic", "GTOT");
        });
        assertThat(u.byPack()).containsEntry("shop", List.of("group-totals"));
    }

    @Test
    void durations() {
        assertThat(EngineHost.duration("30s").toSeconds()).isEqualTo(30);
        assertThat(EngineHost.duration("5m").toMinutes()).isEqualTo(5);
        assertThat(EngineHost.duration("PT2H").toHours()).isEqualTo(2);
    }

    /**
     * A data-version trigger re-prepares only when an input it watches moved (i9a product defect 5: a var-history commit, an input the
     * sample-pack trigger does not list, rebuilt the book); a trigger without {@code inputs:} watches every input.
     */
    @Test
    void aTriggerPreparesOnlyWhenAnInputItWatchesMoved() {
        java.util.SortedMap<String, String> was = new java.util.TreeMap<>(Map.of("pnl-vector", "v1", "var-history", "h1", "var-history:synthetic", "s1"));
        java.util.SortedMap<String, String> now = new java.util.TreeMap<>(Map.of("pnl-vector", "v1", "var-history", "h1", "var-history:synthetic", "s2"));
        assertThat(EngineRules.moved(was, now)).containsExactly("var-history");
        com.ash.drishtiplatform.api.engine.host.EngineFile.Trigger watching = new com.ash.drishtiplatform.api.engine.host.EngineFile.Trigger("data-version", null, null, null, null,
                List.of("pnl-vector", "scenario-pv"), null, null, null, null, null, null, List.of("prepare-nodes"));
        com.ash.drishtiplatform.api.engine.host.EngineFile.Trigger every = new com.ash.drishtiplatform.api.engine.host.EngineFile.Trigger("data-version", null, null, null, null,
                null, null, null, null, null, null, null, List.of("prepare-nodes"));
        assertThat(EngineRules.watches(watching, EngineRules.moved(was, now))).as("var-history is not watched").isFalse();
        assertThat(EngineRules.watches(watching, Set.of("var-history", "pnl-vector"))).isTrue();
        assertThat(EngineRules.watches(every, Set.of("var-history"))).as("no inputs: every input").isTrue();
    }
}
