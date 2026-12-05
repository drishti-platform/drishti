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

import com.ash.drishti.api.AsOf;
import com.ash.drishti.api.error.DrishtiException;
import com.ash.drishti.api.error.ErrorCode;
import com.ash.drishti.server.bi.engine.ArrowAnswers;
import com.ash.drishti.server.security.Entitlements;
import com.ash.drishti.kernel.api.security.Principal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The VaR engine's API (VAR_GUIDE.md section 11). A scope is the scope grammar's text in the {@code scope} parameter
 * ({@code DESK:RATES - TRD:MX-20000001}); every answer is computed as the caller, over the trades they may see, on the request's business
 * date (the newest date with vectors when it is later). Errors are the usual problem details: a scope that does not parse is 400, a
 * scope naming positions an aggregate-only viewer may not see is 403.
 *
 * <pre>
 *   GET  /api/v1/risk/var/scope?scope=                        the headline: VaR, ES, diversification, limit, backtest, provenance
 *   GET  /api/v1/risk/var/scope/path?scope=&amp;page=&amp;size=      histogram, worst 25, series, a page of the ranked scenarios
 *   GET  /api/v1/risk/var/scope/history?scope=                VaR, ES and hypothetical P&amp;L over 250 days, exceptions, traffic light
 *   GET  /api/v1/risk/var/scope/contributions?scope=&amp;by=&amp;scenario=   standalone, component, incremental and marginal VaR of the parts
 *   GET  /api/v1/risk/var/hints?q=&amp;limit=                  the basket tray's type-ahead: type, id, name, trades, standalone VaR
 *   POST /api/v1/risk/var/what-if {scope, items}             a pre-deal what-if: copies of booked trades scaled, before and after
 *   GET  /api/v1/risk/var/tree?hierarchy=MGMT                 every node with its figures; the stored portfolios
 *   GET  /api/v1/risk/var/status                              what is loaded, the settings
 *   GET|POST /api/v1/risk/var/baskets, GET|DELETE /api/v1/risk/var/baskets/{owner}/{name}, DELETE /api/v1/risk/var/baskets/{name} (your own)
 *   POST /api/v1/risk/var/basket/sheet, GET /api/v1/risk/var/basket/sheet?scope=, POST /api/v1/risk/var/basket/sheet.xlsx   the basket sheet (VarBasketController)
 *   GET  /api/v1/risk/var/admin/baskets?owner=                every person's baskets (administrators; they may delete any)
 *   POST /api/v1/risk/var/captures {scope, note, ccy}; GET /api/v1/risk/var/captures?scope=; GET /api/v1/risk/var/captures/{id}[/csv]; GET /api/v1/risk/var/compare?a=&amp;b=
 *   GET  /api/v1/risk/var/official?asOf=&amp;ccy=               a date's official end-of-day record; POST runs it (administrators)
 * </pre>
 *
 * <p>The answers of a scope (headline, path, history, contributions, currencies) and the tree take a lens (2.9.7, VAR_GUIDE.md section
 * 18.6): {@code horizon} ({@code 1d}, the default, or {@code 10d}), {@code method} ({@code sqrt10} or {@code sum}; 10-day only, none: the
 * setting {@code drishti.module.banking.var.ten-day-method}), {@code confidence} and {@code esConfidence} (from {@code drishti.var.confidences} and
 * {@code es-confidences}, as fractions or percentages); every answer names them ({@code lens}). Official records stay 1-day. A lens may
 * also name the scenario set, {@code set=stressed} (VAR_GUIDE.md section 18.8): the scope on the date's stress scenario set, in USD; a date
 * without one answers {@code 404} in words.
 *
 * <p>Every answer of a scope, the tree, the hints, a capture, the what-if ({@code "ccy"} in its body) and the official record take a
 * reporting currency, {@code ccy=EUR} (VAR_GUIDE.md section 15.10; none: USD), and say it in {@code currency}: the vectors are converted
 * through USD with each scenario's FX, so the currency move is part of the risk.
 */
@RestController
@RequestMapping("/api/v1/risk/var")
public class VarController {

    private final VarService svc;
    private final VarViews views;
    private final VarCaptures captures;
    private final VarOfficial official;
    private final VarWhatIf whatIf;
    private final Entitlements entitlements;
    private final VarBasketDelete baskets;
    private final VarBasketEdit edits;
    private final VarEnginePath enginePath;
    private final VarEngineParts parts;
    /** The engine path's parametric block: the one builder, shared with Explain (VarNumberExplainer). */
    private final VarParametricBlock block;

    VarController(VarService svc, VarViews views, VarOfficial official, Entitlements entitlements, VarEnginePath enginePath,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishti.server.collab.InboxService> inbox,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishti.server.collab.InboxHub> hub) {
        this.svc = svc;
        this.official = official;
        this.views = views;
        this.captures = new VarCaptures(svc, views);
        this.whatIf = new VarWhatIf(svc, views);
        this.entitlements = entitlements;
        this.baskets = new VarBasketDelete(svc, entitlements, inbox::getIfAvailable, hub::getIfAvailable);
        this.edits = new VarBasketEdit(svc, entitlements, inbox::getIfAvailable, hub::getIfAvailable);
        this.enginePath = enginePath;
        this.parts = new VarEngineParts(svc, enginePath, views.attributes());
        this.block = new VarParametricBlock(svc, views, enginePath, parts);
    }

    private static LocalDate date(AsOf asOf) {
        return asOf == null ? null : asOf.businessDate();
    }

    private static String scope(String scope) {
        if (scope == null || scope.isBlank()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "give a scope: scope=BANK, DESK:RATES, POS:<id>, TRD:<id>, PORT:<id> ...");
        }
        return scope.trim();
    }

    /**
     * The lens a request asks for (2.9.7): null when it names none (the default lens); a 400 in words when it is not offered.
     */
    private com.ash.drishti.banking.compute.var.VarLens lens(String horizon, String method, Double confidence, Double esConfidence, String set) {
        if (horizon == null && method == null && confidence == null && esConfidence == null && set == null) {
            return null;
        }
        try {
            return svc.props().lens(horizon, method, confidence, esConfidence, set);
        } catch (IllegalArgumentException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, e.getMessage());
        }
    }

    /** A set's word checked ({@code normal} or {@code stressed}), a 400 in words otherwise. */
    private static String set(String set) {
        try {
            VarProperties.stressed(set);
            return set;
        } catch (IllegalArgumentException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, e.getMessage());
        }
    }

    private boolean offered(Double confidence) {
        if (confidence == null) {
            return true;
        }
        double f = confidence > 1 ? confidence / 100.0 : confidence;
        return svc.props().confidences().stream().anyMatch(x -> Math.abs(x - f) < 1e-9);
    }

    /**
     * A scope's headline, through the lens asked ({@code horizon}, {@code method}, {@code confidence}, {@code esConfidence}, 2.9.7).
     * {@code window}, and a {@code confidence} or {@code es-confidence} outside the configured lists (2.9.4, VAR_GUIDE.md section 18.5),
     * recompute its 1-day VaR and ES on the newest {@code window} scenarios or at that confidence, to compare (1 year against 2): the answer
     * says so ({@code override}) and is never official.
     */
    @GetMapping("/scope")
    public Map<String, Object> headline(@RequestParam String scope, @RequestParam(required = false) String ccy,
            @RequestParam(required = false) String window, @RequestParam(required = false) Double confidence,
            @RequestParam(name = "es-confidence", required = false) Double esConfidence, @RequestParam(required = false) String horizon, @RequestParam(required = false) String method,
            @RequestParam(name = "esConfidence", required = false) Double esq, @RequestParam(required = false) String set, AsOf asOf,
            @RequestParam(required = false) Boolean parametric, @RequestParam(defaultValue = "false") boolean matured,
            @RequestParam(required = false) String path, @RequestParam(defaultValue = "false") boolean exact,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        Map<String, Object> answer = headlineAnswer(scope, ccy, window, confidence, esConfidence, horizon, method, esq, set, asOf, parametric, matured,
                path, p);
        if (!exact && (answer.containsKey("varExact") || answer.containsKey("esExact"))) {
            answer = new LinkedHashMap<>(answer);                       // the raw doubles on exact=true only (R2's side by side reads them)
            answer.remove("varExact");
            answer.remove("esExact");
        }
        return answer;
    }

    /**
     * The headline, as the in-tree route answers a date whose inputs are not one run (DRS-5203 VAR_INCONSISTENT_DATE): the engine refuses
     * the date (ENG-3006, mapped to DRS-5203 by the engine ask), the host answers the newest date before it with the reason as a warning,
     * and the engine path answers that date too, with the same warning, so both paths give the same figures.
     */
    private Map<String, Object> headlineAnswer(String scope, String ccy, String window, Double confidence, Double esConfidence, String horizon,
            String method, Double esq, String set, AsOf asOf, Boolean parametric, boolean matured, String path, Principal p) {
        return onHostDate(asOf, path, a -> headlineOnce(scope, ccy, window, confidence, esConfidence, horizon, method, esq, set, a, parametric, matured,
                path, p), true);
    }

    /**
     * The ONE date fallback of every engine VaR route (headline, path, history, contributions, what-if, tree): the engine path refuses a date
     * whose inputs are not one run (DRS-5203), the host answers the newest date before it, and the route is answered again for that date as
     * the in-tree route answers it. {@code warn}: the answer carries the host's reason in its {@code warnings}, where the in-tree answer
     * has that field (the headline); the other routes answer the earlier date silently, as in-tree. The same date, an in-tree route or no date
     * keeps the refusal. A host-scoped refusal inside a route (VarEngineHeadline.hostScoped) takes this same way.
     */
    private <T> T onHostDate(AsOf asOf, String route, java.util.function.Function<AsOf, T> answer, boolean warn) {
        try {
            return answer.apply(asOf);
        } catch (DrishtiException e) {
            LocalDate asked = date(asOf);
            if (e.errorCode() != ErrorCode.VAR_INCONSISTENT_DATE || asked == null || !enginePath.engine(route)) {
                throw e;
            }
            VarDate held = svc.date(asked);                             // the host's own answer: refuses the date, answers the one before
            if (held.date().equals(asked)) {
                throw e;
            }
            T out = answer.apply(new AsOf(held.date(), asOf.knownAt(), asOf.live()));
            if (!warn || !(out instanceof Map<?, ?> m)) {
                return out;
            }
            Map<String, Object> merged = new LinkedHashMap<>();
            m.forEach((k, v) -> merged.put(String.valueOf(k), v));
            java.util.LinkedHashSet<Object> warnings = new java.util.LinkedHashSet<>();
            if (merged.get("warnings") instanceof java.util.Collection<?> c) {
                warnings.addAll(c);
            }
            warnings.addAll(held.warnings());
            merged.put("warnings", new java.util.ArrayList<>(warnings));
            @SuppressWarnings("unchecked")
            T typed = (T) merged;
            return typed;
        }
    }

    private Map<String, Object> headlineOnce(String scope, String ccy, String window, Double confidence, Double esConfidence, String horizon,
            String method, Double esq, String set, AsOf asOf, Boolean parametric, boolean matured, String path, Principal p) {
        if (enginePath.engine(path)) {                                 // R2: the market-risk engine through the host (VarEnginePath)
            if (matured) {                                             // the matured-items switch (i9a V3): the official headline, its own request, and the block
                if (window != null || esConfidence != null) {
                    throw new DrishtiException(ErrorCode.BAD_REQUEST, "matured items are added on the offered lens only, not with window or es-confidence");
                }
                Map<String, Object> h = headlineAnswer(scope, ccy, null, confidence, null, horizon, method, esq, set, asOf, parametric, false, path, p);
                return parametric(parts.headlineMatured(p, h, scope(scope), date(asOf), lens(horizon, method, confidence, esq, set)), parametric);
            }
            // an override (VAR_GUIDE 18.5), as in-tree: a window, an ES confidence or a confidence outside the offered lists
            if (window != null || esConfidence != null || confidence != null && !offered(confidence)) {
                if (horizon != null || method != null || esq != null || set != null) {
                    throw new DrishtiException(ErrorCode.BAD_REQUEST, "window and es-confidence recompute the normal set's 1-day VaR; a "
                            + "horizon or the stress set takes confidence and esConfidence from the offered lists");
                }
                try {
                    String w = window == null ? null : VarProperties.checkWindow(window, "window");
                    Double c = confidence == null ? null : VarProperties.checkConfidence(confidence, "confidence");
                    Double ec = esConfidence == null ? null : VarProperties.checkConfidence(esConfidence, "es-confidence");
                    Map<String, Object> ov = enginePath.node(p, scope(scope), date(asOf), ccy) != null
                            ? enginePath.override(p, scope(scope), date(asOf), ccy, w, c, ec)
                            : parts.scopeOverride(p, scope(scope), date(asOf), ccy, w, c, ec);   // a scope that is not a node: scope-var (i9a V2)
                    return parametric(withParametricBlock(p, scope(scope), date(asOf), ov, parametric), parametric);
                } catch (IllegalArgumentException e) {
                    throw new DrishtiException(ErrorCode.BAD_REQUEST, e.getMessage());
                }
            }
            com.ash.drishti.banking.compute.var.VarLens l = lens(horizon, method, confidence, esq, set);   // lane G part 6: the offered confidences
            if (l != null && !l.equals(svc.props().defaultLens())) {         // a horizon or the stress set (VAR_GUIDE 18.6, 18.8)
                if (set != null && VarProperties.stressed(set(set)) && ccy != null && !ccy.isBlank() && !"USD".equalsIgnoreCase(ccy.trim())) {
                    throw new DrishtiException(ErrorCode.BAD_REQUEST, "stressed VaR is answered in USD, the stress set's own currency (asked: "
                            + ccy.trim().toUpperCase(java.util.Locale.ROOT) + ")");
                }
                if (window != null) {
                    throw new DrishtiException(ErrorCode.BAD_REQUEST, "window recomputes the normal set's 1-day VaR; a horizon or the stress "
                            + "set takes the offered window");
                }
                String lensCcy = l.stressed() ? "USD" : ccy;
                Map<String, Object> h = enginePath.node(p, scope(scope), date(asOf), lensCcy) != null
                        ? enginePath.headline(p, scope(scope), date(asOf), lensCcy, l)
                        : parts.scopeHeadline(p, scope(scope), date(asOf), ccy, l, note(l, date(asOf)));   // a scope that is not a node: scope-var (i9a V1)
                if (!Boolean.FALSE.equals(parametric)) {                   // the block through the lens: node-pvar, or scope-pvar for any other scope
                    Map<String, Object> lensed = h;
                    h = block.headline(p, scope(scope), date(asOf), h, l, () -> lensed);
                }
                return parametric(h, parametric);
            }
            Map<String, Object> h = enginePath.headline(p, scope(scope), date(asOf), ccy, window);
            if (!Boolean.FALSE.equals(parametric)) {                   // a node's block from node-pvar, any other scope's from scope-pvar
                // as in-tree: the block is the date's (its configured window, whatever window the headline recomputes on), beside the
                // date's historical VaR and ES
                Map<String, Object> asked = h;
                h = block.headline(p, scope(scope), date(asOf), h, null,
                        () -> window == null ? asked : enginePath.headline(p, scope(scope), date(asOf), ccy, (String) null));
            }
            return parametric(h, parametric);
        }
        Map<String, Object> h = headline(scope, ccy, window, confidence, esConfidence, horizon, method, esq, set, asOf, p);
        if (matured) {                                                  // the matured-items switch (VAR_GUIDE.md, "Matured items"): this answer only
            if (window != null || esConfidence != null) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "matured items are added on the offered lens only, not with window or es-confidence");
            }
            h = views.withMatured(h, p, scope(scope), date(asOf), ccy, lens(horizon, method, confidence, esq, set));
        }
        return parametric(h, parametric);
    }

    private Map<String, Object> headline(String scope, String ccy, String window, Double confidence, Double esConfidence, String horizon,
            String method, Double esq, String set, AsOf asOf, Principal p) {
        if (set != null && VarProperties.stressed(set(set)) && (window != null || esConfidence != null)) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "window and es-confidence recompute the normal set's VaR; stressed VaR takes "
                    + "confidence and esConfidence from the offered lists");
        }
        if (window == null && esConfidence == null && (offered(confidence) || horizon != null || method != null || esq != null || set != null)) {
            return views.headline(p, scope(scope), date(asOf), ccy, lens(horizon, method, confidence, esq, set));
        }
        Map<String, Object> h = views.headline(p, scope(scope), date(asOf), ccy);
        try {
            return views.override(h, p, scope(scope), date(asOf), ccy, window == null ? null : VarProperties.checkWindow(window, "window"),
                    confidence == null ? null : VarProperties.checkConfidence(confidence, "confidence"),
                    esConfidence == null ? null : VarProperties.checkConfidence(esConfidence, "es-confidence"));
        } catch (IllegalArgumentException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, e.getMessage());
        }
    }

    /** The design's path form for a simple scope ({@code /var/scopes/DESK:RATES}); a scope with a slash uses {@code ?scope=}. */
    @GetMapping("/scopes/{scope}")
    public Map<String, Object> headlinePath(@PathVariable String scope, @RequestParam(required = false) String ccy,
            @RequestParam(required = false) Double confidence, @RequestParam(required = false) String horizon, @RequestParam(required = false) String method,
            @RequestParam(name = "esConfidence", required = false) Double esq, @RequestParam(required = false) String set, AsOf asOf,
            @RequestParam(required = false) Boolean parametric, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        Map<String, Object> h = new LinkedHashMap<>(views.headline(p, scope(scope), date(asOf), ccy, lens(horizon, method, confidence, esq, set)));
        h.remove("varExact");                                           // the raw doubles: on GET /scope?exact=true only
        h.remove("esExact");
        return parametric(h, parametric);
    }

    /**
     * The {@code parametric} flag of an answer (modules/banking/guides/VAR_GUIDE.md section 6): absent or true keeps the block (asked while the measure is
     * off: 403 in words); false leaves it out (a lean client), on the answer, its tree nodes and its rows. Historical fields never change.
     */
    @SuppressWarnings("unchecked")
    Map<String, Object> parametric(Map<String, Object> answer, Boolean asked) {
        if (Boolean.TRUE.equals(asked) && (views.parametric() == null || !views.parametric().enabled())) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, "parametric VaR is switched off on this server (drishti.var.parametric.enabled)");
        }
        if (!Boolean.FALSE.equals(asked)) {
            return answer;
        }
        Map<String, Object> out = new LinkedHashMap<>(answer);
        out.remove("parametric");
        for (String list : List.of("nodes", "rows")) {
            if (out.get(list) instanceof List<?> l) {
                out.put(list, l.stream().map(x -> {
                    if (x instanceof Map<?, ?> m && m.containsKey("parametric") || x instanceof Map<?, ?> m2 && m2.containsKey("pComponentVar")) {
                        Map<String, Object> r = new LinkedHashMap<>((Map<String, Object>) x);
                        r.remove("parametric");
                        r.keySet().removeIf(k -> k.startsWith("p") && k.length() > 1 && Character.isUpperCase(k.charAt(1))
                                || List.of("rho", "sigma", "mu", "cov", "zCovOverSigma", "describe").contains(k));
                        return r;
                    }
                    return x;
                }).toList());
            }
        }
        return out;
    }

    /**
     * The date's parametric block on an override answer, as the in-tree override carries the offered headline's (beside the date's own
     * VaR and ES, whatever confidence or window the override recomputes on); unchanged when the cross-check is off or not asked.
     */
    private Map<String, Object> withParametricBlock(Principal p, String scope, LocalDate date, Map<String, Object> answer, Boolean asked) {
        if (Boolean.FALSE.equals(asked)) {
            return answer;
        }
        return block.headline(p, scope, date, answer, null, () -> enginePath.headline(p, scope, date, (String) answer.get("currency"), (String) null));
    }

    /** True when parametric VaR is on here (drishti.var.parametric.enabled): the engine path adds its block from node-pvar. */
    private boolean pOn() {
        return block.on();
    }

    /** What an answer says of its lens ({@code null}: the offered one), for the engine path's parts, path and headline of a scope through it. */
    private VarEngineParts.Note note(com.ash.drishti.banking.compute.var.VarLens lens, LocalDate date) {
        com.ash.drishti.banking.compute.var.VarLens l = lens == null ? svc.props().defaultLens() : lens;
        return (scenarios, windows) -> {
            Map<String, Object> m = views.lensNote(l, scenarios, windows);
            if (l.stressed()) {                                        // the stress set the answer is of (its id, days, words, synthetic mark)
                m.put("stressSet", new VarEngineShape(svc, null).stressSetNote(date));
            }
            return m;
        };
    }

    private VarEnginePath.Parametric parametricOf(Principal p, String scope, LocalDate date, String currency,
            com.ash.drishti.banking.compute.var.VarLens lens, String node) {
        return block.of(p, scope, date, currency, lens, node);
    }

    private String labelOf(Principal p, String scope, LocalDate date, String currency, String node) {
        return block.labelOf(p, scope, date, currency, node);
    }

    @GetMapping("/scope/path")
    public Map<String, Object> path(@RequestParam String scope, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "0") int size,
            @RequestParam(required = false) String ccy, @RequestParam(required = false) Double confidence, @RequestParam(required = false) String horizon, @RequestParam(required = false) String method,
            @RequestParam(name = "esConfidence", required = false) Double esq, @RequestParam(required = false) String set, AsOf asOf,
            @RequestParam(required = false) Boolean parametric, @RequestParam(defaultValue = "false") boolean matured,
            @RequestParam(name = "path", required = false) String route, @RequestParam(defaultValue = "false") boolean exact,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return onHostDate(asOf, route, a -> pathOnce(scope, page, size, ccy, confidence, horizon, method, esq, set, a, parametric, matured, route, exact, p), false);
    }

    private Map<String, Object> pathOnce(String scope, int page, int size, String ccy, Double confidence, String horizon, String method, Double esq, String set, AsOf asOf, Boolean parametric, boolean matured, String route, boolean exact, Principal p) {
        if (enginePath.engine(route)) {                                // R2: the market-risk engine's scope-path (VarEnginePath.path)
            if (matured) {                                             // the matured-items switch (i9a V3): the official path, its own request, and the path with them
                com.ash.drishti.banking.compute.var.VarLens ml = lens(horizon, method, confidence, esq, set);
                Map<String, Object> official = path(scope, page, size, ccy, confidence, horizon, method, esq, set, asOf, Boolean.FALSE, false, route,
                        true, p);
                Map<String, Object> answer = new LinkedHashMap<>(parts.pathMatured(p, official, scope(scope), date(asOf), page, size, ccy, ml, note(ml, date(asOf))));
                answer.remove("edgesExact");
                if (!exact) {
                    answer.remove("varExact");
                    answer.remove("esExact");
                }
                return parametric(answer, parametric);
            }
            com.ash.drishti.banking.compute.var.VarLens l = lens(horizon, method, confidence, esq, set);
            boolean lensed = l != null && !l.equals(svc.props().defaultLens());
            boolean withParametric = !Boolean.FALSE.equals(parametric) && pOn();
            Map<String, Object> answer = lensed ? parts.path(p, scope(scope), date(asOf), page, size, ccy, l, note(l, date(asOf)))   // i9a V1: the lens's vector
                    : enginePath.path(p, scope(scope), date(asOf), page, size, ccy);
            double[] edges = (double[]) answer.remove("edgesExact");
            if (withParametric) {                                      // the normal curve over the histogram: node-pvar or scope-pvar, shaped as in-tree
                String node = enginePath.node(p, scope(scope), date(asOf), (String) answer.get("currency"));
                VarEnginePath.Parametric x = parametricOf(p, scope(scope), date(asOf), (String) answer.get("currency"), lensed ? l : null, node);
                if (x != null) {
                    double var = (Double) answer.get("varExact");
                    Map<String, Object> block = views.parametric().path(views.parametric().headline(x.figures(),
                            lensed ? l : svc.props().defaultLens(), labelOf(p, scope(scope), date(asOf), (String) answer.get("currency"), node),
                            x.set(), x.lastDay(), var, (Double) answer.get("esExact"), x.k()), x.figures(), edges, var);
                    Map<String, Object> a2 = new LinkedHashMap<>();
                    answer.forEach((k, v) -> {
                        a2.put(k, v);
                        if (k.equals("histogram")) {
                            a2.put("parametric", block);              // where the in-tree answer has it
                        }
                    });
                    answer = a2;
                }
            }
            answer = parametric(answer, parametric);
            if (!exact) {
                answer.remove("varExact");
                answer.remove("esExact");
            }
            return answer;
        }
        return parametric(views.path(p, scope(scope), date(asOf), page, size, ccy, lens(horizon, method, confidence, esq, set), matured), parametric);
    }

    /** The positions of the scope holding trades past their maturity, page by page (VAR_GUIDE.md, "Matured items"). */
    @GetMapping("/scope/matured")
    public Map<String, Object> matured(@RequestParam String scope, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "0") int size,
            AsOf asOf, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return views.matured(p, scope(scope), date(asOf), page, size);
    }

    @GetMapping("/scope/history")
    public Map<String, Object> history(@RequestParam String scope, @RequestParam(required = false) String ccy,
            @RequestParam(required = false) Double confidence, @RequestParam(required = false) String horizon, @RequestParam(required = false) String method,
            @RequestParam(name = "esConfidence", required = false) Double esq, @RequestParam(required = false) String set, AsOf asOf,
            @RequestParam(name = "path", required = false) String route, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return onHostDate(asOf, route, a -> historyOnce(scope, ccy, confidence, horizon, method, esq, set, a, route, p), false);
    }

    private Map<String, Object> historyOnce(String scope, String ccy, Double confidence, String horizon, String method, Double esq, String set, AsOf asOf, String route, Principal p) {
        if (enginePath.engine(route)) {                                // R2: the market-risk engine's scope-backtest (VarEnginePath.history)
            com.ash.drishti.banking.compute.var.VarLens asked = lens(horizon, method, confidence, esq, set);   // i9a V1: replayed through the lens
            com.ash.drishti.banking.compute.var.VarLens l = asked == null ? svc.props().defaultLens() : asked;
            return enginePath.history(p, scope(scope), date(asOf), ccy, asked, n -> views.lensNote(l, n, null));
        }
        return views.history(p, scope(scope), date(asOf), ccy, lens(horizon, method, confidence, esq, set));
    }

    /**
     * The parts' contributions; {@code Accept: application/vnd.apache.arrow.stream} (2.9.7) answers them as Arrow, the rows the table
     * (by position or by trade a desk has hundreds to thousands of rows: 61% fewer bytes, docs/guides/DATA_GUIDE.md › Data formats: JSON Lines is the standard, section 6).
     */
    @GetMapping("/scope/contributions")
    public ResponseEntity<Object> contributions(@RequestParam String scope, @RequestParam(required = false) String by,
            @RequestParam(required = false) String scenario, @RequestParam(required = false) String ccy,
            @RequestParam(required = false) Double confidence, @RequestParam(required = false) String horizon, @RequestParam(required = false) String method,
            @RequestParam(name = "esConfidence", required = false) Double esq, @RequestParam(required = false) String set, AsOf asOf,
            @RequestParam(required = false) Boolean parametric, @RequestParam(defaultValue = "false") boolean matrix,
            @RequestParam(name = "path", required = false) String route, @RequestParam(defaultValue = "false") boolean exact,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p,
            @org.springframework.web.bind.annotation.RequestHeader(value = org.springframework.http.HttpHeaders.ACCEPT, required = false) String accept) {
        return onHostDate(asOf, route, a -> contributionsOnce(scope, by, scenario, ccy, confidence, horizon, method, esq, set, a, parametric, matrix, route, exact, p, accept), false);
    }

    private ResponseEntity<Object> contributionsOnce(String scope, String by, String scenario, String ccy, Double confidence, String horizon, String method, Double esq, String set, AsOf asOf, Boolean parametric, boolean matrix, String route, boolean exact, Principal p, String accept) {
        if (enginePath.engine(route)) {                                // R2: the market-risk engine's scope-contributions
            if (matrix && Boolean.FALSE.equals(parametric)) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "matrix=true is parametric: it cannot be asked with parametric=false");
            }
            if (matrix && !pOn()) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "matrix=true is parametric, which is off here (drishti.var.parametric.enabled)");
            }
            boolean arrow = accept != null && accept.contains("arrow");
            boolean withParametric = (matrix || !Boolean.FALSE.equals(parametric)) && pOn();
            com.ash.drishti.banking.compute.var.VarLens l = lens(horizon, method, confidence, esq, set);
            boolean lensed = l != null && !l.equals(svc.props().defaultLens());
            boolean custom = scenario != null && !scenario.isBlank() || by != null && !by.isBlank() && !by.equals("child") && !by.equals("node");
            String node = withParametric ? enginePath.node(p, scope(scope), date(asOf), ccy) : null;
            Map<String, Object> answer;
            if (lensed || custom || matrix || withParametric && node == null) {   // i9a V1, V5, V6, V7, V8: the engine lists and measures the parts itself
                answer = parts.contributions(p, scope(scope), date(asOf), by, scenario, ccy, l, note(l, date(asOf)), withParametric ? views.parametric() : null, matrix);
                if (arrow && answer.get("rows") instanceof List<?> rows) {   // Arrow: the tooltips' lines are left to JSON
                    answer = new LinkedHashMap<>(answer);
                    answer.put("rows", rows.stream().map(x -> {
                        Map<String, Object> r = new LinkedHashMap<>(castRow(x));
                        r.remove("describe");
                        return r;
                    }).toList());
                }
            } else {
                answer = enginePath.contributions(p, scope(scope), date(asOf), ccy);
                if (node != null) {
                    answer = parametricParts(p, answer, node, date(asOf), arrow, null, ccy);
                }
            }
            answer = parametric(answer, matrix ? Boolean.TRUE : parametric);
            if (!exact) {
                answer.remove("varExact");
                answer.remove("esExact");
            }
            return ArrowAnswers.negotiate(accept, answer, "records", "rows");
        }
        if (matrix && Boolean.FALSE.equals(parametric)) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "matrix=true is parametric: it cannot be asked with parametric=false");
        }
        Map<String, Object> answer = parametric(views.contributions(p, scope(scope), date(asOf), by, scenario, ccy,
                lens(horizon, method, confidence, esq, set), matrix && !Boolean.FALSE.equals(parametric)), matrix ? Boolean.TRUE : parametric);
        if (accept != null && accept.contains("arrow") && answer.get("rows") instanceof List<?> rows) {
            answer = new LinkedHashMap<>(answer);                      // Arrow: the parametric columns as columns, the tooltips' lines left to JSON
            answer.put("rows", rows.stream().map(x -> {
                if (x instanceof Map<?, ?> m && m.containsKey("describe")) {
                    Map<Object, Object> r = new LinkedHashMap<>(m);
                    r.remove("describe");
                    return r;
                }
                return x;
            }).toList());
        }
        return ArrowAnswers.negotiate(accept, answer, "records", "rows");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castRow(Object row) {
        return (Map<String, Object>) row;
    }

    /**
     * The contributions' parametric columns on the engine path (decision 6.6 (4)): each child's component from {@code node-pvar-components}
     * and the node's figures from {@code node-pvar}, shaped by {@code VarParametric} as in-tree (each row's columns first, the totals block
     * after the rows; Arrow leaves the tooltips' lines to JSON).
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> parametricParts(Principal p, Map<String, Object> answer, String node, java.time.LocalDate date, boolean arrow,
            String matrixOf, String ccy) {
        String currency = (String) answer.get("currency");
        VarEnginePath.Parametric x = enginePath.parametric(p, date, currency, enginePath.window(null), svc.props().defaultLens().confidence(),
                svc.props().defaultLens().esConfidence(), views.parametric().props().settings()).get(node);
        if (x == null) {
            return answer;
        }
        List<Map<String, Object>> rows = (List<Map<String, Object>>) answer.getOrDefault("rows", List.of());
        // a leaf node's parts are positions (lane G part 6): their components from scope-pcomponents, with the host's sizes
        boolean positions = !rows.isEmpty() && "position".equals(rows.get(0).get("kind"));
        Map<String, VarEnginePath.PositionComponent> pos = positions ? enginePath.pPositionComponents(p, date, currency, node) : Map.of();
        var comps = positions ? Map.<String, com.ash.drishti.banking.compute.var.ParametricVar.Component>of()
                : enginePath.pComponents(p, date, currency, node);
        String label = enginePath.nodeName(p, date, currency, node);
        List<Map<String, Object>> out = new java.util.ArrayList<>();
        double pComp = 0;
        double pAlone = 0;
        for (Map<String, Object> r : rows) {
            String key = String.valueOf(r.get("key"));
            var pc = positions ? (pos.get(key) == null ? null : pos.get(key).component()) : comps.get(key);
            double size = positions && pos.get(key) != null ? pos.get(key).size() : Double.NaN;
            if (pc == null) {
                throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine market-risk has no parametric component of " + r.get("key")
                        + " in " + node);
            }
            Map<String, Object> m = new LinkedHashMap<>(views.parametric().row(pc, x.figures(), size, String.valueOf(r.get("label")), label,
                    true, rows.size()));
            if (arrow) {
                m.remove("describe");
            }
            m.putAll(r);
            out.add(m);
            pComp += pc.componentVar();
            pAlone += pc.standaloneVar();
        }
        Map<String, Object> a = new LinkedHashMap<>();
        answer.forEach((k, v) -> {
            a.put(k, k.equals("rows") ? out : v);
        });
        Map<String, Object> totals = views.parametric().totals(x.figures(), pComp, pAlone, true);
        if (matrixOf != null) {                                        // the parts' matrix from scope-pmatrix (decision 6.6 (4))
            if (rows.size() < 2) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "matrix=true needs a scope with parts (" + label + " has " + rows.size() + ")");
            }
            VarEnginePath.PMatrix pm = enginePath.pMatrix(p, matrixOf, date, ccy, views.parametric().matrixMaxParts());
            totals.put("matrix", views.parametric().matrix(pm.keys(), pm.labels(), pm.cm(), pm.truncated(), x.figures().fit().sigma(),
                    pm.engine()));
        }
        Map<String, Object> b = new LinkedHashMap<>();
        a.forEach((k, v) -> {
            b.put(k, v);
            if (k.equals("rows")) {
                b.put("parametric", totals);                           // where the in-tree answer has it
            }
        });
        return b;
    }

    /**
     * The same scope in every listed reporting currency    /**
     * The same scope in every listed reporting currency (the explorer's "In other currencies" tab, VAR_GUIDE.md section 15.11): each
     * currency's VaR and ES from the scope's per-trade-currency totals, that VaR in {@code ccy} at today's rate and the difference.
     */
    @GetMapping("/scope/currencies")
    public Map<String, Object> inCurrencies(@RequestParam String scope, @RequestParam(required = false) String ccy,
            @RequestParam(required = false) Double confidence, @RequestParam(required = false) String horizon, @RequestParam(required = false) String method,
            @RequestParam(name = "esConfidence", required = false) Double esq, @RequestParam(required = false) String set, AsOf asOf,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return views.inCurrencies(p, scope(scope), date(asOf), ccy, lens(horizon, method, confidence, esq, set));
    }

    /** The reporting currencies a page offers: the listed ones, and every currency with scenario FX on the date ("More…"). */
    @GetMapping("/currencies")
    public Map<String, Object> currencies(AsOf asOf, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireOpen(p, svc.props().kinds().vector());
        VarDate d = svc.date(date(asOf));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("businessDate", d.date().toString());
        m.put("listed", svc.props().currencies());
        m.put("available", List.copyOf(svc.fx(d).currencies()));
        Map<String, Object> ready = new LinkedHashMap<>();
        svc.props().currencies().forEach(c -> ready.put(c, svc.ready(d, c)));
        m.put("ready", ready);
        return m;
    }

    /** The basket tray's type-ahead: what {@code q} may name, each with its type, id, name, trade count and standalone VaR as the caller. */
    @GetMapping("/hints")
    public List<Map<String, Object>> hints(@RequestParam(required = false) String q, @RequestParam(defaultValue = "8") int limit,
            @RequestParam(required = false) String ccy, AsOf asOf, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return views.selection().hints(p, q, limit, date(asOf), ccy);
    }

    /** A pre-deal what-if: {@code {scope, items: [{copyOf, factor, label}]}}, computed by the Java VaR engine (VarWhatIf). */
    @PostMapping("/what-if")
    public Map<String, Object> whatIf(@RequestBody Map<String, Object> body, @RequestParam(required = false) String ccy, AsOf asOf,
            @RequestParam(name = "path", required = false) String route, @RequestParam(defaultValue = "false") boolean exact,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return onHostDate(asOf, route, a -> whatIfOnce(body, ccy, a, route, exact, p), false);
    }

    private Map<String, Object> whatIfOnce(Map<String, Object> body, String ccy, AsOf asOf, String route, boolean exact, Principal p) {
        entitlements.requireOpen(p, svc.props().kinds().vector());
        Map<String, Object> b = body;
        if (ccy != null && !body.containsKey("ccy")) {
            b = new LinkedHashMap<>(body);
            b.put("ccy", ccy);
        }
        if (enginePath.engine(route)) {                                // R2: the market-risk engine's what-if (VarEnginePath.whatIf)
            Map<String, Object> answer = enginePath.whatIf(p, b, date(asOf));
            if (!exact) {
                answer.remove("varExact");
            }
            return answer;
        }
        return whatIf.whatIf(p, b, date(asOf));
    }

    @GetMapping("/tree")
    public Map<String, Object> tree(@RequestParam(required = false) String hierarchy, @RequestParam(required = false) String ccy,
            @RequestParam(required = false) Double confidence, @RequestParam(required = false) String horizon, @RequestParam(required = false) String method,
            @RequestParam(name = "esConfidence", required = false) Double esq, @RequestParam(required = false) String set, AsOf asOf,
            @RequestParam(required = false) Boolean parametric, @RequestParam(defaultValue = "false") boolean matured,
            @RequestParam(required = false) String within, @RequestParam(name = "path", required = false) String route,
            @RequestParam(defaultValue = "false") boolean exact, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return onHostDate(asOf, route, a -> treeOnce(hierarchy, ccy, confidence, horizon, method, esq, set, a, parametric, matured, within, route, exact, p), false);
    }

    private Map<String, Object> treeOnce(String hierarchy, String ccy, Double confidence, String horizon, String method, Double esq, String set, AsOf asOf, Boolean parametric, boolean matured, String within, String route, boolean exact, Principal p) {
        if (enginePath.engine(route)) {                                // R2: the market-risk engine's node-var (VarEnginePath.tree)
            com.ash.drishti.banking.compute.var.VarLens tl = lens(horizon, method, confidence, esq, set);   // a lens: node-var-horizon (R2 A2)
            boolean lensed = tl != null && !tl.equals(svc.props().defaultLens());
            String basket = within == null || within.isBlank() ? null : within.trim();                      // a basket's own tree (i9a V4), matured (V3)
            Map<String, Object> answer = enginePath.tree(p, hierarchy, date(asOf), ccy, tl, basket, matured);
            com.ash.drishti.banking.compute.var.VarLens cl = lensed ? tl : svc.props().defaultLens();
            if (!Boolean.FALSE.equals(parametric) && pOn() && answer.get("nodes") instanceof List<?> rows) {   // each node's cell from node-pvar
                Map<String, VarEnginePath.Parametric> pv = basket != null
                        ? rows.isEmpty() ? Map.of() : enginePath.parametricWithin(p, date(asOf), (String) answer.get("currency"), tl,
                                views.parametric().props().settings(), enginePath.basketRows(p, basket, date(asOf), (String) answer.get("currency")))
                        : lensed ? enginePath.parametric(p, date(asOf), (String) answer.get("currency"), tl,
                        views.parametric().props().settings()) : enginePath.parametric(p, date(asOf), (String) answer.get("currency"),
                        enginePath.window(null), svc.props().defaultLens().confidence(), svc.props().defaultLens().esConfidence(),
                        views.parametric().props().settings());
                for (Object o : rows) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> n = (Map<String, Object>) o;
                    VarEnginePath.Parametric x = pv.get(String.valueOf(n.get("id")));
                    if (x != null) {
                        n.put("parametric", views.parametric().treeCell(x.figures(), cl, String.valueOf(n.get("name")),
                                (Double) n.get("varExact"), (Double) n.get("esExact")));
                    }
                }
            }
            answer = parametric(answer, parametric);
            if (!exact && answer.get("nodes") instanceof List<?> nodes) {
                for (Object n : nodes) {
                    ((Map<?, ?>) n).remove("varExact");
                    ((Map<?, ?>) n).remove("esExact");
                }
            }
            return answer;
        }
        com.ash.drishti.banking.compute.var.VarLens l = lens(horizon, method, confidence, esq, set);
        return parametric(within == null || within.isBlank() ? views.tree(p, hierarchy, date(asOf), ccy, l, matured)
                : views.treeWithin(p, within.trim(), hierarchy, date(asOf), ccy, l, matured), parametric);
    }

    @GetMapping("/status")
    public Map<String, Object> status(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        VarProperties pr = svc.props();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", svc.running());
        m.put("confidence", pr.confidence());
        m.put("esConfidence", pr.esConfidence());
        m.put("confidences", pr.confidences());                      // 2.9.7: what a page and a command may choose
        m.put("esConfidences", pr.esConfidences());
        m.put("tenDayMethod", pr.tenDayMethod());
        m.put("horizons", List.of("1d", "10d"));
        m.put("rankRule", pr.rankRule());
        if (views.parametric() != null) {
            m.put("parametric", views.parametric().props().describe());   // the cross-check's settings (modules/banking/guides/VAR_GUIDE.md section 5)
        }
        m.put("componentWindow", pr.componentWindow());
        m.put("threads", svc.sums().threads());
        m.put("memoryBudgetMb", pr.memoryBudgetMb());
        m.put("hotDates", pr.hotDates());
        m.put("memory", svc.memoryStatus());                          // section 26.8: the open dates' heap and the net, the page cache
        m.put("refusalTtlSeconds", pr.refusalTtlSeconds());
        m.put("refusedForRoom", svc.room().describe());
        m.put("pinned", svc.pins().describe());
        m.put("tier", svc.loader().tier().describe());
        m.put("kinds", pr.kinds().all());
        m.put("positionRules", svc.loader().rules().toString());
        m.put("official", Map.of("enabled", pr.official().enabled(), "publish", pr.official().publish(), "retentionYears",
                pr.official().retentionYears(), "dates", svc.official().dates().size(), "currencies", pr.official().currencies()));
        Map<String, Object> cur = new LinkedHashMap<>();
        cur.put("listed", pr.currencies());
        cur.put("retentionDates", pr.currencyRetentionDates());
        cur.put("note", "USD at load; the listed currencies built ahead in the background after it (tiered memory), kept for the newest "
                + pr.currencyRetentionDates() + " dates; any other currency with scenario FX on first ask (ccy=CHF), cached per date");
        cur.put("builtAhead", svc.builtAhead());
        m.put("currencies", cur);
        m.put("loaded", svc.loaded());
        return m;
    }

    /** The PV topics' streams (the {@code var-pv-stream} connectors, VAR_GUIDE.md section 8.4): their windows and what they applied. */
    @GetMapping("/intraday/streams")
    public List<Map<String, Object>> streams(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireOpen(p, svc.props().kinds().vector());
        return VarPvStreamPlugin.RUNNING.values().stream().map(VarPvStreamPlugin::describe).toList();
    }

    /** An administrator's "apply now": the stream's waiting window applied at once, as one intraday batch. */
    @PostMapping("/intraday/streams/{name}/apply")
    public Map<String, Object> applyNow(@PathVariable String name, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        VarPvStreamPlugin s = VarPvStreamPlugin.RUNNING.get(name);
        if (s == null) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no PV stream " + name + " running (a var-pv-stream connector, enabled)");
        }
        s.applyNow();
        Map<String, Object> r = s.flushIfDue();
        svc.audit(p.user(), "var-intraday-apply-now", name, String.valueOf(r));
        return r == null ? Map.of("status", "nothing waiting") : r;
    }

    /** Drops the loaded dates, so the next request reads the lake again (after a new load). Administrators only. */
    @PostMapping("/reload")
    public Map<String, Object> reload(@org.springframework.web.bind.annotation.RequestParam(required = false) String date,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        if (date != null && !date.isBlank()) {                          // 2.9.7 (O3): one business date only; the others stay open
            java.time.LocalDate d;
            try {
                d = java.time.LocalDate.parse(date.trim());
            } catch (java.time.format.DateTimeParseException e) {
                throw new com.ash.drishti.api.error.DrishtiException(com.ash.drishti.api.error.ErrorCode.BAD_REQUEST, "date is a business date "
                        + "(2026-09-30), not '" + date + "'");
            }
            svc.reload(d);
            svc.audit(p.user(), "var-reload", d.toString(), "an administrator's reload of one date");
            return Map.of("reloaded", true, "date", d.toString());
        }
        svc.reload();
        svc.audit(p.user(), "var-reload", "all dates", "an administrator's reload");
        return Map.of("reloaded", true);
    }

    // ------------------------------------------------------------------------------------------------------------------- official

    /** A date's official end-of-day record (every node's figures and capture id), for a viewer who sees every node. */
    @GetMapping("/official")
    public Map<String, Object> officialRecord(@RequestParam(required = false) String ccy, AsOf asOf, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        if (!svc.access().seesAll(p)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, "the official record covers every node: your role sees only some of them");
        }
        String c = VarCurrencies.normalise(ccy);
        LocalDate d = svc.date(date(asOf)).date();
        Map<String, Object> rec = svc.official().index(d, c).orElseThrow(() -> new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no official VaR record of " + d
                + (c.equals(VarDate.USD) ? "" : " in " + c + " (the currencies captured officially: " + svc.props().official().currencies()
                + ", drishti.var.official.currencies)")));
        return withLimitStatus(rec, views.limits());
    }

    /**
     * An official record with each node's limit status (within, near, breach) said by today's rule (drishti.risk.limit-near), from the
     * node's recorded limit use: the record is kept as captured, the status is read with it.
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> withLimitStatus(Map<String, Object> rec, com.ash.drishti.banking.RiskLimits limits) {
        Map<String, Object> out = new java.util.LinkedHashMap<>(rec);
        if (rec.get("nodes") instanceof Map<?, ?> nodes) {
            Map<String, Object> ns = new java.util.LinkedHashMap<>();
            nodes.forEach((k, v) -> {
                if (v instanceof Map<?, ?> n) {
                    Map<String, Object> m = new java.util.LinkedHashMap<>((Map<String, Object>) n);
                    m.put("limitStatus", limits.status(n.get("limitUse") instanceof Number u ? u.doubleValue() : null));
                    ns.put(String.valueOf(k), m);
                } else {
                    ns.put(String.valueOf(k), v);
                }
            });
            out.put("nodes", ns);
        }
        out.put("limitNear", limits.limitNear());
        return out;
    }

    /** Captures a date officially now (the data-load signal does it by itself). Administrators only; says what it did. */
    @PostMapping("/official")
    public Map<String, Object> captureOfficial(AsOf asOf, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        LocalDate d = svc.date(date(asOf)).date();
        return official.capture(d);
    }

    // ------------------------------------------------------------------------------------------------------------------- baskets

    @GetMapping("/baskets")
    public List<Map<String, Object>> baskets(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return svc.saved().baskets(p);
    }

    /**
     * Saves a basket: {@code {"name": "unwind", "title": "Unwind candidates", "scope": "POS:a,b + TRD:c", "sharedWith": ["risk"]}}, or
     * from the sheet, {@code "sheet": {"wholeBank": false, "op": [...], "TRD": [...], ...}} (its lists kept as they are). The same name is
     * the next version; {@code version} is the one the editor opened ({@code 409} when it changed since); {@code owner} names someone
     * else's basket an administrator edits (audited, the owner told in their inbox; anyone else: {@code 404}).
     */
    @PostMapping("/baskets")
    public Map<String, Object> saveBasket(@RequestBody Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireOpen(p, svc.props().kinds().vector());
        return edits.save(p, body);
    }

    @GetMapping("/baskets/{owner}/{name}")
    public Map<String, Object> basket(@PathVariable String owner, @PathVariable String name, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return svc.saved().basket(p, owner + "/" + name)
                .orElseThrow(() -> new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no basket " + owner + "/" + name + " you may read"));
    }

    /**
     * Deletes a basket: its owner deletes their own, an administrator anyone's (VAR_GUIDE.md section 3.5). Someone else's basket is
     * {@code 404} to anyone else, as if it did not exist. {@code reason} (optional, query or body) goes into the audit entry and, when an
     * administrator deletes it, into the owner's inbox; {@code version} (optional) is the version the asker saw: a basket changed since
     * is {@code 409}. Captures that used it keep their scope and members and still open.
     */
    @DeleteMapping("/baskets/{owner}/{name}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteBasket(@PathVariable String owner, @PathVariable String name, @RequestParam(required = false) String reason,
            @RequestParam(required = false) Integer version, @RequestBody(required = false) Map<String, Object> body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        baskets.delete(p, owner, name, reason != null ? reason : body == null ? null : str(body.get("reason")),
                version != null ? version : body == null || num(body.get("version")) == null ? null : num(body.get("version")).intValue());
    }

    /** Deletes one of the caller's own baskets by its name (the CLI's {@code var basket-delete NAME}). */
    @DeleteMapping("/baskets/{name}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteOwnBasket(@PathVariable String name, @RequestParam(required = false) String reason,
            @RequestParam(required = false) Integer version, @RequestBody(required = false) Map<String, Object> body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        deleteBasket(com.ash.drishti.identity.content.ContentDocs.name(p.user()), name, reason, version, body, p);
    }

    /** Every person's baskets, administrators only: owner, name, scope, shared with, created, updated, size; {@code owner} filters. */
    @GetMapping("/admin/baskets")
    public List<Map<String, Object>> allBaskets(@RequestParam(required = false) String owner, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return svc.saved().allBaskets(owner);
    }

    // ------------------------------------------------------------------------------------------------------------------- captures

    /** Captures a scope's VaR now: {@code {"scope": "BASKET:me/x", "note": "before the unwind"}}. */
    @PostMapping("/captures")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> capture(@RequestBody Map<String, Object> body, @RequestParam(required = false) String ccy, AsOf asOf,
            @RequestParam(name = "path", required = false) String route, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        Object c = body.get("ccy") != null ? body.get("ccy") : ccy;
        com.ash.drishti.banking.compute.var.VarLens l = lens(str(body.get("horizon")), str(body.get("method")), num(body.get("confidence")),
                num(body.get("esConfidence")), str(body.get("set")));
        boolean engine = enginePath.engine(route != null ? route : str(body.get("path")));   // R2 (6.6 (6)): the figures from the engine
        return captures.capture(p, scope((String) body.get("scope")), date(asOf), body.get("note") == null ? null : String.valueOf(body.get("note")),
                c == null ? null : String.valueOf(c), l, engine ? captureEngine() : null);
    }

    private static String str(Object o) {
        return o == null || String.valueOf(o).isBlank() ? null : String.valueOf(o);
    }

    private static Double num(Object o) {
        if (o == null || String.valueOf(o).isBlank()) {
            return null;
        }
        try {
            return o instanceof Number n ? n.doubleValue() : Double.parseDouble(String.valueOf(o).replace("%", "").strip());
        } catch (NumberFormatException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "a confidence is a number (0.99 or 99), not '" + o + "'");
        }
    }

    @GetMapping("/captures")
    public List<Map<String, Object>> captures(@RequestParam(required = false) String scope, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireOpen(p, svc.props().kinds().vector());
        return captures.list(p, scope);
    }

    @GetMapping("/captures/{id}")
    public Map<String, Object> capture(@PathVariable String id, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireOpen(p, svc.props().kinds().vector());
        return captures.get(p, id);
    }

    @GetMapping("/captures/{id}/csv")
    public ResponseEntity<String> captureCsv(@PathVariable String id, @RequestParam(required = false) String part,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireOpen(p, svc.props().kinds().vector());
        return ResponseEntity.ok().contentType(new MediaType("text", "csv"))
                .header("Content-Disposition", "attachment; filename=\"" + id + (part == null ? "" : "-" + part) + ".csv\"")
                .body(captures.csv(p, id, part));
    }

    /** A capture as JSON Lines, one row a line keyed as its CSV's header (2.9.4). */
    @GetMapping("/captures/{id}/jsonl")
    public ResponseEntity<String> captureJsonl(@PathVariable String id, @RequestParam(required = false) String part,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireOpen(p, svc.props().kinds().vector());
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(com.ash.drishti.server.dist.JsonlWriter.MEDIA_TYPE))
                .header("Content-Disposition", "attachment; filename=\"" + id + (part == null ? "" : "-" + part) + ".jsonl\"")
                .body(captures.jsonl(p, id, part));
    }

    /** Two captures side by side ({@code a}, {@code b}), or a capture and now ({@code b=now}). */
    @GetMapping("/compare")
    public Map<String, Object> compare(@RequestParam String a, @RequestParam(required = false) String b,
            @RequestParam(name = "path", required = false) String route, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireOpen(p, svc.props().kinds().vector());
        return captures.compare(p, a, b, enginePath.engine(route) ? captureEngine() : null);
    }

    /** A capture's figures on the engine path: the contributions with their parametric columns as {@code GET /scope/contributions} gives them. */
    private VarCaptures.Engine captureEngine() {
        return new VarCaptures.Engine(enginePath, (p, scope, date, ccy, lens) -> {
            if (lens != null) {                                        // through a lens: the engine lists and measures the parts (i9a V1)
                return parts.contributions(p, scope, date, null, null, ccy, lens, note(lens, date), pOn() ? views.parametric() : null, false);
            }
            String node = pOn() ? enginePath.node(p, scope, date, ccy) : null;
            Map<String, Object> answer = enginePath.contributions(p, scope, date, ccy);
            return node == null ? answer : parametricParts(p, answer, node, date, false, null, ccy);
        }, new VarCaptures.Lensed() {
            @Override
            public Map<String, Object> headline(Principal p, String scope, LocalDate date, String ccy, com.ash.drishti.banking.compute.var.VarLens lens) {
                String c = lens.stressed() ? "USD" : ccy;
                return enginePath.node(p, scope, date, c) != null ? enginePath.headline(p, scope, date, c, lens)
                        : parts.scopeHeadline(p, scope, date, ccy, lens, note(lens, date));
            }

            @Override
            public Map<String, Object> path(Principal p, String scope, LocalDate date, String ccy, com.ash.drishti.banking.compute.var.VarLens lens) {
                return parts.path(p, scope, date, 0, 25, ccy, lens, note(lens, date));
            }
        });
    }
}
