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
package com.ash.drishtiplatform.framework.enginehost;

import com.ash.drishtiplatform.api.engine.Control;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.EngineException.Kind;
import com.ash.drishtiplatform.api.engine.RequestClass;
import com.ash.drishtiplatform.api.engine.host.BuildQueue;
import com.ash.drishtiplatform.api.engine.host.HostControl;
import com.ash.drishtiplatform.api.engine.host.EngineFile;
import com.ash.drishtiplatform.api.engine.host.KeptImages;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.TreeSet;

/**
 * What a hosted engine needs of the host's build queue and kept-image disk (engines in Drishti, "Kept images and builds"): the waiter of a
 * request that builds, the dates a {@code recent-<n>} pre-warm runs for, the snapshot word's check, and the engine card's figures. Kept
 * out of {@link HostedEngine} so that class stays within its line cap.
 */
final class EngineBuilds {

    /** The snapshot word of a pre-warm: {@code recent-<n>}, the n newest dates. */
    private static final String RECENT = "recent-";

    private EngineBuilds() {
    }

    /**
     * Who is asking, for the queue: the words go to the request's control (its stage text, seen by a waiter as "preparing"), and an
     * interactive request waits at most {@code openWait}.
     */
    static BuildQueue.Waiter waiter(String engine, RequestClass c, Duration openWait, String snapshot) {
        return new BuildQueue.Waiter(engine, c, openWait, words -> {
            Control ctl = LakeInputs.CURRENT.isBound() ? LakeInputs.CURRENT.get() : null;
            if (ctl != null) {
                ctl.progress(ctl instanceof HostControl h ? h.progress() : 0, words);
            }
        }, snapshot);
    }

    /** {@code n} for the word {@code recent-<n>} (0 to 366); null for any other word; a malformed {@code recent-...} is refused in words. */
    static Integer recentCount(String engine, String word) throws EngineException {
        if (word == null || !word.startsWith(RECENT)) {
            return null;
        }
        try {
            int n = Integer.parseInt(word.substring(RECENT.length()));
            if (n >= 0 && n <= 366) {
                return n;
            }
        } catch (NumberFormatException e) {
            // refused below
        }
        throw new EngineException("ENG-3003", Kind.REFUSED, engine + ": the snapshot word " + word + " is recent-<n> with n from 0 to 366");
    }

    /** The {@code n} newest dates the kinds hold on or before {@code newest}, newest first. */
    static List<LocalDate> recentDates(KindData data, List<String> kinds, LocalDate newest, int n) {
        NavigableSet<LocalDate> all = new TreeSet<>(Comparator.reverseOrder());
        for (String k : kinds) {
            data.dates(k).ifPresent(held -> all.addAll(held.headSet(newest, true)));
        }
        return new ArrayList<>(all).subList(0, Math.min(n, all.size()));
    }

    /** The engine card's {@code kept} block: its images and disk, and its builds running and waiting. */
    static Map<String, Object> card(KeptImages k, BuildQueue q, String engine) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (k != null) {
            m.putAll(k.describe());
            m.put("diskBytes", k.disk().diskBytes());
            m.put("files", k.disk().files());
        }
        if (q != null) {
            Map<String, Object> d = q.describe();
            long running = ((List<?>) d.get("running")).stream().filter(r -> engine.equals(((Map<?, ?>) r).get("engine"))).count();
            long waiting = ((List<?>) d.get("waiting")).stream().filter(r -> engine.equals(((Map<?, ?>) r).get("engine"))).count();
            m.put("builds", Map.of("running", running, "waiting", waiting, "limit", d.get("limit")));
        }
        return m;
    }

    /** The kinds whose dates are the business dates: the first data-version trigger input holding a date, else every bound kind. */
    static List<String> dateKinds(EngineFile file, InputBinder.Binding binding, KindData data) {
        List<String> kinds = null;
        for (EngineFile.Trigger t : file.triggers()) {
            if ("data-version".equals(t.on()) && kinds == null) {
                for (String input : t.inputs()) {
                    InputBinder.Bound b = binding.inputs().get(input);
                    if (b != null && b.kinds().stream().map(data::latest).anyMatch(Optional::isPresent)) {
                        kinds = b.kinds();
                        break;
                    }
                }
            }
        }
        return kinds != null ? kinds : binding.inputs().values().stream().flatMap(b -> b.kinds().stream()).toList();
    }

    /**
     * The business date before the newest (the snapshot {@code previous}): the newest date before {@link #latestDate} that the same input
     * holds (the first data-version trigger input holding a date, else any bound kind); empty when it holds one date only or cannot say.
     */
    static Optional<LocalDate> previousDate(EngineFile file, InputBinder.Binding binding, KindData data) {
        Optional<LocalDate> newest = latestDate(file, binding, data);
        if (newest.isEmpty()) {
            return Optional.empty();
        }
        return dateKinds(file, binding, data).stream().map(k -> data.dates(k).map(held -> held.lower(newest.get()))).flatMap(Optional::stream)
                .filter(java.util.Objects::nonNull).max(Comparator.naturalOrder());
    }

    /**
     * The newest date of the snapshot {@code latest} (9.3 rule 4): the newest date the first input named by the data-version trigger holds
     * (its primary input; an input without a date is skipped), else the newest date of any bound kind.
     */
    static Optional<LocalDate> latestDate(EngineFile file, InputBinder.Binding binding, KindData data) {
        for (EngineFile.Trigger t : file.triggers()) {
            if ("data-version".equals(t.on())) {
                for (String input : t.inputs()) {
                    InputBinder.Bound b = binding.inputs().get(input);
                    Optional<LocalDate> d = b == null ? Optional.empty() : b.kinds().stream().map(data::latest).flatMap(Optional::stream)
                            .max(Comparator.naturalOrder());
                    if (d.isPresent()) {
                        return d;
                    }
                }
            }
        }
        return binding.inputs().values().stream().flatMap(b -> b.kinds().stream()).map(data::latest).flatMap(Optional::stream)
                .max(Comparator.naturalOrder());
    }
}
