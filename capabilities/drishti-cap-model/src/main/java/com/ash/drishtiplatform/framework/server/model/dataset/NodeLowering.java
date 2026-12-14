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
package com.ash.drishtiplatform.framework.server.model.dataset;

import com.ash.drishtiplatform.framework.server.model.expr.ExpressionException;
import com.ash.drishtiplatform.rachana.el.CheckedMode;
import com.ash.drishtiplatform.rachana.el.ElException;
import com.ash.drishtiplatform.rachana.el.Expr;
import com.ash.drishtiplatform.rachana.el.Functions;
import com.ash.drishtiplatform.rachana.el.check.Signatures;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rachana's tree as BI's compiler tree ({@link Node}), the one the SQL emitter writes with bound parameters and the live tables evaluate
 * (docs/architecture/ARCHITECTURE.md §28 section 2.6: one parser, Rachana's; BI's compiler keeps its plan). Named arguments become the compiler's
 * arguments ({@code rank(agg, desc = false, by = [f])} is {@code rank(agg, 'asc', f)}); an aggregate restricted by a condition and nothing else
 * ({@code calc(sum(x), where = c)}) is the aggregate with its condition ({@code sum(x, c)}, the SQL emitter's {@code FILTER (WHERE c)}); the
 * filter-context, balance and time-travel functions keep theirs as pseudo-calls ({@link Node#keyword}); Rachana's names take the
 * compiler's ({@code len} is {@code length}, {@code starts_with} {@code startsWith}, {@code latest} {@code last}, {@code earliest}
 * {@code first}); {@code c ? a : b} is a conditional, {@code x == null} an {@code IS NULL} test, {@code measure('name')} a measure reference.
 * A number written with a point or an exponent stays a decimal ({@code 1.0}), as the compiler binds it. Pure.
 */
public final class NodeLowering {

    /** The code of an expression the compiler refuses (as checked mode's language problems). */
    public static final String CODE = "DRS-9127";

    /** Rachana's names the compiler spells otherwise. */
    static final Map<String, String> COMPILER = Map.of("len", "length", "starts_with", "startsWith", "ends_with", "endswith", "latest", "last",
            "earliest", "first");
    private static final Set<String> RANKS = Set.of("rank", "dense_rank", "percent_rank");
    /** The aggregates that take a row condition as their last argument ({@code sum(x, c)}, {@code percentile(x, p, c)}), with their arguments before it. */
    static final Map<String, Integer> CONDITIONAL = Map.of("sum", 1, "avg", 1, "min", 1, "max", 1, "count", 1, "distinct", 1, "percentile", 2);

    private final CheckedMode.Parsed parsed;

    private NodeLowering(CheckedMode.Parsed parsed) {
        this.parsed = parsed;
    }

    /** The compiler's tree of a Rachana expression; a text that does not parse, or that the compiler cannot run, is a {@link ExpressionException}. */
    public static Node lower(String text) {
        CheckedMode.Parsed p;
        try {
            p = CheckedMode.parse(text, com.ash.drishtiplatform.rachana.profile.Grammar.LEVEL);
        } catch (ElException e) {
            int at = Math.max(0, e.position());
            throw new ExpressionException(CODE, e.getMessage(), null, at, Math.min(text.length(), at + 1));
        }
        return new NodeLowering(p).node(p.expr());
    }

    /** The compiler's tree of a parsed Rachana tree (written {@code text}). */
    public static Node lower(CheckedMode.Parsed parsed) {
        return new NodeLowering(parsed).node(parsed.expr());
    }

    private ExpressionException refused(Expr e, String why) {
        int[] s = parsed.span(e);
        return new ExpressionException(CODE, why, null, s[0], s[1]);
    }

    Node node(Expr e) {
        return switch (e) {
            case Expr.Lit l -> literal(l);
            case Expr.Field f -> field(f);
            case Expr.Not n -> new Node.Un("!", node(n.e()));
            case Expr.Minus n -> new Node.Un("-", node(n.e()));
            case Expr.And a -> new Node.Bin("&&", node(a.l()), node(a.r()));
            case Expr.Or o -> new Node.Bin("||", node(o.l()), node(o.r()));
            case Expr.Ternary t -> new Node.Cond(node(t.cond()), node(t.then()), node(t.otherwise()));
            case Expr.Op b -> new Node.Bin(b.op(), node(b.l()), node(b.r()));
            case Expr.In i -> new Node.In(node(i.value()), items(i.list()), i.negated());
            case Expr.Call c -> call(c);
            case Expr.Absent a -> new Node.Null();
            case Expr.ListLit l -> throw refused(e, "a list is only the right side of in, or a named argument's value (by = [...])");
            default -> throw refused(e, "'" + com.ash.drishtiplatform.rachana.el.Printer.print(e) + "' is not an expression BI runs: a table's column reads a path; a measure "
                    + "names alias.COLUMN inside an aggregate");
        };
    }

    private Node literal(Expr.Lit l) {
        Object v = l.value();
        if (v == null) {
            return new Node.Null();
        }
        if (v instanceof Boolean b) {
            return new Node.Bool(b);
        }
        if (v instanceof String s) {
            return new Node.Str(s);
        }
        if (v instanceof Number n) {
            int[] s = parsed.span(l);
            String written = s[1] <= parsed.text().length() && s[0] < s[1] ? parsed.text().substring(s[0], s[1]) : "";
            boolean decimal = written.contains(".") || written.contains("e") || written.contains("E");
            boolean integral = !decimal && (v instanceof Long || v instanceof Integer || n.doubleValue() == Math.rint(n.doubleValue()));
            return new Node.Num(n.doubleValue(), integral);
        }
        return new Node.Str(String.valueOf(v));
    }

    /** {@code trades.MTM}, {@code MTM} (a column of the table in context), {@code user.desks}, {@code param.x}, {@code ALL}. */
    private Node field(Expr.Field f) {
        List<String> parts = new ArrayList<>();
        Expr t = f;
        while (t instanceof Expr.Field x) {
            parts.add(0, x.name());
            t = x.target();
        }
        if (!(t instanceof Expr.RowOrRoot)) {
            throw refused(f, "'" + com.ash.drishtiplatform.rachana.el.Printer.print(f) + "' reads a path of the source: a path belongs in a table's column (path:), and an "
                    + "expression names that column");
        }
        return parts.size() == 2 && "user".equals(parts.get(0)) ? new Node.UserRef(parts.get(1)) : new Node.Ref(List.copyOf(parts));
    }

    private List<Node> items(Expr list) {
        if (list instanceof Expr.ListLit l) {
            return l.items().stream().map(this::node).toList();
        }
        return List.of(node(list));                                            // user.desks
    }

    private Node call(Expr.Call c) {
        String name = Functions.oneName(c.name());
        if ("measure".equals(name)) {
            if (c.args().size() != 1 || !(c.args().get(0) instanceof Expr.Lit l) || !(l.value() instanceof String s)) {
                throw refused(c, "measure('name') names one measure of the model");
            }
            return new Node.MeasureRef(s);
        }
        if ("asof".equals(name) || "today".equals(c.name())) {
            return new Node.Call("asof", List.of());
        }
        Signatures.Signature f = Signatures.get().function(name).orElseThrow(() -> refused(c, "unknown function '" + c.name() + "'"));
        String compiled = COMPILER.getOrDefault(name, name);
        List<Signatures.Param> params = f.params();
        if (Node.CONTEXT.contains(compiled) || Node.SCALARS_B.contains(compiled)) {
            Node n = keywords(c, compiled, params);
            return "calc".equals(compiled) ? restricted((Node.Call) n) : n;
        }
        List<Node> args = new ArrayList<>();
        if ("windows".equals(f.family())) {
            if (RANKS.contains(name)) {
                Expr ranked = value(c, params, 0);
                if (ranked == null) {
                    throw refused(c, name + " ranks a measure: name it as the first argument");
                }
                args.add(node(ranked));
                Expr desc = value(c, params, 1);
                List<Node> partition = fields(value(c, params, 2));
                if (desc != null && !(desc instanceof Expr.Lit dl && dl.value() instanceof Boolean)) {
                    throw refused(c, name + "'s direction is desc = true or desc = false, by name (" + name + "(sum(t.x), desc = false)), not "
                            + com.ash.drishtiplatform.rachana.el.Printer.print(desc));   // a word by place was read as desc and its meaning lost
                }
                if (desc != null || !partition.isEmpty()) {
                    boolean d = !(desc instanceof Expr.Lit l && l.value() instanceof Boolean b) || b;
                    args.add(new Node.Str(d ? "desc" : "asc"));
                }
                args.addAll(partition);
                return new Node.Call(compiled, args);
            }
            for (int i = 0; i < params.size(); i++) {                         // lag, lead, moving_*: agg, n, order, then by=
                Signatures.Param p = params.get(i);
                Expr v = value(c, params, i);
                if (p.keywordOnly()) {
                    args.addAll(fields(v));
                } else if (v != null) {
                    args.add(node(v));
                }
            }
            return new Node.Call(compiled, args);
        }
        for (int i = 0; i < params.size(); i++) {                              // positional and named arguments in parameter order
            Signatures.Param p = params.get(i);
            if (p.variadic()) {
                c.args().subList(Math.min(i, c.args().size()), c.args().size()).forEach(a -> args.add(node(a)));
                break;
            }
            Expr v = value(c, params, i);
            if (v == null) {
                if ("round".equals(name)) {
                    continue;                                                  // round(x): the compiler's one-argument round
                }
                break;                                                         // a trailing default: the compiler's shorter call
            }
            args.add(node(v));
        }
        return new Node.Call(compiled, args);
    }

    /**
     * {@code calc(agg, where = c)} with nothing else edited, over one aggregate that has no condition yet: the aggregate with the condition
     * ({@code sum(x, c)}), which the SQL emitter writes as the restricted aggregate either way; any other {@code calc} as it is.
     */
    private static Node restricted(Node.Call calc) {
        List<Node> pos = Node.positional(calc);
        Node.Call where = Node.keyword(calc, "where");
        if (pos.size() != 1 || where == null || where.args().size() != 1 || calc.args().size() != 2
                || !(pos.get(0) instanceof Node.Call agg) || !CONDITIONAL.containsKey(agg.function())
                || agg.args().size() != CONDITIONAL.get(agg.function())) {
            return calc;
        }
        List<Node> args = new ArrayList<>(agg.args());
        args.add(where.args().get(0));
        return new Node.Call(agg.function(), List.copyOf(args));
    }

    /** The argument given for parameter {@code i}: by place (Rachana binds its own functions' names to places), else by name; null when absent. */
    private static Expr value(Expr.Call c, List<Signatures.Param> params, int i) {
        if (i >= params.size()) {
            return null;
        }
        Expr v = i < c.args().size() ? c.args().get(i) : null;
        if (v == null || v instanceof Expr.Absent) {
            v = c.named().get(params.get(i).name());
        }
        return v instanceof Expr.Absent ? null : v;
    }

    /**
     * A filter-context, balance or time-travel function keeps its named arguments in the tree (docs/architecture/ARCHITECTURE.md §28 section 3.3.5): the
     * required ones in order, then one pseudo-call {@code =name} per named one, whose arguments are the value (a list's items; {@code ALL} the
     * reference {@code ALL}).
     */
    private Node keywords(Expr.Call c, String compiled, List<Signatures.Param> params) {
        List<Node> args = new ArrayList<>();
        List<Node> named = new ArrayList<>();
        for (int i = 0; i < params.size(); i++) {
            Signatures.Param p = params.get(i);
            Expr v = value(c, params, i);
            if (v == null) {
                continue;
            }
            if (p.keywordOnly()) {
                List<Node> items = v instanceof Expr.ListLit l ? l.items().stream().map(this::node).toList() : List.of(node(v));
                named.add(new Node.Call(Node.KEYWORD + p.name(), items));
            } else {
                args.add(node(v));
            }
        }
        args.addAll(named);
        return new Node.Call(compiled, args);
    }

    private List<Node> fields(Expr list) {
        if (list instanceof Expr.ListLit l) {
            return l.items().stream().map(this::node).toList();
        }
        return list == null ? List.of() : List.of(node(list));
    }
}
