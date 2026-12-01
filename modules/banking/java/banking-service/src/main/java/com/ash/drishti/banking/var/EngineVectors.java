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
package com.ash.drishti.banking.var;

import com.ash.drishti.api.error.DrishtiException;
import com.ash.drishti.api.error.ErrorCode;
import com.ash.drishti.banking.compute.var.VarBook;
import com.ash.drishti.compute.vector.OrdinalSet;
import com.ash.drishti.kernel.api.security.Principal;
import com.ash.drishti.kernel.api.services.EngineAnswer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * i9a step 10 (F2 readers, docs/plans I9A_STEP10_MAP.md): the vectors and figures the readers that once summed the in-tree book
 * (the BI pivot and the MR cube, Why VaR moved, Arrow Flight, the official capture) ask the market-risk engine for when
 * {@code drishti.module.banking.var.route} is {@code engine}. A reader keeps its own arithmetic (the lens, the Euler parts, the explain
 * steps) and only its vectors come from the engine, so its figures are the in-tree ones as long as the engine's vectors are: the
 * engine's {@code scope-var} over the reader's rows, a whole node its stored aggregate (as {@code VarService.vector} takes it in-tree),
 * anything else the engine's sum in its fixed order.
 *
 * <p>The rows are the reader's host ordinals mapped by trade id to the engine's (its {@code scope-index} of the date, read as the caller),
 * ascending, so the engine sums them in the order the host sums its own. Anything the engine cannot give the same answer for is refused
 * in words with {@code path=in-tree}, never answered half from each: a trade the engine does not have, a row the caller may not see on
 * the engine, a vector of another length than the host's window.
 *
 * <p>This class names {@link VarBook} for one thing only, the host's trade ids; it leaves the step-10 list with the in-tree engine.
 */
final class EngineVectors {

    /** The official capture's caller on the engine path: the server itself, every row (the in-tree capture reads as no one, unfiltered). */
    static final Principal SYSTEM = new Principal("system:var-official", List.of("admin"));

    private final VarEnginePath engine;

    EngineVectors(VarEnginePath engine) {
        this.engine = engine;
    }

    /** True when the readers ask the engine: the VaR routes' switch, {@code drishti.module.banking.var.route} ({@code engine}). */
    boolean on() {
        return engine != null && engine.engine(null);
    }

    /** One row set's figures as the engine answered them: VaR, ES (unrounded) and the summed 1-day scenario P&amp;L. */
    record Figures(double var, double es, double[] pnl) {}

    /**
     * The 1-day vector of a scope as the in-tree {@code VarService.Scoped} holds it ({@code oneDay}), from the engine: the scope's node
     * whole when the in-tree takes its aggregate, else its rows.
     */
    double[] oneDay(Principal p, VarService.Scoped s) {
        return figures(p, s).pnl();
    }

    /**
     * True when the lens reads the stress set: the engine's {@code scope-*} outputs take {@code stressed} (the date's stress scenario set,
     * in USD). Horizon, method and confidences are the reader's arithmetic on the 1-day vector.
     */
    static boolean stressed(com.ash.drishti.banking.compute.var.VarLens lens) {
        return lens != null && lens.stressed();
    }

    /** As {@link #oneDay(Principal, VarService.Scoped)}, with the engine's VaR and ES. */
    Figures figures(Principal p, VarService.Scoped s) {
        return figures(p, s.date().date(), s.date().currency(), s.date().book(), s.set(), wholeNode(s), stressed(s.lens()));
    }

    /** The node a scope is whole (its set its node's members, as the person sees all of it), or null: the in-tree takes its aggregate then. */
    static String wholeNode(VarService.Scoped s) {
        String n = s.res().node();
        VarBook.Node node = n == null ? null : s.date().book().node(n);
        return node != null && s.set().equals(node.members()) ? n : null;
    }

    /** The summed 1-day vector of each set (each an ad-hoc set of the book's rows), one engine ask each, in order. */
    List<double[]> vectors(Principal p, LocalDate date, String currency, VarBook book, List<OrdinalSet> sets) {
        return vectors(p, date, currency, book, sets, false);
    }

    /** The same through the stress set when {@code stressed}. */
    List<double[]> vectors(Principal p, LocalDate date, String currency, VarBook book, List<OrdinalSet> sets, boolean stressed) {
        List<double[]> out = new ArrayList<>(sets.size());
        for (OrdinalSet s : sets) {
            out.add(figures(p, date, currency, book, s, null, stressed).pnl());
        }
        return out;
    }

    /** One set's summed 1-day vector (null node: the engine's sum of the rows). */
    double[] vector(Principal p, LocalDate date, String currency, VarBook book, OrdinalSet set, String node) {
        return vector(p, date, currency, book, set, node, false);
    }

    /** The same through the stress set when {@code stressed}. */
    double[] vector(Principal p, LocalDate date, String currency, VarBook book, OrdinalSet set, String node, boolean stressed) {
        return figures(p, date, currency, book, set, node, stressed).pnl();
    }

    /**
     * The engine's figures of one set of the book's rows on the date, in the currency: {@code scope-var} over the rows mapped to the
     * engine's ordinals; {@code node} names the node when the set is that node whole (the engine then takes its stored aggregate).
     */
    Figures figures(Principal p, LocalDate date, String currency, VarBook book, OrdinalSet set, String node) {
        return figures(p, date, currency, book, set, node, false);
    }

    /** The same through the stress set when {@code stressed} ({@code scope-var}'s {@code stressed}; the stress set is in USD). */
    Figures figures(Principal p, LocalDate date, String currency, VarBook book, OrdinalSet set, String node, boolean stressed) {
        int width = book.width();
        if (set.isEmpty()) {
            return new Figures(0, 0, new double[width]);               // nothing summed: the in-tree's empty vector
        }
        String ccy = stressed ? VarDate.USD : VarCurrencies.normalise(currency);
        EngineScopeBook index = engine.index(p, date, ccy);
        List<Integer> rows = new ArrayList<>(set.size());
        String[] missing = {null};
        set.forEach(o -> {
            String id = book.tradeId(o);
            int e = id == null ? -1 : index.tradeOrdinalAnyCase(id);
            if (e < 0) {
                if (missing[0] == null) {
                    missing[0] = String.valueOf(id);
                }
                return;
            }
            rows.add(e);
        });
        if (missing[0] != null) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + VarEnginePath.ENGINE + " has no trade " + missing[0] + " on "
                    + date + " that the host's book holds");
        }
        rows.sort(null);                                                // ascending: the engine sums in the order the host sums
        Map<String, Object> params = VarEnginePath.params(engine.dateWindow(), ccy);
        params.put("rows", rows);
        params.put("node", node == null ? "" : node);
        if (stressed) {
            params.put("stressed", true);
        }
        EngineAnswer a = engine.ask(p, List.of("scope-var"), params, Map.of("date", date.toString()));
        List<Map<String, Object>> r = VarEnginePath.rows(a, "scope-var");
        if (r.isEmpty()) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the engine " + VarEnginePath.ENGINE + " answered no VaR for " + set.size()
                    + " rows on " + date + VarEnginePath.missing(a));
        }
        Map<String, Object> x = r.get(0);
        if (x.get("HIDDEN") instanceof Number h && h.longValue() > 0) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + VarEnginePath.ENGINE + " hides " + h.longValue() + " of the "
                    + rows.size() + " rows the host shows you on " + date + ": the two disagree on what you may see");
        }
        double[] pnl = VarEnginePath.doubles(x.get("PNL"));
        if (!stressed && pnl.length != width) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + VarEnginePath.ENGINE + " answered " + pnl.length + " scenario P&Ls, "
                    + "the host's book of " + date + " holds " + width + " (drishti.module.banking.var.window)");
        }
        return new Figures(((Number) x.get("VAR")).doubleValue(), ((Number) x.get("ES")).doubleValue(), pnl);
    }
}
