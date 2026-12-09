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

import com.ash.drishtiplatform.framework.common.Branding;
import java.util.ArrayList;
import java.util.List;

/**
 * What a database lacks of a release's identity schema, each difference with the statement a database administrator runs to fix it
 * (docs/admin/PRODUCTION_STANDARD.md, rule U1). The two sides are {@link IdentitySchema}s: the release's file and a live catalogue, or two
 * releases' files. Not a migration tool: nothing is recorded, nothing is run here, and the statements come from the complete file.
 * Objects the database has beyond the file (a newer release's, or a site's own) are not differences: {@link #extras} lists them.
 */
public final class SchemaDiff {

    private SchemaDiff() {
    }

    /**
     * One difference.
     *
     * @param what the difference in words ({@code column drishti_api_token.scopes is missing})
     * @param statement the statements that fix it, each ending in {@code ;}
     * @param additive true when the fix only adds (a table, a column, an index); false when it changes a column (its type, NOT NULL)
     */
    public record Difference(String what, String statement, boolean additive) {
    }

    /**
     * What {@code have} lacks or holds differently from {@code want}: tables, then their columns, then indexes, in the order of
     * {@code want}'s file. Column types and NOT NULL are compared on PostgreSQL only: SQLite stores each value by its own type whatever
     * the column says, and cannot change a column's type in place.
     */
    public static List<Difference> between(IdentitySchema want, IdentitySchema have) {
        List<Difference> out = new ArrayList<>();
        want.tables().forEach((name, t) -> {
            IdentitySchema.Table h = have.tables().get(name);
            if (h == null) {
                out.add(new Difference("table " + name + " is missing", String.join("\n", t.statements()), true));
                return;
            }
            t.columns().forEach((col, c) -> {
                IdentitySchema.Column hc = h.columns().get(col);
                String alter = "ALTER TABLE " + name + " ALTER COLUMN " + col;
                if (hc == null) {
                    out.add(new Difference("column " + name + "." + col + " is missing", "ALTER TABLE " + name + " ADD COLUMN " + c.definition() + ";", true));
                } else if (want.postgres() && have.postgres()) {
                    if (!IdentitySchema.canonical(c.type()).equals(IdentitySchema.canonical(hc.type()))) {
                        out.add(new Difference("column " + name + "." + col + " is " + hc.type() + ", the schema says " + c.type(),
                                alter + " TYPE " + c.type() + ";", false));
                    }
                    if (c.notNull() && !hc.notNull()) {
                        out.add(new Difference("column " + name + "." + col + " may be null, the schema says NOT NULL", alter + " SET NOT NULL;", false));
                    } else if (!c.notNull() && hc.notNull()) {
                        out.add(new Difference("column " + name + "." + col + " is NOT NULL, the schema allows null", alter + " DROP NOT NULL;", false));
                    }
                }
            });
        });
        want.indexes().forEach((name, i) -> {
            if (!have.indexes().containsKey(name)) {
                out.add(new Difference("index " + name + " is missing", i.statement(), true));
            }
        });
        return out;
    }

    /** The tables, columns and named indexes {@code have} holds that {@code want} does not, in words. */
    public static List<String> extras(IdentitySchema want, IdentitySchema have) {
        List<String> out = new ArrayList<>();
        have.tables().forEach((name, h) -> {
            IdentitySchema.Table t = want.tables().get(name);
            if (t == null) {
                out.add("table " + name);
            } else {
                h.columns().keySet().stream().filter(c -> !t.columns().containsKey(c)).forEach(c -> out.add("column " + name + "." + c));
            }
        });
        // PostgreSQL names the index of a primary key (<table>_pkey) and of a UNIQUE column (<table>_<column>_key) itself: not the file's to name
        have.indexes().forEach((name, i) -> {
            if (!want.indexes().containsKey(name) && want.tables().containsKey(i.table()) && !name.endsWith("_pkey") && !name.endsWith("_key")) {
                out.add("index " + name);
            }
        });
        return out;
    }

    /**
     * The text naming each difference on its own line, then every statement to run. Verify-only: the refused start. Otherwise the warning of
     * a start that went ahead, the server having added what it adds and leaving a changed column to the database administrator.
     */
    public static String refusal(String database, String file, List<Difference> diffs, boolean verifyOnly) {
        StringBuilder b = new StringBuilder(verifyOnly ? Branding.name("The server") + " will not start: the identity database (" : "The identity database (").append(database)
                .append(") differs from this release's schema (").append(file).append(") in ").append(diffs.size()).append(diffs.size() == 1 ? " place" : " places")
                .append(verifyOnly ? ", and drishti.identity.schema-verify-only is on (the production default), so the server does not change it:"
                        : " that the server never changes itself (a column's type or NOT NULL); it starts, and refuses a type its entities cannot read:");
        diffs.forEach(d -> b.append("\n  - ").append(d.what()));
        b.append("\nFix: have the database administrator run these statements (from ").append(file)
                .append(", which is the whole schema; there are no migrations), then start again:");
        diffs.forEach(d -> b.append('\n').append(d.statement()));
        return b.toString();
    }

    /**
     * The statements of a SQL text, each without its {@code --} comments and its closing {@code ;}, line breaks kept; quotes are respected.
     */
    public static List<String> split(String sql) {
        List<String> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < sql.length(); i++) {
            char ch = sql.charAt(i);
            if (!quoted && ch == '-' && i + 1 < sql.length() && sql.charAt(i + 1) == '-') {
                while (i < sql.length() && sql.charAt(i) != '\n') {
                    i++;
                }
                b.append('\n');
                continue;
            }
            if (ch == '\'') {
                quoted = !quoted;
            }
            if (!quoted && ch == ';') {
                add(out, b);
                continue;
            }
            b.append(ch);
        }
        add(out, b);
        return out;
    }

    private static void add(List<String> out, StringBuilder b) {
        List<String> lines = new ArrayList<>();
        for (String l : b.toString().split("\n")) {
            if (!l.isBlank()) {
                lines.add(l.stripTrailing());
            }
        }
        if (!lines.isEmpty()) {
            out.add(String.join("\n", lines).strip());
        }
        b.setLength(0);
    }
}
