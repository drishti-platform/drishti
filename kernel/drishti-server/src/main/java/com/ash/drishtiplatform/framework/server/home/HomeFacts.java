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

import com.ash.drishtiplatform.framework.common.resolution.ResolutionSettings;
import com.ash.drishtiplatform.api.extension.Extensions;
import com.ash.drishtiplatform.api.kernel.home.FactSource;
import com.ash.drishtiplatform.api.kernel.home.HomeTable;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.api.RecordReads;
import com.ash.drishtiplatform.framework.server.api.Searches;
import com.ash.drishtiplatform.framework.server.facts.FactService;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The {@code home_fact} table (ONE_WAY_AUDIT F12): the facts of the packs the person has on that hold on the business date, the day's fact
 * first, computed by {@link FactService} as the person with the one expression language and kept per server, person, date and set of packs
 * ({@link #CACHE_SECONDS}); concurrent asks share one computation. The computation never stops a page for longer than {@link #TIMEOUT_SECONDS}:
 * a slow one answers no rows now and its rows when it is done. The console draws the tile only while {@code ui.facts.enabled} is on.
 */
public final class HomeFacts implements HomeTable {

    private static final Logger LOG = LoggerFactory.getLogger(HomeFacts.class);

    /** The table's name. */
    public static final String TABLE = "home_fact";

    private record Held(long at, CompletableFuture<List<Map<String, Object>>> rows) {}

    private final PackRegistry packs;
    private final PackAccess access;
    private final Searches searches;
    private final RecordReads reads;
    private final ObjectMapper json;
    /** How long the facts of one person, date and set of packs are kept: a business date's data rarely changes during the day. */
    public static final long CACHE_SECONDS = 21600;
    /** The longest one ask waits for the computation (a Home page never waits long for a tile: the rows come with the next ask). */
    public static final long TIMEOUT_SECONDS = 8;
    /** How often a computation is run again when a search answered partially (the data is warm by then); after that its rows are answered but not kept. */
    private static final int ATTEMPTS = 3;

    private final long ttlMillis;
    private final long timeoutMillis;
    private final int keep;
    private final FactService service = new FactService(id -> source(id) != null);
    private final Map<String, Held> held = new ConcurrentHashMap<>();

    public HomeFacts(PackRegistry packs, PackAccess access, Searches searches, RecordReads reads, ObjectMapper json) {
        this(packs, access, searches, reads, json, CACHE_SECONDS, TIMEOUT_SECONDS);
    }

    HomeFacts(PackRegistry packs, PackAccess access, Searches searches, RecordReads reads, ObjectMapper json, long cacheSeconds, long timeoutSeconds) {
        this.packs = packs;
        this.access = access;
        this.searches = searches;
        this.reads = reads;
        this.json = json;
        this.ttlMillis = cacheSeconds * 1000;
        this.timeoutMillis = timeoutSeconds * 1000;
        this.keep = 64;
    }

    @Override
    public String name() {
        return TABLE;
    }

    private static FactSource source(String engine) {
        return Extensions.of(FactSource.class).stream().filter(s -> s.engine().equals(engine)).findFirst().orElse(null);
    }

    @Override
    public List<Map<String, Object>> rows(Context c) {
        return rowsWithin(c, timeoutMillis).orElse(List.of());
    }

    /**
     * The facts, or empty while they are still being worked out and {@code waitMillis} passed (the computation goes on; the next ask has them):
     * a page's tile asks this way, so a cold first computation over a large lake never holds the request, and the answer says it is pending
     * instead of saying there are no facts.
     */
    public java.util.Optional<List<Map<String, Object>>> rowsWithin(Context c, long waitMillis) {
        if (c.person() == null) {
            return java.util.Optional.of(List.of());
        }
        List<FactService.PackFacts> mine = factsOf(c.person());
        if (mine.isEmpty()) {
            return java.util.Optional.of(List.of());
        }
        LocalDate day = c.today();
        String key = c.person().user() + "|" + new TreeSet<>(c.person().roles()) + "|" + day + "|"
                + mine.stream().map(FactService.PackFacts::pack).sorted().toList();
        long now = System.currentTimeMillis();
        Held h = held.compute(key, (k, old) -> old != null && (!old.rows().isDone() || now - old.at() < ttlMillis) ? old
                : new Held(now, CompletableFuture.supplyAsync(() -> compute(c.person(), mine, day), r -> Thread.ofVirtual().name("drishti-home-facts").start(r))));
        while (held.size() > keep) {
            held.keySet().stream().findFirst().ifPresent(held::remove);
        }
        try {
            return java.util.Optional.of(h.rows().get(waitMillis, TimeUnit.MILLISECONDS));
        } catch (java.util.concurrent.TimeoutException e) {
            return java.util.Optional.empty();              // still working: the next ask has them
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return java.util.Optional.empty();
        } catch (java.util.concurrent.ExecutionException e) {
            held.remove(key);
            if (e.getCause() instanceof IncompleteFacts i) {
                return java.util.Optional.of(i.rows);        // the facts that could be computed completely; the next ask tries the others again
            }
            LOG.info("home facts not computed: {}", String.valueOf(e.getCause()));
            return java.util.Optional.of(List.of());
        }
    }

    private List<Map<String, Object>> compute(Principal person, List<FactService.PackFacts> mine, LocalDate day) {
        // i12 H8-4: the cached future outlives the request that started it, so it is its own unit of work (no person in the name)
        try (com.ash.drishtiplatform.api.hot.HotScope scope = com.ash.drishtiplatform.api.hot.HotScope.open("home-facts " + day)) {
            return computeScoped(person, mine, day);
        }
    }

    private List<Map<String, Object>> computeScoped(Principal person, List<FactService.PackFacts> mine, LocalDate day) {
        List<Map<String, Object>> rows = List.of();
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            HomeFactFetcher f = new HomeFactFetcher(person, day, HomeFacts::source, searches, reads, json);
            rows = FactService.rows(service.today(mine, f, day));
            if (f.incomplete() == 0) {
                return rows;
            }
            LOG.info("home facts: {} search(es) answered partially (attempt {} of {}); the facts that needed them are left out", f.incomplete(), attempt, ATTEMPTS);
        }
        throw new IncompleteFacts(rows);
    }

    /** The computation left facts out because a search answered partially, every attempt: its rows are answered but never kept. */
    private static final class IncompleteFacts extends RuntimeException {
        final transient List<Map<String, Object>> rows;

        IncompleteFacts(List<Map<String, Object>> rows) {
            super("a search answered partially", null, false, false);
            this.rows = rows;
        }
    }

    /** The packs the person has on, each with its facts file as data (none for a pack without one; a file that does not read is none). */
    private List<FactService.PackFacts> factsOf(Principal p) {
        List<String> active = access.active(p.user());
        String engines = String.join(",", Extensions.of(FactSource.class).stream().map(FactSource::engine).sorted().toList());
        List<FactService.PackFacts> out = new ArrayList<>();
        for (Pack pack : packs.packs()) {
            if (!active.contains(pack.name()) || !access.isEnabled(pack.name()) || access.hidden(pack.name())) {
                continue;
            }
            Path file = pack.dir().resolve("config").resolve("facts.yaml");
            Object doc = null;
            String stamp = "none";
            if (Files.isRegularFile(file)) {
                try {
                    stamp = Files.getLastModifiedTime(file).toMillis() + ":" + Files.size(file);
                    doc = ResolutionSettings.yaml(file);
                } catch (java.io.IOException | RuntimeException e) {
                    LOG.warn("facts file of {} does not read: {}", pack.name(), e.toString());
                }
            }
            out.add(new FactService.PackFacts(pack.name(), stamp + "|" + engines, doc));
        }
        return out;
    }
}
