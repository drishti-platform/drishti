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
package com.ash.drishtiplatform.framework.server.quality;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Runs a kind's rules over one business date (docs/guides/DATA_QUALITY.md, section 3): every row rule of the kind in <b>one grouped
 * pass</b> over the date's rows, reading only the columns the rules name (vectors never), with the sample of up to 20 failing keys per
 * rule taken in the same pass. A {@code link} reads the other kind's keys once; a {@code total} the other kind's figure once. A rule
 * that cannot run (a column absent, the other kind not loaded, over time, over budget) is {@code not-run} with the reason: it never passes
 * and never holds. Counts only: no row is copied.
 */
public final class QualityEngine {

    /** What a run needs besides the rows. */
    public record Context(Long announcedRows, long deadline, long linkMaxRows, long maxKeys, BiFunction<String, Integer, List<Double>> history) {

        /** The values of a rule on earlier dates, newest first (empty for none). */
        List<Double> previous(String rule, int n) {
            List<Double> h = history == null ? null : history.apply(rule, n);
            return h == null ? List.of() : h;
        }
    }

    private final RowReader reader;

    public QualityEngine(RowReader reader) {
        this.reader = reader;
    }

    /** The results of every rule of {@code kind} on {@code date}, in the rules' order. */
    public List<RuleResult> run(String kind, LocalDate date, List<Rule> rules, Context ctx) throws IOException {
        Map<Rule, RuleResult> done = new LinkedHashMap<>();
        Map<Rule, Check> checks = new LinkedHashMap<>();
        Set<String> sourceColumns = reader.columns(kind);
        String key = reader.key(kind);
        for (Rule r : rules) {
            String nested = r.fields().stream().filter(f -> f.contains("[]") || f.contains(".")).findFirst().orElse(null);
            if ("vector-length".equals(r.word())) {
                done.put(r, RuleResult.notRun(r, "vector lengths are checked by the engine that reads them (its intake reports them)"));
            } else if ("schema".equals(r.word())) {
                done.put(r, schema(r, sourceColumns));
            } else if (nested != null) {
                done.put(r, RuleResult.notRun(r, "the field " + nested + " is inside a record or list: checked by the reader of the kind"));
            } else if (sourceColumns != null && !sourceColumns.isEmpty() && !"row-count".equals(r.word())
                    && r.fields().stream().anyMatch(f -> !sourceColumns.contains(f) && !f.equals(key))) {
                String absent = r.fields().stream().filter(f -> !sourceColumns.contains(f) && !f.equals(key)).findFirst().orElse("");
                done.put(r, RuleResult.notRun(r, "the column " + absent + " is not in the source (the schema rule reports it)"));
            } else {
                Check c = check(kind, date, r, ctx);
                if (c instanceof Done d) {
                    done.put(r, d.result);
                } else {
                    checks.put(r, c);
                }
            }
        }
        if (!checks.isEmpty()) {
            Set<String> cols = new LinkedHashSet<>();
            checks.keySet().forEach(r -> cols.addAll(r.fields()));
            if (key != null) {
                cols.add(key);
            }
            List<Check> list = List.copyOf(checks.values());
            RowReader.Read read = reader.read(kind, date, List.copyOf(cols), ctx.deadline(), row -> {
                Object k = key == null ? null : row.get(key);
                String ks = k == null ? null : String.valueOf(k);
                for (Check c : list) {
                    c.row(row, ks);
                }
                return true;
            });
            boolean late = read.stopped() && ctx.deadline() != 0 && System.nanoTime() > ctx.deadline();
            for (Map.Entry<Rule, Check> e : checks.entrySet()) {
                Rule r = e.getKey();
                if (!read.present() && !"row-count".equals(r.word())) {
                    done.put(r, RuleResult.notRun(r, "the kind holds no rows on " + date));
                } else if (late) {
                    done.put(r, RuleResult.notRun(r, "over time: the pass stopped at the run's time limit (drishti.quality.run.timeout)"));
                } else {
                    done.put(r, e.getValue().finish(read.rows()));
                }
            }
        }
        List<RuleResult> out = new ArrayList<>();
        rules.forEach(r -> out.add(done.get(r)));
        return out;
    }

    // ---- the checks ----------------------------------------------------------------------------------------------------------------

    /** One rule's counter over the pass. */
    private interface Check {
        void row(Map<String, Object> row, String key);

        RuleResult finish(long rows);
    }

    /** A rule decided before the pass (it cannot run, or it needs no row). */
    private record Done(RuleResult result) implements Check {
        public void row(Map<String, Object> row, String key) {
            // decided already
        }

        public RuleResult finish(long rows) {
            return result;
        }
    }

    /** A row-level rule: counts failing rows, keeps the first 20 keys. */
    private abstract static class RowCheck implements Check {
        final Rule rule;
        long failing;
        final List<String> sample = new ArrayList<>();

        RowCheck(Rule rule) {
            this.rule = rule;
        }

        abstract boolean fails(Map<String, Object> row);

        public void row(Map<String, Object> row, String key) {
            if (fails(row)) {
                fail(key);
            }
        }

        void fail(String key) {
            failing++;
            if (key != null && sample.size() < RuleResult.SAMPLE) {
                sample.add(key);
            }
        }

        abstract String what(long failing);

        public RuleResult finish(long rows) {
            boolean failed = failing > Math.floor(rule.tolerance() * rows);
            String limit = rule.tolerance() == 0 ? "0" : pct(rule.tolerance()) + " of rows";
            String words = failing == 0 ? "every row passes (" + n(rows) + " checked)" : n(failing) + " of " + n(rows) + " rows: " + what(failing)
                    + (failed ? "" : " (within the tolerance of " + limit + ")");
            return new RuleResult(rule.name(), rule.word(), rule.onFail(), RuleResult.stateOf(rule, failed), rows, failing, null, limit,
                    failing == 0 ? List.of() : sample, words, rule.fields(), "contract");
        }
    }

    private Check check(String kind, LocalDate date, Rule r, Context ctx) throws IOException {
        JsonNode s = r.spec();
        String f = r.fields().isEmpty() ? null : r.fields().get(0);
        return switch (r.word()) {
            case "required" -> new RowCheck(r) {
                boolean fails(Map<String, Object> row) {
                    Object v = row.get(f);
                    return v == null || v instanceof String str && str.isBlank();
                }

                String what(long n) {
                    return f + " is empty";
                }
            };
            case "enum" -> {
                Set<String> values = new HashSet<>();
                s.path("values").forEach(v -> values.add(v.asText()));
                yield new RowCheck(r) {
                    boolean fails(Map<String, Object> row) {
                        Object v = row.get(f);
                        return v != null && !(v instanceof String str && str.isBlank()) && !values.contains(String.valueOf(v));
                    }

                    String what(long n) {
                        return f + " is not one of the " + values.size() + " listed values";
                    }
                };
            }
            case "pattern" -> {
                Pattern p;
                try {
                    p = Pattern.compile(s.path("pattern").asText(""));
                } catch (PatternSyntaxException e) {
                    yield new Done(RuleResult.notRun(r, "the pattern does not compile: " + e.getDescription()));
                }
                // a search, as a contract's JSON Schema pattern is: the pattern's own anchors (^, $) decide how much of the value it covers
                yield new RowCheck(r) {
                    boolean fails(Map<String, Object> row) {
                        Object v = row.get(f);
                        return v != null && !(v instanceof String str && str.isBlank()) && !p.matcher(String.valueOf(v)).find();
                    }

                    String what(long n) {
                        return f + " does not match its pattern";
                    }
                };
            }
            case "range" -> {
                Double min = s.has("min") ? s.get("min").asDouble() : null;
                Double max = s.has("max") ? s.get("max").asDouble() : null;
                if (min == null && max == null) {
                    yield new Done(RuleResult.notRun(r, "the range names neither min nor max"));
                }
                yield new RowCheck(r) {
                    boolean fails(Map<String, Object> row) {
                        Object v = row.get(f);
                        if (v == null || v instanceof String str && str.isBlank()) {
                            return false;                        // an empty value is the required rule's to count
                        }
                        Double d = number(v);
                        return d == null || min != null && d < min || max != null && d > max;
                    }

                    String what(long n) {
                        return f + " is outside the range" + (min != null ? " from " + min : "") + (max != null ? " to " + max : "") + " or not a number";
                    }
                };
            }
            case "type" -> {
                String t = s.path("type").asText("text").toLowerCase(Locale.ROOT);
                yield new RowCheck(r) {
                    boolean fails(Map<String, Object> row) {
                        Object v = row.get(f);
                        return v != null && !(v instanceof String str && str.isBlank()) && !ofType(v, t);
                    }

                    String what(long n) {
                        return f + " is not of type " + t;
                    }
                };
            }
            case "unique" -> new Unique(r, ctx.maxKeys());
            case "link" -> link(kind, date, r, ctx);
            case "row-count" -> new RowCount(r, ctx);
            case "total" -> total(date, r, ctx);
            default -> new Done(RuleResult.notRun(r, "the rule word " + r.word() + " is not run by the quality engine"));
        };
    }

    /** Duplicates: rows whose key (all key columns) was seen before on the date; over the key budget the rule is not run. */
    private static final class Unique extends RowCheck {
        private final Set<String> seen = new HashSet<>();
        private final long max;
        private boolean over;

        Unique(Rule r, long max) {
            super(r);
            this.max = max;
        }

        boolean fails(Map<String, Object> row) {
            if (over) {
                return false;
            }
            StringBuilder b = new StringBuilder();
            for (String k : rule.fields()) {
                b.append(row.get(k)).append('\u0001');
            }
            if (seen.size() >= max) {
                over = true;
                seen.clear();
                return false;
            }
            return !seen.add(b.toString());
        }

        @Override
        public void row(Map<String, Object> row, String key) {
            if (fails(row)) {
                fail(String.join("|", rule.fields().stream().map(k -> String.valueOf(row.get(k))).toList()));
            }
        }

        String what(long n) {
            return "the key " + String.join(" + ", rule.fields()) + " is seen more than once";
        }

        @Override
        public RuleResult finish(long rows) {
            return over ? RuleResult.notRun(rule, "over budget: more than " + n(max) + " distinct keys (drishti.quality.unique.max-keys)") : super.finish(rows);
        }
    }

    /** References: values of the field with no match among the other kind's keys on the date (or its newest rows). */
    private Check link(String kind, LocalDate date, Rule r, Context ctx) throws IOException {
        String other = r.spec().path("kind").asText("");
        String f = r.fields().get(0);
        if (other.isEmpty()) {
            return new Done(RuleResult.notRun(r, "the link names no kind"));
        }
        String otherKey = reader.key(other);
        if (other.equals(kind) && f.equals(otherKey)) {
            return new Done(new RuleResult(r.name(), r.word(), r.onFail(), RuleResult.PASS, 0, 0, null, null, List.of(),
                    "a kind's own key always names a row of the kind", r.fields(), "contract"));
        }
        if (otherKey == null) {
            return new Done(RuleResult.notRun(r, "the kind " + other + " has no single key column to match against"));
        }
        Set<String> keys = new HashSet<>();
        boolean[] over = {false};
        RowReader.Read read = reader.read(other, date, List.of(otherKey), ctx.deadline(), row -> {
            Object v = row.get(otherKey);
            if (v != null) {
                keys.add(String.valueOf(v));
            }
            if (keys.size() > ctx.linkMaxRows()) {
                over[0] = true;
                return false;
            }
            return true;
        });
        if (!read.present() || read.rows() == 0) {
            read = reader.read(other, null, List.of(otherKey), ctx.deadline(), row -> {
                Object v = row.get(otherKey);
                if (v != null) {
                    keys.add(String.valueOf(v));
                }
                if (keys.size() > ctx.linkMaxRows()) {
                    over[0] = true;
                    return false;
                }
                return true;
            });
        }
        if (over[0]) {
            return new Done(RuleResult.notRun(r, other + " has more than " + n(ctx.linkMaxRows()) + " rows (drishti.quality.link.max-rows)"));
        }
        if (!read.present() || keys.isEmpty()) {
            return new Done(RuleResult.notRun(r, other + " is not loaded on " + date));
        }
        return new RowCheck(r) {
            boolean fails(Map<String, Object> row) {
                Object v = row.get(f);
                return v != null && !(v instanceof String str && str.isBlank()) && !keys.contains(String.valueOf(v));
            }

            String what(long n) {
                return f + " names no " + other;
            }
        };
    }

    /** Volume: the rows read against the load's announced rows, a min and max, or the rows of earlier dates within a band. */
    private static final class RowCount implements Check {
        private final Rule rule;
        private final Context ctx;

        RowCount(Rule rule, Context ctx) {
            this.rule = rule;
            this.ctx = ctx;
        }

        public void row(Map<String, Object> row, String key) {
            // the pass counts the rows
        }

        public RuleResult finish(long rows) {
            JsonNode s = rule.spec();
            String against = s.path("against").asText("");
            long failing;
            String limit;
            boolean failed;
            if ("announced".equals(against)) {
                if (ctx.announcedRows() == null) {
                    return RuleResult.notRun(rule, "the load did not announce its rows");
                }
                long a = ctx.announcedRows();
                failing = Math.abs(rows - a);
                limit = "= " + n(a) + " announced";
                failed = failing > Math.floor(rule.tolerance() * a);
            } else if ("previous".equals(against)) {
                int dates = Math.max(1, s.path("dates").asInt(5));
                List<Double> prev = ctx.previous(rule.name(), dates);
                if (prev.isEmpty()) {
                    return RuleResult.notRun(rule, "no earlier date is checked yet");
                }
                double mean = prev.stream().mapToDouble(Double::doubleValue).average().orElse(0);
                double band = band(s.path("band").asText("10%"));
                double lo = mean * (1 - band);
                double hi = mean * (1 + band);
                failed = rows < lo || rows > hi;
                failing = failed ? Math.round(rows < lo ? lo - rows : rows - hi) : 0;
                limit = n(Math.round(lo)) + " to " + n(Math.round(hi)) + " (the mean of " + prev.size() + " earlier dates ± " + pct(band) + ")";
            } else {
                Long min = s.has("min") ? s.get("min").asLong() : null;
                Long max = s.has("max") ? s.get("max").asLong() : null;
                if (min == null && max == null) {
                    return RuleResult.notRun(rule, "a row count names against: announced or previous, or a min or max");
                }
                failed = min != null && rows < min || max != null && rows > max;
                failing = !failed ? 0 : min != null && rows < min ? min - rows : rows - max;
                limit = (min != null ? "at least " + n(min) : "") + (min != null && max != null ? " and " : "") + (max != null ? "at most " + n(max) : "");
            }
            String words = n(rows) + " rows; held against " + limit + (failed ? ": off by " + n(failing) : "");
            return new RuleResult(rule.name(), rule.word(), rule.onFail(), RuleResult.stateOf(rule, failed), rows, failing, (double) rows, limit,
                    List.of(), words, rule.fields(), "contract");
        }
    }

    /** Reconciliation: the sum of a field (optionally by one field) against another kind's on the same date, or the previous date's. */
    private Check total(LocalDate date, Rule r, Context ctx) throws IOException {
        JsonNode s = r.spec();
        String f = r.fields().get(0);
        String by = s.hasNonNull("by") ? s.get("by").asText() : null;
        Map<String, BigDecimal> other = null;
        String otherName;
        if (s.hasNonNull("kind")) {
            String ok = s.get("kind").asText();
            String of = s.path("other-field").asText(f);
            String ob = by == null ? null : s.path("other-by").asText(by);
            otherName = ok + "." + of;
            Map<String, BigDecimal> sums = new HashMap<>();
            List<String> cols = ob == null ? List.of(of) : List.of(of, ob);
            RowReader.Read read = reader.read(ok, date, cols, ctx.deadline(), row -> {
                Double d = number(row.get(of));
                if (d != null) {
                    sums.merge(ob == null ? "" : String.valueOf(row.get(ob)), BigDecimal.valueOf(d), BigDecimal::add);
                }
                return true;
            });
            if (!read.present() || read.rows() == 0) {
                return new Done(RuleResult.notRun(r, ok + " is not loaded on " + date));
            }
            other = sums;
        } else if ("previous".equals(s.path("against").asText(""))) {
            if (by != null) {
                return new Done(RuleResult.notRun(r, "a total against the previous date has no by:"));
            }
            List<Double> prev = ctx.previous(r.name(), 1);
            if (prev.isEmpty()) {
                return new Done(RuleResult.notRun(r, "no earlier date is checked yet"));
            }
            other = Map.of("", BigDecimal.valueOf(prev.get(0)));
            otherName = "the previous date";
        } else {
            return new Done(RuleResult.notRun(r, "a total names the other kind (kind:, field:) or against: previous"));
        }
        Map<String, BigDecimal> theirs = other;
        String against = otherName;
        return new Check() {
            private final Map<String, BigDecimal> mine = new HashMap<>();

            public void row(Map<String, Object> row, String key) {
                Double d = number(row.get(f));
                if (d != null) {
                    mine.merge(by == null ? "" : String.valueOf(row.get(by)), BigDecimal.valueOf(d), BigDecimal::add);
                }
            }

            public RuleResult finish(long rows) {
                Set<String> groups = new LinkedHashSet<>(mine.keySet());
                groups.addAll(theirs.keySet());
                long off = 0;
                List<String> sample = new ArrayList<>();
                for (String g : groups) {
                    BigDecimal a = mine.getOrDefault(g, BigDecimal.ZERO);
                    BigDecimal b = theirs.getOrDefault(g, BigDecimal.ZERO);
                    double tol = r.percent() ? Math.abs(b.doubleValue()) * r.tolerance() : r.tolerance();
                    if (a.subtract(b).abs().doubleValue() > tol + 1e-9) {
                        off++;
                        if (by != null && sample.size() < RuleResult.SAMPLE) {
                            sample.add(g);
                        }
                    }
                }
                double total = mine.values().stream().map(BigDecimal::doubleValue).reduce(0d, Double::sum);
                String limit = against + (r.tolerance() == 0 ? "" : " ± " + (r.percent() ? pct(r.tolerance()) : String.valueOf(r.tolerance())));
                String words = off == 0 ? "the total of " + f + " matches " + limit
                        : by == null ? "the total of " + f + " differs from " + limit : off + " of " + groups.size() + " groups by " + by + " differ from " + limit;
                return new RuleResult(r.name(), r.word(), r.onFail(), RuleResult.stateOf(r, off > 0), rows, off, total, limit, sample, words, r.fields(), "contract");
            }
        };
    }

    /** The columns the contract requires are present (and, for {@code schema:extra}, the source keeps no column the contract does not name: a warn). */
    private static RuleResult schema(Rule r, Set<String> cols) {
        if (cols == null || cols.isEmpty()) {
            return RuleResult.notRun(r, "the source does not list its columns");
        }
        List<String> names = r.spec().path("extra").asBoolean(false) ? cols.stream().filter(c -> !r.fields().contains(c)).sorted().toList()
                : r.fields().stream().filter(c -> !cols.contains(c)).toList();
        boolean extra = r.spec().path("extra").asBoolean(false);
        boolean failed = !names.isEmpty();
        String words = !failed ? (extra ? "the source keeps no column the contract does not name" : "every required column is present")
                : (extra ? names.size() + " column(s) the contract does not name: " : names.size() + " required column(s) missing: ")
                        + String.join(", ", names.subList(0, Math.min(10, names.size()))) + (names.size() > 10 ? ", ..." : "");
        return new RuleResult(r.name(), r.word(), extra ? Rule.WARN : r.onFail(), !failed ? RuleResult.PASS : extra ? RuleResult.WARN : RuleResult.stateOf(r, true),
                cols.size(), names.size(), null, null, List.of(), words, names, "contract");
    }

    // ---- helpers -------------------------------------------------------------------------------------------------------------------

    static Double number(Object v) {
        if (v instanceof Number x) {
            return x.doubleValue();
        }
        if (v instanceof String s && !s.isBlank()) {
            try {
                return Double.parseDouble(s.strip());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    static boolean ofType(Object v, String t) {
        return switch (t) {
            case "integer" -> v instanceof Integer || v instanceof Long || v instanceof Short || number(v) != null && number(v) % 1 == 0;
            case "amount", "number", "rate", "decimal" -> number(v) != null;
            case "date" -> {
                try {
                    LocalDate.parse(String.valueOf(v).substring(0, Math.min(10, String.valueOf(v).length())));
                    yield true;
                } catch (RuntimeException e) {
                    yield false;
                }
            }
            case "boolean" -> v instanceof Boolean || "true".equalsIgnoreCase(String.valueOf(v)) || "false".equalsIgnoreCase(String.valueOf(v));
            default -> true;
        };
    }

    private static double band(String s) {
        String t = s.strip();
        try {
            double v = Double.parseDouble(t.endsWith("%") ? t.substring(0, t.length() - 1) : t);
            return t.endsWith("%") || v > 1 ? v / 100 : v;
        } catch (NumberFormatException e) {
            return 0.10;
        }
    }

    static String n(long v) {
        return String.format(Locale.ROOT, "%,d", v);
    }

    static String pct(double share) {
        return BigDecimal.valueOf(share * 100).stripTrailingZeros().toPlainString() + "%";
    }
}
