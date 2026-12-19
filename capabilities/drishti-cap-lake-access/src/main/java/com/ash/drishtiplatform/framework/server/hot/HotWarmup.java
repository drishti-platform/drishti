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
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * The warm-up triggers (i12 H5): the clock ({@code warmup.at} in the business calendar's zone, plus a random delay of up to 60 s per node so
 * stores are not hit at once), the load-ready event of a table a target names ({@code warmup.after-load}), once at start for targets with
 * {@code warmAtStart}, and a run missed because the server was down. Every trigger ends in {@link HotMemoryService#roll}, which ends in the
 * single-flight, idempotent {@code warm(target, date)}: the second trigger of the morning finds matching digests and does nothing. The timer
 * is the server's one scheduler; there is no second one and no version poller here (freshness, H6, asks the one watcher).
 */
public final class HotWarmup {

    private final HotMemoryService svc;
    private final ScheduledExecutorService scheduler;
    private final Clock clock;
    private final Supplier<ZoneId> businessZone;
    private final IntSupplier jitterSeconds;
    private final Path stateFile;

    /**
     * @param businessZone the business calendar's zone (used when {@code drishti.hot.warmup.zone} is empty)
     * @param jitterSeconds the random delay of one run, 0 to 60 (a fixed value in tests)
     */
    public HotWarmup(HotMemoryService svc, ScheduledExecutorService scheduler, Clock clock, Supplier<ZoneId> businessZone, IntSupplier jitterSeconds) {
        this.svc = svc;
        this.scheduler = scheduler;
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

    /** The next time after {@code now} that the clock reads {@code at} in {@code zone} (DST-safe: a gap moves to the first valid time). */
    static ZonedDateTime nextRun(ZonedDateTime now, LocalTime at) {
        ZonedDateTime t = now.with(at);
        return t.isAfter(now) ? t : now.plusDays(1).with(at);
    }

    /** Arms the clock trigger, runs the start-up warm-up for {@code warmAtStart} targets and a missed run. Call once, after the targets are registered. */
    public void start() {
        if (!svc.config().enabled()) {
            return;
        }
        for (HotMemoryService.Target t : svc.targets().values()) {
            if (t.spec.warmAtStart()) {
                svc.roll(t.spec.target());
            }
        }
        String at = svc.config().warmupAt();
        if (at == null || at.isBlank()) {
            return;                                                      // the clock trigger is off
        }
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(zone()));
        LocalTime time = LocalTime.parse(at.trim());
        if (!now.toLocalTime().isBefore(time) && lastRun().map(d -> d.isBefore(now.toLocalDate())).orElse(true)) {
            runAll("missed run at start");                              // the server was down at warmup.at
        }
        arm();
    }

    private void arm() {
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(zone()));
        ZonedDateTime next = nextRun(now, LocalTime.parse(svc.config().warmupAt().trim()));
        long delay = Duration.between(now, next).toSeconds() + Math.max(0, Math.min(60, jitterSeconds.getAsInt()));
        scheduler.schedule(() -> {
            try {
                runAll("clock " + svc.config().warmupAt());
            } finally {
                arm();
            }
        }, delay, TimeUnit.SECONDS);
    }

    /** The warm-up of every enabled target now (a trigger of any kind); returns when all are built. */
    public void runAll(String why) {
        List<java.util.concurrent.CompletableFuture<Void>> all = new ArrayList<>();
        for (HotMemoryService.Target t : svc.targets().values()) {
            all.add(svc.roll(t.spec.target()));
        }
        svc.audit("hot warm-up started (" + why + ") for " + all.size() + " targets");
        all.forEach(f -> {
            try {
                f.join();
            } catch (RuntimeException e) {
                svc.audit("hot warm-up: " + e.getMessage());
            }
        });
        remember(LocalDate.now(clock.withZone(zone())));
    }

    /** The load-ready event of a table (a kind): every target that names it rolls its window at once, so the new date is built before the first query. */
    public void onTableReady(String table) {
        if (!svc.config().warmupAfterLoad() || !svc.config().enabled()) {
            return;
        }
        for (HotMemoryService.Target t : svc.targets().values()) {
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
