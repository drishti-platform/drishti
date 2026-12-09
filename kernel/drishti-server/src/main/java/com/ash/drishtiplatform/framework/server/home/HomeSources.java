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
package com.ash.drishtiplatform.framework.server.home;

import com.ash.drishtiplatform.api.extension.Extensions;
import com.ash.drishtiplatform.api.kernel.api.home.HomeTable;
import com.ash.drishtiplatform.api.kernel.api.home.MeasureSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Where the Homes find what modules contribute: the sources and tables of the server's own context, then those of the loaded modules (the
 * registration bridge keeps them in {@link Extensions} while a module is on, so they come and go with it). A module's object is looked up at
 * the moment it is needed, never kept.
 */
final class HomeSources {

    private HomeSources() {}

    /** The source of an engine: the server's own first, then a loaded module's; {@code null} when there is none. */
    static MeasureSource find(Map<String, MeasureSource> own, String engine) {
        MeasureSource s = own.get(engine);
        if (s != null) {
            return new Held(s);
        }
        for (MeasureSource m : Extensions.of(MeasureSource.class)) {
            if (m.engine().equals(engine)) {
                return new Held(m);
            }
        }
        return null;
    }

    /** Every source there is now. */
    static List<MeasureSource> all(Map<String, MeasureSource> own) {
        List<MeasureSource> out = new ArrayList<>();
        own.values().forEach(m -> out.add(new Held(m)));
        Extensions.of(MeasureSource.class).stream().filter(m -> !own.containsKey(m.engine())).forEach(m -> out.add(new Held(m)));
        return out;
    }

    /**
     * The one way a Home asks a source (VaR, exposure, any module's): only dates its engine's inputs hold ({@link MeasureSource#holds});
     * a date nobody holds answers nothing without asking the engine (no session opened for an empty day).
     */
    record Held(MeasureSource source) implements MeasureSource {

        @Override
        public String engine() {
            return source.engine();
        }

        @Override
        public boolean on() {
            return source.on();
        }

        @Override
        public boolean holds(java.time.LocalDate date) {
            return date == null || source.holds(date);
        }

        @Override
        public java.util.OptionalDouble kpi(com.ash.drishtiplatform.api.kernel.api.security.Principal p, String measure, Map<String, Object> args,
                java.time.LocalDate date) {
            return holds(date) ? source.kpi(p, measure, args, date) : java.util.OptionalDouble.empty();
        }

        @Override
        public List<com.ash.drishtiplatform.api.kernel.api.home.HomeData.MeasureValue> values(com.ash.drishtiplatform.api.kernel.api.security.Principal p, String measure,
                String subjectKind, java.time.LocalDate date) {
            return holds(date) ? source.values(p, measure, subjectKind, date) : List.of();
        }

        @Override
        public List<LimitTable> limitTables() {
            return source.limitTables();
        }

        @Override
        public List<com.ash.drishtiplatform.api.kernel.api.home.HomeData.LimitRow> limits(com.ash.drishtiplatform.api.kernel.api.security.Principal p, String measure,
                String subjectKind, java.time.LocalDate date) {
            return holds(date) ? source.limits(p, measure, subjectKind, date) : List.of();
        }

        @Override
        public List<com.ash.drishtiplatform.api.kernel.api.home.HomeData.Driver> drivers(com.ash.drishtiplatform.api.kernel.api.security.Principal p, String measure,
                String subjectKind, String subject, java.time.LocalDate then, java.time.LocalDate now, List<String> groups) {
            return holds(then) && holds(now) ? source.drivers(p, measure, subjectKind, subject, then, now, groups) : List.of();
        }
    }

    /** The table of a name: the server's own beans first, then a loaded module's. */
    static HomeTable table(Map<String, HomeTable> own, String name) {
        HomeTable t = own.get(name);
        if (t != null) {
            return t;
        }
        for (HomeTable m : Extensions.of(HomeTable.class)) {
            if (m.name().equals(name)) {
                return m;
            }
        }
        return null;
    }
}
