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
package com.ash.drishtiplatform.framework.server.caches;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The kernel's one memory governor (MK-3, MH 4.3 rules 2 and 3): a ladder that climbs one level for each further reading over the
 * line while it is at a level and falls one level for each full minute without one. Level 1 is the squeeze (the engines give back
 * what they borrowed, the pools are halved); 2 closes idle sessions no call leases (pinned ones after their warm state); 3 refuses new
 * session opens for a minute ({@code ENG-5002}); 4 cancels the one request that has allocated most. Level 4 is never reached without
 * a minute spent at level 3. Each act runs once on the climb into its level (level 4 again for each further reading) and is logged.
 */
public final class MemoryGovernor {

    private static final Logger LOG = LoggerFactory.getLogger(MemoryGovernor.class);

    /** The longest level: a minute at one level before the next fall, and before level 4 may follow level 3. */
    public static final long MINUTE_MS = 60_000;
    public static final int TOP = 4;

    /** Readings closer than this to the last climb are one reading. */
    public static final long STEP_MS = 5_000;

    private int level;
    private long since;                                                 // when the level was entered (0: never)
    private long anchor;                                                // the last reading over the line, or the last fall
    private String last = "";
    private long lastAct;

    /** The level after a reading (or none) at {@code nowMillis}: climbs one level per reading, falls one per full minute without. */
    public synchronized int next(int from, boolean readingOver, long nowMillis) {
        level = from;
        if (readingOver) {
            anchor = nowMillis;
            boolean spaced = level == 0 || nowMillis - since >= STEP_MS;       // one cycle reports twice; a full heap collects every few hundred ms
            boolean minuteAt3 = level != TOP - 1 || nowMillis - since >= MINUTE_MS;
            if (level < TOP && spaced && minuteAt3) {
                level++;
                since = nowMillis;
            }
        } else if (level > 0 && anchor != 0 && nowMillis - anchor >= MINUTE_MS) {
            level--;
            anchor = nowMillis;
            since = nowMillis;
        }
        return level;
    }

    /** The level now. */
    public synchronized int level() {
        return level;
    }

    /** A reading over the line: climbs, and runs the act of the level reached (levels 2 to 4; level 1 is the squeeze the caller runs). */
    public synchronized int reading(MemoryBudget.Engines engines, long nowMillis) {
        int before = level;
        int now = next(level, true, nowMillis);
        if (now > 1 && (now > before || (now == TOP && nowMillis - lastAct >= STEP_MS))) {                  // climbed into a level (level 4: again for each further reading)
            act(engines, now, nowMillis);
        } else if (now == 1 && before == 0) {
            last = "squeeze";
        }
        return now;
    }

    /** A moment without a reading: falls a level when a full minute passed since the last. */
    public synchronized int tick(long nowMillis) {
        return next(level, false, nowMillis);
    }

    /** The out-of-memory culprit rule (K D4): the level-2 act once, whatever the level is. */
    public synchronized void culprit(MemoryBudget.Engines engines, long nowMillis) {
        act(engines, 2, nowMillis);
    }

    private void act(MemoryBudget.Engines e, int at, long nowMillis) {
        String what;
        try {
            switch (at) {
                case 2 -> what = "idle sessions closed: " + ((e == null ? 0 : e.yieldIdle(Long.MAX_VALUE)) >> 20) + " MB";
                case 3 -> {
                    if (e != null) {
                        e.refuseOpens(Duration.ofMillis(MINUTE_MS));
                    }
                    what = "new session opens refused for a minute";
                }
                case 4 -> {
                    String c = e == null ? null : e.cancelHeaviest();
                    what = c == null ? "no request to cancel" : "cancelled " + c;
                }
                default -> what = "squeeze";
            }
        } catch (RuntimeException x) {
            what = "level " + at + " failed: " + x;
        }
        last = what;
        lastAct = nowMillis;
        LOG.warn("memory governor: level {}: {}", at, what);
    }

    /** The caches page's {@code governor} block. */
    public synchronized Map<String, Object> describe() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("level", level);
        m.put("since", since == 0 ? null : java.time.Instant.ofEpochMilli(since).toString());
        m.put("last", last);
        return m;
    }
}
