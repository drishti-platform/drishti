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
package com.ash.drishtiplatform.framework.server.enginehost;

import com.ash.drishtiplatform.framework.enginehost.EngineHost;
import com.ash.drishtiplatform.framework.enginehost.HostedEngine;
import com.ash.drishtiplatform.framework.server.caches.CacheReport;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * The host's one answer cache in Admin, Caches ({@code engines.answers}): every engine's kept answers and what the modules shaped from them,
 * in bytes, per engine; purged whole or per business date. It joins the memory budget's {@code engine.answers} pool like every other
 * server cache of answers (its own limit {@code drishti.engine-lib.answers-mb}; the pool's share when smaller). Entries are keyed by the
 * answer's stamp, which names the inputs' lake data versions: a new commit is a new key, and the data-version look drops the old ones.
 */
@Component
public class EngineAnswerCaches implements CacheReport.Owner, com.ash.drishtiplatform.framework.server.caches.CacheGroup {

    static final String NAME = "engines.answers";

    private final ObjectProvider<EngineHost> host;

    public EngineAnswerCaches(ObjectProvider<EngineHost> host) {
        this.host = host;
    }

    @Override
    public void join(com.ash.drishtiplatform.framework.server.caches.MemoryBudget budget) {
        EngineHost h = host.getIfAvailable();
        if (h == null || h.settings().answersBytes() <= 0) {                // the caches are made when the engines start, later or sooner: join either way
            return;
        }
        long own = h.settings().answersBytes();
        budget.join("engine.answers", new com.ash.drishtiplatform.framework.server.caches.MemoryBudget.Member() {
            @Override
            public String name() {
                return NAME;
            }

            @Override
            public long weightedSize() {
                return h.answersBytes();
            }

            @Override
            public long ownLimit() {
                return own;
            }

            @Override
            public long unmet() {
                return h.engines().stream().mapToLong(HostedEngine::unmet).sum();
            }

            @Override
            public void maximum(long bytes) {
                h.answersMaximum(bytes);                                // split among the engines by their floors (heap review item 8)
            }
        });
        h.onPressure(budget::rebalance);                                // a refused answer is demand: the pool is shared again at once (M1b)
    }

    @Override
    public List<CacheReport> reports() {
        EngineHost h = host.getIfAvailable();
        if (h == null) {
            return List.of();
        }
        Map<String, com.ash.drishtiplatform.api.engine.host.AnswerCache> caches = h.answerCaches();
        long hits = 0;
        long misses = 0;
        Map<String, Object> each = new LinkedHashMap<>();
        for (HostedEngine e : h.engines()) {
            long[] a = e.answerCache();
            hits += a[2];
            misses += a[3];
            com.ash.drishtiplatform.api.engine.host.AnswerCache c = caches.get(e.id());
            each.put(e.id(), c == null ? Map.of("entries", a[0], "bytes", a[1], "hits", a[2], "misses", a[3])
                    : Map.ofEntries(Map.entry("entries", a[0]), Map.entry("bytes", a[1]), Map.entry("hits", a[2]), Map.entry("misses", a[3]),
                            Map.entry("maximum", c.maximum()), Map.entry("evictions", c.evictions()),
                            Map.entry("oversized", c.oversized()), Map.entry("unmet", e.unmet()),           // oversized: answers larger than its share
                            Map.entry("mappedBytes", c.mappedBytes()), Map.entry("mappedEntries", c.mappedEntries()),
                            Map.entry("spillFailures", h.spillFailures(e.id()))));
        }
        long evictions = caches.values().stream().mapToLong(com.ash.drishtiplatform.api.engine.host.AnswerCache::evictions).sum();
        each.put("limits", h.settings().answersWords());
        each.put("evictions", evictions);
        each.put("mappedBytes", h.answersMappedBytes());
        each.put("mappedLimitBytes", h.answersMappedMaximum());
        each.put("oversized", caches.values().stream().mapToLong(com.ash.drishtiplatform.api.engine.host.AnswerCache::oversized).sum());
        long size = caches.values().stream().mapToLong(com.ash.drishtiplatform.api.engine.host.AnswerCache::size).sum();
        return List.of(new CacheReport(NAME, "engine", "Engines' answers by stamp and what modules shaped from them, a share an engine (specification 13 rule 6)",
                "heap", null, h.answersBytes(), caches.isEmpty() ? 0L : h.answersMaximum(), size, null, null, null,
                hits, misses, "data-version", true, each));
    }

    @Override
    public List<String> purge(String name, LocalDate date) {
        EngineHost h = host.getIfAvailable();
        if (h == null || !(name.equals(NAME) || name.equals("all"))) {
            return List.of();
        }
        h.engines().forEach(e -> e.purgeAnswers(date));
        return List.of(NAME);
    }
}
