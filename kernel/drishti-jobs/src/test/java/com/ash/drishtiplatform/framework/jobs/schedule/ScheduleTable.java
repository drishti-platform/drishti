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
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The schedule table: every spelling each old reader accepted, the zones and windows they are compared in, and the fixture that holds what
 * the old readers answered for them ({@code schedules/old-parser-fires.tsv}). The fixture outlives the old readers: the comparison reads it,
 * never the old classes.
 */
final class ScheduleTable {

    private ScheduleTable() {}

    static final BusinessCalendar NY = BusinessCalendar.of("USNY");
    static final List<ZoneId> ZONES = List.of(ZoneId.of("America/New_York"), ZoneId.of("Europe/London"), ZoneId.of("UTC"), ZoneId.of("Asia/Kolkata"));
    /** Three windows: 2027-03-14 (New York forward), 2027-03-28 (London forward); 2027-10-31 (London back), 2027-11-07 (New York back). */
    static final Instant[][] WINDOWS = {
        {Instant.parse("2027-03-08T00:00:00Z"), Instant.parse("2027-03-30T00:00:00Z")},
        {Instant.parse("2027-10-25T00:00:00Z"), Instant.parse("2027-11-09T00:00:00Z")},
        {Instant.parse("2027-01-25T00:00:00Z"), Instant.parse("2027-03-03T00:00:00Z")},   // month ends, a holiday (02-15)
    };
    /** The window without a clock change, where texts at hours 1 and 2 fire as before. */
    static final int ORDINARY = 2;

    static final List<String> CRON_LINES = List.of("0 30 18 * * MON-FRI", "0 0 6 * * *", "0 */15 * * * *", "0 0 * * * *", "0 30 * * * *",
            "0 0 8,12,16 * * MON-FRI", "0 0 0 1 * *", "0 0 23 L * ?", "30 5 7 ? * SUN", "0 0 9-17/4 * * *", "0 0 0 29 2 *");
    static final List<String> REPORT_TEXTS = List.of("daily 07:00", "Daily  7:05", "weekdays 18:30", "business-days 18:30", "hourly", "HOURLY",
            "business-days 0:00", "daily 23:59", "cron 0 0 8,12,16 * * MON-FRI", "cron 0 */10 * * * *", "cron 0 45 5 * * SAT");
    static final List<String> SUBSCRIPTION_TEXTS = List.of("daily 07:00", "weekdays 18:30", "business-days 07:30", "hourly", "cron 0 0 12 * * *",
            "weekly mon 07:30", "weekly fri 18:00 business", "weekly sun 0:15", "monthly 1 07:30", "monthly last 18:00", "monthly last 18:00 business",
            "monthly 31 06:00", "monthly 15 09:00 business", "Weekly  MON 07:30", "after-load", "after-load TRD", "AFTER-LOAD trades.v2");
    static final List<String> REFRESH_TEXTS = List.of("daily 06:00", "daily at 06:00", "Daily At 06:00", "weekdays at 18:30", "business-days at 07:30",
            "business days at 07:30", "business days 07:30", "weekly mon 07:00", "monthly last 18:00 business", "hourly", "cron 0 0 6 * * *", "0 6 * * *",
            "*/15 * * * *", "30 7 * * MON-FRI", "after-load", "after-load PNL");
    /** Texts at hours 1 and 2, compared in the ordinary window only (on change days the fix differs on purpose). */
    static final List<String> ONE_AND_TWO_REPORT = List.of("daily 01:30", "daily 02:30", "business-days 02:30", "weekdays 01:00", "cron 0 30 2 * * *");
    static final List<String> ONE_AND_TWO_REFRESH = List.of("weekly sun 01:30", "monthly 1 02:30", "monthly last 02:00 business", "30 2 * * *");
    static final List<String> ONE_AND_TWO_CRON = List.of("0 30 2 * * *", "0 30 1 * * *", "0 0 1,2 * * *", "0 0 0 * * *");
    static final List<String> BAD_TEXTS = java.util.Arrays.asList(null, "", "  ", "daily 25:00", "daily 7", "weekly 07:00", "nightly", "cron 1 2 3",
            "monthly 32 07:00", "every 5m");
    static final List<String> BAD_CRON_LINES = java.util.Arrays.asList(null, "", "0 30 2 * *", "61 * * * * *", "daily 07:00", "0 0 25 * * *");

    static final String FIXTURE = "schedules/old-parser-fires.tsv";

    /** The fires of a next-function from {@code from} (exclusive) to {@code until} (exclusive), each asked from the one before. */
    static List<Instant> fires(Function<ZonedDateTime, ZonedDateTime> next, ZoneId zone, Instant from, Instant until) {
        List<Instant> out = new ArrayList<>();
        ZonedDateTime at = from.atZone(zone);
        for (int i = 0; i < 20000; i++) {
            ZonedDateTime n = next.apply(at);
            if (n == null || !n.toInstant().isBefore(until)) {
                return out;
            }
            out.add(n.toInstant());
            at = n;
        }
        throw new AssertionError("more than 20000 fires");
    }

    /** A list of fires in one line: how many, the first, the last, and a digest of all (so a difference names where to look). */
    static String digest(List<Instant> fires) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (Instant i : fires) {
                md.update(Long.toString(i.getEpochSecond()).getBytes(StandardCharsets.US_ASCII));
                md.update((byte) ',');
            }
            return fires.size() + " " + (fires.isEmpty() ? "-" : fires.getFirst()) + " " + (fires.isEmpty() ? "-" : fires.getLast()) + " "
                    + HexFormat.of().formatHex(md.digest(), 0, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String key(String... parts) {
        StringBuilder b = new StringBuilder();
        for (String p : parts) {
            b.append(b.isEmpty() ? "" : "\t").append(escape(p));
        }
        return b.toString();
    }

    static String escape(String s) {
        return s == null ? "\\N" : s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n");
    }

    /** The fixture as key (every field but the last) to value (the last field). */
    static Map<String, String> fixture() {
        Map<String, String> out = new LinkedHashMap<>();
        try (InputStream in = ScheduleTable.class.getClassLoader().getResourceAsStream(FIXTURE)) {
            if (in == null) {
                throw new AssertionError("the fixture " + FIXTURE + " is missing");
            }
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                int t = line.lastIndexOf('\t');
                out.put(line.substring(0, t), line.substring(t + 1));
            }
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        return out;
    }
}
