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

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One database's identity schema as tables, columns and indexes, read from a complete schema file ({@code db/schema-sqlite.sql},
 * {@code db/schema-postgres.sql}) or from a live database's catalogue; {@link SchemaDiff} compares two of them. There are no migrations:
 * the file is the whole schema, and the difference to a database is worked out from the two, never from a history.
 *
 * @param postgres PostgreSQL (true) or SQLite (false)
 * @param tables by name, in the file's order
 * @param indexes by name, in the file's order
 */
public record IdentitySchema(boolean postgres, Map<String, Table> tables, Map<String, Index> indexes) {

    /**
     * A column.
     *
     * @param name its name, lower case
     * @param type its declared type as written (a live column: as the catalogue says)
     * @param notNull NOT NULL, a primary key's column included
     * @param definition its text in the file ({@code scopes VARCHAR(200)}), null for a live column
     */
    public record Column(String name, String type, boolean notNull, String definition) {
    }

    /**
     * A table.
     *
     * @param name its name, lower case
     * @param columns by name, in order
     * @param statements the statements that make it: its CREATE TABLE, then an ALTER TABLE of each column the file adds after it; empty for a live table
     */
    public record Table(String name, Map<String, Column> columns, List<String> statements) {
    }

    /**
     * An index.
     *
     * @param name its name, lower case
     * @param table its table
     * @param statement its CREATE INDEX, null for a live index
     */
    public record Index(String name, String table, String statement) {
    }

    /** The release's schema file of a database, a resource of this module. */
    public static String file(boolean postgres) {
        return postgres ? "db/schema-postgres.sql" : "db/schema-sqlite.sql";
    }

    /** The text of the release's schema file. */
    public static String text(boolean postgres) {
        try (InputStream in = IdentitySchema.class.getClassLoader().getResourceAsStream(file(postgres))) {
            if (in == null) {
                throw new IllegalStateException("the identity schema " + file(postgres) + " is not in the jar: the build is incomplete");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The release's schema of a database. */
    public static IdentitySchema of(boolean postgres) {
        return parse(text(postgres), postgres);
    }

    private static final Pattern CREATE_TABLE = Pattern.compile("(?is)CREATE\\s+TABLE\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?(\\w+)\\s*\\((.*)\\)");
    private static final Pattern ADD_COLUMN = Pattern.compile("(?is)ALTER\\s+TABLE\\s+(\\w+)\\s+ADD\\s+COLUMN\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?(.+)");
    private static final Pattern CREATE_INDEX = Pattern.compile("(?is)CREATE\\s+(?:UNIQUE\\s+)?INDEX\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?(\\w+)\\s+ON\\s+(\\w+)\\s*\\(.*");
    private static final Pattern TABLE_KEY = Pattern.compile("(?is)PRIMARY\\s+KEY\\s*\\((.*)\\)");
    private static final Set<String> CLAUSES = Set.of("NOT", "NULL", "PRIMARY", "REFERENCES", "DEFAULT", "UNIQUE", "GENERATED", "CHECK",
            "CONSTRAINT", "COLLATE", "AUTOINCREMENT");

    /**
     * A schema file read whole: CREATE TABLE, ALTER TABLE ... ADD COLUMN and CREATE INDEX, each {@code IF NOT EXISTS} or not. Any other
     * statement is refused, naming it: the check must understand every line of the file it checks against.
     */
    public static IdentitySchema parse(String sql, boolean postgres) {
        Map<String, Table> tables = new LinkedHashMap<>();
        Map<String, Index> indexes = new LinkedHashMap<>();
        for (String s : SchemaDiff.split(sql)) {
            Matcher m;
            if ((m = CREATE_TABLE.matcher(s)).matches()) {
                String name = m.group(1).toLowerCase(Locale.ROOT);
                Map<String, Column> cols = new LinkedHashMap<>();
                List<String> keys = new ArrayList<>();
                for (String part : topLevel(m.group(2))) {
                    String head = part.strip().split("\\s+")[0].toUpperCase(Locale.ROOT);
                    Matcher k = TABLE_KEY.matcher(part.strip());
                    if (k.matches()) {
                        for (String c : k.group(1).split(",")) {
                            keys.add(c.strip().toLowerCase(Locale.ROOT));
                        }
                    } else if (!Set.of("PRIMARY", "UNIQUE", "FOREIGN", "CONSTRAINT", "CHECK").contains(head)) {
                        Column c = column(part);
                        cols.put(c.name(), c);
                    }
                }
                for (String k : keys) {
                    Column c = cols.get(k);
                    if (c != null) {
                        cols.put(k, new Column(c.name(), c.type(), true, c.definition()));
                    }
                }
                tables.put(name, new Table(name, cols, new ArrayList<>(List.of(s + ";"))));
            } else if ((m = ADD_COLUMN.matcher(s)).matches()) {
                Table t = tables.get(m.group(1).toLowerCase(Locale.ROOT));
                if (t == null) {
                    throw new IllegalArgumentException("the identity schema adds a column to a table it has not made yet: " + s);
                }
                Column c = column(m.group(2));
                if (!t.columns().containsKey(c.name())) {
                    t.columns().put(c.name(), c);
                    t.statements().add(s + ";");
                }
            } else if ((m = CREATE_INDEX.matcher(s)).matches()) {
                String name = m.group(1).toLowerCase(Locale.ROOT);
                indexes.put(name, new Index(name, m.group(2).toLowerCase(Locale.ROOT), s + ";"));
            } else {
                throw new IllegalArgumentException("the identity schema holds a statement the schema check does not read (only CREATE TABLE, "
                        + "ALTER TABLE ... ADD COLUMN and CREATE INDEX): " + s);
            }
        }
        Map<String, Table> fixed = new LinkedHashMap<>();
        tables.forEach((n, t) -> fixed.put(n, new Table(n, Collections.unmodifiableMap(t.columns()), List.copyOf(t.statements()))));
        return new IdentitySchema(postgres, Collections.unmodifiableMap(fixed), Collections.unmodifiableMap(indexes));
    }

    /** One column definition: name, type up to its first clause, NOT NULL or a primary key. */
    private static Column column(String def) {
        String d = def.strip().replaceAll("\\s+", " ");
        String[] words = d.split(" ");
        StringBuilder type = new StringBuilder();
        for (int i = 1; i < words.length && !CLAUSES.contains(words[i].toUpperCase(Locale.ROOT)); i++) {
            type.append(type.isEmpty() ? "" : " ").append(words[i]);
        }
        String up = " " + d.toUpperCase(Locale.ROOT) + " ";
        boolean notNull = up.contains(" NOT NULL ") || up.contains(" PRIMARY KEY ");
        return new Column(words[0].replace("\"", "").toLowerCase(Locale.ROOT), type.toString(), notNull, d);
    }

    /** The parts of a table's body, split at the commas outside parentheses and quotes. */
    private static List<String> topLevel(String body) {
        List<String> out = new ArrayList<>();
        int depth = 0;
        boolean quoted = false;
        StringBuilder b = new StringBuilder();
        for (char ch : body.toCharArray()) {
            if (ch == '\'') {
                quoted = !quoted;
            } else if (!quoted && ch == '(') {
                depth++;
            } else if (!quoted && ch == ')') {
                depth--;
            } else if (!quoted && depth == 0 && ch == ',') {
                out.add(b.toString());
                b.setLength(0);
                continue;
            }
            b.append(ch);
        }
        if (!b.toString().isBlank()) {
            out.add(b.toString());
        }
        return out;
    }

    /** The schema a live database has, from its catalogue (PostgreSQL: the current schema; SQLite: the main database). Reads only. */
    public static IdentitySchema read(Connection c, boolean postgres) throws SQLException {
        Map<String, Map<String, Column>> cols = new LinkedHashMap<>();
        Map<String, Index> indexes = new LinkedHashMap<>();
        try (Statement st = c.createStatement()) {
            if (postgres) {
                try (ResultSet r = st.executeQuery("SELECT table_name, column_name, data_type, udt_name, character_maximum_length, numeric_precision, "
                        + "numeric_scale, is_nullable FROM information_schema.columns WHERE table_schema = current_schema() ORDER BY table_name, ordinal_position")) {
                    while (r.next()) {
                        String type = liveType(r.getString("data_type"), r.getString("udt_name"), (Integer) r.getObject("character_maximum_length"),
                                (Integer) r.getObject("numeric_precision"), (Integer) r.getObject("numeric_scale"));
                        String name = r.getString("column_name").toLowerCase(Locale.ROOT);
                        cols.computeIfAbsent(r.getString("table_name").toLowerCase(Locale.ROOT), k -> new LinkedHashMap<>())
                                .put(name, new Column(name, type, "NO".equals(r.getString("is_nullable")), null));
                    }
                }
                try (ResultSet r = st.executeQuery("SELECT indexname, tablename FROM pg_indexes WHERE schemaname = current_schema()")) {
                    while (r.next()) {
                        String name = r.getString(1).toLowerCase(Locale.ROOT);
                        indexes.put(name, new Index(name, r.getString(2).toLowerCase(Locale.ROOT), null));
                    }
                }
            } else {
                List<String> names = new ArrayList<>();
                try (ResultSet r = st.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite\\_%' ESCAPE '\\' ORDER BY name")) {
                    while (r.next()) {
                        names.add(r.getString(1));
                    }
                }
                for (String t : names) {
                    Map<String, Column> m = cols.computeIfAbsent(t.toLowerCase(Locale.ROOT), k -> new LinkedHashMap<>());
                    try (PreparedStatement ps = c.prepareStatement("SELECT name, type, \"notnull\", pk FROM pragma_table_info(?)")) {
                        ps.setString(1, t);
                        try (ResultSet r = ps.executeQuery()) {
                            while (r.next()) {
                                String name = r.getString("name").toLowerCase(Locale.ROOT);
                                m.put(name, new Column(name, r.getString("type"), r.getInt("notnull") == 1 || r.getInt("pk") > 0, null));
                            }
                        }
                    }
                }
                try (ResultSet r = st.executeQuery("SELECT name, tbl_name FROM sqlite_master WHERE type = 'index' AND name NOT LIKE 'sqlite\\_%' ESCAPE '\\'")) {
                    while (r.next()) {
                        String name = r.getString(1).toLowerCase(Locale.ROOT);
                        indexes.put(name, new Index(name, r.getString(2).toLowerCase(Locale.ROOT), null));
                    }
                }
            }
        }
        Map<String, Table> tables = new LinkedHashMap<>();
        cols.forEach((n, m) -> tables.put(n, new Table(n, Collections.unmodifiableMap(m), List.of())));
        return new IdentitySchema(postgres, Collections.unmodifiableMap(tables), Collections.unmodifiableMap(indexes));
    }

    /** A PostgreSQL catalogue type in the spelling of the schema file ({@code VARCHAR(64)}, {@code TIMESTAMP WITH TIME ZONE}). */
    private static String liveType(String dataType, String udt, Integer length, Integer precision, Integer scale) {
        String t = dataType.toLowerCase(Locale.ROOT);
        return switch (t) {
            case "character varying" -> length == null ? "VARCHAR" : "VARCHAR(" + length + ")";
            case "character" -> length == null ? "CHAR" : "CHAR(" + length + ")";
            case "numeric" -> precision == null ? "NUMERIC" : "NUMERIC(" + precision + "," + (scale == null ? 0 : scale) + ")";
            case "array", "user-defined" -> udt.toUpperCase(Locale.ROOT);
            default -> t.toUpperCase(Locale.ROOT);
        };
    }

    /**
     * A PostgreSQL type in one spelling, for comparison: lower case, single spaces, no spaces in parentheses, and the synonyms
     * PostgreSQL accepts folded to one ({@code int} and {@code int4} are {@code integer}, {@code timestamptz} is
     * {@code timestamp with time zone}, {@code decimal} is {@code numeric}).
     */
    static String canonical(String type) {
        String t = type.toLowerCase(Locale.ROOT).strip().replaceAll("\\s+", " ").replaceAll("\\s*([(),])\\s*", "$1");
        String base = t.replaceAll("\\(.*$", "");
        String args = t.substring(base.length());
        base = switch (base) {
            case "int", "int4", "integer" -> "integer";
            case "int8", "bigint" -> "bigint";
            case "int2", "smallint" -> "smallint";
            case "character varying", "varchar" -> "varchar";
            case "character", "char", "bpchar" -> "char";
            case "timestamptz", "timestamp with time zone" -> "timestamp with time zone";
            case "timestamp", "timestamp without time zone" -> "timestamp";
            case "float8", "double precision" -> "double precision";
            case "float4", "real" -> "real";
            case "bool", "boolean" -> "boolean";
            case "decimal", "numeric" -> "numeric";
            default -> base;
        };
        if (base.equals("numeric") && args.matches("\\(\\d+\\)")) {
            args = args.replace(")", ",0)");
        }
        return base + args;
    }
}
