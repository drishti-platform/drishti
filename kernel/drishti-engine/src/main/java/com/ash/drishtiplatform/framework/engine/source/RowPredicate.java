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
package com.ash.drishtiplatform.framework.engine.source;

import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.ScanRequest;
import com.ash.drishtiplatform.framework.rachana.LiveCompiler;
import com.ash.drishtiplatform.rachana.el.EvalContext;
import com.ash.drishtiplatform.rachana.el.Expr;
import com.ash.drishtiplatform.rachana.el.Values;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * A row predicate as a site writes it (docs/guides/DATA_LAKE_GUIDE.md, "Several source systems: shared or separate tables"; docs/architecture/
 * KERNEL_AND_MODULES.md section 19.10, row rules): a connector's {@code where:} and a role's row rule. It is Rachana's expression language written the
 * way a filter reads: {@code SOURCE_SYSTEM = 'ENDUR'}, {@code ASSET_CLASS = 'RATES' and DESK in $user.desks}, {@code NOTIONAL >= 1000000},
 * {@code BOOK in ('B1', 'B2')}, {@code MATURITY is not null}. {@code =} and {@code <>} are Rachana's {@code ==} and {@code !=}; {@code and},
 * {@code or}, {@code not} its {@code &&}, {@code ||}, {@code !}; {@code in (a, b)} its {@code in [a, b]}; {@code $user.<attribute>} the
 * person's attribute (a list for {@code in}, its one value otherwise; an attribute the person lacks matches nothing). Text is quoted.
 *
 * <p>The top-level conjuncts that compare a field with a constant ({@code =}, {@code <>}, {@code <}, {@code <=}, {@code >}, {@code >=},
 * {@code in}) are also given as {@link ScanRequest.Filter}s, handed to the store with every bulk read of a shaped connector (the ones with text,
 * {@code =} and {@code in}, prune a lake's partitions and files and go into a database's {@code WHERE}: {@code TextEqualities}); the whole
 * predicate is still tested on every row the store returns. Immutable and thread-safe.
 */
public final class RowPredicate {

    /** Every row. */
    public static final RowPredicate ALL = new RowPredicate("", "", null, Set.of(), List.of(), Map.of(), false);

    /** How many distinct tuples of a rule's field values {@link #visible} keeps a verdict for (more are evaluated directly). */
    static final int MEMO_CAP = 4_096;

    /** The server's one compiler holder: the instance now (Core's functions, the engine's and a running module's), as every reader. */
    private static final LiveCompiler EL = LiveCompiler.current();

    private final String text;
    private final String el;
    private final Expr expr;
    private final Set<String> fields;
    private final List<ScanRequest.Filter> pushdown;
    private final Map<String, Object> equalities;

    /** True when the verdict depends only on the values of {@link #fields()}: a tree of comparisons, tests of null, lists, and, or, not (no function call). */
    private final boolean memoable;

    private RowPredicate(String text, String el, Expr expr, Set<String> fields, List<ScanRequest.Filter> pushdown, Map<String, Object> equalities,
            boolean memoable) {
        this.memoable = memoable;
        this.text = text;
        this.el = el;
        this.expr = expr;
        this.fields = fields;
        this.pushdown = pushdown;
        this.equalities = equalities;
    }

    /** A predicate without person attributes (a connector's {@code where}). */
    public static RowPredicate parse(String text) {
        return parse(text, null);
    }

    /**
     * Parses {@code text}; {@code user} the person's attributes ({@code $user.desks}), or null where none may be named.
     *
     * @throws IllegalArgumentException with words, when the text is not a predicate
     */
    public static RowPredicate parse(String text, Map<String, List<Object>> user) {
        if (text == null || text.isBlank()) {
            return ALL;
        }
        String el = toEl(text.strip(), user);
        Expr e;
        try {
            e = EL.compile(el);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("'" + text.strip() + "' is not a row predicate: " + ex.getMessage()
                    + " (write it as SOURCE_SYSTEM = 'ENDUR' and DESK in $user.desks; quote text)", ex);
        }
        Set<String> fields = new LinkedHashSet<>();
        fieldsOf(e, fields);
        List<ScanRequest.Filter> push = new ArrayList<>();
        Map<String, Object> eq = new java.util.LinkedHashMap<>();
        conjuncts(e, push, eq);
        return new RowPredicate(text.strip(), el, e, Set.copyOf(fields), List.copyOf(push), java.util.Collections.unmodifiableMap(eq), pure(e));
    }

    /** Whether {@link #visible} may keep a verdict per distinct tuple of the field values: the rule reads fields only, through comparisons and logic. */
    boolean memoable() {
        return memoable;
    }

    /** True when every row passes. */
    public boolean all() {
        return expr == null;
    }

    /** The text as written. */
    public String text() {
        return text;
    }

    /** The same predicate in Rachana's expression form ({@code SOURCE_SYSTEM == 'ENDUR'}), person attributes resolved: a search's condition. */
    public String el() {
        return el;
    }

    /** The fields it reads (top-level names and dotted paths). */
    public Set<String> fields() {
        return fields;
    }

    /** Its top-level comparisons of a field with constants, for a lake to prune by. */
    public List<ScanRequest.Filter> pushdown() {
        return pushdown;
    }

    /** The constant a top-level conjunct {@code field = constant} fixes, if any ({@code SOURCE_SYSTEM = 'ENDUR'}: ENDUR). */
    public Optional<Object> fixes(String field) {
        return Optional.ofNullable(equalities.get(field));
    }

    /** Whether the row passes (a row the predicate cannot be worked out on does not). */
    public boolean test(DataNode row) {
        if (expr == null) {
            return true;
        }
        if (row == null) {
            return false;
        }
        try {
            return Values.truthy(expr.eval(EvalContext.of(row, null)));
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * The rows of a column set that pass, in one columnar pass: for each row the values of {@link #fields()} fill ONE reused row (a dotted path
     * as nested maps) and the verdict is {@link #test}, the same rule engine as any other read. A field the set does not hold reads null. When the
     * tree is a pure function of those values (see {@link #memoable}) the verdict is kept per distinct tuple of values (up to {@link #MEMO_CAP}
     * tuples, then evaluated directly): a rule on desk or region costs one evaluation per desk.
     */
    public BitSet visible(ColumnSet cs) {
        return visible(cs, true);
    }

    /** As {@link #visible(ColumnSet)}; {@code memo} false evaluates every row (the reference the tests compare the memo to). */
    public BitSet visible(ColumnSet cs, boolean memo) {
        int n = cs.size();
        BitSet out = new BitSet(n);
        if (expr == null) {
            out.set(0, n);
            return out;
        }
        String[] names = fields.toArray(new String[0]);
        Map<Object, Boolean> seen = memo && memoable ? new HashMap<>() : null;
        Map<String, Object> row = new LinkedHashMap<>();
        Object[] vals = new Object[names.length];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < names.length; j++) {
                vals[j] = cs.value(names[j], i);
            }
            Object key = null;
            if (seen != null) {
                key = names.length == 1 ? vals[0] : Arrays.asList(vals.clone());
                Boolean known = seen.get(key);
                if (known != null) {
                    if (known) {
                        out.set(i);
                    }
                    continue;
                }
            }
            for (int j = 0; j < names.length; j++) {
                put(row, names[j], vals[j]);
            }
            boolean ok = test(DataNode.of(row));
            if (ok) {
                out.set(i);
            }
            if (seen != null && seen.size() < MEMO_CAP) {
                seen.put(key, ok);
            }
        }
        return out;
    }

    /** {@code A.B} as {@code {A: {B: v}}}, so the predicate reads the path. */
    @SuppressWarnings("unchecked")
    static void put(Map<String, Object> row, String path, Object v) {
        String[] parts = path.split("\\.");
        Map<String, Object> at = row;
        for (int i = 0; i < parts.length - 1; i++) {
            Object next = at.computeIfAbsent(parts[i], k -> new LinkedHashMap<String, Object>());
            if (!(next instanceof Map<?, ?>)) {
                return;
            }
            at = (Map<String, Object>) next;
        }
        at.put(parts[parts.length - 1], v);
    }

    /** The parts of an expression a verdict may be remembered for: they read the row's fields and nothing else (no call, no clock, no state). */
    private static final Set<String> PURE = Set.of("And", "Or", "Not", "Op", "In", "ListLit", "Lit", "Field", "Minus", "Neg", "RowOrRoot", "Root");

    private static boolean pure(Object e) {
        if (e == null || e instanceof String || e instanceof Number || e instanceof Boolean) {
            return true;                                          // an attribute of a node: an operator, a name, a number
        }
        if (e instanceof List<?> l) {
            return l.stream().allMatch(RowPredicate::pure);
        }
        if (!(e instanceof Expr) || !PURE.contains(e.getClass().getSimpleName()) || e instanceof Expr.Field f && field(f) == null) {
            return false;
        }
        if (e instanceof Expr.Lit) {
            return true;
        }
        if (e instanceof Record r) {
            for (java.lang.reflect.RecordComponent c : r.getClass().getRecordComponents()) {
                if (Expr.class.isAssignableFrom(c.getType()) || List.class.isAssignableFrom(c.getType())) {
                    try {
                        if (!pure(c.getAccessor().invoke(r))) {
                            return false;
                        }
                    } catch (ReflectiveOperationException ex) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    @Override
    public String toString() {
        return text;
    }

    // -- the filter form to Rachana's expression -------------------------------------------------------------------------------

    private static final Set<String> WORDS = Set.of("and", "or", "not", "in", "is", "null", "true", "false");

    /** Rewrites the filter form ({@code =}, {@code and}, {@code in (..)}, {@code is null}, {@code $user.x}) into Rachana's expression. */
    static String toEl(String s, Map<String, List<Object>> user) {
        List<String> out = new ArrayList<>();
        java.util.ArrayDeque<Boolean> parens = new java.util.ArrayDeque<>();
        int i = 0;
        int n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
            } else if (c == '\'' || c == '"') {
                int j = i + 1;
                StringBuilder lit = new StringBuilder();
                while (j < n && s.charAt(j) != c) {
                    if (s.charAt(j) == '\\' && j + 1 < n) {
                        j++;
                    }
                    lit.append(s.charAt(j));
                    j++;
                }
                if (j >= n) {
                    throw new IllegalArgumentException("'" + s + "' is not a row predicate: a quote is not closed");
                }
                out.add(quote(lit.toString()));
                i = j + 1;
            } else if (c == '$' && s.startsWith("$user.", i)) {
                int j = i + 6;
                while (j < n && (Character.isLetterOrDigit(s.charAt(j)) || s.charAt(j) == '_' || s.charAt(j) == '-')) {
                    j++;
                }
                String attr = s.substring(i + 6, j);
                if (user == null) {
                    throw new IllegalArgumentException("'" + s + "' names $user." + attr + ": a connector's where reads the rows only; person "
                            + "attributes belong in a role's row rule");
                }
                List<Object> values = user.getOrDefault(attr, List.of());
                boolean afterIn = !out.isEmpty() && (out.get(out.size() - 1).equals("in"));
                out.add(!afterIn && values.size() == 1 ? literal(values.get(0)) : list(values, afterIn));
                i = j;
            } else if (Character.isLetter(c) || c == '_') {
                int j = i;
                while (j < n && (Character.isLetterOrDigit(s.charAt(j)) || s.charAt(j) == '_' || s.charAt(j) == '.')) {
                    j++;
                }
                String w = s.substring(i, j);
                String lw = w.toLowerCase(Locale.ROOT);
                if (WORDS.contains(lw)) {
                    switch (lw) {
                        case "and" -> out.add("&&");
                        case "or" -> out.add("||");
                        case "not" -> out.add(nextWord(s, j).equals("in") ? "not" : "!");
                        case "is" -> {
                            boolean neg = nextWord(s, j).equals("not");
                            out.add(neg ? "!=" : "==");
                            if (neg) {
                                j = s.toLowerCase(Locale.ROOT).indexOf("not", j) + 3;
                            }
                        }
                        default -> out.add(lw);
                    }
                } else {
                    out.add(w);
                }
                i = j;
            } else if (Character.isDigit(c)) {
                int j = i;
                while (j < n && (Character.isDigit(s.charAt(j)) || s.charAt(j) == '.' || s.charAt(j) == '_'
                        || (s.charAt(j) == 'e' || s.charAt(j) == 'E') && j + 1 < n && (Character.isDigit(s.charAt(j + 1)) || s.charAt(j + 1) == '-'))) {
                    j += (s.charAt(j) == 'e' || s.charAt(j) == 'E') && s.charAt(j + 1) == '-' ? 2 : 1;
                }
                out.add(s.substring(i, j).replace("_", ""));
                i = j;
            } else if (c == '(') {
                boolean list = !out.isEmpty() && out.get(out.size() - 1).equals("in");
                parens.push(list);
                out.add(list ? "[" : "(");
                i++;
            } else if (c == ')') {
                if (parens.isEmpty()) {
                    throw new IllegalArgumentException("'" + s + "' is not a row predicate: a ')' closes nothing");
                }
                out.add(parens.pop() ? "]" : ")");
                i++;
            } else if (c == '=' ) {
                out.add("==");
                i += i + 1 < n && s.charAt(i + 1) == '=' ? 2 : 1;
            } else if (c == '<' && i + 1 < n && s.charAt(i + 1) == '>') {
                out.add("!=");
                i += 2;
            } else if ((c == '<' || c == '>' || c == '!') && i + 1 < n && s.charAt(i + 1) == '=') {
                out.add(c + "=");
                i += 2;
            } else if (c == '&' || c == '|') {
                int j = i;
                while (j < n && s.charAt(j) == c) {
                    j++;
                }
                out.add(String.valueOf(c).repeat(2));
                i = j;
            } else {
                out.add(String.valueOf(c));
                i++;
            }
        }
        return String.join(" ", out);
    }

    private static String nextWord(String s, int from) {
        int i = from;
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
            i++;
        }
        int j = i;
        while (j < s.length() && Character.isLetter(s.charAt(j))) {
            j++;
        }
        return s.substring(i, j).toLowerCase(Locale.ROOT);
    }

    private static String quote(String text) {
        return "'" + text.replace("\\", "\\\\").replace("'", "\\'") + "'";
    }

    private static String literal(Object v) {
        if (v instanceof Number || v instanceof Boolean) {
            return String.valueOf(v);
        }
        return v == null ? "null" : quote(String.valueOf(v));
    }

    private static String list(List<Object> values, boolean bare) {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < values.size(); i++) {
            b.append(i == 0 ? "" : ", ").append(literal(values.get(i)));
        }
        return b.append(']').toString();
    }

    // -- what a lake may prune by --------------------------------------------------------------------------------------------

    private static void conjuncts(Expr e, List<ScanRequest.Filter> push, Map<String, Object> eq) {
        if (e instanceof Expr.And and) {
            conjuncts(and.l(), push, eq);
            conjuncts(and.r(), push, eq);
            return;
        }
        if (e instanceof Expr.Op b) {
            ScanRequest.Op op = switch (b.op()) {
                case "==" -> ScanRequest.Op.EQ;
                case "!=" -> ScanRequest.Op.NE;
                case "<" -> ScanRequest.Op.LT;
                case "<=" -> ScanRequest.Op.LE;
                case ">" -> ScanRequest.Op.GT;
                case ">=" -> ScanRequest.Op.GE;
                default -> null;
            };
            String f = field(b.l());
            Object v = constant(b.r());
            if (op != null && f != null && v != NONE && v != null) {
                push.add(new ScanRequest.Filter(f, op, List.of(v)));
                if (op == ScanRequest.Op.EQ) {
                    eq.put(f, v);
                }
            }
            return;
        }
        if (e instanceof Expr.In in && !in.negated() && in.list() instanceof Expr.ListLit l) {
            String f = field(in.value());
            List<Object> vs = new ArrayList<>();
            for (Expr x : l.items()) {
                Object v = constant(x);
                if (v == NONE || v == null) {
                    return;
                }
                vs.add(v);
            }
            if (f != null && !vs.isEmpty()) {
                push.add(new ScanRequest.Filter(f, ScanRequest.Op.IN, vs));
            }
        }
    }

    private static final Object NONE = new Object();

    /** Every field the expression reads: its field nodes, walked through the tree's parts. */
    private static void fieldsOf(Object e, Set<String> out) {
        if (e instanceof Expr.Field f) {
            String name = field(f);
            if (name != null) {
                out.add(name);
                return;
            }
        }
        if (e instanceof List<?> l) {
            l.forEach(x -> fieldsOf(x, out));
            return;
        }
        if (e instanceof Record r) {
            for (java.lang.reflect.RecordComponent c : r.getClass().getRecordComponents()) {
                if (Expr.class.isAssignableFrom(c.getType()) || List.class.isAssignableFrom(c.getType())) {
                    try {
                        fieldsOf(c.getAccessor().invoke(r), out);
                    } catch (ReflectiveOperationException ignored) {
                        // a part that cannot be read names no field
                    }
                }
            }
        }
    }

    private static String field(Expr e) {
        if (e instanceof Expr.Field f) {
            if (f.rootPath() != null) {
                return f.rootPath().startsWith("$.") ? f.rootPath().substring(2) : f.rootPath();
            }
            if (f.target() instanceof Expr.RowOrRoot || f.target() instanceof Expr.Root) {
                return f.name();
            }
        }
        return null;
    }

    private static Object constant(Expr e) {
        if (e instanceof Expr.Lit l) {
            Object v = l.value();
            return v instanceof DataNode n ? n.unwrap() : v instanceof java.math.BigDecimal d ? com.ash.drishtiplatform.rachana.el.Values.normalise(d.doubleValue()) : v;
        }
        if (e instanceof Expr.Minus neg && neg.e() instanceof Expr.Lit l && l.value() instanceof Number num) {
            return com.ash.drishtiplatform.rachana.el.Values.normalise(-num.doubleValue());
        }
        return NONE;
    }
}
