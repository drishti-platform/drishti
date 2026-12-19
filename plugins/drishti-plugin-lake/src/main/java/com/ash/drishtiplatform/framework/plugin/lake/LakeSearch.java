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
package com.ash.drishtiplatform.framework.plugin.lake;

import com.ash.drishtiplatform.lake.read.TableSnapshot;
import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** LakeSearch: a part of {@link LakeSourcePlugin}, moved out of it without change of behaviour (i12 S3). */
final class LakeSearch {
    final LakeSourcePlugin p;

    LakeSearch(LakeSourcePlugin p) {
        this.p = p;
    }


    boolean indexed(String kind) {
        return p.scope.indexed(kind);
    }

    public List<EntityRef> reverse(EntityRef target, String kind) {
        return reverse(target, kind, AsOf.LATEST);
    }

    public List<EntityRef> reverse(EntityRef target, String kind, AsOf asOf) {
        List<EntityRef> out = new ArrayList<>();
        for (String k : kind == null ? p.tables.keySet() : List.of(kind)) {
            p.lakeTables.layout(k, asOf.knownAt()).ifPresent(l -> {
                Set<String> seen = new HashSet<>();
                Map<String, String> cols = p.lakeTables.promotedColumns(k, l);
                for (LocalDate d : p.lakeTables.candidates(k, l, asOf.businessDate())) {
                    if (!cols.isEmpty() && !l.deletes()) {
                        // promoted link columns (book, nettingSet, counterparty.id …): no document is read
                        com.ash.drishtiplatform.api.ColumnSet c = p.lakeBulk.columnSet(k, l, d, cols);
                        List<String> found = new ArrayList<>();
                        c.texts().values().forEach(values -> {
                            for (int i = 0; i < values.length; i++) {
                                if (target.id().equals(values[i])) {
                                    found.add(c.ids()[i]);
                                }
                            }
                        });
                        found.stream().filter(seen::add).sorted().forEach(id -> out.add(EntityRef.of(k, id)));
                    } else if (p.lakeIdMaps.idMap(k, l, d).size() <= p.maxLoadRows) {
                        p.lakeDocs.part(k, l, d).refs().getOrDefault(target.id(), Set.of()).stream().filter(seen::add).sorted()
                                .forEach(id -> out.add(EntityRef.of(k, id)));
                    }
                }
            });
        }
        return out;
    }

    public List<EntityHit> search(String kind, String text, int limit) {
        return p.index.search(kind, text, limit);
    }

    public List<EntityHit> search(String kind, String text, int limit, AsOf asOf) {
        if (p.dated.enabled()) {
            var hits = p.dated.search(kind, text, limit, asOf == null ? null : asOf.businessDate());
            if (hits.isPresent()) {
                return hits.get();
            }
        }
        return p.index.search(kind, text, limit);
    }

    /** A day's ids from the id column alone, for the multi-day type-ahead. */
    List<EntityHit> dayHits(String kind, LocalDate day) {
        Optional<TableSnapshot> l = p.lakeTables.layout(kind, null);
        List<EntityHit> out = new ArrayList<>();
        if (indexed(kind) && l.isPresent() && l.get().dates().contains(day)) {
            out.addAll(idHits(kind, l.get(), day));
        }
        return out;
    }

    /**
     * A day's type-ahead hits: its ids from the id column alone, each with the values of the kind's {@code layout.<kind>.type-ahead}
     * columns in its subtitle (read from the day's promoted columns), so a name or another identifier finds the entity too.
     */
    List<EntityHit> idHits(String kind, TableSnapshot l, LocalDate day) {
        String subtitle = kind + " · " + p.sourceName;
        Map<String, String> words = typeAheadWords(kind, l, day);
        List<EntityHit> out = new ArrayList<>();
        for (String id : p.lakeIdMaps.idsOf(kind, l, day)) {
            String w = words.get(id);
            out.add(new EntityHit(EntityRef.of(kind, id), id, w == null ? subtitle : w + " · " + subtitle));
        }
        return out;
    }

    /** Id to the joined values of the kind's type-ahead columns on one day; empty when it declares none or they cannot be read. */
    Map<String, String> typeAheadWords(String kind, TableSnapshot l, LocalDate day) {
        List<String> wanted = p.typeAhead.getOrDefault(kind, List.of());
        Map<String, String> cols = p.lakeTables.promotedColumns(kind, l);
        if (wanted.stream().noneMatch(cols::containsKey) || l.deletes()) {
            return Map.of();
        }
        try {
            com.ash.drishtiplatform.api.ColumnSet c = p.lakeBulk.columnSet(kind, l, day, cols);
            Map<String, String> out = new HashMap<>();
            for (int i = 0; i < c.size(); i++) {
                StringBuilder b = new StringBuilder();
                for (String path : wanted) {
                    Object v = c.has(path) ? c.value(path, i) : null;
                    if (v != null && !String.valueOf(v).isBlank()) {
                        b.append(b.isEmpty() ? "" : " · ").append(v);
                    }
                }
                if (!b.isEmpty()) {
                    out.put(c.ids()[i], b.toString());
                }
            }
            return out;
        } catch (RuntimeException e) {
            return Map.of();                                    // ids alone: the type-ahead still finds them by id
        }
    }

    public java.util.Optional<com.ash.drishtiplatform.api.TypeAheadIndex> typeAheadIndex() {
        return p.dated.enabled() ? java.util.Optional.of(p.dated) : java.util.Optional.empty();
    }
}
