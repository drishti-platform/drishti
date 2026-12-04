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
package com.ash.drishti.server.home;

import com.ash.drishti.api.resolution.ResolutionSettings;
import com.ash.drishti.common.Extensions;
import com.ash.drishti.kernel.api.home.FactSource;
import com.ash.drishti.kernel.api.home.HomeTable;
import com.ash.drishti.kernel.api.security.Principal;
import com.ash.drishti.packs.Pack;
import com.ash.drishti.packs.PackRegistry;
import com.ash.drishti.server.api.RecordReads;
import com.ash.drishti.server.api.Searches;
import com.ash.drishti.server.facts.FactService;
import com.ash.drishti.server.facts.HomeFactFetcher;
import com.ash.drishti.server.security.PackAccess;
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
        if (c.person() == null) {
            return List.of();
        }
        List<FactService.PackFacts> mine = factsOf(c.person());
        if (mine.isEmpty()) {
            return List.of();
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
            return h.rows().get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            return List.of();                               // still working: the next ask has them
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return List.of();
        } catch (java.util.concurrent.ExecutionException e) {
            held.remove(key);
            LOG.info("home facts not computed: {}", String.valueOf(e.getCause()));
            return List.of();
        }
    }

    private List<Map<String, Object>> compute(Principal person, List<FactService.PackFacts> mine, LocalDate day) {
        HomeFactFetcher f = new HomeFactFetcher(person, day, HomeFacts::source, searches, reads, json);
        return FactService.rows(service.today(mine, f, day));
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
