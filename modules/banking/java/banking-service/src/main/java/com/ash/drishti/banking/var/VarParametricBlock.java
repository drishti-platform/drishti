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

import com.ash.drishti.banking.compute.var.VarLens;
import com.ash.drishti.kernel.api.security.Principal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The parametric block of an engine-path headline (VAR_GUIDE.md, parametric VaR; i9a V8): the one place that adds it, for the VaR
 * routes ({@link VarController}) and for Explain ({@link VarNumberExplainer}). A node's figures from the engine's {@code node-pvar},
 * any other scope's from {@code scope-pvar}; the block sits beside the historical VaR and ES of the answer it is told to.
 */
final class VarParametricBlock {

    private final VarService svc;
    private final VarViews views;
    private final VarEnginePath engine;
    private final VarEngineParts parts;

    VarParametricBlock(VarService svc, VarViews views, VarEnginePath engine, VarEngineParts parts) {
        this.svc = svc;
        this.views = views;
        this.engine = engine;
        this.parts = parts;
    }

    /** True when parametric VaR is on here (drishti.var.parametric.enabled). */
    boolean on() {
        return views.parametric() != null && views.parametric().enabled();
    }

    /** A scope's parametric figures through a lens ({@code null}: the offered one): node-pvar for a node whole, scope-pvar otherwise. */
    VarEnginePath.Parametric of(Principal p, String scope, LocalDate date, String currency, VarLens lens, String node) {
        var settings = views.parametric().props().settings();
        if (node == null) {
            return parts.scopeParametric(p, scope, date, currency, lens, settings);
        }
        if (lens == null || lens.equals(svc.props().defaultLens())) {
            return engine.parametric(p, date, currency, engine.window(null), svc.props().defaultLens().confidence(),
                    svc.props().defaultLens().esConfidence(), settings).get(node);
        }
        return engine.parametric(p, date, currency, lens, settings).get(node);
    }

    /** The label the parametric block names its scope by: a node's name, else the scope's canonical form. */
    String labelOf(Principal p, String scope, LocalDate date, String currency, String node) {
        return node != null ? engine.nodeName(p, date, currency, node) : engine.canonical(p, scope, date);
    }

    /**
     * {@code h} with its parametric block through {@code lens} ({@code null}: the offered one), beside the historical VaR and ES of
     * {@code official} (the answer itself, or the date's offered headline when {@code h} recomputes on a window or confidence); {@code h}
     * unchanged when parametric VaR is off here or the engine has no figures for the scope.
     */
    Map<String, Object> headline(Principal p, String scope, LocalDate date, Map<String, Object> h, VarLens lens,
            Supplier<Map<String, Object>> official) {
        if (!on()) {
            return h;
        }
        boolean lensed = lens != null && !lens.equals(svc.props().defaultLens());
        String node = h.get("node") instanceof String n ? n : null;
        String currency = (String) h.get("currency");
        Map<String, Object> beside = official.get();
        VarEnginePath.Parametric x = of(p, scope, date, currency, lensed ? lens : null, node);
        if (x == null) {
            return h;
        }
        Map<String, Object> out = new LinkedHashMap<>(h);
        out.put("parametric", views.parametric().headline(x.figures(), lensed ? lens : svc.props().defaultLens(),
                labelOf(p, scope, date, currency, node), x.set(), x.lastDay(), (Double) beside.get("varExact"), (Double) beside.get("esExact"), x.k()));
        return out;
    }
}
