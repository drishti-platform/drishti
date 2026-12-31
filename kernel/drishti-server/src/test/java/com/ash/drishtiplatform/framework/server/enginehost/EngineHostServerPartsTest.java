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
package com.ash.drishtiplatform.framework.server.enginehost;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.engine.source.RowPredicate;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.Filter;
import com.ash.drishtiplatform.api.engine.LifecycleState;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** The server's side of the engine host: refusals as HTTP, row rules as engine filters, the lifecycle series' numbers, the cron. */
@Tag("kernel")
class EngineHostServerPartsTest {

    @Test
    void refusalsAnswerTheirHttpStatus() {
        assertThat(EngineHostController.status(new EngineException("ENG-5023", EngineException.Kind.REFUSED, "suspended"))).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(EngineHostController.status(new EngineException("ENG-5020", EngineException.Kind.REFUSED, "x"))).isEqualTo(HttpStatus.CONFLICT);
        assertThat(EngineHostController.status(new EngineException("ENG-4003", EngineException.Kind.NOT_PERMITTED, "x"))).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(EngineHostController.status(new EngineException("ENG-5001", EngineException.Kind.LIMIT, "x"))).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(EngineHostController.status(new EngineException("ENG-1014", EngineException.Kind.UNAVAILABLE, "x")))
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void aRowRuleOfOneFieldAndConstantsIsAFilterOthersAreNot() {
        assertThat(new PrincipalAccess.Predicate(RowPredicate.parse("DESK = 'RATES'")).asFilter()).contains(new Filter.Eq("DESK", "RATES"));
        assertThat(new PrincipalAccess.Predicate(RowPredicate.parse("DESK in ('A', 'B')")).asFilter()).hasValueSatisfying(f ->
                assertThat(f).isInstanceOf(Filter.In.class));
        assertThat(new PrincipalAccess.Predicate(RowPredicate.parse("DESK = 'A' and BOOK = 'B'")).asFilter()).isEmpty();
        assertThat(new PrincipalAccess.Predicate(RowPredicate.parse("DESK = 'RATES'")).test(Map.of("DESK", "RATES")::get)).isTrue();
        assertThat(new PrincipalAccess.Predicate(RowPredicate.parse("DESK = 'RATES'")).test(Map.of("DESK", "FX")::get)).isFalse();
    }

    @Test
    void theLifecycleSeriesNumbersAreTheLifecycleDocuments() {
        assertThat(EngineHostConfiguration.state(LifecycleState.RUNNING)).isEqualTo(2);
        assertThat(EngineHostConfiguration.state(LifecycleState.SUSPENDED)).isEqualTo(3);
        assertThat(EngineHostConfiguration.state(LifecycleState.SHUTDOWN)).isEqualTo(5);
    }

    @Test
    void aCronScheduleFiresInItsZone() {
        var trigger = new com.ash.drishtiplatform.framework.enginehost.EngineHost.ScheduledTrigger("var", 1, java.util.List.of("prewarm"), null,
                "0 30 18 * * MON-FRI", java.time.ZoneId.of("America/Toronto"));
        java.util.Optional<Instant> next = com.ash.drishtiplatform.framework.jobs.schedule.Schedules.of(EngineScheduleJobs.definition(trigger).when())
                .next(Instant.parse("2026-11-20T12:00:00Z"), java.time.ZoneId.of("America/Toronto"), null);
        assertThat(next).contains(Instant.parse("2026-11-20T23:30:00Z"));
    }
}
