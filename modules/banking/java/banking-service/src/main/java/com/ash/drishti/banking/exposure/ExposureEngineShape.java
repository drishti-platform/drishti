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
package com.ash.drishti.banking.exposure;

import com.ash.drishti.banking.compute.ccr.CsaTerms;
import com.ash.drishti.banking.compute.ccr.ExposureGrid;
import com.ash.drishti.banking.compute.ccr.ExposureMath;
import com.ash.drishti.kernel.api.security.Principal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The one shaper of the exposure engine path's {@code /scope} answer: every key of the in-tree answer ({@link ExposureViews#scope},
 * {@link ExposureExplorer#augment}, {@link ExposureViews#provenance}) the engine's tables do not carry, written from what the host knows of
 * the date (its reference: the run's record, the netting sets' CSA terms, flags, counterparties and legal entities, the stored credit limits,
 * the intake) over the engine's figures. A key whose source is neither (the paths' per-path collateral, the in-tree membership digest, the
 * rows hidden from the viewer) is present and null, never invented (i9a F3).
 */
final class ExposureEngineShape {

    private final ExposureService es;
    private final ExposureViews views;
    private final ExposureLoader.ExposureReference ref;

    ExposureEngineShape(ExposureService es, ExposureViews views, ExposureLoader.ExposureReference ref) {
        this.es = es;
        this.views = views;
        this.ref = ref;
    }

    /**
     * The in-tree keys of a scope's answer: {@code ancestors}, a counterparty's {@code limit}, a netting set's whole {@code collateral}
     * block, {@code byNettingSet} (empty where in-tree is), and the rest of {@code provenance}.
     *
     * @param kind the scope's kind and {@code id} its id (the engine's scope-resolution)
     * @param bySet the engine's exposure-by-netting-set rows (null when it answered none)
     * @param atLimit the peak PFE at the limit's confidence (the engine's, NaN when it holds none: the answer's own is used, as in-tree)
     */
    void scope(Principal p, String kind, String id, List<Map<String, Object>> bySet, ExposureService.Ask ask, double atLimit, long computeMs,
            Map<String, Object> out) {
        ExposureDate d = ref.date();
        List<Map<String, Object>> up = new ArrayList<>();
        if (!"bank".equals(kind)) {
            up.add(node("BANK", "Bank", "bank"));
        }
        String set = "trade".equals(kind) && bySet != null && !bySet.isEmpty() ? String.valueOf(bySet.get(0).get("NETTING_SET"))
                : "netting-set".equals(kind) ? id : null;
        ExposureDate.Known k = set == null ? null : d.known().get(set);
        if (kind != null) {
            switch (kind) {
                case "netting-set", "trade" -> {
                    if (k != null) {
                        up.add(node("LE:" + k.legalEntity(), k.legalEntity(), "legal-entity"));
                        up.add(node("CPTY:" + k.counterparty(), es.name(d, k.counterparty(), p), "counterparty"));
                        if ("trade".equals(kind)) {
                            up.add(node("NSET:" + set, set, "netting-set"));
                        }
                    }
                    if ("netting-set".equals(kind) && out.get("collateral") instanceof Map<?, ?> c) {
                        out.put("collateral", collateral(castMap(c), id, ask, out));
                    }
                }
                case "counterparty" -> {
                    String le = home(id);
                    if (le != null) {
                        up.add(node("LE:" + le, le, "legal-entity"));
                    }
                    double used = Double.isNaN(atLimit) && out.get("peakPfeExact") instanceof Number n ? n.doubleValue() : atLimit;
                    out.put("limit", views.limit(d, id, used));
                }
                default -> {
                    // the bank, a legal entity, a group, an ad-hoc scope: the bank above it
                }
            }
        }
        out.put("ancestors", up);
        out.putIfAbsent("byNettingSet", List.of());                     // as in-tree: one netting set, or a viewer without its details
        if (out.get("provenance") instanceof Map<?, ?> pv) {
            out.put("provenance", provenance(castMap(pv), p, bySet, ask, out, computeMs));
        }
    }

    /** The legal entity a counterparty's netting sets are mostly booked in, by trades (as {@link ExposureExplorer#homeLegalEntity}). */
    private String home(String counterparty) {
        Map<String, Integer> n = new HashMap<>();
        for (ExposureDate.Known x : ref.date().known().values()) {
            if (counterparty != null && counterparty.equals(x.counterparty()) && x.legalEntity() != null) {
                n.merge(x.legalEntity(), x.members(), Integer::sum);
            }
        }
        return n.entrySet().stream().max((x, y) -> x.getValue().equals(y.getValue()) ? y.getKey().compareTo(x.getKey())
                : Integer.compare(x.getValue(), y.getValue())).map(Map.Entry::getKey).orElse(null);
    }

    /** The engine's collateral block with the in-tree keys the reference holds (CSA words, look-back, model, the peak date's EE). */
    private Map<String, Object> collateral(Map<String, Object> engine, String set, ExposureService.Ask ask, Map<String, Object> out) {
        CsaTerms c = ref.terms().getOrDefault(set, CsaTerms.NONE);
        List<String> flags = ref.flags().getOrDefault(set, List.of());
        Object lookback = ref.run().get("LOOKBACK_DAYS");
        Map<String, Object> m = new LinkedHashMap<>(engine);
        m.put("label", ExposureExplorer.csaLabel(c));
        m.put("mtaUs", Math.round(c.mtaUs()));
        m.put("rounding", Math.round(c.rounding()));
        m.put("frequencyDays", c.present() ? c.frequencyDays() : null);
        m.put("effectiveMporDays", c.present() ? c.mporDays() + c.frequencyDays() - 1 : null);
        m.put("lookbackDays", lookback);
        m.put("mporMismatch", flags.contains("MPOR_MISMATCH"));
        m.put("lookbackUsed", "the run's look-back of " + lookback + " business days"
                + (flags.contains("MPOR_MISMATCH") ? " (the CSA's margin period differs: flagged MPOR_MISMATCH)" : ""));
        m.put("model", ExposureMath.Model.of(ask.collateral()).text());
        List<String> noLookback = new ArrayList<>();
        ExposureGrid g = ref.grid();
        for (int i = 0; i < g.primaryCount(); i++) {
            if (g.lookbackFor(g.primaryAt(i)) < 0) {
                noLookback.add(g.tenor(g.primaryAt(i)));
            }
        }
        m.put("todaysCollateralAt", noLookback);
        Map<String, Object> at = new LinkedHashMap<>();                 // the peak PFE date's EE with and without collateral, the engine's
        Object peak = out.get("peakPfeDate");
        Map<String, Object> row = null;
        if (peak != null && out.get("profile") instanceof List<?> rows) {
            for (Object r : rows) {
                if (r instanceof Map<?, ?> x && peak.equals(x.get("date"))) {
                    row = castMap(x);
                    break;
                }
            }
        }
        at.put("tenor", row == null ? null : row.get("tenor"));
        at.put("date", peak);
        at.put("ee", row == null ? null : row.get("ee"));
        at.put("eeUncoll", row == null ? null : row.get("eeUncoll"));
        at.put("collateralMean", null);                                 // the paths' collateral mean: not read on the engine path
        double ee = row != null && row.get("eeExact") instanceof Number n ? n.doubleValue() : Double.NaN;
        double un = row != null && row.get("eeUncollExact") instanceof Number n ? n.doubleValue() : Double.NaN;
        at.put("benefit", Double.isNaN(ee) || Double.isNaN(un) ? null : un > 0 ? 1 - ee / un : 0.0);
        m.put("atPeak", at);
        return m;
    }

    /** The in-tree provenance's keys over the part the engine's tables state ({@code engine}: scope, trades, run, paths, grid, netting sets). */
    private Map<String, Object> provenance(Map<String, Object> engine, Principal p, List<Map<String, Object>> bySet, ExposureService.Ask ask,
            Map<String, Object> out, long computeMs) {
        ExposureDate d = ref.date();
        Map<String, Object> run = ref.run();
        Map<String, Object> m = new LinkedHashMap<>(engine);
        m.putIfAbsent("resolved", null);                                // the engine's scope-resolution NOTES (null: an engine without them)
        m.putIfAbsent("unknown", null);                                 // and its UNKNOWN
        int partial = 0;
        if (bySet != null) {
            for (Map<String, Object> r : bySet) {
                partial += Boolean.TRUE.equals(r.get("PARTIAL")) ? 1 : 0;
            }
        }
        m.put("wholeSets", bySet == null ? null : bySet.size() - partial);
        m.put("partialSets", bySet == null ? null : partial);
        m.put("hiddenSets", null);                                      // the engine answers the viewer's rows only (row rules): not counted
        m.put("hiddenTrades", null);
        m.put("model", run.get("MODEL"));
        m.put("modelVersion", run.get("MODEL_VERSION"));
        m.put("seed", run.get("SEED"));
        m.put("calibration", run.get("CALIBRATION"));
        m.put("valueBasis", run.get("VALUE_BASIS"));
        m.put("precision", run.get("PRECISION"));
        m.put("lookbackDays", run.get("LOOKBACK_DAYS"));
        Map<String, Object> intake = d.intake() == null || d.intake().isEmpty() ? ExposureIntake.notRead() : d.intake();   // engine path: not read on the host
        m.put("inputs", d.inputs(run.get("RUN_ID"), run.get("BATCH_ID")));        // the engine's run: no in-tree book on this path
        m.put("intake", intake);
        m.put("failedTrades", intake.get("failed"));
        m.put("proxiedTrades", intake.get("proxied"));
        List<String> warnings = new ArrayList<>(d.warnings());
        warnings.addAll(es.loader().warnings().values());
        m.put("warnings", warnings);
        Object paths = m.get("paths");
        m.put("method", "Monte Carlo post-processing (EXPOSURE_GUIDE.md section 18): netting per path, " + ask.collateral() + " collateral, PFE "
                + (es.props().rule() == ExposureMath.Rule.KTH ? "the ceil(P q)-th smallest of " + paths + " paths" : "interpolated")
                + ", EPE and EEPE over min(1 year, the longest maturity) = " + out.get("horizonYears") + " years");
        m.put("contributions", "PFE: the " + es.props().contributionWindow() + " paths around the quantile at the peak date, scaled to add up "
                + "to the peak; EE and EPE: each part's mean (Euler)");
        m.put("engine", "ccr engine (" + com.ash.drishti.common.Branding.current().feature("Risk") + ")");
        m.put("view", p == null || es.access().levels(p).isEmpty() ? "every counterparty at trades level"
                : "restricted by access level (the engine answers the netting sets your levels let you see)");
        m.put("tier", "ccr engine's book of the date");
        m.put("membershipHash", null);                                  // the in-tree membership digest: not read on the engine path
        m.put("computedAt", Instant.now().toString());
        m.put("computeMs", computeMs);
        m.put("cache", "engine");
        m.put("loadedMs", d.loadMs());
        return m;
    }

    private static Map<String, Object> node(String scope, String label, String kind) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("scope", scope);
        m.put("label", label);
        m.put("kind", kind);
        return m;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Map<?, ?> m) {
        return (Map<String, Object>) m;
    }
}
