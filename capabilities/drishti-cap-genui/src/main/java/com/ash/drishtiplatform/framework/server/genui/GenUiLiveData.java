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
package com.ash.drishtiplatform.framework.server.genui;

import com.ash.drishtiplatform.framework.engine.ViewerContext;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.data.DataViewService;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.tables.TablesService;
import com.ash.drishtiplatform.framework.tables.def.ColumnDef;
import com.ash.drishtiplatform.framework.tables.def.TableDef;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Drishti's tables for GenUI: the virtual tables ({@link TablesService}) the caller may read, each column as the caller sees it. A table is the
 * caller's when they may open the kind it is rooted in, the edition shows it and none of their roles is in its {@code hidden-for}; a column is
 * left out for a role in its {@code hidden-for}, and flagged masked when the caller holds no raw power over a column the table declares masked
 * or the installation masks the field. A table is a risk table when its kind's pack is one of {@code drishti.genui.risk-packs} or it is tagged
 * {@code risk}.
 */
final class GenUiLiveData implements GenUiData {

    private final TablesService tables;
    private final DataViewService data;
    private final Entitlements entitlements;
    private final Supplier<Set<String>> riskPacks;
    private final com.ash.drishtiplatform.framework.server.links.EntityLinks links;
    private final Function<String, Feed> feeds;

    GenUiLiveData(TablesService tables, DataViewService data, Entitlements entitlements, Supplier<Set<String>> riskPacks) {
        this(tables, data, entitlements, riskPacks, null);
    }

    GenUiLiveData(TablesService tables, DataViewService data, Entitlements entitlements, Supplier<Set<String>> riskPacks, com.ash.drishtiplatform.framework.server.links.EntityLinks links) {
        this(tables, data, entitlements, riskPacks, links, null);
    }

    /** With the state of the feed behind a table by its name (null: none known, or no feeds on this host). */
    GenUiLiveData(TablesService tables, DataViewService data, Entitlements entitlements, Supplier<Set<String>> riskPacks, com.ash.drishtiplatform.framework.server.links.EntityLinks links,
            Function<String, Feed> feeds) {
        this.feeds = feeds;
        this.links = links;
        this.tables = tables;
        this.data = data;
        this.entitlements = entitlements;
        this.riskPacks = riskPacks;
    }

    @Override
    public List<Table> tables(Principal who) {
        ViewerContext viewer = entitlements.viewer(who);
        Map<String, String> packOfKind = new HashMap<>();
        for (DataViewService.Dataset d : data.datasets()) {
            packOfKind.put(d.kind(), d.pack());
        }
        Set<String> risk = riskPacks.get();
        List<Table> out = new ArrayList<>();
        for (TablesService.Visible v : tables.visibleTables(viewer)) {
            TableDef t = v.def();
            if (t.hiddenFor().stream().anyMatch(viewer.roles()::contains)) {
                continue;
            }
            List<Col> cols = new ArrayList<>();
            for (ColumnDef c : t.columns().values()) {
                if (c.hiddenFor().stream().anyMatch(viewer.roles()::contains)) {
                    continue;
                }
                boolean masked = c.masked() && !viewer.raw() || entitlements.masked(who, c.name());
                Ref ref = masked || links == null ? null : links.refOf(who, c.name(), v.kind()).map(r -> new Ref(r.kind(), r.id())).orElse(null);
                cols.add(new Col(c.name(), type(c.type(), c.role()), blank(c.unit()), words(c), masked, c.additive(), ref));
            }
            Object title = t.about().get("title");
            Object tags = t.about().get("tags");
            boolean isRisk = inRiskPack(risk, packOfKind.get(v.kind())) || tags instanceof List<?> l && l.stream().anyMatch(x -> "risk".equalsIgnoreCase(String.valueOf(x)));
            Object description = t.about().get("description");
            out.add(new Table(t.name(), title == null ? t.name() : String.valueOf(title),
                    t.says() != null ? t.says() : description == null ? null : String.valueOf(description), t.keys().isEmpty() ? null : String.join(", ", t.keys()),
                    t.materialize().live(), true, t.domain(), isRisk, cols, feedOf(feeds, t.materialize().live(), t.name())));
        }
        return out;
    }

    /** Whether a table's pack is a risk pack; a kind with no dataset has no pack, so it is not (a null is never asked of the immutable set). */
    static boolean inRiskPack(Set<String> risk, String pack) {
        return pack != null && risk.contains(pack);
    }

    private static String words(ColumnDef c) {
        return blank(c.description() != null ? c.description() : c.meaning());
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    /** The contract's type as the kit's: text, number, integer, decimal, boolean, date, timestamp. */
    static String type(String t, String role) {
        if (t == null) {
            return "measure".equals(role) ? "number" : "text";        // a measure read as given is a figure
        }
        return switch (t) {
            case "integer", "decimal", "boolean", "date", "timestamp", "number" -> t;
            default -> "text";
        };
    }

    /** The feed state of a table: only for a live table (a plain table that shares a feed's name says nothing). */
    static Feed feedOf(Function<String, Feed> feeds, boolean live, String name) {
        return feeds == null || !live ? null : feeds.apply(name);
    }
}
