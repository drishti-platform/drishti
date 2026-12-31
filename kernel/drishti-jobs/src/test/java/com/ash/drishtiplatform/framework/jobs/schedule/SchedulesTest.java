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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.common.schedule.ReportSchedule;
import com.ash.drishtiplatform.framework.common.schedule.SubscriptionSchedule;
import com.ash.drishtiplatform.framework.jobs.schedule.Schedules.Dialect;
import com.ash.drishtiplatform.rachana.el.BusinessCalendar;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.support.CronExpression;

/**
 * The one schedule parser against the parsers it replaces: every spelling each place accepts gives the same fires over three windows (two
 * that hold the spring and autumn clock changes of New York and London, in four zones; refusals keep their words. The only differences are the
 * daylight-saving fix for fixed-hour times in the gap or the repeated hour, pinned on their own below.
 */
@Tag("kernel")
class SchedulesTest {

    private static final BusinessCalendar NY = BusinessCalendar.of("USNY");
    private static final List<ZoneId> ZONES = List.of(ZoneId.of("America/New_York"), ZoneId.of("Europe/London"), ZoneId.of("UTC"),
            ZoneId.of("Asia/Kolkata"));
    /** Three windows: 2027-03-14 (New York forward), 2027-03-28 (London forward); 2027-10-31 (London back), 2027-11-07 (New York back). */
    private static final Instant[][] WINDOWS = {
        {Instant.parse("2027-03-08T00:00:00Z"), Instant.parse("2027-03-30T00:00:00Z")},
        {Instant.parse("2027-10-25T00:00:00Z"), Instant.parse("2027-11-09T00:00:00Z")},
        {Instant.parse("2027-01-25T00:00:00Z"), Instant.parse("2027-03-03T00:00:00Z")},   // month ends, a holiday (02-15)
    };

    /** The fires of a next-function from {@code from} (exclusive) to {@code until} (exclusive), each asked from the one before. */
    private static List<Instant> fires(Function<ZonedDateTime, ZonedDateTime> next, ZoneId zone, Instant from, Instant until) {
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

    private static void sameFires(String text, Function<ZonedDateTime, ZonedDateTime> old, Schedule now) {
        for (ZoneId zone : ZONES) {
            for (Instant[] w : WINDOWS) {
                List<Instant> was = fires(old, zone, w[0], w[1]);
                List<Instant> is = fires(t -> now.next(t, zone, NY), zone, w[0], w[1]);
                assertThat(is).as("'%s' in %s from %s", text, zone, w[0]).isEqualTo(was);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ same fires as the old parsers

    private static final List<String> CRON_LINES = List.of("0 30 18 * * MON-FRI", "0 0 6 * * *", "0 */15 * * * *", "0 0 * * * *",
            "0 30 * * * *", "0 0 8,12,16 * * MON-FRI", "0 0 0 1 * *", "0 0 23 L * ?", "30 5 7 ? * SUN", "0 0 9-17/4 * * *", "0 0 0 29 2 *");

    @Test
    void cronLinesFireAsTheEngineHostReactiveAndMemoryLakeCronDid() {
        for (String line : CRON_LINES) {
            CronExpression old = CronExpression.parse(line);
            sameFires(line, old::next, Schedules.cron(line));
        }
    }

    private static final List<String> REPORT_TEXTS = List.of("daily 07:00", "Daily  7:05", "weekdays 18:30", "business-days 18:30", "hourly",
            "HOURLY", "business-days 0:00", "daily 23:59", "cron 0 0 8,12,16 * * MON-FRI", "cron 0 */10 * * * *", "cron 0 45 5 * * SAT");

    @Test
    void reportTextsFireAsReportScheduleDid() {
        for (String text : REPORT_TEXTS) {
            ReportSchedule old = ReportSchedule.parse(text);
            Schedule now = Schedules.parse(text, Dialect.REPORT);
            assertThat(now.text()).isEqualTo(old.toString());
            assertThat(now.afterLoad()).isFalse();
            for (ZoneId zone : ZONES) {
                for (Instant[] w : WINDOWS) {
                    assertThat(fires(t -> now.next(t, zone, NY), zone, w[0], w[1])).as("'%s' in %s", text, zone)
                            .isEqualTo(fires(t -> old.next(t, zone, NY), zone, w[0], w[1]));
                }
            }
        }
    }

    private static final List<String> SUBSCRIPTION_TEXTS = List.of("daily 07:00", "weekdays 18:30", "business-days 07:30", "hourly",
            "cron 0 0 12 * * *", "weekly mon 07:30", "weekly fri 18:00 business", "weekly sun 0:15", "monthly 1 07:30", "monthly last 18:00",
            "monthly last 18:00 business", "monthly 31 06:00", "monthly 15 09:00 business", "Weekly  MON 07:30", "after-load", "after-load TRD",
            "AFTER-LOAD trades.v2");

    @Test
    void subscriptionTextsFireAsSubscriptionScheduleDid() {
        for (String text : SUBSCRIPTION_TEXTS) {
            SubscriptionSchedule old = SubscriptionSchedule.parse(text);
            Schedule now = Schedules.parse(text, Dialect.SUBSCRIPTION);
            assertThat(now.text()).as(text).isEqualTo(old.toString());
            assertThat(now.afterLoad()).as(text).isEqualTo(old.isAfterLoad());
            assertThat(now.loadKind()).as(text).isEqualTo(old.loadKind());
            for (ZoneId zone : ZONES) {
                for (Instant[] w : WINDOWS) {
                    assertThat(fires(t -> now.next(t, zone, NY), zone, w[0], w[1])).as("'%s' in %s", text, zone)
                            .isEqualTo(fires(t -> old.next(t, zone, NY), zone, w[0], w[1]));
                }
            }
        }
    }

    /** The dataset refresh reader's text step, as it was (the old class lives in a capability; its body is kept here as the oracle). */
    private static String oldRefreshNormalise(String raw) {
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

    private static final List<String> REFRESH_TEXTS = List.of("daily 06:00", "daily at 06:00", "Daily At 06:00", "weekdays at 18:30",
            "business-days at 07:30", "business days at 07:30", "business days 07:30", "weekly mon 07:00", "monthly last 18:00 business", "hourly",
            "cron 0 0 6 * * *", "0 6 * * *", "*/15 * * * *", "30 7 * * MON-FRI", "after-load", "after-load PNL");

    @Test
    void refreshTextsFireAsRefreshSpecDid() {
        for (String text : REFRESH_TEXTS) {
            assertThat(Schedules.normaliseRefresh(text)).as(text).isEqualTo(oldRefreshNormalise(text));
            SubscriptionSchedule old = SubscriptionSchedule.parse(oldRefreshNormalise(text));
            Schedule now = Schedules.parse(text, Dialect.REFRESH);
            assertThat(now.text()).isEqualTo(old.toString());
            assertThat(now.afterLoad()).isEqualTo(old.isAfterLoad());
            for (ZoneId zone : ZONES) {
                for (Instant[] w : WINDOWS) {
                    assertThat(fires(t -> now.next(t, zone, NY), zone, w[0], w[1])).as("'%s' in %s", text, zone)
                            .isEqualTo(fires(t -> old.next(t, zone, NY), zone, w[0], w[1]));
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------------- refusals

    private static String refusal(Runnable r) {
        try {
            r.run();
            return null;
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }

    @Test
    void refusalsKeepTheirWords() {
        for (String bad : java.util.Arrays.asList(null, "", "  ", "daily 25:00", "daily 7", "weekly 07:00", "nightly", "cron 1 2 3", "monthly 32 07:00", "every 5m")) {
            assertThat(refusal(() -> Schedules.parse(bad, Dialect.REPORT))).as("report '%s'", bad).isEqualTo(refusal(() -> ReportSchedule.parse(bad)))
                    .isNotNull();
            assertThat(refusal(() -> Schedules.parse(bad, Dialect.SUBSCRIPTION))).as("subscription '%s'", bad)
                    .isEqualTo(refusal(() -> SubscriptionSchedule.parse(bad))).isNotNull();
            assertThat(refusal(() -> Schedules.parse(bad, Dialect.REFRESH))).as("refresh '%s'", bad)
                    .isEqualTo(refusal(() -> SubscriptionSchedule.parse(oldRefreshNormalise(bad)))).isNotNull();
        }
        for (String bad : java.util.Arrays.asList(null, "", "0 30 2 * *", "61 * * * * *", "daily 07:00", "0 0 25 * * *")) {
            assertThat(refusal(() -> Schedules.cron(bad))).as("cron '%s'", bad).isEqualTo(refusal(() -> CronExpression.parse(bad))).isNotNull();
        }
        assertThat(Schedules.accepts("weekly mon 07:30", Dialect.SUBSCRIPTION)).isTrue();
        assertThat(Schedules.accepts("weekly mon 07:30", Dialect.REPORT)).isFalse();
        assertThat(Schedules.accepts("0 6 * * *", Dialect.REFRESH)).isTrue();
        assertThat(Schedules.accepts("0 6 * * *", Dialect.SUBSCRIPTION)).isFalse();
    }

    // ---------------------------------------------------------------------------------------------------------- daylight saving

    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    private static List<Instant> fires(Schedule s, String from, String until) {
        return fires(t -> s.next(t, NEW_YORK, NY), NEW_YORK, Instant.parse(from), Instant.parse(until));
    }

    @Test
    void aTimeInTheSpringGapFiresOnceAtTheShiftedTime() {
        // 2027-03-14: 02:00 EST becomes 03:00 EDT; 02:30 fires at 03:30 EDT (the old cron skipped the day)
        assertThat(fires(Schedules.cron("0 30 2 * * *"), "2027-03-13T05:00:00Z", "2027-03-16T04:00:00Z")).containsExactly(
                Instant.parse("2027-03-13T07:30:00Z"), Instant.parse("2027-03-14T07:30:00Z"), Instant.parse("2027-03-15T06:30:00Z"));
        assertThat(fires(Schedules.parse("business-days 02:30", Dialect.REPORT), "2027-03-14T05:00:00Z", "2027-03-16T04:00:00Z"))
                .containsExactly(Instant.parse("2027-03-15T06:30:00Z"));       // Sunday 03-14 is not a business day: nothing to shift
        assertThat(fires(Schedules.parse("daily 02:30", Dialect.SUBSCRIPTION), "2027-03-14T05:00:00Z", "2027-03-15T04:00:00Z"))
                .containsExactly(Instant.parse("2027-03-14T07:30:00Z"));
        // a range over the gap fires once per local time that exists, the shifted one merging with 03:30
        assertThat(fires(Schedules.cron("0 30 1-3 * * *"), "2027-03-14T05:00:00Z", "2027-03-15T04:00:00Z")).containsExactly(
                Instant.parse("2027-03-14T06:30:00Z"), Instant.parse("2027-03-14T07:30:00Z"));
    }

    @Test
    void aTimeInTheRepeatedHourFiresOnceAtItsFirstOccurrence() {
        // 2027-11-07: 02:00 EDT goes back to 01:00 EST; 01:30 fires at 01:30 EDT only (the old cron fired at both)
        assertThat(fires(Schedules.cron("0 30 1 * * *"), "2027-11-06T04:00:00Z", "2027-11-09T05:00:00Z")).containsExactly(
                Instant.parse("2027-11-06T05:30:00Z"), Instant.parse("2027-11-07T05:30:00Z"), Instant.parse("2027-11-08T06:30:00Z"));
        // asked from inside the second pass, the next is the next day's
        assertThat(Schedules.cron("0 30 1 * * *").next(Instant.parse("2027-11-07T06:10:00Z"), NEW_YORK, NY))
                .contains(Instant.parse("2027-11-08T06:30:00Z"));
        // fixed hours 1 and 2: from inside the second pass, 02:00 EST comes next (not skipped)
        assertThat(Schedules.cron("0 0 1,2 * * *").next(Instant.parse("2027-11-07T06:10:00Z"), NEW_YORK, NY))
                .contains(Instant.parse("2027-11-07T07:00:00Z"));
        // the VaR pre-warm at 02:30 is not in the repeated hour: once, as before
        assertThat(fires(Schedules.cron("0 30 2 * * *"), "2027-11-06T04:00:00Z", "2027-11-09T05:00:00Z")).containsExactly(
                Instant.parse("2027-11-06T06:30:00Z"), Instant.parse("2027-11-07T07:30:00Z"), Instant.parse("2027-11-08T07:30:00Z"));
    }

    @Test
    void elapsedCronLinesKeepTheirSpacingThroughBothChanges() {
        // hour field '*': every 30 minutes on both days, as before
        assertThat(fires(Schedules.cron("0 */30 * * * *"), "2027-03-14T06:00:00Z", "2027-03-14T08:00:00Z")).containsExactly(
                Instant.parse("2027-03-14T06:30:00Z"), Instant.parse("2027-03-14T07:00:00Z"), Instant.parse("2027-03-14T07:30:00Z"));
        assertThat(fires(Schedules.cron("0 0 * * * *"), "2027-11-07T04:30:00Z", "2027-11-07T07:30:00Z")).containsExactly(
                Instant.parse("2027-11-07T05:00:00Z"), Instant.parse("2027-11-07T06:00:00Z"), Instant.parse("2027-11-07T07:00:00Z"));
    }

    @Test
    void weeklyAndMonthlyTextsAlreadyFollowedTheFixedTimeRule() {
        // weekly sun 02:30 on 2027-03-14 fires at 03:30 EDT, and weekly sun 01:30 on 2027-11-07 once
        assertThat(fires(Schedules.parse("weekly sun 02:30", Dialect.SUBSCRIPTION), "2027-03-13T00:00:00Z", "2027-03-15T00:00:00Z"))
                .containsExactly(Instant.parse("2027-03-14T07:30:00Z"));
        assertThat(fires(Schedules.parse("weekly sun 01:30", Dialect.SUBSCRIPTION), "2027-11-06T00:00:00Z", "2027-11-08T00:00:00Z"))
                .containsExactly(Instant.parse("2027-11-07T05:30:00Z"));
    }

    @Test
    void afterLoadNeverFiresByTheClock() {
        Schedule s = Schedules.parse("after-load TRD", Dialect.SUBSCRIPTION);
        assertThat(s.afterLoad()).isTrue();
        assertThat(s.loadKind()).isEqualTo("TRD");
        assertThat(s.next(Instant.parse("2027-01-04T00:00:00Z"), NEW_YORK, NY)).isEmpty();
        assertThatThrownBy(() -> Schedules.parse("after-load TRD", Dialect.REPORT)).hasMessageContaining("is not a schedule");
    }

    // ------------------------------------------------------------------------------------------- hours 1 and 2 on ordinary days

    @Test
    void textsAtOneAndTwoFireAsBeforeOnDaysWithoutAClockChange() {
        Instant from = WINDOWS[2][0];
        Instant until = WINDOWS[2][1];
        for (String text : List.of("daily 01:30", "daily 02:30", "business-days 02:30", "weekdays 01:00", "cron 0 30 2 * * *")) {
            ReportSchedule old = ReportSchedule.parse(text);
            Schedule now = Schedules.parse(text, Dialect.REPORT);
            for (ZoneId zone : ZONES) {
                assertThat(fires(t -> now.next(t, zone, NY), zone, from, until)).as("'%s' in %s", text, zone)
                        .isEqualTo(fires(t -> old.next(t, zone, NY), zone, from, until));
            }
        }
        for (String text : List.of("weekly sun 01:30", "monthly 1 02:30", "monthly last 02:00 business", "30 2 * * *")) {
            SubscriptionSchedule old = SubscriptionSchedule.parse(oldRefreshNormalise(text));
            Schedule now = Schedules.parse(text, Dialect.REFRESH);
            for (ZoneId zone : ZONES) {
                assertThat(fires(t -> now.next(t, zone, NY), zone, from, until)).as("'%s' in %s", text, zone)
                        .isEqualTo(fires(t -> old.next(t, zone, NY), zone, from, until));
            }
        }
        for (String line : List.of("0 30 2 * * *", "0 30 1 * * *", "0 0 1,2 * * *", "0 0 0 * * *")) {
            CronExpression old = CronExpression.parse(line);
            for (ZoneId zone : ZONES) {
                assertThat(fires(t -> Schedules.cron(line).next(t, zone, NY), zone, from, until)).as("'%s' in %s", line, zone)
                        .isEqualTo(fires(old::next, zone, from, until));
            }
        }
    }

    // ------------------------------------------------------------------------------------- the fix in other zones

    private static List<Instant> firesIn(Schedule s, ZoneId zone, Instant from, Instant until) {
        return fires(t -> s.next(t, zone, NY), zone, from, until);
    }

    @Test
    void londonFiresOnceInTheGapAndOnceInTheRepeatedHour() {
        ZoneId london = ZoneId.of("Europe/London");
        // 2027-03-28: 01:00 GMT becomes 02:00 BST, so 01:30 fires at 02:30 BST
        assertThat(firesIn(Schedules.cron("0 30 1 * * *"), london, Instant.parse("2027-03-28T00:00:00Z"), Instant.parse("2027-03-29T00:00:00Z")))
                .containsExactly(Instant.parse("2027-03-28T01:30:00Z"));
        // 2027-10-31: 02:00 BST goes back to 01:00 GMT; 01:30 once, at its BST occurrence
        assertThat(firesIn(Schedules.cron("0 30 1 * * *"), london, Instant.parse("2027-10-30T23:00:00Z"), Instant.parse("2027-11-01T00:00:00Z")))
                .containsExactly(Instant.parse("2027-10-31T00:30:00Z"));
    }

    @Test
    void aHalfHourZoneShiftsByItsHalfHour() {
        ZoneId lordHowe = ZoneId.of("Australia/Lord_Howe");
        java.time.zone.ZoneOffsetTransition gap = lordHowe.getRules().nextTransition(Instant.parse("2027-09-01T00:00:00Z"));
        assertThat(gap.isGap()).isTrue();
        assertThat(gap.getDuration()).isEqualTo(java.time.Duration.ofMinutes(30));
        java.time.LocalDateTime inGap = gap.getDateTimeBefore().plusMinutes(15);        // 02:15, which does not exist
        String line = "0 " + inGap.getMinute() + " " + inGap.getHour() + " * * *";
        List<Instant> f = firesIn(Schedules.cron(line), lordHowe, gap.getInstant().minusSeconds(6 * 3600), gap.getInstant().plusSeconds(6 * 3600));
        assertThat(f).containsExactly(gap.getInstant().plusSeconds(15 * 60));             // 02:45 local, 15 minutes after the change
        java.time.zone.ZoneOffsetTransition back = lordHowe.getRules().nextTransition(Instant.parse("2027-03-01T00:00:00Z"));
        assertThat(back.isOverlap()).isTrue();
        java.time.LocalDateTime twice = back.getDateTimeAfter().plusMinutes(15);         // 01:45, which occurs twice
        String l2 = "0 " + twice.getMinute() + " " + twice.getHour() + " * * *";
        assertThat(firesIn(Schedules.cron(l2), lordHowe, back.getInstant().minusSeconds(3 * 3600), back.getInstant().plusSeconds(3 * 3600)))
                .containsExactly(back.getInstant().minusSeconds(15 * 60));                 // the first 01:45
    }

    @Test
    void aMidnightGapMovesADailyMidnightLineAndItsMacroAlike() {
        ZoneId santiago = ZoneId.of("America/Santiago");
        java.time.zone.ZoneOffsetTransition gap = santiago.getRules().nextTransition(Instant.parse("2027-08-01T00:00:00Z"));
        assertThat(gap.isGap()).isTrue();
        assertThat(gap.getDateTimeBefore().toLocalTime()).isEqualTo(java.time.LocalTime.MIDNIGHT);
        Instant from = gap.getInstant().minusSeconds(26 * 3600);
        Instant until = gap.getInstant().plusSeconds(20 * 3600);
        List<Instant> plain = firesIn(Schedules.cron("0 0 0 * * *"), santiago, from, until);
        assertThat(firesIn(Schedules.cron("@daily"), santiago, from, until)).isEqualTo(plain);
        assertThat(plain).hasSize(2).last().isEqualTo(gap.getInstant());               // 01:00 local on the day midnight does not exist
    }

    // --------------------------------------------------------------------------------- which lines are fixed-time

    @Test
    void aLineIsElapsedWhenItsHoursCoverTheWholeDay() {
        for (String elapsed : List.of("0 0 * * * *", "0 0 0-23 * * *", "0 0 0/1 * * *", "0 0 */1 * * *", "0 */15 * * * *", "@hourly", "0 0 0-11,12-23 * * *")) {
            assertThat(Schedules.cron(elapsed)).as(elapsed).extracting(c -> fixed(elapsed)).isEqualTo(false);
        }
        for (String fixed : List.of("0 0 */2 * * *", "@daily", "@weekly", "0 * 1 * * *", "0 30 2 * * *", "0 0 1-22 * * *", "0 0 0/2 * * *")) {
            assertThat(fixed(fixed)).as(fixed).isTrue();
        }
        // 0-23 and 0/1 keep every hour through the autumn change, as * does
        for (String hourly : List.of("0 0 0-23 * * *", "0 0 0/1 * * *", "0 0 * * * *")) {
            assertThat(fires(Schedules.cron(hourly), "2027-11-07T04:30:00Z", "2027-11-07T07:30:00Z")).as(hourly).containsExactly(
                    Instant.parse("2027-11-07T05:00:00Z"), Instant.parse("2027-11-07T06:00:00Z"), Instant.parse("2027-11-07T07:00:00Z"));
        }
        // every minute inside one fixed hour: the first 01:xx only
        assertThat(fires(Schedules.cron("0 * 1 * * *"), "2027-11-07T04:00:00Z", "2027-11-07T08:00:00Z")).hasSize(60)
                .startsWith(Instant.parse("2027-11-07T05:00:00Z")).endsWith(Instant.parse("2027-11-07T05:59:00Z"));
    }

    private static boolean fixed(String line) {
        return Schedules.isFixedTime(line);
    }

    // ------------------------------------------------------------------------------------------------ the job dialect

    @Test
    void theJobDialectReadsCronLinesAndEveryTimedText() {
        for (String text : List.of("0 30 2 * * *", "@daily", "daily 07:00", "daily at 07:00", "0 6 * * *", "weekly mon 07:30 business", "hourly",
                "cron 0 0 8 * * MON-FRI", "business days 18:30")) {
            assertThat(Schedules.accepts(text, Dialect.JOB)).as(text).isTrue();
        }
        assertThat(refusal(() -> Schedules.parse("after-load TRD", Dialect.JOB))).contains("also-on: load-ready");
        assertThat(refusal(() -> Schedules.parse("nightly", Dialect.JOB))).startsWith("'nightly' is not a job schedule: use a cron line");
        assertThat(refusal(() -> Schedules.parse("0 0 25 * * *", Dialect.JOB))).startsWith("'0 0 25 * * *' is not a cron line (six fields");
        assertThat(refusal(() -> Schedules.parse(null, Dialect.JOB))).contains("is not a job schedule");
        // the same fires as the dialect the text came from
        assertThat(fires(Schedules.parse("0 6 * * *", Dialect.JOB), "2027-02-01T00:00:00Z", "2027-02-08T00:00:00Z"))
                .isEqualTo(fires(Schedules.parse("0 6 * * *", Dialect.REFRESH), "2027-02-01T00:00:00Z", "2027-02-08T00:00:00Z"));
    }

    @Test
    void aJobScheduleBecomesASchedule() {
        var api = com.ash.drishtiplatform.api.kernel.preview.JobSchedule.class;
        assertThat(api).isNotNull();
        Schedule every = Schedules.of(com.ash.drishtiplatform.api.kernel.preview.JobSchedule.every(java.time.Duration.ofMinutes(10)));
        assertThat(every.next(Instant.parse("2027-11-07T05:55:00Z"), NEW_YORK, NY)).contains(Instant.parse("2027-11-07T06:05:00Z"));  // elapsed through the change
        Schedule daily = Schedules.of(com.ash.drishtiplatform.api.kernel.preview.JobSchedule.at("0 30 2 * * *", NEW_YORK).businessDays(null));
        assertThat(fires(daily, "2027-03-12T00:00:00Z", "2027-03-16T00:00:00Z")).containsExactly(
                Instant.parse("2027-03-12T07:30:00Z"), Instant.parse("2027-03-15T06:30:00Z"));   // Friday, then Monday
        assertThat(Schedules.of(com.ash.drishtiplatform.api.kernel.preview.JobSchedule.none())).isNull();
        assertThatThrownBy(() -> Schedules.of(com.ash.drishtiplatform.api.kernel.preview.JobSchedule.every(java.time.Duration.ofMinutes(1)).businessDays(null)))
                .hasMessageContaining("days: business goes with a cron text");
        assertThatThrownBy(() -> Schedules.of(com.ash.drishtiplatform.api.kernel.preview.JobSchedule.at("after-load", null)))
                .hasMessageContaining("also-on");
    }
}
