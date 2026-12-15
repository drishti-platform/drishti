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
package com.ash.drishtiplatform.framework.compute.functions;

import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.api.engine.Health;
import com.ash.drishtiplatform.api.kernel.health.HealthFigures;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The health figure {@code functions}: one row per pack that declares Python functions (UP, or DEGRADED with one reason per function that is
 * off: a manifest problem, a missing package, a switch-off), the derived {@code fn-*} pools, and {@code degraded}, the reasons of every
 * DEGRADED row (the health answer turns DEGRADED when it is not empty). Compute off is not a fault: every row is UP, with the words.
 * Engine functions are reported by their engine's own health. Built from what the catalogue knows; nothing is probed.
 */
public final class FunctionsHealth implements HealthFigures {

    private static final String COMPUTE_OFF = "compute is off (compute.enabled)";

    private final FunctionCatalogue catalogue;
    private final ComputeService compute;
    private final Clock clock;

    public FunctionsHealth(FunctionCatalogue catalogue, ComputeService compute, Clock clock) {
        this.catalogue = catalogue;
        this.compute = compute;
        this.clock = clock;
    }

    @Override
    public String key() {
        return "functions";
    }

    @Override
    public Object value() {
        boolean on = compute.enabled();
        List<Map<String, Object>> packs = new ArrayList<>();
        List<String> degraded = new ArrayList<>();
        for (Map.Entry<String, List<FunctionInfo>> e : byPack().entrySet()) {
            List<String> reasons = reasons(on, e.getValue());
            boolean bad = on && !reasons.isEmpty();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("pack", e.getKey());
            row.put("status", (bad ? Health.State.DEGRADED : Health.State.UP).name());
            row.put("functions", e.getValue().size());
            row.put("on", (int) e.getValue().stream().filter(f -> f.state() == FunctionInfo.State.AVAILABLE).count());
            row.put("reasons", reasons);
            packs.add(row);
            if (bad) {
                degraded.addAll(reasons);
            }
        }
        List<Map<String, Object>> pools = new ArrayList<>();
        for (Map<String, Object> p : compute.poolStats("fn-")) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("name", p.get("name"));
            r.put("state", p.get("state"));
            r.put("words", p.get("words"));
            r.put("exits", p.get("exits"));
            r.put("lastExit", p.get("lastExit"));
            pools.add(r);
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("compute", on ? "on" : "off");
        m.put("packs", packs);
        m.put("pools", pools);
        m.put("degraded", degraded);
        return m;
    }

    /** The verdict of one pack, the same as its row (UP for a pack with no functions). */
    public Health ofPack(String pack) {
        List<FunctionInfo> fns = byPack().get(pack);
        boolean on = compute.enabled();
        List<String> reasons = fns == null ? List.of() : reasons(on, fns);
        return on && !reasons.isEmpty() ? Health.degraded(clock.instant(), reasons) : Health.up(clock.instant());
    }

    private static List<String> reasons(boolean computeOn, List<FunctionInfo> fns) {
        if (!computeOn) {
            return List.of(COMPUTE_OFF);
        }
        List<String> out = new ArrayList<>();
        for (FunctionInfo f : fns) {
            if (f.state() == FunctionInfo.State.OFF) {
                out.add(f.ref() + ": " + f.reason());
            }
        }
        return out;
    }

    /** The Python source's functions by pack, in pack and reference order. */
    private Map<String, List<FunctionInfo>> byPack() {
        Map<String, List<FunctionInfo>> by = new TreeMap<>();
        for (FunctionInfo f : catalogue.list()) {
            if (catalogue.kindOf(f.ref()).filter("python"::equals).isPresent()) {
                by.computeIfAbsent(f.owner(), k -> new ArrayList<>()).add(f);
            }
        }
        return by;
    }
}
