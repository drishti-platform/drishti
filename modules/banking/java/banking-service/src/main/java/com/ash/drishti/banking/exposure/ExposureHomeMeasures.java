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

import com.ash.drishti.kernel.api.security.Principal;
import com.ash.drishti.kernel.api.home.HomeData;
import com.ash.drishti.kernel.api.home.MeasureSource;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import org.springframework.stereotype.Component;

/**
 * What the exposure engine gives a role Home: {@code PFE} (the scope's {@code peakPfe}) as a KPI, and {@code EXPOSURE} by counterparty
 * (the explorer tree's counterparty nodes: {@code peakPfe} and the credit {@code limit}), read as the person, so the views' own rules
 * decide which counterparties and details they see. R2: behind the exposure family switch ({@code exposure.route}) the same figures come
 * from Drishti Risk's {@code ccr} engine through the host ({@link ExposureEnginePath}: the scope's {@code peakPfe}; {@code counterparty-summary}
 * with each counterparty's stored credit limit), the routes proven equal in {@code ExposureSideBySideTest}. TODO(R2): {@link #drivers}
 * needs the engine's what-if overlays.
 */
@Component
final class ExposureHomeMeasures implements MeasureSource {

    private final ExposureService svc;
    private final ExposureViews views;
    private final ExposureEnginePath engine;

    ExposureHomeMeasures(ExposureService svc, ExposureViews views, ExposureEnginePath engine) {
        this.svc = svc;
        this.views = views;
        this.engine = engine;
    }

    /** True when the exposure family's switch sends what reads exposure inside Drishti to the engine. */
    private boolean onEngine() {
        return engine.engine(null);
    }

    @Override
    public String engine() {
        return "exposure";
    }

    @Override
    public List<LimitTable> limitTables() {
        return List.of(new LimitTable("home_exposure", "EXPOSURE", "counterparty", "CPTY"));
    }

    @Override
    public boolean on() {
        return onEngine() ? engine.running() : svc.running();
    }

    private ExposureService.Ask ask(Map<String, Object> args) {
        Object q = args.get("quantile");
        return ExposureService.Ask.of(svc.props(), q == null ? null : String.valueOf(q), null, null, null);
    }

    /** True when the loader holds {@code date}'s exposure paths: a Home asks only these (an empty day opened a ccr session, ~1.4 s each). */
    @Override
    public boolean holds(LocalDate date) {
        return svc.loader().holds(date);
    }

    @Override
    public OptionalDouble kpi(Principal p, String measure, Map<String, Object> args, LocalDate date) {
        if (measure.startsWith("CPTY")) {
            return counted(p, measure, date);
        }
        if (!"PFE".equals(measure)) {
            return OptionalDouble.empty();
        }
        try {
            Object s = args.get("scope");
            String scope = s == null || "firm".equals(s) ? "BANK" : String.valueOf(s);
            if (onEngine()) {
                Object q = args.get("quantile");
                return engine.scope(p, scope, date, new ExposureEnginePath.Measures(q == null ? null : String.valueOf(q), null)).get("peakPfe") instanceof Number n
                        ? OptionalDouble.of(n.doubleValue()) : OptionalDouble.empty();
            }
            return views.scope(p, scope, date, ask(args)).get("peakPfe") instanceof Number n ? OptionalDouble.of(n.doubleValue()) : OptionalDouble.empty();
        } catch (RuntimeException e) {
            return OptionalDouble.empty();
        }
    }

    /**
     * The counterparties the person sees: {@code CPTY}, {@code CPTY_NEAR} (a credit limit, exposure 80% of it or more), {@code CPTY_AT} (95% or more)
     * and {@code CPTY_NOLIMIT} (no limit set); empty when the engine has no counterparty for the date.
     */
    private OptionalDouble counted(Principal p, String measure, LocalDate date) {
        if (!holds(date)) {
            return OptionalDouble.empty();                    // an empty day never opens an engine session
        }
        List<Counterparty> all = counterparties(p, date);
        if (all.isEmpty()) {
            return OptionalDouble.empty();
        }
        java.util.function.Predicate<Counterparty> limited = c -> c.limit != null && c.limit > 0;
        return switch (measure) {
            case "CPTY" -> OptionalDouble.of(all.size());
            case "CPTY_NEAR" -> OptionalDouble.of(all.stream().filter(limited).filter(c -> c.value / c.limit >= 0.8).count());
            case "CPTY_AT" -> OptionalDouble.of(all.stream().filter(limited).filter(c -> c.value / c.limit >= 0.95).count());
            case "CPTY_NOLIMIT" -> OptionalDouble.of(all.stream().filter(limited.negate()).count());
            default -> OptionalDouble.empty();
        };
    }

    @Override
    public List<HomeData.MeasureValue> values(Principal p, String measure, String subjectKind, LocalDate date) {
        List<HomeData.MeasureValue> out = new ArrayList<>();
        if ("EXPOSURE".equals(measure) && "counterparty".equals(subjectKind)) {
            for (Counterparty c : counterparties(p, date)) {
                out.add(new HomeData.MeasureValue(subjectKind, c.id, measure, c.value));
            }
        }
        return out;
    }

    @Override
    public List<HomeData.LimitRow> limits(Principal p, String measure, String subjectKind, LocalDate date) {
        List<HomeData.LimitRow> out = new ArrayList<>();
        if ("EXPOSURE".equals(measure) && "counterparty".equals(subjectKind)) {
            for (Counterparty c : counterparties(p, date)) {
                out.add(new HomeData.LimitRow(c.id, c.value, c.limit));
            }
        }
        return out;
    }

    private record Counterparty(String id, double value, Double limit) {}

    @SuppressWarnings("unchecked")
    private List<Counterparty> counterparties(Principal p, LocalDate date) {
        List<Counterparty> out = new ArrayList<>();
        if (onEngine()) {
            try {
                for (Map<String, Object> c : engine.counterparties(p, date, new ExposureEnginePath.Measures(null, null))) {
                    out.add(new Counterparty(String.valueOf(c.get("id")), ((Number) c.get("peakPfe")).doubleValue(),
                            c.get("limit") instanceof Number n ? n.doubleValue() : null));
                }
            } catch (RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger(ExposureHomeMeasures.class).warn("role Home exposure from the ccr engine: {}", e.toString());
                return List.of();
            }
            return out;
        }
        try {
            Map<String, Object> tree = views.tree(p, date, ask(Map.of()));
            for (Object g : tree.get("groups") instanceof List<?> gs ? gs : List.of()) {
                for (Object c : ((Map<String, Object>) g).get("children") instanceof List<?> cs ? cs : List.of()) {
                    Map<String, Object> cp = (Map<String, Object>) c;
                    if (cp.get("peakPfe") instanceof Number v) {
                        Object l = cp.get("limit") instanceof Map<?, ?> m ? m.get("limit") : cp.get("limit");
                        out.add(new Counterparty(String.valueOf(cp.get("id")), v.doubleValue(), l instanceof Number n ? n.doubleValue() : null));
                    }
                }
            }
        } catch (RuntimeException e) {
            return List.of();
        }
        return out;
    }
}
