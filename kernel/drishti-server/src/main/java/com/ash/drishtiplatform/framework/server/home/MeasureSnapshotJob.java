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

import com.ash.drishtiplatform.api.kernel.home.HomeData;
import com.ash.drishtiplatform.api.kernel.home.MeasureSource;
import com.ash.drishtiplatform.api.kernel.home.HomeDefinition;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The 17:00 snapshot (ROLE_HOME_SUTRAS.md 4.2): at each Home's cut-off it asks the followed engines for every followed measure, once for
 * the firm (the firm principal sees everything), and stores them as the reference of the drivers run ({@link AttributionRunner}) only. A
 * stored firm figure never reaches a person: the home tables ask every earlier figure (KPI delta and history, limit change, changes, digest)
 * of the engine as the person, so their row rules and masks apply (session isolation). A scheduled service with a side effect, not an engine. It fires at most once per cut-off and day, survives an engine that is
 * off or has no data (that measure is left out and said), and can be run at once ({@link #run}) after a late load.
 */
public final class MeasureSnapshotJob implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(MeasureSnapshotJob.class);
    /** The firm principal: every row, never reaches a person. */
    static final Principal FIRM = new Principal("homes", List.of("admin"));

    private final HomeCatalogue catalogue;
    private final HomeStore store;
    private final HomeClock clock;
    private final Map<String, MeasureSource> sources;
    /** The job of the node's scheduler that looks every minute. */
    public static final String JOB = "host/measure-snapshot";
    private volatile com.ash.drishtiplatform.framework.jobs.JobService jobs;
    private volatile LocalDate lastDay;
    private volatile String lastCutoff = "";

    public MeasureSnapshotJob(HomeCatalogue catalogue, HomeStore store, HomeClock clock, List<MeasureSource> sources) {
        this.catalogue = catalogue;
        this.store = store;
        this.clock = clock;
        Map<String, MeasureSource> m = new java.util.LinkedHashMap<>();
        sources.forEach(s -> m.put(s.engine(), s));
        this.sources = Map.copyOf(m);
    }

    /**
     * Registers the look on the node's scheduler (Drishti Jobs), on each node as before: every minute, measured from the end of a look, the
     * first 30 s after the start. A look takes the snapshot when a Home's cut-off has passed today without a snapshot of today's business date.
     */
    public MeasureSnapshotJob start(com.ash.drishtiplatform.framework.jobs.JobService scheduler) {
        if (scheduler != null) {
            scheduler.register(definition(), ctx -> {
                tick();
                return com.ash.drishtiplatform.api.kernel.preview.JobResult.ok("");
            });
            this.jobs = scheduler;
        }
        return this;
    }

    /** The look's job. */
    static com.ash.drishtiplatform.api.kernel.preview.JobDefinition definition() {
        return com.ash.drishtiplatform.api.kernel.preview.JobDefinition.hostChore(JOB, "Home measures: the snapshot at the cut-off",
                com.ash.drishtiplatform.api.kernel.preview.JobSchedule.every(java.time.Duration.ofMinutes(1), java.time.Duration.ofSeconds(30), false),
                com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Target.host("measure-snapshot"),
                com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Where.EVERY_NODE);
    }

    void tick() {
        if (com.ash.drishtiplatform.framework.common.support.StartPreparations.busy()) {
            return;                                                     // i9a heap A7: after the engines' preparations at start (the next minute's look)
        }
        try {
            LocalDate day = clock.today();
            for (String cut : cutoffs()) {
                if (!clock.now().isBefore(clock.cutoff(day, LocalTime.parse(cut))) && !(day.equals(lastDay) && cut.equals(lastCutoff))
                        && !store.hasSnapshot(day)) {
                    run(day, LocalTime.parse(cut));
                }
            }
        } catch (RuntimeException e) {
            LOG.warn("home snapshot: {}", e.toString());
        }
    }

    private Set<String> cutoffs() {
        Set<String> out = new LinkedHashSet<>();
        for (HomeDefinition d : catalogue.all()) {
            out.add(d.measures().cutoff() == null ? "17:00" : d.measures().cutoff());
        }
        return out;
    }

    /** Takes the snapshot of {@code day} now, taken to be the cut-off {@code at}: every followed measure of every Home, each measure once. */
    public synchronized int run(LocalDate day, LocalTime at) {
        List<HomeData.MeasureValue> values = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        // i12 H8-4: a timer thread has no request, so the snapshot is its own unit of work (the hot books it reads are held until it ends)
        try (com.ash.drishtiplatform.api.hot.HotScope scope = com.ash.drishtiplatform.api.hot.HotScope.open("home-snapshot " + day)) {
            readFollowed(day, values, seen);
        }
        store.putSnapshot(day, clock.cutoff(day, at), values);
        lastDay = day;
        lastCutoff = at.toString();
        return values.size();
    }

    private void readFollowed(LocalDate day, List<HomeData.MeasureValue> values, Set<String> seen) {
        for (HomeDefinition d : catalogue.all()) {
            for (HomeDefinition.Follow f : d.measures().follow()) {
                MeasureSource s = HomeSources.find(sources, f.engine());
                if (s == null || !s.on()) {
                    LOG.info("home snapshot: {} left out, engine {} is {}", f.measure(), f.engine(), s == null ? "not present" : "off");
                    continue;
                }
                if (seen.add(f.engine() + "|" + f.measure() + "|" + f.subjects())) {
                    values.addAll(s.values(FIRM, f.measure(), f.subjects(), day));
                }
            }
        }
    }

    @Override
    public void close() {
        var j = jobs;
        if (j != null) {
            j.remove(JOB);
        }
    }
}
