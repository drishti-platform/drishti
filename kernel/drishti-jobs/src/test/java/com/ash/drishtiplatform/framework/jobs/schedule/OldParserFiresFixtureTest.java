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

import static com.ash.drishtiplatform.framework.jobs.schedule.ScheduleTable.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.common.schedule.ReportSchedule;
import com.ash.drishtiplatform.framework.common.schedule.SubscriptionSchedule;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.support.CronExpression;

/**
 * Writes what the old schedule readers answer for the schedule table into {@code schedules/old-parser-fires.tsv}, and checks the file still
 * says so while the old readers exist ({@code -Dfixture.write=true} rewrites it). It goes with the old readers; the comparison in
 * {@link SchedulesTest} reads the file and stays.
 */
@Tag("kernel")
class OldParserFiresFixtureTest {

    /** The dataset refresh reader's text step, as it was (its class lives in a capability; its body is kept here as the oracle). */
    static String oldRefreshNormalise(String raw) {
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

    private static String refusal(Runnable r) {
        try {
            r.run();
            return null;
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }

    private static void fires(Map<String, String> out, String dialect, String text, Function<ZoneId, Function<ZonedDateTime, ZonedDateTime>> next,
            List<Integer> windows) {
        for (ZoneId zone : ZONES) {
            for (int w : windows) {
                Instant[] win = WINDOWS[w];
                out.put(key("fires", dialect, text, zone.getId(), Integer.toString(w)), digest(ScheduleTable.fires(next.apply(zone), zone, win[0], win[1])));
            }
        }
    }

    static Map<String, String> fromTheOldReaders() {
        Map<String, String> out = new LinkedHashMap<>();
        List<Integer> all = List.of(0, 1, 2);
        List<Integer> ordinary = List.of(ORDINARY);
        for (String line : CRON_LINES) {
            fires(out, "CRON", line, z -> CronExpression.parse(line)::next, all);
        }
        for (String line : ONE_AND_TWO_CRON) {
            fires(out, "CRON", line, z -> CronExpression.parse(line)::next, ordinary);
        }
        for (List<String> texts : List.of(REPORT_TEXTS, ONE_AND_TWO_REPORT)) {
            for (String text : texts) {
                ReportSchedule old = ReportSchedule.parse(text);
                out.put(key("text", "REPORT", text), old.toString());
                fires(out, "REPORT", text, z -> t -> old.next(t, z, NY), texts == REPORT_TEXTS ? all : ordinary);
            }
        }
        for (String text : SUBSCRIPTION_TEXTS) {
            SubscriptionSchedule old = SubscriptionSchedule.parse(text);
            out.put(key("text", "SUBSCRIPTION", text), old.toString());
            out.put(key("after-load", "SUBSCRIPTION", text), old.isAfterLoad() + " " + escape(old.loadKind()));
            fires(out, "SUBSCRIPTION", text, z -> t -> old.next(t, z, NY), all);
        }
        for (List<String> texts : List.of(REFRESH_TEXTS, ONE_AND_TWO_REFRESH)) {
            for (String text : texts) {
                String norm = oldRefreshNormalise(text);
                SubscriptionSchedule old = SubscriptionSchedule.parse(norm);
                out.put(key("normalised", "REFRESH", text), norm);
                out.put(key("text", "REFRESH", text), old.toString());
                out.put(key("after-load", "REFRESH", text), old.isAfterLoad() + " " + escape(old.loadKind()));
                fires(out, "REFRESH", text, z -> t -> old.next(t, z, NY), texts == REFRESH_TEXTS ? all : ordinary);
            }
        }
        for (String bad : BAD_TEXTS) {
            out.put(key("refuse", "REPORT", bad), escape(refusal(() -> ReportSchedule.parse(bad))));
            out.put(key("refuse", "SUBSCRIPTION", bad), escape(refusal(() -> SubscriptionSchedule.parse(bad))));
            out.put(key("refuse", "REFRESH", bad), escape(refusal(() -> SubscriptionSchedule.parse(oldRefreshNormalise(bad)))));
        }
        for (String bad : BAD_CRON_LINES) {
            out.put(key("refuse", "CRON", bad), escape(refusal(() -> CronExpression.parse(bad))));
        }
        return out;
    }

    @Test
    void theFixtureSaysWhatTheOldReadersAnswer() throws IOException {
        Map<String, String> now = fromTheOldReaders();
        if (Boolean.getBoolean("fixture.write")) {
            StringBuilder b = new StringBuilder();
            b.append("# What the schedule readers Jobs replaced answered for the schedule table (written by OldParserFiresFixtureTest).\n");
            b.append("# fires: count, first, last and a digest of every fire in the window, each asked from the one before.\n");
            now.forEach((k, v) -> b.append(k).append('\t').append(v.contains("\t") ? escape(v) : v).append('\n'));
            Path file = Path.of("src/test/resources", FIXTURE);
            Files.createDirectories(file.getParent());
            Files.writeString(file, b.toString(), StandardCharsets.UTF_8);
        }
        assertThat(fixture()).containsExactlyEntriesOf(now);
    }
}
