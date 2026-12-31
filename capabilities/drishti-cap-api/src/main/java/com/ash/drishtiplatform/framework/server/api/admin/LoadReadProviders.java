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
package com.ash.drishtiplatform.framework.server.api.admin;

import com.ash.drishtiplatform.api.kernel.preview.ReadContract;
import com.ash.drishtiplatform.api.kernel.preview.ReadProvider;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.server.genui.ReadWindow;
import com.ash.drishtiplatform.framework.server.loads.ExpectationService;
import com.ash.drishtiplatform.framework.server.loads.LoadRecord;
import com.ash.drishtiplatform.framework.server.loads.LoadService;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The providers of the data-load reads ({@code loads-contracts.yaml}): {@code loads.history} (the history of every loaded pack, as
 * {@code GET /admin/loads/{pack}} answers it) and {@code loads.expectations} (what each pack expects today and its state). An administrator only,
 * as the routes; a reader with a row rule or a limit on a kind would see no row counts of it (the route's rule), so the counts are left out for
 * such a reader.
 */
@Configuration(proxyBeanMethods = false)
public class LoadReadProviders {

    /** The most loads of one pack in the history read (the route's own most). */
    static final int PER_PACK = 1000;

    /** {@code loads.history}. */
    static final class History implements ReadProvider {
        private final Supplier<LoadService> loads;
        private final Entitlements entitlements;

        History(Supplier<LoadService> loads, Entitlements entitlements) {
            this.loads = loads;
            this.entitlements = entitlements;
        }

        @Override
        public String id() {
            return "loads.history";
        }

        @Override
        public Page rows(Principal who, ReadContract read, Query q) {
            LoadService s = loads.get();
            if (s == null || !entitlements.isAdmin(who)) {
                return new Page(List.of(), 0, "");
            }
            List<Map<String, Object>> all = new ArrayList<>();
            for (Pack p : s.loadedPacks()) {
                for (LoadRecord r : s.store().list(p.name(), null, null, null, PER_PACK)) {
                    boolean limited = entitlements.limitedReader(who, r.kind());
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", r.id());
                    m.put("pack", r.pack());
                    m.put("kind", r.kind());
                    m.put("businessDate", r.businessDate() == null ? null : r.businessDate().toString());
                    m.put("status", r.status());
                    m.put("rows", limited ? null : r.rows());
                    m.put("rejected", limited ? null : r.rejected());
                    m.put("source", r.source());
                    m.put("receivedAt", r.receivedAt() == null ? null : r.receivedAt().toString());
                    m.put("receivedBy", r.receivedBy());
                    m.put("durationMs", r.durationMs());
                    m.put("done", r.done());
                    m.put("summary", limited ? r.status() : LoadService.summary(r));
                    all.add(AdminReadProviders.only(m, read.columns().keySet()));
                }
            }
            if (q.sort().isEmpty()) {
                q = new Query(q.start(), q.size(), List.of(new Sort("receivedAt", true)), q.filters(), q.search());
            }
            return ReadWindow.window(all, read, q, Set.of(), all.size() + "-" + all.hashCode());
        }
    }

    /** {@code loads.expectations}: each pack's expected kinds on the current business date, with their states now. */
    static final class Expectations implements ReadProvider {
        private final Supplier<LoadService> loads;
        private final Supplier<ExpectationService> expectations;
        private final Entitlements entitlements;

        Expectations(Supplier<LoadService> loads, Supplier<ExpectationService> expectations, Entitlements entitlements) {
            this.loads = loads;
            this.expectations = expectations;
            this.entitlements = entitlements;
        }

        @Override
        public String id() {
            return "loads.expectations";
        }

        @Override
        public Page rows(Principal who, ReadContract read, Query q) {
            LoadService s = loads.get();
            ExpectationService e = expectations.get();
            if (s == null || e == null || !entitlements.isAdmin(who)) {
                return new Page(List.of(), 0, "");
            }
            Instant now = s.clock().instant();
            List<Map<String, Object>> all = new ArrayList<>();
            for (Pack p : s.loadedPacks()) {
                for (ExpectationService.State st : e.states(p, now)) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("key", st.pack() + ":" + st.kind() + ":" + st.businessDate());
                    m.put("pack", st.pack());
                    m.put("kind", st.kind());
                    m.put("businessDate", st.businessDate() == null ? null : st.businessDate().toString());
                    m.put("state", st.state());
                    m.put("deadline", st.deadline() == null ? null : st.deadline().toString());
                    m.put("landedAt", st.landedAt() == null ? null : st.landedAt().toString());
                    m.put("loadId", st.loadId());
                    m.put("attention", st.attention());
                    all.add(AdminReadProviders.only(m, read.columns().keySet()));
                }
            }
            return ReadWindow.window(all, read, q, Set.of(), all.size() + "-" + all.hashCode());
        }
    }

    @Bean
    ReadProvider loadsHistoryRead(ObjectProvider<LoadService> loads, Entitlements entitlements) {
        return new History(loads::getIfAvailable, entitlements);
    }

    @Bean
    ReadProvider loadsExpectationsRead(ObjectProvider<LoadService> loads, ObjectProvider<ExpectationService> expectations, Entitlements entitlements) {
        return new Expectations(loads::getIfAvailable, expectations::getIfAvailable, entitlements);
    }
}
