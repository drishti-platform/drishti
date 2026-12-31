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
package com.ash.drishtiplatform.framework.jobs.schedule;

import com.ash.drishtiplatform.rachana.el.BusinessCalendar;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.scheduling.support.CronExpression;

/**
 * The one schedule parser of the server, and the only class that names {@link CronExpression}. It reads every schedule text the server
 * accepts, in the dialect of the place that wrote it, and refuses a mistake with that place's words:
 *
 * <ul>
 *   <li>{@link Dialect#CRON}: a six-field cron line (second minute hour day month weekday), as engine triggers, reactive compute
 *       schedules and memory-lake tables write it;
 *   <li>{@link Dialect#REPORT}: {@code daily HH:MM}, {@code weekdays HH:MM}, {@code business-days HH:MM}, {@code hourly},
 *       {@code cron <six fields>} (scheduled reports);
 *   <li>{@link Dialect#SUBSCRIPTION}: the report texts and {@code weekly mon HH:MM [business]}, {@code monthly 1|last HH:MM [business]},
 *       {@code after-load [kind]} (subscriptions, alerts);
 *   <li>{@link Dialect#REFRESH}: the subscription texts and {@code daily at HH:MM} (also for weekdays and business days),
 *       {@code business days HH:MM}, and a bare five-field cron (minute hour day month weekday) (dataset and table {@code refresh:});
 *   <li>{@link Dialect#JOB}: a job's {@code cron:} ({@code JobSchedule.text}): a six-field cron line or a macro ({@code @daily}), and every
 *       refresh text but {@code after-load} (an event start is the job's {@code also-on}).
 * </ul>
 *
 * <p>A place that has its own dialect checks its text in that dialect first, so its words stay its own; {@link #of} then reads the job.
 *
 * <p>Daylight saving, for a fixed-time line (one whose hours, macros resolved, do not cover all 24): a local time that does not exist on
 * the day clocks go forward fires once, at the same local time shifted by the gap (02:30 becomes 03:30); a local time that occurs twice
 * on the day clocks go back fires once, at its first occurrence. A line whose hours cover the whole day ({@code hourly},
 * {@code 0 *&#47;15 * * * *}, {@code 0 0 0-23 * * *}) keeps elapsed spacing through both changes. {@code weekly} and {@code monthly}
 * texts follow the fixed-time rule.
 */
public final class Schedules {

    /** Which place wrote the text: what it accepts and the words of its refusal. */
    public enum Dialect { CRON, REPORT, SUBSCRIPTION, REFRESH, JOB, LAKE }

    private static final Pattern AT = Pattern.compile("(daily|weekdays|business-days)\\s+([01]?\\d|2[0-3]):([0-5]\\d)");
    private static final Pattern WEEKLY = Pattern.compile("weekly (mon|tue|wed|thu|fri|sat|sun) ([01]?\\d|2[0-3]):([0-5]\\d)( business)?");
    private static final Pattern MONTHLY = Pattern.compile("monthly (last|[1-9]|[12]\\d|3[01]) ([01]?\\d|2[0-3]):([0-5]\\d)( business)?");
    private static final Pattern AFTER = Pattern.compile("after-load(?: ([A-Za-z0-9_.-]+))?", Pattern.CASE_INSENSITIVE);
    private static final String[] DAYS = {"mon", "tue", "wed", "thu", "fri", "sat", "sun"};
    /** Enough cron fires to pass a year of holidays (as the report schedules always allowed). */
    private static final int BUSINESS_TRIES = 400;
    /** Enough local fires to step over a repeated hour of a line that fires every second. */
    private static final int LOCAL_TRIES = 3700;

    private Schedules() {}

    /** Parses a six-field cron line ({@link Dialect#CRON}). */
    public static Schedule cron(String line) {
        return parse(line, Dialect.CRON);
    }

    /**
     * Parses a schedule text in a dialect.
     *
     * @throws IllegalArgumentException a text the dialect does not read, with the words that place has always used
     */
    public static Schedule parse(String raw, Dialect dialect) {
        return switch (dialect) {
            case CRON -> new Cron(raw == null ? "" : raw.trim(), raw, false);
            case REPORT -> report(raw);
            case SUBSCRIPTION -> subscription(raw);
            case REFRESH -> subscription(normaliseRefresh(raw));
            case JOB -> job(raw);
            case LAKE -> classic(raw);
        };
    }

    /**
     * A job's schedule as the fire loop reads it: its text in the {@link Dialect#JOB} dialect, or its {@code every} (elapsed, zone-free: the
     * next fire is one period after the instant asked from; first delay and fixed rate are the loop's), restricted to business days when
     * {@code days: business}. Null for a job with no clock.
     *
     * @throws IllegalArgumentException a text the job dialect does not read
     */
    public static Schedule of(com.ash.drishtiplatform.api.kernel.preview.JobSchedule when) {
        Schedule base;
        if (when.text() != null) {
            base = job(when.text());
        } else if (when.every() != null) {
            if ("business".equals(when.days())) {
                throw new IllegalArgumentException("days: business goes with a cron text, not with an every");
            }
            base = new Every(when.every());
        } else {
            return null;
        }
        return "business".equals(when.days()) ? new BusinessOnly(base) : base;
    }

    /** Whether a cron line (or macro) is fixed-time: its hours do not cover all 24, so the daylight-saving rule applies to it. */
    public static boolean isFixedTime(String cronLine) {
        CronExpression.parse(cronLine);
        return Cron.fixedHour(cronLine);
    }

    /** Whether a text parses in a dialect (for checks that only ask). */
    public static boolean accepts(String raw, Dialect dialect) {
        try {
            parse(raw, dialect);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    // ---------------------------------------------------------------------------------------------------------------------- texts

    private static final Pattern CRON_CHARS = Pattern.compile("[-0-9*/,A-Za-z?#LW ]+");

    private static Schedule job(String raw) {
        String t = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (t.startsWith("@") || (t.split(" ").length == 6 && CRON_CHARS.matcher(t).matches() && !t.toLowerCase(Locale.ROOT).startsWith("cron "))) {
            try {
                return new Cron(t, t, false);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("'" + raw + "' is not a cron line (six fields: second minute hour day month weekday): " + e.getMessage());
            }
        }
        Schedule s;
        try {
            s = subscription(normaliseRefresh(t));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("'" + raw + "' is not a job schedule: use a cron line (six fields, or five without seconds), daily [at] HH:MM, "
                    + "weekdays HH:MM, business-days HH:MM, weekly mon HH:MM [business], monthly 1|last HH:MM [business], hourly, or cron <six fields>");
        }
        if (s.afterLoad()) {
            throw new IllegalArgumentException("'" + raw + "' is an event, not a time: a job that runs after a load says also-on: load-ready");
        }
        return s;
    }

    private static Schedule report(String text) {
        String t = text == null ? "" : text.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        if (t.equals("hourly")) {
            return new Cron(t, "0 0 * * * *", false);
        }
        Matcher m = AT.matcher(t);
        if (m.matches()) {
            String days = m.group(1).equals("daily") ? "*" : "MON-FRI";
            return new Cron(t, "0 " + Integer.parseInt(m.group(3)) + " " + Integer.parseInt(m.group(2)) + " * * " + days,
                    m.group(1).equals("business-days"));
        }
        if (t.startsWith("cron ")) {
            try {
                return new Cron(t, text.trim().substring(5).trim(), false);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("'" + text + "' is not a cron expression (six fields: second minute hour day month weekday): "
                        + e.getMessage());
            }
        }
        throw new IllegalArgumentException("'" + text + "' is not a schedule: use daily HH:MM, weekdays HH:MM, business-days HH:MM, hourly, "
                + "or cron <six fields>");
    }

    private static Schedule subscription(String raw) {
        String t = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        String low = t.toLowerCase(Locale.ROOT);
        Matcher a = AFTER.matcher(t);
        if (a.matches()) {
            return new AfterLoad(t, a.group(1));
        }
        Matcher w = WEEKLY.matcher(low);
        if (w.matches()) {
            DayOfWeek d = DayOfWeek.of(Arrays.asList(DAYS).indexOf(w.group(1)) + 1);
            return new Weekly(low, d, LocalTime.of(Integer.parseInt(w.group(2)), Integer.parseInt(w.group(3))), w.group(4) != null);
        }
        Matcher m = MONTHLY.matcher(low);
        if (m.matches()) {
            return new Monthly(low, m.group(1), LocalTime.of(Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3))), m.group(4) != null);
        }
        try {
            Schedule timed = report(t);
            return timed instanceof Cron c ? c.withText(t) : timed;
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("'" + raw + "' is not a schedule: use daily HH:MM, weekdays HH:MM, business-days HH:MM, weekly mon HH:MM [business], "
                    + "monthly 1|last HH:MM [business], hourly, cron <six fields>, or after-load [kind]");
        }
    }

    /** A dataset or table {@code refresh:} as the subscription texts read it: "daily at 06:00" loses its "at", a five-field cron gets seconds. */
    public static String normaliseRefresh(String raw) {
        String t = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (t.isEmpty()) {
            return t;
        }
        String low = t.toLowerCase(Locale.ROOT);
        for (String word : new String[] {"daily at ", "weekdays at ", "business-days at ", "business days at ", "business days "}) {
            if (low.startsWith(word)) {
                String rest = t.substring(word.length());
                String head = word.startsWith("business") ? "business-days" : word.split(" ")[0];
                return head + " " + rest;
            }
        }
        if (t.split(" ").length == 5 && t.matches("[-0-9*/,A-Za-z? ]+") && !low.startsWith("cron")) {
            return "cron 0 " + t;
        }
        return t;
    }

    /**
     * A lake maintenance time ({@link Dialect#LAKE}): classic five-field cron, {@code minute hour day-of-month month weekday}, in the
     * schedule zone. Weekday 0 or 7 is Sunday; day names {@code sun..sat} and month names {@code jan..dec} (their first three letters
     * count); {@code a/n} runs from {@code a} to the end of the field; when both day-of-month and weekday are restricted (neither is
     * {@code *}) a day matching either fires, as in cron.
     *
     * @throws IllegalArgumentException a text that is not five such fields, with what is accepted
     */
    public static Classic classic(String raw) {
        String[] f = (raw == null ? "" : raw.trim()).split("\\s+");
        if (raw == null || raw.isBlank() || f.length != 5) {
            throw new IllegalArgumentException("'" + (raw == null ? "" : raw) + "' needs five fields: minute hour day-of-month month weekday (30 2 * * 2-6)");
        }
        java.util.BitSet minutes = classicField(f[0], 0, 59, null, 0);           // read in field order: the first wrong field is the one named
        java.util.BitSet hours = classicField(f[1], 0, 23, null, 0);
        java.util.BitSet dom = classicField(f[2], 1, 31, null, 0);
        java.util.BitSet months = classicField(f[3], 1, 12, CLASSIC_MONTHS, 1);
        java.util.BitSet dow = classicField(f[4], 0, 7, CLASSIC_DAYS, 0);
        if (dow.get(7)) {
            dow.set(0);
            dow.clear(7);
        }
        return new Classic(String.join(" ", f), minutes, hours, dom, months, dow, f[2].equals("*"), f[4].equals("*"));
    }

    private static final List<String> CLASSIC_DAYS = List.of("sun", "mon", "tue", "wed", "thu", "fri", "sat");
    private static final List<String> CLASSIC_MONTHS = List.of("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec");

    private static java.util.BitSet classicField(String text, int lo, int hi, List<String> names, int base) {
        java.util.BitSet out = new java.util.BitSet(hi + 1);
        for (String item : text.toLowerCase(Locale.ROOT).split(",", -1)) {
            String part = item;
            int step = 1;
            int slash = part.indexOf('/');
            if (slash >= 0) {
                String st = part.substring(slash + 1);
                part = part.substring(0, slash);
                if (!st.matches("[0-9]+") || Integer.parseInt(st) < 1) {
                    throw new IllegalArgumentException("bad step '/" + st + "'");
                }
                step = Integer.parseInt(st);
            }
            int a;
            int b;
            if (part.equals("*") || part.isEmpty()) {
                a = lo;
                b = hi;
            } else if (part.contains("-")) {
                a = classicNumber(part.substring(0, part.indexOf('-')), names, base);
                b = classicNumber(part.substring(part.indexOf('-') + 1), names, base);
            } else {
                a = classicNumber(part, names, base);
                b = step > 1 ? hi : a;
            }
            if (a < lo || b > hi || a > b) {
                throw new IllegalArgumentException("'" + part + "' is outside " + lo + "-" + hi);
            }
            for (int v = a; v <= b; v += step) {
                out.set(v);
            }
        }
        return out;
    }

    private static int classicNumber(String x, List<String> names, int base) {
        if (names != null && names.contains(x.length() > 3 ? x.substring(0, 3) : x)) {
            return names.indexOf(x.length() > 3 ? x.substring(0, 3) : x) + base;
        }
        if (!x.matches("[0-9]+")) {
            throw new IllegalArgumentException("'" + x + "' is not a number" + (names == null ? "" : " or one of " + String.join(", ", names)));
        }
        return Integer.parseInt(x);
    }

    // ------------------------------------------------------------------------------------------------------------------- the kinds

    /**
     * A classic five-field cron time ({@link #classic}). Its fields are read-only views for the words a page shows ({@code friendly}).
     * Fixed-time lines (their hours do not cover all 24) follow the daylight-saving rule: a time in the gap fires once, shifted by the
     * gap, a time in the repeated hour once, at its first occurrence; a line of every hour fires at each real instant.
     */
    public record Classic(String text, java.util.BitSet minutes, java.util.BitSet hours, java.util.BitSet daysOfMonth, java.util.BitSet months,
            java.util.BitSet weekdays, boolean anyDayOfMonth, boolean anyWeekday) implements Schedule {

        public Classic {
            minutes = (java.util.BitSet) minutes.clone();
            hours = (java.util.BitSet) hours.clone();
            daysOfMonth = (java.util.BitSet) daysOfMonth.clone();
            months = (java.util.BitSet) months.clone();
            weekdays = (java.util.BitSet) weekdays.clone();
        }

        @Override
        public java.util.BitSet minutes() {
            return (java.util.BitSet) minutes.clone();
        }

        @Override
        public java.util.BitSet hours() {
            return (java.util.BitSet) hours.clone();
        }

        @Override
        public java.util.BitSet weekdays() {
            return (java.util.BitSet) weekdays.clone();
        }

        @Override
        public java.util.BitSet daysOfMonth() {
            return (java.util.BitSet) daysOfMonth.clone();
        }

        @Override
        public java.util.BitSet months() {
            return (java.util.BitSet) months.clone();
        }

        /** Whether the day fires: its month, then day-of-month and weekday (either, when both are restricted). */
        public boolean day(LocalDate d) {
            if (!months.get(d.getMonthValue())) {
                return false;
            }
            boolean dom = daysOfMonth.get(d.getDayOfMonth());
            boolean dow = weekdays.get(d.getDayOfWeek().getValue() % 7);
            return anyDayOfMonth || anyWeekday ? dom && dow : dom || dow;
        }

        @Override
        public boolean afterLoad() {
            return false;
        }

        @Override
        public String loadKind() {
            return null;
        }

        @Override
        public ZonedDateTime next(ZonedDateTime after, ZoneId zone, BusinessCalendar calendar) {
            ZonedDateTime from = after.withZoneSameInstant(zone);
            boolean fixed = hours.cardinality() < 24;
            LocalDate d = from.toLocalDate().minusDays(1);
            for (int k = 0; k < CLASSIC_DAYS_AHEAD; k++, d = d.plusDays(1)) {
                if (!day(d)) {
                    continue;
                }
                ZonedDateTime best = null;
                for (int h = hours.nextSetBit(0); h >= 0; h = hours.nextSetBit(h + 1)) {
                    for (int m = minutes.nextSetBit(0); m >= 0; m = minutes.nextSetBit(m + 1)) {
                        LocalDateTime local = d.atTime(h, m);
                        List<ZoneOffset> offsets = zone.getRules().getValidOffsets(local);
                        List<ZonedDateTime> at = fixed || offsets.isEmpty() ? (fixed ? List.of(ZonedDateTime.ofLocal(local, zone, null)) : List.of())
                                : offsets.stream().map(o -> ZonedDateTime.ofStrict(local, o, zone)).toList();
                        for (ZonedDateTime t : at) {
                            if (t.isAfter(from) && (best == null || t.isBefore(best))) {
                                best = t;
                            }
                        }
                    }
                }
                if (best != null) {
                    return best;
                }
            }
            return null;
        }
    }

    /** How far a classic line looks for its next day (as the lake's scheduler always did). */
    private static final int CLASSIC_DAYS_AHEAD = 1500;

    /** A cron line, optionally on business days only. */
    private record Cron(String text, String line, CronExpression cron, boolean fixedHour, boolean businessDaysOnly) implements Schedule {

        Cron(String text, String line, boolean businessDaysOnly) {
            this(text, line, CronExpression.parse(line), fixedHour(line), businessDaysOnly);
        }

        Cron withText(String t) {
            return new Cron(t, line, cron, fixedHour, businessDaysOnly);
        }

        /** Fixed-time: the hours of the line (macros resolved) do not cover all 24. */
        static boolean fixedHour(String line) {
            String l = line.trim();
            if (l.startsWith("@")) {
                l = switch (l.toLowerCase(Locale.ROOT)) {
                    case "@yearly", "@annually" -> "0 0 0 1 1 *";
                    case "@monthly" -> "0 0 0 1 * *";
                    case "@weekly" -> "0 0 0 * * 0";
                    case "@daily", "@midnight" -> "0 0 0 * * *";
                    case "@hourly" -> "0 0 * * * *";
                    default -> l;
                };
            }
            String[] f = l.split("\\s+");
            return f.length < 3 || hours(f[2]).cardinality() < 24;
        }

        /** The hours an hour field names: lists of {@code *}, {@code n}, {@code a-b}, each with an optional {@code /step}. */
        private static java.util.BitSet hours(String field) {
            java.util.BitSet on = new java.util.BitSet(24);
            for (String item : field.split(",")) {
                String range = item;
                int step = 1;
                int slash = item.indexOf('/');
                if (slash >= 0) {
                    range = item.substring(0, slash);
                    step = Integer.parseInt(item.substring(slash + 1));
                }
                int lo;
                int hi;
                if (range.equals("*") || range.equals("?")) {
                    lo = 0;
                    hi = 23;
                } else if (range.contains("-")) {
                    lo = Integer.parseInt(range.substring(0, range.indexOf('-')));
                    hi = Integer.parseInt(range.substring(range.indexOf('-') + 1));
                } else {
                    lo = Integer.parseInt(range);
                    hi = slash >= 0 ? 23 : lo;
                }
                for (int h = lo; h <= hi && h < 24; h += Math.max(1, step)) {
                    on.set(h);
                }
            }
            return on;
        }

        @Override
        public boolean afterLoad() {
            return false;
        }

        @Override
        public String loadKind() {
            return null;
        }

        @Override
        public ZonedDateTime next(ZonedDateTime after, ZoneId zone, BusinessCalendar calendar) {
            ZonedDateTime t = after.withZoneSameInstant(zone);
            for (int i = 0; i < BUSINESS_TRIES; i++) {
                ZonedDateTime n = fixedHour ? nextLocal(t, zone) : cron.next(t);
                if (n == null) {
                    return null;
                }
                if (!businessDaysOnly || calendar.isBusinessDay(n.toLocalDate())) {
                    return n;
                }
                t = n;
            }
            return null;
        }

        /**
         * The next fire on local time: each local fire of the line placed in the zone (a time in the gap moves forward by the gap, a time in
         * the repeated hour takes the earlier offset); local fires already passed as instants are stepped over, so the repeated hour fires once.
         */
        private ZonedDateTime nextLocal(ZonedDateTime after, ZoneId zone) {
            LocalDateTime local = after.toLocalDateTime();
            for (int i = 0; i < LOCAL_TRIES; i++) {
                LocalDateTime n = cron.next(local);
                if (n == null) {
                    return null;
                }
                ZonedDateTime at = ZonedDateTime.ofLocal(n, zone, null);
                if (at.isAfter(after)) {
                    return at;
                }
                local = n;
            }
            return null;
        }
    }

    /** A job's {@code every}: one period after the instant asked from, zone-free. */
    private record Every(java.time.Duration every) implements Schedule {

        @Override
        public String text() {
            return "every " + every;
        }

        @Override
        public boolean afterLoad() {
            return false;
        }

        @Override
        public String loadKind() {
            return null;
        }

        @Override
        public ZonedDateTime next(ZonedDateTime after, ZoneId zone, BusinessCalendar calendar) {
            return after.plus(every).withZoneSameInstant(zone);
        }
    }

    /** A job's {@code days: business}: fires that fall on a non-business day are stepped over. */
    private record BusinessOnly(Schedule base) implements Schedule {

        @Override
        public String text() {
            return base.text() + " (business days)";
        }

        @Override
        public boolean afterLoad() {
            return false;
        }

        @Override
        public String loadKind() {
            return null;
        }

        @Override
        public ZonedDateTime next(ZonedDateTime after, ZoneId zone, BusinessCalendar calendar) {
            ZonedDateTime t = after;
            for (int i = 0; i < BUSINESS_TRIES; i++) {
                t = base.next(t, zone, calendar);
                if (t == null || calendar.isBusinessDay(t.toLocalDate())) {
                    return t;
                }
            }
            return null;
        }
    }

    /** {@code after-load [kind]}: an event, never the clock. */
    private record AfterLoad(String text, String loadKind) implements Schedule {

        @Override
        public boolean afterLoad() {
            return true;
        }

        @Override
        public ZonedDateTime next(ZonedDateTime after, ZoneId zone, BusinessCalendar calendar) {
            return null;
        }
    }

    /** {@code weekly <day> HH:MM [business]}. */
    private record Weekly(String text, DayOfWeek weekday, LocalTime time, boolean business) implements Schedule {

        @Override
        public boolean afterLoad() {
            return false;
        }

        @Override
        public String loadKind() {
            return null;
        }

        @Override
        public ZonedDateTime next(ZonedDateTime after, ZoneId zone, BusinessCalendar calendar) {
            ZonedDateTime from = after.withZoneSameInstant(zone);
            LocalDate d = from.toLocalDate().minusDays(10);
            for (int i = 0; i < 430; i++, d = d.plusDays(1)) {
                if (d.getDayOfWeek() == weekday) {
                    ZonedDateTime at = d.atTime(time).atZone(zone);
                    if (business && !calendar.isBusinessDay(d)) {
                        at = calendar.next(d).atTime(time).atZone(zone);
                    }
                    if (at.isAfter(from)) {
                        return at;
                    }
                }
            }
            return null;
        }
    }

    /** {@code monthly 1..31|last HH:MM [business]}: a short month uses its last day. */
    private record Monthly(String text, String day, LocalTime time, boolean business) implements Schedule {

        @Override
        public boolean afterLoad() {
            return false;
        }

        @Override
        public String loadKind() {
            return null;
        }

        @Override
        public ZonedDateTime next(ZonedDateTime after, ZoneId zone, BusinessCalendar calendar) {
            ZonedDateTime from = after.withZoneSameInstant(zone);
            YearMonth ym = YearMonth.from(from.toLocalDate().minusDays(40));
            for (int i = 0; i < 20; i++, ym = ym.plusMonths(1)) {
                LocalDate d;
                if (day.equals("last")) {
                    d = ym.atEndOfMonth();
                    if (business) {
                        d = calendar.onOrBefore(d);
                    }
                } else {
                    d = ym.atDay(Math.min(Integer.parseInt(day), ym.lengthOfMonth()));
                    if (business && !calendar.isBusinessDay(d)) {
                        d = calendar.next(d);
                    }
                }
                ZonedDateTime at = d.atTime(time).atZone(zone);
                if (at.isAfter(from)) {
                    return at;
                }
            }
            return null;
        }
    }
}
