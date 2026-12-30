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

import com.ash.drishtiplatform.api.kernel.preview.ReadContract;
import com.ash.drishtiplatform.api.kernel.preview.ReadProvider;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Published reads ({@code reads:}, KV-D1 D1-8): tables in the one table name space whose rows come from a service ({@link ReadProvider}),
 * answered as the person. The virtual tables of the server (V1 to V5) read lake kinds through their connectors and serve no service-backed
 * table, so a read is its own declaration over this SPI. A read is offered while its module is open to the person, they hold one of its
 * {@code requires} and its provider is installed; one that is not offered is absent ({@code ACT-404}). Each window is checked against the
 * declaration before the provider is asked: a window of 1 to {@value ReadProvider#MAX_WINDOW} rows, sort and equality filters on declared
 * columns, search only where {@code search:} names columns; the rows carry the declared columns only, a column whose mask the person is masked
 * for answers null. Offered reads join {@code describe_data} ({@link #tables}). One audit line per window (the read, the row count, never a
 * value). Rows travel as JSON until the one columnar transport serves service reads (D1-9).
 */
public final class GenUiReads {

    private static final Logger LOG = LoggerFactory.getLogger(GenUiReads.class);

    /** One read as declared: its module, the table's published name and the contract. */
    public record Declared(String module, String table, ReadContract contract) {}

    private final Supplier<List<Declared>> declared;
    private final Function<String, Optional<ReadProvider>> providers;
    private final BiPredicate<Principal, String> moduleOpen;
    private final BiPredicate<Principal, String> masked;
    private final GenUiAudit audit;
    private final Set<String> said = ConcurrentHashMap.newKeySet();

    /**
     * @param moduleOpen the module is on, the person is entitled to it and it is active for them
     * @param masked     the person is masked for the named mask
     */
    public GenUiReads(Supplier<List<Declared>> declared, Function<String, Optional<ReadProvider>> providers, BiPredicate<Principal, String> moduleOpen,
            BiPredicate<Principal, String> masked, GenUiAudit audit) {
        this.declared = declared;
        this.providers = providers;
        this.moduleOpen = moduleOpen;
        this.masked = masked;
        this.audit = audit;
    }

    /** The reads offered to the person, first declaration of a table name wins (the others are said once in the log). */
    public List<Declared> offered(Principal p) {
        List<Declared> out = new ArrayList<>();
        Set<String> names = new LinkedHashSet<>();
        for (Declared d : declared.get()) {
            if (!names.add(d.table())) {
                once(d.table() + "|twice|" + d.module(), "Published read {} of module {} is not offered: another declares the same name", d.table(), d.module());
                continue;
            }
            if (providers.apply(d.contract().provider()).isEmpty()) {
                once(d.table() + "|noprovider", "Published read {} of module {} is not offered: no installed provider {}", d.table(), d.module(), d.contract().provider());
                continue;
            }
            if (moduleOpen.test(p, d.module()) && GenUiServiceActions.holds(p, d.contract().requires())) {
                out.add(d);
            }
        }
        return out;
    }

    /** Whether a table name is a published read (any module's, offered or not): a code panel's bridge never reads one. */
    public boolean publishes(String table) {
        return declared.get().stream().anyMatch(d -> d.table().equals(table));
    }

    /** The offered reads as tables for {@code describe_data} and the application check. */
    public List<GenUiData.Table> tables(Principal p) {
        List<GenUiData.Table> out = new ArrayList<>();
        for (Declared d : offered(p)) {
            ReadContract r = d.contract();
            List<GenUiData.Col> cols = new ArrayList<>();
            for (ReadContract.Column c : r.columns().values()) {
                cols.add(new GenUiData.Col(c.name(), colType(c.type()), null, c.words(), c.mask() != null && masked.test(p, c.mask()), null));
            }
            out.add(new GenUiData.Table(d.table(), r.title(), r.about(), r.key(), r.live(), false, d.module(), false, cols));
        }
        return out;
    }

    /** A read's column type as a table column's ({@code list} is shown as text, {@code timestamp} as a date). */
    static String colType(String type) {
        return switch (type) {
            case "list" -> "text";
            case "timestamp" -> "date";
            default -> type;
        };
    }

    /**
     * One window of a read, as the person: {@code {table, key, columns[], rows[], start, size, total, version}}.
     *
     * @param params {@code start}, {@code size}, {@code sort} ({@code col} or {@code -col}, comma-separated), {@code q} (search) and
     *               {@code filter.<col>} (equality; several values comma-separated mean "any of")
     */
    public Map<String, Object> page(Principal p, String table, Map<String, String> params) {
        Declared d = offered(p).stream().filter(x -> x.table().equals(table)).findFirst()
                .orElseThrow(() -> new GenUiException(404, "ACT-404", "no such read"));
        ReadContract r = d.contract();
        ReadProvider.Query q = query(r, params);
        ReadProvider provider = providers.apply(r.provider()).orElseThrow(() -> new GenUiException(503, "ACT-503", "the read's provider is not available"));
        ReadProvider.Page page = provider.rows(p, r, q);
        List<Map<String, Object>> rows = new ArrayList<>();
        Set<String> hidden = new LinkedHashSet<>();
        r.columns().values().forEach(c -> {
            if (c.mask() != null && masked.test(p, c.mask())) {
                hidden.add(c.name());
            }
        });
        for (Map<String, Object> row : page.rows()) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (String c : r.columns().keySet()) {
                out.put(c, hidden.contains(c) ? null : row.get(c));
            }
            rows.add(out);
            if (rows.size() >= q.size()) {
                break;
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("table", d.table());
        out.put("key", r.key());
        List<Map<String, Object>> cols = new ArrayList<>();
        r.columns().values().forEach(c -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", c.name());
            m.put("type", c.type());
            if (!c.words().isEmpty()) {
                m.put("words", c.words());
            }
            if (hidden.contains(c.name())) {
                m.put("masked", true);
            }
            cols.add(m);
        });
        out.put("columns", cols);
        out.put("rows", rows);
        out.put("start", q.start());
        out.put("size", q.size());
        out.put("total", page.total());
        out.put("version", page.version());
        audit.actions(p, "genui.read", d.table(), "module=" + d.module() + " rows=" + rows.size() + " total=" + page.total()
                + (q.search().isEmpty() ? "" : " search=yes") + (q.filters().isEmpty() ? "" : " filters=" + String.join(",", q.filters().keySet())));
        return out;
    }

    /** The query of a window, checked against the declaration: {@code ACT-400} for anything it does not declare. */
    static ReadProvider.Query query(ReadContract r, Map<String, String> params) {
        int start = whole(params.get("start"), 0, Integer.MAX_VALUE, 0, "start");
        int size = whole(params.get("size"), 1, ReadProvider.MAX_WINDOW, 50, "size");
        List<ReadProvider.Sort> sort = new ArrayList<>();
        String s = params.getOrDefault("sort", "");
        if (!s.isBlank()) {
            for (String part : s.split(",")) {
                String c = part.strip();
                boolean desc = c.startsWith("-");
                c = desc ? c.substring(1) : c;
                if (!r.columns().containsKey(c)) {
                    throw new GenUiException(400, "ACT-400", "the read " + r.name() + " has no column " + c + " to sort by");
                }
                sort.add(new ReadProvider.Sort(c, desc));
            }
        }
        Map<String, Object> filters = new LinkedHashMap<>();
        String search = "";
        for (Map.Entry<String, String> e : params.entrySet()) {
            String k = e.getKey();
            if (k.startsWith("filter.")) {
                String c = k.substring("filter.".length());
                ReadContract.Column col = r.columns().get(c);
                if (col == null) {
                    throw new GenUiException(400, "ACT-400", "the read " + r.name() + " has no column " + c + " to filter on");
                }
                List<Object> values = new ArrayList<>();
                for (String v : e.getValue().split(",")) {
                    values.add(filterValue(col, v.strip()));
                }
                filters.put(c, values.size() == 1 ? values.get(0) : values);
            } else if (k.equals("q")) {
                search = e.getValue().strip();
                if (!search.isEmpty() && r.search().isEmpty()) {
                    throw new GenUiException(400, "ACT-400", "the read " + r.name() + " has no search");
                }
                if (search.length() > 200) {
                    throw new GenUiException(400, "ACT-400", "a search is at most 200 characters");
                }
            } else if (!Set.of("start", "size", "sort").contains(k)) {
                throw new GenUiException(400, "ACT-400", "the request names " + k + ", which a read does not take (start, size, sort, q, filter.<column>)");
            }
        }
        return new ReadProvider.Query(start, size, sort, filters, search);
    }

    private static Object filterValue(ReadContract.Column c, String v) {
        return switch (c.type()) {
            case "boolean" -> {
                if (!v.equals("true") && !v.equals("false")) {
                    throw new GenUiException(400, "ACT-400", "the filter on " + c.name() + " is true or false");
                }
                yield Boolean.parseBoolean(v);
            }
            case "integer", "number" -> {
                try {
                    yield new BigDecimal(v);
                } catch (NumberFormatException e) {
                    throw new GenUiException(400, "ACT-400", "the filter on " + c.name() + " is a number");
                }
            }
            default -> v;
        };
    }

    private static int whole(String v, int min, int max, int fallback, String name) {
        if (v == null || v.isBlank()) {
            return fallback;
        }
        try {
            int n = Integer.parseInt(v.strip());
            if (n < min || n > max) {
                throw new GenUiException(400, "ACT-400", name + " is " + min + " to " + max);
            }
            return n;
        } catch (NumberFormatException e) {
            throw new GenUiException(400, "ACT-400", name + " is a whole number");
        }
    }

    private void once(String key, String message, Object... args) {
        if (said.add(key)) {
            LOG.warn(message, args);
        }
    }
}
