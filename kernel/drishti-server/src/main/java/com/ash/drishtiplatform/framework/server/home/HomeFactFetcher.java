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

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.kernel.api.home.FactSource;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.ash.drishtiplatform.framework.server.api.RecordReads;
import com.ash.drishtiplatform.framework.server.api.Searches;
import com.ash.drishtiplatform.framework.server.facts.FactFetcher;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.Map;
import java.util.function.Function;

/**
 * The fetches of a fact's steps, as the person on the business date: an engine's answer through the module's {@link FactSource}, a structured
 * search and one raw record through the kernel's own readers ({@link Searches}, {@link RecordReads}), so rights, row rules and masks are the
 * API's. Every answer is turned into plain data the way the API would send it (JSON), so the expressions read what the console read.
 */
public final class HomeFactFetcher implements FactFetcher {

    private final Principal person;
    private final LocalDate day;
    private final Function<String, FactSource> sources;
    private final Searches searches;
    private final RecordReads reads;
    private final ObjectMapper json;
    private final java.util.concurrent.atomic.AtomicInteger incomplete = new java.util.concurrent.atomic.AtomicInteger();

    public HomeFactFetcher(Principal person, LocalDate day, Function<String, FactSource> sources, Searches searches, RecordReads reads, ObjectMapper json) {
        this.person = person;
        this.day = day;
        this.sources = sources;
        this.searches = searches;
        this.reads = reads;
        this.json = json;
    }

    @Override
    public Object fetch(String kind, String target, Map<String, String> params) {
        AsOf asOf = AsOf.of(day);
        Object answer;
        switch (kind) {
            case "search" -> {
                answer = searches.search(target, asOf, person);
                if (answer instanceof Map<?, ?> m && Boolean.TRUE.equals(m.get("partial"))) {
                    // a search that ran out of time or lost a source holds only some of the records: a figure computed from it would be a
                    // smaller total or a different winner presented as complete, so the step has no answer (its fact is left out, not wrong)
                    incomplete.incrementAndGet();
                    throw new IllegalStateException("the search '" + target + "' answered partially (" + m.get("failed") + ")");
                }
            }
            case "raw" -> {
                int slash = target.indexOf('/');
                if (slash < 1) {
                    throw new IllegalArgumentException("a raw record is kind/id");
                }
                answer = reads.raw(target.substring(0, slash), target.substring(slash + 1), asOf, person);
            }
            default -> {
                FactSource s = sources.apply(kind);
                if (s == null) {
                    throw new IllegalStateException("no engine " + kind + " is loaded");
                }
                answer = s.get(person, day, target, params);
            }
        }
        return json.convertValue(answer, Object.class);
    }

    /** How many searches answered partially so far: their steps had no answer, so the facts that needed them are left out. */
    public int incomplete() {
        return incomplete.get();
    }
}
