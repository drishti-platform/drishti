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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.jobs.schedule.Schedules.Dialect;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The one schedule parser against what the parsers it replaces answered (the fixture {@code schedules/old-parser-fires.tsv}): every spelling each
 * place accepts gives the same fires over three windows (two that hold the spring and autumn clock changes of New York and London), in four
 * zones; refusals keep their words. The only differences are the
 * daylight-saving fix for fixed-hour times in the gap or the repeated hour, pinned on their own below.
 */
@Tag("kernel")
class SchedulesTest {

    private static final Map<String, String> OLD = ScheduleTable.fixture();

    private static String old(String... key) {
        String v = OLD.get(ScheduleTable.key(key));
        assertThat(v).as("the fixture holds %s", String.join(" ", key)).isNotNull();
        return v;
    }

    private static void sameFires(String dialect, String text, Schedule now, List<Integer> windows) {
        for (ZoneId zone : ZONES) {
            for (int w : windows) {
                assertThat(digest(ScheduleTable.fires(t -> now.next(t, zone, NY), zone, WINDOWS[w][0], WINDOWS[w][1])))
                        .as("'%s' (%s) in %s from %s", text, dialect, zone, WINDOWS[w][0]).isEqualTo(old("fires", dialect, text, zone.getId(), Integer.toString(w)));
            }
        }
    }

    private static final List<Integer> ALL = List.of(0, 1, 2);

    // ------------------------------------------------------------------------------------------------ same fires as the old parsers

    @Test
    void cronLinesFireAsTheEngineHostReactiveAndMemoryLakeCronDid() {
        for (String line : CRON_LINES) {
            sameFires("CRON", line, Schedules.cron(line), ALL);
        }
    }

    @Test
    void reportTextsFireAsReportScheduleDid() {
        for (String text : REPORT_TEXTS) {
            Schedule now = Schedules.parse(text, Dialect.REPORT);
            assertThat(now.text()).isEqualTo(old("text", "REPORT", text));
            assertThat(now.afterLoad()).isFalse();
            sameFires("REPORT", text, now, ALL);
        }
    }

    @Test
    void subscriptionTextsFireAsSubscriptionScheduleDid() {
        for (String text : SUBSCRIPTION_TEXTS) {
            Schedule now = Schedules.parse(text, Dialect.SUBSCRIPTION);
            assertThat(now.text()).as(text).isEqualTo(old("text", "SUBSCRIPTION", text));
            assertThat(now.afterLoad() + " " + ScheduleTable.escape(now.loadKind())).as(text).isEqualTo(old("after-load", "SUBSCRIPTION", text));
            sameFires("SUBSCRIPTION", text, now, ALL);
        }
    }

    @Test
    void refreshTextsFireAsRefreshSpecDid() {
        for (String text : REFRESH_TEXTS) {
            assertThat(Schedules.normaliseRefresh(text)).as(text).isEqualTo(old("normalised", "REFRESH", text));
            Schedule now = Schedules.parse(text, Dialect.REFRESH);
            assertThat(now.text()).isEqualTo(old("text", "REFRESH", text));
            assertThat(now.afterLoad() + " " + ScheduleTable.escape(now.loadKind())).as(text).isEqualTo(old("after-load", "REFRESH", text));
            sameFires("REFRESH", text, now, ALL);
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
        for (String bad : BAD_TEXTS) {
            for (Dialect d : List.of(Dialect.REPORT, Dialect.SUBSCRIPTION, Dialect.REFRESH)) {
                String words = refusal(() -> Schedules.parse(bad, d));
                assertThat(words).as("%s '%s'", d, bad).isNotNull();
                assertThat(ScheduleTable.escape(words)).as("%s '%s'", d, bad).isEqualTo(old("refuse", d.name(), bad));
            }
        }
        for (String bad : BAD_CRON_LINES) {
            String words = refusal(() -> Schedules.cron(bad));
            assertThat(words).as("cron '%s'", bad).isNotNull();
            assertThat(ScheduleTable.escape(words)).as("cron '%s'", bad).isEqualTo(old("refuse", "CRON", bad));
        }
        assertThat(Schedules.accepts("weekly mon 07:30", Dialect.SUBSCRIPTION)).isTrue();
        assertThat(Schedules.accepts("weekly mon 07:30", Dialect.REPORT)).isFalse();
        assertThat(Schedules.accepts("0 6 * * *", Dialect.REFRESH)).isTrue();
        assertThat(Schedules.accepts("0 6 * * *", Dialect.SUBSCRIPTION)).isFalse();
    }

    // ---------------------------------------------------------------------------------------------------------- daylight saving

    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    private static List<Instant> fires(Schedule s, String from, String until) {
        return ScheduleTable.fires(t -> s.next(t, NEW_YORK, NY), NEW_YORK, Instant.parse(from), Instant.parse(until));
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
        // the nightly pre-warm at 02:30 is not in the repeated hour: once, as before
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
        List<Integer> ordinary = List.of(ORDINARY);
        for (String text : ONE_AND_TWO_REPORT) {
            sameFires("REPORT", text, Schedules.parse(text, Dialect.REPORT), ordinary);
        }
        for (String text : ONE_AND_TWO_REFRESH) {
            sameFires("REFRESH", text, Schedules.parse(text, Dialect.REFRESH), ordinary);
        }
        for (String line : ONE_AND_TWO_CRON) {
            sameFires("CRON", line, Schedules.cron(line), ordinary);
        }
    }

    // ------------------------------------------------------------------------------------- the fix in other zones

    private static List<Instant> firesIn(Schedule s, ZoneId zone, Instant from, Instant until) {
        return ScheduleTable.fires(t -> s.next(t, zone, NY), zone, from, until);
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
