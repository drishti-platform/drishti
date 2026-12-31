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
package com.ash.drishtiplatform.framework.server.hot;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * The warm-up triggers (i12 H5): the clock ({@code warmup.at} in the business calendar's zone, plus a random delay of up to 60 s per node so
 * stores are not hit at once), the load-ready event of a table a target names ({@code warmup.after-load}), once at start for targets with
 * {@code warmAtStart}, and a run missed because the server was down. Every trigger ends in {@link HotMemoryService#roll}, which ends in the
 * single-flight, idempotent {@code warm(target, date)}: the second trigger of the morning finds matching digests and does nothing. The clock
 * is the server's one scheduler (Drishti Jobs, job {@code host/hot-warmup} on every node), given through {@link DailyClock}; there is no
 * second one and no version poller here (freshness, H6, asks the one watcher). The node's random delay is drawn once, when the clock is
 * armed: the job fires at {@code warmup.at} plus that many seconds (0 to 59), every day.
 */
public final class HotWarmup {

    /** The node's scheduler as the warm-up uses it: fires {@code fire} at each time of a six-field cron line read in {@code zone}; the handle stops it. */
    @FunctionalInterface
    public interface DailyClock {
        AutoCloseable at(String cronLine, ZoneId zone, Runnable fire);

        /** No scheduler: the clock trigger never fires (the other triggers still do). */
        DailyClock NONE = (line, zone, fire) -> () -> { };
    }

    private final HotMemoryService svc;
    private final DailyClock daily;
    /** The armed clock trigger, or null. */
    private AutoCloseable armed;
    private final Clock clock;
    private final Supplier<ZoneId> businessZone;
    private final IntSupplier jitterSeconds;
    private final Path stateFile;
    private final java.util.concurrent.Executor work;
    /** The targets declared before {@link #start}: rolled then. */
    private final java.util.Set<String> early = new java.util.LinkedHashSet<>();
    private boolean started;                                             // with early, guarded by it
    /** True while the start waits for the cluster ({@link #holdLoads()}): a load's roll waits for the start too. Guarded by early. */
    private boolean held;
    /** True once {@link #start} has told the builders the members have settled ({@code HotBuildsAhead.settled}). Guarded by early. */
    private boolean told;
    /** The builders told so far, each once (a module started again declares a new one). */
    private final java.util.Set<Object> toldBuilders = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    /**
     * @param businessZone the business calendar's zone (used when {@code drishti.hot.warmup.zone} is empty)
     * @param jitterSeconds the node's random delay, 0 to 59 (a fixed value in tests), drawn when the clock is armed
     */
    public HotWarmup(HotMemoryService svc, DailyClock daily, Clock clock, Supplier<ZoneId> businessZone, IntSupplier jitterSeconds) {
        this(svc, daily, Runnable::run, clock, businessZone, jitterSeconds);
    }

    /** @param work runs what asks the stores for their dates and versions (one thread): never the timers, a load or a request */
    public HotWarmup(HotMemoryService svc, DailyClock daily, java.util.concurrent.Executor work, Clock clock, Supplier<ZoneId> businessZone,
            IntSupplier jitterSeconds) {
        this.work = work;
        this.svc = svc;
        this.daily = daily;
        this.clock = clock;
        this.businessZone = businessZone;
        this.jitterSeconds = jitterSeconds;
        this.stateFile = svc.paths().root().resolve("state").resolve("warmup-last.txt");
    }

    /** The zone of {@code warmup.at}. */
    ZoneId zone() {
        String z = svc.config().warmupZone();
        return z == null || z.isBlank() ? businessZone.get() : ZoneId.of(z);
    }

    /** A target was declared, or its newest dates changed: its window rolls, once the server has started. */
    public void roll(String target) {
        synchronized (early) {
            if (told) {
                settled(target);                                         // declared after the start: told now
            }
            if (!started) {
                early.add(target);
                return;
            }
        }
        work.execute(() -> svc.roll(target));
    }

    /** The start waits (a Drishti*net member settling): a load that is ready meanwhile rolls its targets at the start, not before. */
    void holdLoads() {
        synchronized (early) {
            held = true;
        }
    }

    /**
     * The server has started: arms the clock trigger and warms the targets declared so far ({@code warmAtStart}, or a window to roll) and a missed run.
     * Waits for no build. Call once.
     */
    public void start() {
        synchronized (early) {
            told = true;
        }
        svc.targets().keySet().forEach(this::settled);                  // hot memory on or off: the builders hear the members have settled
        if (!svc.config().enabled()) {
            return;
        }
        java.util.Set<String> first;
        synchronized (early) {
            started = true;
            first = new java.util.LinkedHashSet<>(early);
        }
        for (HotMemoryService.Target t : svc.targets().values()) {
            if (t.spec.warmAtStart()) {
                first.add(t.spec.target());
            }
        }
        inOrder().stream().map(t -> t.spec.target()).filter(first::contains).forEach(this::roll);
        String at = svc.config().warmupAt();
        if (at == null || at.isBlank()) {
            return;                                                      // the clock trigger is off
        }
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(zone()));
        LocalTime time = LocalTime.parse(at.trim());
        if (!now.toLocalTime().isBefore(time) && lastRun().map(d -> d.isBefore(now.toLocalDate())).orElse(true)) {
            work.execute(() -> runAll("missed run at start"));                              // the server was down at warmup.at
        }
        arm();
    }

    /** Tells the target's builder that the members have settled ({@code HotBuildsAhead.settled}); a builder that fails is logged, never the start. */
    private void settled(String target) {
        HotMemoryService.Target t = svc.targets().get(target);
        if (t == null || !(t.spec.builder() instanceof com.ash.drishtiplatform.framework.common.support.HotBuildsAhead a)) {
            return;
        }
        synchronized (toldBuilders) {
            if (!toldBuilders.add(a)) {
                return;
            }
        }
        try {
            a.settled();
        } catch (RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger("drishti.hot").warn("hot warm-up: the builder of {} failed on the settled members: {}", target, e.toString());
        }
    }

    /** The tables first, then what the modules build from them. */
    private List<HotMemoryService.Target> inOrder() {
        return svc.targets().values().stream().sorted(java.util.Comparator
                .comparing((HotMemoryService.Target t) -> !(t.spec.builder() instanceof com.ash.drishtiplatform.framework.common.support.HotHeld))
                .thenComparing(t -> t.spec.target())).toList();
    }

    /** Arms the clock trigger: {@code warmup.at} plus the node's delay, daily, in the warm-up's zone; each fire starts the warm-up and returns. */
    private void arm() {
        LocalTime t = LocalTime.parse(svc.config().warmupAt().trim());
        int delay = Math.max(0, Math.min(59, jitterSeconds.getAsInt()));
        armed = daily.at(cronLine(t, delay), zone(),
                () -> work.execute(() -> runAll("clock " + svc.config().warmupAt())));   // the run ends at once: freshness, clean-up and the re-touch run meanwhile
    }

    /** The six-field cron line of {@code at} (its seconds kept) plus {@code seconds} (0 to 59), every day. */
    static String cronLine(LocalTime at, int seconds) {
        LocalTime t = at.plusSeconds(seconds);
        return t.getSecond() + " " + t.getMinute() + " " + t.getHour() + " * * *";
    }

    /** Stops the clock trigger (the server stops). */
    public void stop() {
        AutoCloseable a = armed;
        armed = null;
        if (a != null) {
            try {
                a.close();
            } catch (Exception e) {
                svc.audit("hot warm-up: the clock did not stop: " + e.getMessage());
            }
        }
    }

    /** The warm-up of every enabled target now (a trigger of any kind); the answer is done when all are built. */
    public java.util.concurrent.CompletableFuture<Void> runAll(String why) {
        List<java.util.concurrent.CompletableFuture<Void>> all = new ArrayList<>();
        for (HotMemoryService.Target t : inOrder()) {
            all.add(svc.roll(t.spec.target()));
        }
        svc.audit("hot warm-up started (" + why + ") for " + all.size() + " targets");
        return java.util.concurrent.CompletableFuture.allOf(all.toArray(new java.util.concurrent.CompletableFuture<?>[0])).handle((v, e) -> {
            if (e != null) {
                svc.audit("hot warm-up: " + e.getMessage());
            }
            remember(LocalDate.now(clock.withZone(zone())));
            return null;
        });
    }

    /** The load-ready event of a table (a kind): every target that names it rolls its window at once, so the new date is built before the first query. */
    public void onTableReady(String table) {
        if (!svc.config().warmupAfterLoad() || !svc.config().enabled()) {
            return;
        }
        synchronized (early) {
            if (held && !started) {                                      // a cluster member still settling: rolled at the start
                svc.targets().values().stream().filter(t -> t.spec.tables().contains(table)).forEach(t -> early.add(t.spec.target()));
                return;
            }
        }
        work.execute(() -> ready(table));
    }

    private void ready(String table) {
        for (HotMemoryService.Target t : inOrder()) {
            if (t.spec.tables().contains(table)) {
                svc.check(t.spec.target());                       // a loaded date: rebuild only what changed (freshness), then roll the window
                svc.roll(t.spec.target());
            }
        }
    }

    private java.util.Optional<LocalDate> lastRun() {
        try {
            return Files.exists(stateFile) ? java.util.Optional.of(LocalDate.parse(Files.readString(stateFile).trim())) : java.util.Optional.empty();
        } catch (IOException | RuntimeException e) {
            return java.util.Optional.empty();
        }
    }

    private void remember(LocalDate d) {
        try {
            Files.createDirectories(stateFile.getParent());
            Files.writeString(stateFile, d.toString());
        } catch (IOException e) {
            svc.audit("hot warm-up: cannot record the last run: " + e.getMessage());
        }
    }

}
