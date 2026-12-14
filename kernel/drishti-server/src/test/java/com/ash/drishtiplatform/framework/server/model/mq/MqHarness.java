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
package com.ash.drishtiplatform.framework.server.model.mq;

import com.ash.drishtiplatform.framework.server.analytics.host.query.Layers;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryService;
import com.ash.drishtiplatform.framework.server.analytics.items.Tables;
import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.model.dataset.Masks;
import com.ash.drishtiplatform.framework.server.model.layer.DatasetDefParser;
import com.ash.drishtiplatform.framework.server.model.layer.Flattener;
import com.ash.drishtiplatform.framework.server.model.layer.ModelChecker;
import com.ash.drishtiplatform.framework.server.model.layer.ModelDef;
import com.ash.drishtiplatform.framework.server.model.layer.ModelDefParser;
import com.ash.drishtiplatform.framework.server.model.layer.ResolvedDataset;
import com.ash.drishtiplatform.framework.server.security.UserAttributes;
import com.ash.drishtiplatform.rachana.el.BusinessCalendar;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Binds models to readers over an engine without the server: what the catalogue and the dataset service do in the server (the caller's masks as
 * {@code drishti.security} would give them: a column listed as masked is {@code •••} without the raw power), in a few lines for the tests.
 */
public final class MqHarness {

    public record Reader(String user, boolean raw, String desk, List<String> roles) {}

    public static final Reader RITA = new Reader("rita", true, "", List.of("risk"));
    public static final Reader ANN = new Reader("ann", false, "", List.of("analyst"));

    public static Reader deskHead(String desk) {
        return new Reader("hana", true, desk, List.of("desk-head"));
    }

    /** A quoted list as a query writes it: {@code ["a", "b"]}. */
    public static String list(List<String> names) {
        return "[" + String.join(", ", names.stream().map(n -> "\"" + n + "\"").toList()) + "]";
    }

    private final QueryService service;
    private final LocalDate today;

    public MqHarness(QueryService service, LocalDate today) {
        this.service = service;
        this.today = today;
    }

    /** A model over {@code rachana: 2} datasets given by their YAML, checked (no error may be left). */
    public static ModelView model(String modelYaml, String... datasetYamls) {
        ModelDefParser.Result r = Tables.modelDef(modelYaml);
        if (!r.ok()) {
            throw new IllegalArgumentException(r.problems().toString());
        }
        Map<String, ResolvedDataset> byName = new LinkedHashMap<>();
        for (String y : datasetYamls) {
            DatasetDefParser.Result d = Tables.tableDef(y);
            if (!d.ok()) {
                throw new IllegalArgumentException(d.problems().toString());
            }
            byName.put(d.dataset().name(), ResolvedDataset.of(d.dataset()));
        }
        Map<String, ResolvedDataset> resolved = new LinkedHashMap<>();
        for (ModelDef.Use u : r.model().datasets().values()) {
            resolved.put(u.alias(), byName.get(u.dataset()));
        }
        var problems = ModelChecker.check(r.model(), resolved).stream().filter(com.ash.drishtiplatform.framework.server.model.dataset.DatasetParser.Problem::error).toList();
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException(problems.toString());
        }
        Flattener.Flat flat = Flattener.flatten(r.model(), resolved);
        return new ModelView("m:" + r.model().name(), Layers.key("m:" + r.model().name()), "h1", r.model(), flat.dataset(), resolved, flat.unbuilt(), false);
    }

    /**
     * As {@link #model(String, String...)}, with {@code extends} chains folded (a base is one of the given datasets, by name) and the pack kinds a
     * {@code related()} column reads.
     */
    public static ModelView model(String modelYaml, java.util.function.Function<String, java.util.Optional<com.ash.drishtiplatform.framework.server.model.layer.DatasetDef>> kinds, String... datasetYamls) {
        ModelDefParser.Result r = Tables.modelDef(modelYaml);
        if (!r.ok()) {
            throw new IllegalArgumentException(r.problems().toString());
        }
        Map<String, com.ash.drishtiplatform.framework.server.model.layer.DatasetDef> byName = new LinkedHashMap<>();
        for (DatasetDefParser.Result d : Tables.tableDefs(datasetYamls)) {          // migrated together: a narrowing reads its base
            if (!d.ok()) {
                throw new IllegalArgumentException(d.problems().toString());
            }
            byName.put(d.dataset().name(), d.dataset());
        }
        Map<String, ResolvedDataset> resolved = new LinkedHashMap<>();
        java.util.List<com.ash.drishtiplatform.framework.server.model.dataset.DatasetParser.Problem> problems = new java.util.ArrayList<>();
        for (ModelDef.Use u : r.model().datasets().values()) {
            resolved.put(u.alias(), fold(byName.get(u.dataset()), byName, kinds, problems));
        }
        problems.addAll(ModelChecker.check(r.model(), resolved, kinds).stream().filter(com.ash.drishtiplatform.framework.server.model.dataset.DatasetParser.Problem::error).toList());
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException(problems.toString());
        }
        Flattener.Flat flat = Flattener.flatten(r.model(), resolved, kinds);
        return new ModelView("m:" + r.model().name(), Layers.key("m:" + r.model().name()), "h1", r.model(), flat.dataset(), resolved, flat.unbuilt(), false);
    }

    private static ResolvedDataset fold(com.ash.drishtiplatform.framework.server.model.layer.DatasetDef d, Map<String, com.ash.drishtiplatform.framework.server.model.layer.DatasetDef> byName,
            java.util.function.Function<String, java.util.Optional<com.ash.drishtiplatform.framework.server.model.layer.DatasetDef>> kinds,
            java.util.List<com.ash.drishtiplatform.framework.server.model.dataset.DatasetParser.Problem> problems) {
        if (d.extendsRef() == null) {
            return ResolvedDataset.of(d);
        }
        String base = d.extendsRef().contains("@") ? d.extendsRef().substring(0, d.extendsRef().indexOf('@')) : d.extendsRef();
        com.ash.drishtiplatform.framework.server.model.layer.DatasetDef b = byName.get(base);
        problems.addAll(com.ash.drishtiplatform.framework.server.model.layer.Derivations.check(d, b, kinds));
        return ResolvedDataset.extend(d, fold(b, byName, kinds, problems));
    }

    public static Masks masks(Dataset ds, boolean raw) {
        return (t, c) -> !raw && (ds.security().masked().contains(c) || ds.security().masked().contains(t + "." + c));
    }

    public QueryCaller caller(Dataset ds, Reader who) {
        return new QueryCaller(who.user(), Set.copyOf(who.roles()), true, UserAttributes.of(who.user(), who.roles(), who.desk(), null), masks(ds, who.raw()));
    }

    /** The model bound to a reader: requests run through the engine as them, against the given loaded key (old and new paths share layers when they share it). */
    public MqBound bind(ModelView v, Reader who, String key) {
        QueryCaller c = caller(v.flat(), who);
        MqValidator.Context ctx = new MqValidator.Context(c.masks(), c.roles(), c.attributes(), true, today, BusinessCalendar.of("WEEKENDS"));
        return new MqBound(v, (ds, q, explain) -> service.query(new LoadedDataset(key, Layers.key(key), ds, "h|" + ds.measures().values().stream().map(m -> m.name() + "=" + m.expr()).toList()), q, caller(ds, who), explain), ctx);
    }
}
