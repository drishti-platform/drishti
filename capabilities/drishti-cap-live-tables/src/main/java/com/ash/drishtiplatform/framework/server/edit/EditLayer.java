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
package com.ash.drishtiplatform.framework.server.edit;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.Subscription;
import com.ash.drishtiplatform.framework.engine.source.DocumentLayer;
import com.ash.drishtiplatform.framework.engine.source.Overrides;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Overlays and owned values laid over documents at read time (ADMIN_GUIDE.md › The design and its reasons, section 5.2), installed on the router while write-back is
 * on: a view of date D shows the overlays valid on D (an overlay of a later business date is not shown on an earlier page), then the
 * owned values. A record nothing was ever written to is returned as it is, with no database read once the site has no overlay at all.
 * {@link #changed} is called after an apply commits: it drops the cached rows and tells every live view of the record, which reads it
 * again with its own viewer's masks (section 18.5).
 */
public final class EditLayer implements DocumentLayer {

    private static final Logger LOG = LoggerFactory.getLogger(EditLayer.class);

    private final EditRecords records;
    private final Supplier<LocalDate> today;
    private final Map<EntityRef, List<Runnable>> watchers = new ConcurrentHashMap<>();
    private volatile boolean active;

    /** @param today the business today (BusinessDates::current): the date of a read that names none, so a fixed today holds here too */
    public EditLayer(EditRecords records, boolean active, Supplier<LocalDate> today) {
        this.records = records;
        this.today = today;
        this.active = active;
    }

    public void active(boolean on) {
        active = on;
    }

    @Override
    public boolean active() {
        return active;
    }

    @Override
    public EntityDocument apply(EntityDocument doc, AsOf asOf) {
        if (doc == null || doc.deleted() || !records.any()) {
            return doc;
        }
        EntityRef ref = doc.ref();
        LocalDate date = doc.provenance() != null && doc.provenance().businessDate() != null ? doc.provenance().businessDate()
                : asOf != null && asOf.businessDate() != null ? asOf.businessDate() : today.get();
        Map<String, EditRecords.Overlay> over;
        List<EditRecords.Owned> owned;
        try {
            over = records.on(ref.kind(), ref.id(), date);
            owned = records.owned(ref.kind(), ref.id());
        } catch (RuntimeException e) {
            LOG.warn("write-back: the overlays of {} could not be read ({}); showing the source's values", ref, e.getMessage());
            return doc;
        }
        if (over.isEmpty() && owned.isEmpty()) {
            return doc;
        }
        DataNode data = doc.data();
        for (EditRecords.Overlay o : over.values()) {
            data = EditPaths.set(data, o.path(), o.value());
        }
        for (EditRecords.Owned o : owned) {
            data = EditPaths.set(data, o.path(), o.value());
        }
        return new EntityDocument(ref, data, doc.provenance(), doc.deleted());
    }

    @Override
    public Overrides overrides(String kind, java.util.Collection<String> paths, AsOf asOf) {
        if (!records.any()) {
            return Overrides.NONE;
        }
        EditRecords.KindRows rows = records.ofKind(kind);
        if (rows.overlays().isEmpty() && rows.owned().isEmpty()) {
            return rows.revision().isEmpty() ? Overrides.NONE : new Overrides(Map.of(), new java.util.TreeSet<>(), rows.revision());
        }
        LocalDate date = asOf != null && asOf.businessDate() != null ? asOf.businessDate() : today.get();
        // entity -> path -> [value, change]: the newest overlay valid on the date, then the owned value, as apply lays them on a document
        Map<String, Map<String, Object[]>> laid = new java.util.LinkedHashMap<>();
        for (EditRecords.Overlay o : rows.overlays()) {
            String path = Overrides.plain(o.path());
            if (o.validOn(date) && Overrides.wanted(path, paths)) {
                laid.computeIfAbsent(o.entity(), e -> new java.util.LinkedHashMap<>()).put(path, new Object[] {o.value(), o.changeId()});
            }
        }
        for (EditRecords.Owned o : rows.owned()) {
            String path = Overrides.plain(o.path());
            if (Overrides.wanted(path, paths)) {
                laid.computeIfAbsent(o.entity(), e -> new java.util.LinkedHashMap<>()).put(path, new Object[] {o.value(), o.changeId()});
            }
        }
        Map<String, Map<String, Object>> values = new java.util.LinkedHashMap<>();
        java.util.SortedSet<String> changes = new java.util.TreeSet<>();
        laid.forEach((entity, m) -> {
            Map<String, Object> v = new java.util.LinkedHashMap<>();
            m.forEach((path, vc) -> {
                v.put(path, vc[0]);
                if (vc[1] != null) {
                    changes.add((String) vc[1]);
                }
            });
            values.put(entity, java.util.Collections.unmodifiableMap(v));
        });
        return new Overrides(java.util.Collections.unmodifiableMap(values), changes, rows.revision());
    }

    @Override
    public String revision(String kind) {
        return records.any() ? records.ofKind(kind).revision() : "";
    }

    /**
     * Where the corrections' changes are read from (the edit log, by change id): who approved each and when ({@link Change#approvedBy}). A
     * change the log no longer holds (purged by retention) is named without its approvers.
     */
    public void changes(java.util.function.Function<String, java.util.Optional<Change>> lookup) {
        this.changes = lookup == null ? id -> java.util.Optional.empty() : lookup;
        approvals.clear();
    }

    private volatile java.util.function.Function<String, java.util.Optional<Change>> changes = id -> java.util.Optional.empty();
    // a released change's approvals never change: kept per change id, bounded in bytes (about, for a change's approvers)
    private final Map<String, List<Change.Approval>> approvals = com.github.benmanes.caffeine.cache.Caffeine.newBuilder().maximumWeight(4L << 20)
            .weigher((String id, List<Change.Approval> list) -> (int) Math.min(Integer.MAX_VALUE,
                    128L + 2L * id.length() + list.stream().mapToLong(a -> 96L + 2L * String.valueOf(a.by()).length()).sum()))
            .<String, List<Change.Approval>>build().asMap();

    private List<Change.Approval> approvalsOf(String changeId) {
        List<Change.Approval> got = approvals.get(changeId);
        if (got != null) {
            return got;
        }
        try {
            java.util.Optional<Change> c = changes.apply(changeId);
            if (c.isEmpty()) {
                return List.of();                                // not kept: asked again next time (a follower may copy it later)
            }
            got = c.get().approvedBy();
        } catch (RuntimeException e) {
            LOG.debug("write-back: the approvals of {} could not be read: {}", changeId, e.getMessage());
            return List.of();
        }
        approvals.put(changeId, got);
        return got;
    }

    /**
     * The words "How this view was built" adds for a record with corrections on the date (overlays valid on it, then owned values), the
     * one place they are written: per change, its id, the fields it set, who made it, who approved it and when, and when it was applied.
     * Null when the record has none.
     */
    public String note(EntityRef ref, LocalDate date) {
        if (!records.any()) {
            return null;
        }
        Map<String, EditRecords.Overlay> over = records.on(ref.kind(), ref.id(), date == null ? today.get() : date);
        List<EditRecords.Owned> owned = records.owned(ref.kind(), ref.id());
        if (over.isEmpty() && owned.isEmpty()) {
            return null;
        }
        // change id -> [fields, by, at]: one entry per change, its fields in order
        Map<String, Object[]> byChange = new java.util.LinkedHashMap<>();
        for (EditRecords.Overlay o : over.values()) {
            Object[] e = byChange.computeIfAbsent(o.changeId(), k -> new Object[] {new java.util.ArrayList<String>(), o.by(), o.appliedAt()});
            fieldsOf(e).add(o.path().replace("$.", ""));
        }
        for (EditRecords.Owned o : owned) {
            Object[] e = byChange.computeIfAbsent(o.changeId(), k -> new Object[] {new java.util.ArrayList<String>(), o.by(), o.at()});
            fieldsOf(e).add(o.path().replace("$.", ""));
        }
        List<String> parts = new java.util.ArrayList<>();
        for (Map.Entry<String, Object[]> e : byChange.entrySet()) {
            StringBuilder b = new StringBuilder(e.getKey()).append(" (").append(String.join(", ", fieldsOf(e.getValue())))
                    .append("; by ").append(e.getValue()[1]);
            List<Change.Approval> ap = approvalsOf(e.getKey());
            if (!ap.isEmpty()) {
                b.append("; approved by ").append(String.join(", ", ap.stream().map(a -> a.by() + (a.at() == null ? "" : " at " + a.at())).toList()));
            }
            if (e.getValue()[2] != null) {
                b.append("; applied ").append(e.getValue()[2]);
            }
            parts.add(b.append(')').toString());
        }
        int n = over.size() + owned.size();
        String where = over.isEmpty() ? "owned" : owned.isEmpty() ? "overlays" : "overlays and owned values";
        return n + " field" + (n == 1 ? "" : "s") + " edited here (" + where + "): " + String.join("; ", parts);
    }

    @SuppressWarnings("unchecked")
    private static List<String> fieldsOf(Object[] e) {
        return (List<String>) e[0];
    }

    @Override
    public Subscription watch(EntityRef ref, Runnable changed) {
        if (!active) {
            return Subscription.NONE;
        }
        watchers.computeIfAbsent(ref, r -> new CopyOnWriteArrayList<>()).add(changed);
        return () -> watchers.computeIfPresent(ref, (r, l) -> {
            l.remove(changed);
            return l.isEmpty() ? null : l;
        });
    }

    /** A change to the record was applied (here, or on the node that owns its lane): the views of it read it again. */
    public void changed(String kind, String entity) {
        records.forget(kind, entity);
        List<Runnable> l = watchers.get(new EntityRef(kind, entity));
        if (l != null) {
            l.forEach(r -> {
                try {
                    r.run();
                } catch (RuntimeException e) {
                    LOG.debug("write-back: a view of {}/{} could not be told: {}", kind, entity, e.getMessage());
                }
            });
        }
    }

    /** How many records live views are watching (Admin → Edits). */
    public int watched() {
        return watchers.size();
    }
}
