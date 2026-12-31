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
package com.ash.drishtiplatform.framework.server.lakes.maintain;

import com.ash.drishtiplatform.framework.jobs.schedule.Schedules;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/**
 * A lake maintenance schedule's time in words: the time a schedule is given (days and a time, five-field cron text, or after every build),
 * and the short words the page shows for it. The text itself is read by Drishti Jobs ({@link Schedules#classic}).
 */
final class LakeSchedules {

    /** The event a schedule may name instead of a time: after every build of one of its tables. */
    static final String AFTER_BUILD = "after-build";
    private static final List<String> DAYS = List.of("sun", "mon", "tue", "wed", "thu", "fri", "sat");

    private LakeSchedules() {}

    /**
     * The {@code when} a new schedule is kept with: {@code afterBuild}, else {@code cron} text (checked), else {@code days} and {@code at}.
     *
     * @throws IllegalArgumentException what is wrong with the time, in words
     */
    static String when(Map<String, Object> body) {
        Object afterBuild = body.get("afterBuild");
        if (afterBuild != null && !Boolean.FALSE.equals(afterBuild) && !"".equals(afterBuild)) {
            return AFTER_BUILD;
        }
        Object cron = body.get("cron");
        if (cron != null && !String.valueOf(cron).isEmpty()) {
            return check(String.valueOf(cron));
        }
        List<String> days = new ArrayList<>();
        if (body.get("days") instanceof List<?> l) {
            l.forEach(d -> days.add(d == null ? null : String.valueOf(d)));
        }
        return cronOf(days, body.get("at") == null ? "" : String.valueOf(body.get("at")));
    }

    /** The schedule's {@code when} as stored (cron text or after-build); throws with what is accepted. */
    static String check(String when) {
        String w = String.join(" ", (when == null ? "" : when).trim().split("\\s+")).trim();
        if (w.equals(AFTER_BUILD)) {
            return w;
        }
        Schedules.classic(w);
        return w;
    }

    /** The picker's choice (weekday names, HH:MM) as cron text. */
    static String cronOf(List<String> days, String at) {
        String[] p = at.split(":", -1);
        int hh;
        int mm;
        try {
            if (p.length != 2) {
                throw new NumberFormatException();
            }
            hh = Integer.parseInt(p[0].trim());
            mm = Integer.parseInt(p[1].trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("'" + at + "' is not a time of day (HH:MM)");
        }
        if (hh < 0 || hh > 23 || mm < 0 || mm > 59) {
            throw new IllegalArgumentException("'" + at + "' is not a time of day (HH:MM)");
        }
        TreeSet<Integer> picked = new TreeSet<>();
        for (String d : days) {
            if (d != null && !d.isEmpty()) {
                String k = (d.length() > 3 ? d.substring(0, 3) : d).toLowerCase(Locale.ROOT);
                if (DAYS.contains(k)) {
                    picked.add(DAYS.indexOf(k));
                }
            }
        }
        if (picked.isEmpty()) {
            throw new IllegalArgumentException("pick at least one weekday");
        }
        return mm + " " + hh + " * * " + (picked.size() == 7 ? "*" : String.join(",", picked.stream().map(String::valueOf).toList()));
    }

    /** '30 2 * * 2-6' as 'Tue–Sat 02:30'; anything a picker cannot say is "cron" and the text; a text that does not read is itself. */
    static String friendly(String cron) {
        if (AFTER_BUILD.equals(cron)) {
            return "after every build of the table";
        }
        Schedules.Classic c;
        try {
            c = Schedules.classic(cron);
        } catch (IllegalArgumentException e) {
            return cron;
        }
        String[] f = cron.trim().split("\\s+");
        BitSet minutes = c.minutes();
        BitSet hours = c.hours();
        if (minutes.cardinality() != 1 || hours.cardinality() != 1 || !f[2].equals("*") || !f[3].equals("*")) {
            return "cron " + c.text();
        }
        String at = String.format("%02d:%02d", hours.nextSetBit(0), minutes.nextSetBit(0));
        List<Integer> days = c.weekdays().stream().boxed().sorted(java.util.Comparator.comparingInt(d -> (d + 6) % 7)).toList();
        if (days.size() == 7) {
            return "every day " + at;
        }
        if (days.equals(List.of(1, 2, 3, 4, 5))) {
            return "Mon–Fri " + at;
        }
        List<String> names = days.stream().map(d -> Character.toUpperCase(DAYS.get(d).charAt(0)) + DAYS.get(d).substring(1)).toList();
        List<Integer> order = days.stream().map(d -> (d + 6) % 7).toList();
        boolean run = true;
        for (int i = 1; i < order.size(); i++) {
            run &= order.get(i) == order.get(0) + i;
        }
        if (days.size() > 2 && run) {
            return names.get(0) + "–" + names.get(names.size() - 1) + " " + at;
        }
        return String.join(", ", names) + " " + at;
    }
}
