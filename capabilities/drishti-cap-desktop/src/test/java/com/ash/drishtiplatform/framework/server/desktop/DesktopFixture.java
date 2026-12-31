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
package com.ash.drishtiplatform.framework.server.desktop;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.kernel.preview.DesktopSource;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.data.DataViewService;
import com.ash.drishtiplatform.framework.server.edition.EditionCommands;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.ViewAudit;
import java.io.IOException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** A desktop capability over stand-ins: entitlements, edition, the Data view and the audit trail, with one fake module source. */
final class DesktopFixture {

    /** The kind the fake source reads. */
    static final String KIND = "trade-pnl";
    static final Principal ALICE = new Principal("alice", List.of("analyst"));

    final Entitlements entitlements = mock(Entitlements.class);
    final EditionCommands edition = mock(EditionCommands.class);
    final DataViewService data = mock(DataViewService.class);
    final SourceRouter router = mock(SourceRouter.class);
    final Lines audit = new Lines();
    final ViewAudit viewAudit;
    final FakeSource source = new FakeSource();
    final List<DesktopSource> modules = new ArrayList<>(List.of(source));
    final Set<String> masked = new HashSet<>();
    long now = 1_000_000L;
    DesktopSettings settings;
    DesktopPolicy policy;
    DesktopSources sources;
    DesktopGrants grants;
    DesktopController controller;
    MockMvc mvc;

    DesktopFixture() {
        PackRegistry packs = mock(PackRegistry.class);
        when(packs.packs()).thenReturn(List.of());
        when(packs.version()).thenReturn(0L);
        viewAudit = new ViewAudit(packs, audit);
        when(edition.kindShown(anyString())).thenReturn(true);
        when(entitlements.masked(any(), anyString())).thenAnswer(i -> masked.contains(i.<String>getArgument(1)));
        when(entitlements.rowRule(any(), anyString())).thenReturn(java.util.Optional.empty());
        when(data.desktopRule(anyString())).thenReturn(DataViewService.DesktopRule.NONE);
        when(data.datasets()).thenReturn(List.of());
        settings(DesktopSettings.defaults().with(true, List.of(KIND)));
    }

    /** Rebuilds the capability with these settings. */
    DesktopFixture settings(DesktopSettings s) {
        settings = s;
        policy = new DesktopPolicy(s, entitlements, edition, data);
        sources = new DesktopSources(data, null, router, entitlements, () -> modules);
        LongSupplier clock = () -> now;
        grants = new DesktopGrants(s, viewAudit, () -> null, clock);
        controller = new DesktopController(policy, sources, grants, entitlements, audit);
        mvc = MockMvcBuilders.standaloneSetup(controller).build();
        return this;
    }

    /** The audit trail: every line kept; {@code down} refuses writes; {@code onWrite} sees each strict write as it happens. */
    static final class Lines implements AuditLog {
        final List<Event> events = new CopyOnWriteArrayList<>();
        volatile boolean down;
        volatile Consumer<List<Event>> onWrite = e -> { };

        @Override
        public void record(String actor, String action, String subject, String detail) {
            events.add(new Event(java.time.Instant.now(), actor, action, subject, detail));
        }

        @Override
        public void recordAllOrThrow(List<Event> lines) {
            if (down) {
                throw new IllegalStateException("audit store down");
            }
            onWrite.accept(lines);
            events.addAll(lines);
        }

        @Override
        public List<Event> recent(int limit, String subject) {
            List<Event> out = new ArrayList<>();
            for (int i = events.size() - 1; i >= 0 && out.size() < limit; i--) {
                Event e = events.get(i);
                if (subject == null || subject.equals(e.subject())) {
                    out.add(e);
                }
            }
            return out;
        }

        List<Event> views() {
            return events.stream().filter(e -> ViewAudit.ACTION.equals(e.action())).toList();
        }
    }

    /**
     * A module's source: KEY (text, the row key), DESK (text), PNL (float64), N (int64), FLAG (boolean), VEC (float64 vector of 4). Row i: KEY
     * "T"+i, DESK "D"+(i % 3), PNL i * 1.5, N i, FLAG i even, VEC [i, i+0.25, i+0.5, i+0.75]; {@code rows} rows (the person's rows: {@code ruled}
     * people see only DESK D0).
     */
    static final class FakeSource implements DesktopSource {
        /** A value a source holds in a null slot (a masked or missing number): the stream must carry zeros there. */
        static final double CANARY = 987654.3125;
        static final Written WRITTEN = new Written("2026-12-29", "v1");
        long rows = 10;
        String id = "test.pnl";
        final Set<String> reportsMasked = new HashSet<>();
        final Set<String> ruled = new HashSet<>();
        boolean wrongType;
        boolean deskUnique;
        int writes;
        long lastAtMost;
        /** Rows whose VEC is null: their values array still holds {@link #CANARY}, which must never travel. */
        final Set<Long> vecNulls = new HashSet<>();

        @Override
        public String id() {
            return id;
        }

        @Override
        public String title() {
            return "Test P&L";
        }

        @Override
        public List<String> kinds() {
            return List.of(KIND);
        }

        /** Kinds whose columns ride beside (KEY and DESK come from a trade kind in the attribute tests). */
        List<String> attributeKinds = List.of();

        @Override
        public List<String> attributeKinds() {
            return attributeKinds;
        }

        @Override
        public List<Column> columns(Principal viewer) {
            return List.of(new Column("KEY", Type.TEXT, "", reportsMasked.contains("KEY"), false, 0, true),
                    new Column("DESK", Type.TEXT, "", reportsMasked.contains("DESK"), false, 0, false),
                    new Column("PNL", Type.FLOAT64, "money", reportsMasked.contains("PNL"), false, 0, false),
                    new Column("N", Type.INT64, "", false, false, 0, false),
                    new Column("FLAG", Type.BOOLEAN, "", false, false, 0, false),
                    new Column("VEC", Type.FLOAT64_VECTOR, "money", false, false, 4, false));
        }

        private boolean sees(Principal p, long i) {
            return !ruled.contains(p.user()) || i % 3 == 0;
        }

        @Override
        public Estimate estimate(Principal viewer, Ask ask, long atMost) {
            lastAtMost = atMost;
            long n = 0;
            for (long i = 0; i < rows; i++) {
                if (sees(viewer, i)) {
                    n++;
                }
            }
            return new Estimate(n, "2026-12-29", "v1");
        }

        @Override
        public Written write(Principal viewer, Ask ask, Sink sink) throws IOException {
            writes++;
            List<Long> mine = new ArrayList<>();
            for (long i = 0; i < rows; i++) {
                if (sees(viewer, i)) {
                    mine.add(i);
                }
            }
            for (int from = 0; from < mine.size(); from += MAX_BATCH_ROWS) {
                int n = Math.min(MAX_BATCH_ROWS, mine.size() - from);
                List<Values> cols = new ArrayList<>();
                for (String c : ask.columns()) {
                    cols.add(values(c, mine.subList(from, from + n)));
                }
                if (!sink.batch(new Batch(n, cols))) {
                    return WRITTEN;
                }
            }
            return WRITTEN;
        }

        private Values values(String c, List<Long> idx) {
            int n = idx.size();
            switch (c) {
                case "KEY", "DESK" -> {
                    String[] v = new String[n];
                    for (int r = 0; r < n; r++) {
                        v[r] = c.equals("KEY") ? "T" + idx.get(r) : "D" + (deskUnique ? idx.get(r) : idx.get(r) % 3);
                    }
                    return new Values.Text(v);
                }
                case "PNL" -> {
                    if (wrongType) {
                        return new Values.Int64(new long[n], null);
                    }
                    double[] v = new double[n];
                    BitSet nulls = new BitSet();
                    for (int r = 0; r < n; r++) {
                        v[r] = idx.get(r) * 1.5;
                        if (idx.get(r) == 1) {
                            nulls.set(r);
                            v[r] = CANARY;
                        }
                    }
                    return new Values.Float64(v, nulls);
                }
                case "N" -> {
                    long[] v = new long[n];
                    for (int r = 0; r < n; r++) {
                        v[r] = idx.get(r);
                    }
                    return new Values.Int64(v, null);
                }
                case "FLAG" -> {
                    boolean[] v = new boolean[n];
                    for (int r = 0; r < n; r++) {
                        v[r] = idx.get(r) % 2 == 0;
                    }
                    return new Values.Bool(v, null);
                }
                case "VEC" -> {
                    double[] v = new double[n * 4];
                    BitSet nulls = new BitSet();
                    for (int r = 0; r < n; r++) {
                        boolean none = vecNulls.contains(idx.get(r));
                        if (none) {
                            nulls.set(r);
                        }
                        for (int j = 0; j < 4; j++) {
                            v[r * 4 + j] = none ? CANARY : idx.get(r) + j * 0.25;
                        }
                    }
                    return new Values.Float64Vector(4, v, nulls);
                }
                default -> throw new IllegalArgumentException(c);
            }
        }
    }
}
