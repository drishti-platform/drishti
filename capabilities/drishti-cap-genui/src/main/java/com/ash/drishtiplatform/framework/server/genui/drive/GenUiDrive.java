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
package com.ash.drishtiplatform.framework.server.genui.drive;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.genui.GenUiActions;
import com.ash.drishtiplatform.framework.server.genui.GenUiAppFolder;
import com.ash.drishtiplatform.framework.server.genui.GenUiApps;
import com.ash.drishtiplatform.framework.server.genui.GenUiAudit;
import com.ash.drishtiplatform.framework.server.genui.GenUiData;
import com.ash.drishtiplatform.framework.server.genui.GenUiException;
import com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * A driven session of an application (scope {@code genui:drive}; the server side of {@code drive_app} and {@code test_app}): an agent or a
 * person opens a version they may see (their draft, a proposed version they may review, the approved one, or a promoted one) and gets what a
 * runner needs to take its scenarios, and nothing more:
 * <ul>
 *   <li>its files and capability, and each scenario read in the one format ({@link GenUiScenario}) with its problems;</li>
 *   <li>the synthetic rows of each table it reads that is offered to the caller ({@link GenUiSynthetic}: made from the contracts' samples,
 *   never read from a lake); a table not offered is named, never filled: a driven session never widens what the caller sees;</li>
 *   <li>every write as a dry run only ({@link GenUiActions#drivenCall}: the checks of the call against the contract and the form, never the
 *   front door, never a submit), and only for an action the application lists.</li>
 * </ul>
 * Each call is one access-log event naming the application, version and outcome; never a row, never a value.
 */
public final class GenUiDrive {

    /** The scope a token needs for a driven session (the routes are listed under it in the token scopes). */
    public static final String SCOPE = "genui:drive";

    /** A version opened for driving: its files (without the lock), its capability, where it came from. */
    record Opened(String app, String version, Map<String, String> files, GenUiAppFolder.Capability capability, String source) {}

    private final GenUiApps apps;
    private final Optional<GenUiPromoted> promoted;
    private final GenUiData data;
    private final GenUiSynthetic.Samples samples;
    private final GenUiActions actions;
    private final GenUiAudit audit;

    public GenUiDrive(GenUiApps apps, GenUiPromoted promoted, GenUiData data, GenUiSynthetic.Samples samples, GenUiActions actions, GenUiAudit audit) {
        this.apps = apps;
        this.promoted = Optional.ofNullable(promoted);
        this.data = data;
        this.samples = samples == null ? GenUiSynthetic.Samples.NONE : samples;
        this.actions = actions;
        this.audit = audit;
    }

    /**
     * The session's material: {@code {app, version, source, driven: true, dry_run: true, files, capability, scenarios[], data: {table: ..},
     * not_offered[]}}.
     */
    public Map<String, Object> open(Principal who, String app, String version) {
        Opened o = opened(who, app, version);
        Map<String, GenUiData.Table> offered = new TreeMap<>();
        for (GenUiData.Table t : data.tables(who)) {
            offered.put(t.name(), t);
        }
        Map<String, Object> tables = new LinkedHashMap<>();
        List<String> notOffered = new ArrayList<>();
        for (String name : o.capability().tables()) {
            GenUiData.Table t = offered.get(name);
            if (t == null) {
                notOffered.add(name);
            } else {
                tables.put(name, GenUiSynthetic.table(t, samples.of(who, name), GenUiSynthetic.ROWS));
            }
        }
        List<Map<String, Object>> scenarios = new ArrayList<>();
        o.files().forEach((path, text) -> {
            if (path.startsWith("tests/") && path.endsWith(".scenario.yaml")) {
                scenarios.add(GenUiScenario.read(path, text).toMap());
            }
        });
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("app", o.app());
        out.put("version", o.version());
        out.put("source", o.source());
        out.put("driven", true);
        out.put("dry_run", true);
        out.put("files", o.files());
        out.put("capability", o.capability().toMap());
        out.put("scenarios", scenarios);
        out.put("data", tables);
        out.put("not_offered", notOffered);
        audit.app(who, "genui.app.drive", o.app(), "version=" + o.version() + " source=" + o.source() + " tables=" + tables.size() + " not-offered="
                + notOffered.size() + " scenarios=" + scenarios.size(), false);
        return out;
    }

    /** A write of the driven session: always a dry run of the checks only, for an action the application lists. */
    public Map<String, Object> action(Principal who, String app, String version, String action, JsonNode body) {
        Opened o = opened(who, app, version);
        if (!o.capability().actions().contains(action)) {
            throw new GenUiException(404, "DRS-404", "the application does not list the action " + action);
        }
        Map<String, Object> out = new LinkedHashMap<>(actions.drivenCall(who, action, body));
        out.put("app", o.app());
        out.put("version", o.version());
        return out;
    }

    /** A stored version the caller may see, else the promoted application of that name and version they may open; else not found. */
    Opened opened(Principal who, String app, String version) {
        Optional<GenUiApps.Version> v = apps.get(who, app, version);
        if (v.isPresent()) {
            return new Opened(v.get().app(), v.get().hash(), apps.filesFor(who, v.get()), v.get().capability(), v.get().state());
        }
        if (GenUiApps.plausible(app, null) && apps.approvedHash(app) != null) {       // the site's own approved version rules (GB promote 4)
            throw GenUiException.notFound("version");
        }
        return promoted.flatMap(p -> p.open(who, app).filter(a -> a.version().equals(version))
                        .map(a -> new Opened(a.name(), a.version(), p.filesFor(who, a), a.capability(), "module " + a.module())))
                .orElseThrow(() -> GenUiException.notFound("version"));
    }
}
