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
package com.ash.drishtiplatform.framework.server.modules.host;

import com.ash.drishtiplatform.api.analytics.AggFunction;
import com.ash.drishtiplatform.api.analytics.preview.AggregationPlan;
import com.ash.drishtiplatform.api.analytics.preview.CellKey;
import com.ash.drishtiplatform.api.analytics.preview.Partials;
import com.ash.drishtiplatform.api.analytics.preview.PivotProvider;
import com.ash.drishtiplatform.api.analytics.preview.PivotSourceProvider;
import com.ash.drishtiplatform.api.analytics.preview.PivotView;
import com.ash.drishtiplatform.api.analytics.preview.Viewer;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.BinaryOperator;
import java.util.function.Supplier;

/**
 * The one rule for a module's pivot sources: the pivot engine lists and serves the sources of a module's {@link PivotSourceProvider} only to a
 * person entitled to that module (the access registry decides, as for its menus and cards). Anyone else, nobody signed in, or a server that
 * cannot say, finds them absent: no source in the field list, and a name of one is answered exactly as a name that does not exist. A module's
 * own checks still apply on top; a person who may use the module sees what the module offers, unchanged.
 */
final class ModulePivotSources {

    private ModulePivotSources() {
    }

    /**
     * The module's provider as the pivot engine sees it.
     *
     * @param module   the module that contributed it
     * @param inner    the contribution (already the call guard's view)
     * @param entitled the server's rule "this person may use this module"; a supplier that gives none refuses everyone
     */
    static PivotSourceProvider gate(String module, PivotSourceProvider inner, Supplier<BiPredicate<Principal, String>> entitled) {
        return () -> {
            PivotProvider p = inner.provider();
            return p == null ? null : new Gated(module, p, entitled);
        };
    }

    /** The answer for a source nobody here serves (the pivot engine's own words for it). */
    static DrishtiException absent(String source) {
        return new DrishtiException(ErrorCode.PIVOT_NOT_FOUND, "no pivot source '" + source + "' here: pick a table from the field list "
                + "(GET /api/v1/pivot/sources)");
    }

    /** A module's provider behind the entitlement rule: every question that names a person asks the rule first. */
    record Gated(String module, PivotProvider inner, Supplier<BiPredicate<Principal, String>> entitled) implements PivotProvider {

        boolean may(Viewer v) {
            BiPredicate<Principal, String> rule = entitled == null ? null : entitled.get();
            return rule != null && v != null && v.principal() instanceof Principal p && rule.test(p, module);
        }

        private void require(Viewer v, String source) {
            if (!may(v)) {
                throw absent(source);
            }
        }

        @Override
        public String id() {
            return inner.id();
        }

        @Override
        public boolean serves(String source) {
            return inner.serves(source);
        }

        @Override
        public Map<String, String> sources(Viewer v) {
            return may(v) ? inner.sources(v) : Map.of();
        }

        @Override
        public Catalogue catalogue(Viewer v, String source, String date) {
            require(v, source);
            return inner.catalogue(v, source, date);
        }

        @Override
        public Capabilities capabilities() {
            return inner.capabilities();
        }

        @Override
        public String exactOnly() {
            return inner.exactOnly();
        }

        @Override
        public PivotView prepare(Viewer v, PivotView view) {
            require(v, view == null ? "" : view.source());
            return inner.prepare(v, view);
        }

        @Override
        public BinaryOperator<String> memberNames(Viewer v, String source, String date) {
            require(v, source);
            return inner.memberNames(v, source, date);
        }

        @Override
        public Optional<AggFunction<Object>> nativeFunction(String name, List<String> args) {
            return inner.nativeFunction(name, args);
        }

        @Override
        public String version(Viewer v, String source, String date) {
            require(v, source);
            return inner.version(v, source, date);
        }

        @Override
        public Estimate estimate(Viewer v, AggregationPlan plan) {
            require(v, plan == null ? "" : plan.source());
            return inner.estimate(v, plan);
        }

        @Override
        public Partials evaluate(Viewer v, AggregationPlan plan) {
            require(v, plan == null ? "" : plan.source());
            return inner.evaluate(v, plan);
        }

        @Override
        public Rows drill(Viewer v, AggregationPlan plan, CellKey key, int offset, int limit) {
            require(v, plan == null ? "" : plan.source());
            return inner.drill(v, plan, key, offset, limit);
        }

        @Override
        public Optional<String> scopeOf(Viewer v, AggregationPlan plan, CellKey key) {
            require(v, plan == null ? "" : plan.source());
            return inner.scopeOf(v, plan, key);
        }

        @Override
        public Optional<Cap> cap(String function) {
            return inner.cap(function);
        }
    }
}
