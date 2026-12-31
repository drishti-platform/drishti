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
package com.ash.drishtiplatform.framework.tables.answer;

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.rachana.el.EvalContext;
import com.ash.drishtiplatform.rachana.el.Expr;
import com.ash.drishtiplatform.rachana.el.Values;
import com.ash.drishtiplatform.framework.tables.def.ColumnDef;
import com.ash.drishtiplatform.framework.tables.def.TableDef;
import com.ash.drishtiplatform.framework.tables.lang.Trees;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What one reader may see of one table (docs/architecture/ARCHITECTURE.md §28 Q9; docs/architecture/ARCHITECTURE.md section 10, V9): the table's row rules for the
 * reader's roles (a rule written over the source's paths is read over the table's columns), the table hidden from a role, the columns
 * hidden from a role, and the masked columns for a reader without the raw power. One place for every reader of a table: a model's answer
 * ({@link ModelAnswers}), a direct read ({@code tables.read.TableReads}), and through them the pivot, Sutras and Flight. A table with
 * rules is closed to a role none of them names. A table with no rules is open to every reader of its source, except a reader whose row rule
 * shows them part of the source's kind: they see none of its rows unless the table declares {@code rows: open} (as BI answers them;
 * KERNEL_AND_MODULES.md section 19.10).
 */
public final class TableAccess {

    private static final java.util.regex.Pattern RELATED_ROWS = java.util.regex.Pattern.compile("\\brelated_rows\\s*\\(");

    private final TableDef table;
    private final List<Expr> rules;
    private final boolean all;
    private final boolean none;
    private final Set<String> masks;
    private final Set<String> hidden;
    private final DataNode user;

    private TableAccess(TableDef table, List<Expr> rules, boolean all, boolean none, Set<String> masks, Set<String> hidden, DataNode user) {
        this.table = table;
        this.rules = rules;
        this.all = all;
        this.none = none;
        this.masks = masks;
        this.hidden = hidden;
        this.user = user;
    }

    /** The reader's access to {@code t}. */
    public static TableAccess of(TableDef t, ModelAnswers.Reader who) {
        return of(t, who, false);
    }

    /**
     * The reader's access to {@code t}; {@code maySeeAll} (a model's {@code may-see-all} for the reader) lifts the table's row rules, never
     * its masks.
     */
    public static TableAccess of(TableDef t, ModelAnswers.Reader who, boolean maySeeAll) {
        return of(t, who, maySeeAll, t.from() != null && t.from().form() == TableDef.Source.Form.KIND ? t.from().kind() : null);
    }

    /**
     * As {@link #of(TableDef, ModelAnswers.Reader, boolean)}, {@code kind} the kind the table's rows come from at the end of its tables over
     * tables (null: none, or rules not applied). A table without rules and without {@code rows: open} over a kind a row rule limits the reader
     * to part of shows them no rows; {@code maySeeAll} does not lift that, as BI does not.
     */
    public static TableAccess of(TableDef t, ModelAnswers.Reader who, boolean maySeeAll, String kind) {
        boolean closed = t.rules().isEmpty() && !t.rowsOpen() && kind != null && who.limited().test(kind);
        List<Expr> rules = new ArrayList<>();
        boolean named = t.rules().isEmpty();
        for (TableDef.Rule r : t.rules()) {
            if (!Collections.disjoint(r.roles(), who.roles())) {
                named = true;
                // related_rows('alias') reads another table of a model: only BI's engine can honour it, so read here it lets no row through
                rules.add(onColumns(Trees.parse(RELATED_ROWS.matcher(r.where()).find() ? "false" : r.where()), t));
            }
        }
        boolean hiddenTable = !Collections.disjoint(t.hiddenFor(), who.roles());
        Set<String> masks = new LinkedHashSet<>();
        Set<String> hidden = new LinkedHashSet<>();
        for (ColumnDef c : t.columns().values()) {
            if (!who.raw() && c.masked()) {
                masks.add(c.name());
            }
            if (!Collections.disjoint(c.hiddenFor(), who.roles())) {
                hidden.add(c.name());
            }
        }
        boolean none = hiddenTable || !named && !maySeeAll;
        return new TableAccess(t, rules, !closed && (maySeeAll || rules.isEmpty()), none, masks, hidden,
                DataNode.of(new LinkedHashMap<>(who.attributes())));
    }

    /** True when the reader sees none of the table's rows (no rule names their roles, or the table is hidden from one of them). */
    public boolean none() {
        return none;
    }

    /** The columns the reader sees masked. */
    public Set<String> masks() {
        return masks;
    }

    /** The columns hidden from the reader (left out of what they read). */
    public Set<String> hidden() {
        return hidden;
    }

    /** The reader's attributes as {@code user} in a rule. */
    public DataNode user() {
        return user;
    }

    /** True when a row (its columns by name) passes the reader's rules. */
    public boolean allows(DataNode row) {
        if (none) {
            return false;
        }
        if (all) {
            return true;
        }
        Map<String, DataNode> fields = new LinkedHashMap<>(((DataNode.Obj) row).fields());
        fields.put("user", user);
        DataNode withUser = new DataNode.Obj(fields);
        return rules.stream().anyMatch(r -> Values.truthy(r.eval(EvalContext.of(withUser, null))));
    }

    /** The row as the reader sees it: masked columns as the mask, hidden columns left out. */
    public DataNode shown(DataNode row) {
        if (masks.isEmpty() && hidden.isEmpty()) {
            return row;
        }
        Map<String, DataNode> kept = new LinkedHashMap<>(((DataNode.Obj) row).fields());
        masks.forEach(c -> kept.put(c, DataNode.masked()));
        hidden.forEach(kept::remove);
        return new DataNode.Obj(kept);
    }

    /** The table this access is for. */
    public TableDef table() {
        return table;
    }

    /** A table rule written over the source's paths, read over the table's rows: each path that a column reads becomes that column. */
    static Expr onColumns(Expr rule, TableDef t) {
        Map<String, String> byPath = new LinkedHashMap<>();
        t.columns().values().stream().filter(c -> c.path() != null).forEach(c -> byPath.putIfAbsent(c.path(), c.name()));
        return Trees.map(rule, n -> {
            String name = Trees.name(n);
            if (name != null && byPath.containsKey(name)) {
                return new Expr.Field(new Expr.RowOrRoot(), byPath.get(name), null);
            }
            return n;
        });
    }
}
