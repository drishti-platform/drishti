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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Admin → Compute → Functions: every function of the catalogue with its state, its pool and its counters, and the two actions an administrator
 * has (switch a function on again, run a pack's package check again). What a caller never sees (the source of a function, its pool) is shown
 * here only. Holds nothing of its own.
 */
public final class FunctionsAdmin {

    /** The words a switched-off function's reason starts with ({@link RunRules}). */
    private static final String SWITCHED_OFF = "switched off after";

    private final FunctionCatalogue catalogue;
    private final PythonFunctions python;

    public FunctionsAdmin(FunctionCatalogue catalogue, PythonFunctions python) {
        this.catalogue = catalogue;
        this.python = python;
    }

    /** One row per function, sorted by reference. */
    public List<Map<String, Object>> rows() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (FunctionInfo f : catalogue.list().stream().sorted(Comparator.comparing(FunctionInfo::ref)).toList()) {
            out.add(row(f));
        }
        return out;
    }

    /** The row of one function, empty map when the reference is unknown. */
    public Map<String, Object> row(String ref) {
        return catalogue.info(ref).map(this::row).orElse(Map.of());
    }

    private Map<String, Object> row(FunctionInfo f) {
        String source = catalogue.kindOf(f.ref()).orElse("");
        FunctionStats.Row s = catalogue.stats().row(f.ref());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ref", f.ref());
        m.put("owner", f.owner());
        m.put("source", source);
        int at = f.ref().indexOf('@');
        m.put("version", at < 0 ? "" : f.ref().substring(at + 1));
        m.put("pool", catalogue.poolOf(f.ref()).orElse("python".equals(source) ? "" : f.owner()));
        m.put("state", f.state().name());
        m.put("reason", f.reason());
        m.put("pure", f.pure());
        m.put("mergeable", f.mergeable());
        m.put("result", f.result());
        m.put("calls", s.calls());
        m.put("failures", s.failures());
        m.put("retries", s.retries());
        m.put("p50", s.p50());
        m.put("p95", s.p95());
        m.put("lastError", s.lastError());
        m.put("lastErrorAt", s.lastErrorAt() == null ? null : s.lastErrorAt().toString());
        m.put("lastCallAt", s.lastCallAt() == null ? null : s.lastCallAt().toString());
        m.put("switchedOff", f.reason() != null && f.reason().startsWith(SWITCHED_OFF));
        return m;
    }

    /** Switches a function on again; true when it was switched off. */
    public boolean clear(String ref) {
        return catalogue.clear(ref);
    }

    /** Runs a pack's package check again and registers its functions anew; false when the pack declares no functions. */
    public boolean recheck(String pack) {
        return python.recheck(pack);
    }
}
