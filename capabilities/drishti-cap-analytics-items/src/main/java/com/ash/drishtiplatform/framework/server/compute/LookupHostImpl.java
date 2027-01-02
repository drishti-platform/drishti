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
package com.ash.drishtiplatform.framework.server.compute;

import com.ash.drishtiplatform.api.compute.Viewer;
import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.api.engine.FunctionResult;
import com.ash.drishtiplatform.api.engine.Table;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.functions.FunctionCall;
import com.ash.drishtiplatform.framework.compute.functions.FunctionCatalogue;
import com.ash.drishtiplatform.framework.compute.functions.WebGet;
import com.ash.drishtiplatform.framework.compute.lookup.LookupHost;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.lakehost.DrishtiLake;
import com.ash.drishtiplatform.framework.lakehost.LakeRowsLoad;
import com.ash.drishtiplatform.framework.server.net.NetCaller;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.lake.config.Lake;
import com.ash.drishtiplatform.lake.config.LakeTable;
import com.ash.drishtiplatform.lake.config.Lakes;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;

/**
 * What the server gives the {@code lookup} connector (docs/guides/WORLD_DATA_GUIDE.md, "Live lookup"): the person of the request (as the
 * reactive host finds them), the permission {@link LookupHost#PERMISSION} (every administrator holds it; no shipped role lists it), offline
 * mode, the pack function called through the one catalogue as {@code pack:<pack>} (the gate and the audit of every call), the cache rows
 * written the one way a host writes a lake ({@link LakeRowsLoad}), the web broker and the audit log.
 */
final class LookupHostImpl implements LookupHost {

    private final Entitlements entitlements;
    private final FunctionCatalogue catalogue;
    private final ComputeService compute;
    private final WebGet web;
    private final AuditLog audit;
    private final BooleanSupplier offline;

    LookupHostImpl(Entitlements entitlements, FunctionCatalogue catalogue, ComputeService compute, WebGet web, AuditLog audit, BooleanSupplier offline) {
        this.entitlements = entitlements;
        this.catalogue = catalogue;
        this.compute = compute;
        this.web = web;
        this.audit = audit;
        this.offline = offline;
    }

    @Override
    public Optional<Viewer> viewer() {
        Optional<Viewer> v = Viewer.current();
        if (v.isPresent()) {
            return v;
        }
        return NetCaller.current().map(NetCaller.Caller::principal).map(ReactiveHostImpl::viewerOf);
    }

    @Override
    public boolean mayLookup(Viewer viewer) {
        return viewer != null && entitlements.holds(new Principal(viewer.user(), viewer.roles()), PERMISSION);
    }

    @Override
    public boolean offline() {
        return offline.getAsBoolean();
    }

    @Override
    public Optional<String> functionOff(String ref) {
        if (compute == null || !compute.enabled()) {
            return Optional.of("compute is off (DRISHTI_COMPUTE_ENABLED): the lookup runs in a compute pool");
        }
        Optional<FunctionInfo> f = catalogue.info(ref);
        if (f.isEmpty()) {
            return Optional.of(ref + " is not in the function catalogue (its pack is not loaded)");
        }
        return f.get().state() == FunctionInfo.State.OFF ? Optional.of(String.valueOf(f.get().reason())) : Optional.empty();
    }

    @Override
    public Map<String, String> call(String ref, String pack, Map<String, Object> params, Duration budget) throws Exception {
        ComputeRequest.Viewer self = new ComputeRequest.Viewer("pack:" + pack, List.of(), "");
        try (FunctionResult r = catalogue.call(new FunctionCall(ref, Map.of(), params, self, Instant.now().plus(budget)))) {
            Map<String, String> row = new LinkedHashMap<>();
            if (r.tables().isEmpty()) {
                return row;
            }
            Table t = r.tables().values().iterator().next();
            if (t.rows() < 1) {
                return row;
            }
            com.ash.drishtiplatform.api.engine.Columns cells = t.columns();          // the first row's cells, read in place (no column copied)
            t.schema().columns().forEach(c -> {
                String v = cells.text(c.name(), 0);
                row.put(c.name(), v == null ? "" : v);
            });
            return row;
        }
    }

    @Override
    public LocalDate businessToday() {
        return businessDay(DrishtiLake.runtime().options().today());
    }

    /**
     * The business day of a calendar day, by the loader's own rule for a load that names no date: a Saturday or a Sunday belongs to the
     * Friday before, any other day to itself. Kept here because the loader's helper is not in a public package of Drishti Lake.
     */
    static LocalDate businessDay(LocalDate today) {
        return switch (today.getDayOfWeek()) {
            case SATURDAY -> today.minusDays(1);
            case SUNDAY -> today.minusDays(2);
            default -> today;
        };
    }

    @Override
    public void write(String lake, String domain, String kind, LocalDate date, List<Row> rows, List<String> promote) throws IOException {
        Lake l = Lakes.current(DrishtiLake.runtime()).find(lake).orElseThrow(() -> new IOException("lake " + lake + " is not configured"));
        LakeTable t = l.table(domain, kind).orElseThrow(() -> new IOException("lake " + lake + " has no entry " + domain + "." + kind));
        List<LakeRowsLoad.Row> out = rows.stream().map(r -> new LakeRowsLoad.Row(r.id(), r.doc(), r.columns())).toList();
        LakeRowsLoad.load(l.format(), l.location(t), domain, kind, date, "append", out, promote, List.of(), Map.of(), l.storage());
    }

    @Override
    public Optional<String> tableProblem(String lake, String domain, String kind) {
        try {
            Optional<Lake> l = Lakes.current(DrishtiLake.runtime()).find(lake);
            if (l.isEmpty()) {
                return Optional.of("lake " + lake + " is not configured (config/lakes/" + lake + ".yaml)");
            }
            if (!l.get().managed()) {
                return Optional.of("lake " + lake + " is not managed: " + com.ash.drishtiplatform.framework.common.Branding.name("the server") + " does not write to it");
            }
            return l.get().table(domain, kind).isPresent() ? Optional.empty()
                    : Optional.of("lake " + lake + " has no entry " + domain + "." + kind + " (config/lakes/" + lake + ".yaml)");
        } catch (RuntimeException e) {
            return Optional.of("the lakes cannot be read: " + e.getMessage());
        }
    }

    @Override
    public WebGet web() {
        return web;
    }

    @Override
    public void audit(String user, String action, String subject, String detail) {
        if (audit != null) {
            audit.record(user, action, subject, detail);
        }
    }
}
