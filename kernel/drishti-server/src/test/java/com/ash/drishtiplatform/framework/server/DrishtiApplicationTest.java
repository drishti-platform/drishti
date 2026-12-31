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
package com.ash.drishtiplatform.framework.server;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.kernel.preview.JobView;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.jobs.JobService;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false"})
class DrishtiApplicationTest {

    private final SourceRegistry registry;
    private final SourceRouter router;
    private final SutraRegistry sutras;
    private final JobService jobs;

    @Autowired
    DrishtiApplicationTest(SourceRegistry registry, SourceRouter router, SutraRegistry sutras, JobService jobs) {
        this.registry = registry;
        this.router = router;
        this.sutras = sutras;
        this.jobs = jobs;
    }

    /**
     * The node's own jobs, by id: a clock that is added, renamed or lost shows here (a connector's and a table's jobs are named per instance).
     * With this test's settings the data inbox, collaboration purge, edit-log retention and GenUI board sweep are off, so their jobs are absent.
     */
    @Test
    void theNodesSchedulerHoldsEveryClockOfTheServer() {
        assertThat(jobs.list()).extracting(JobView::id).filteredOn(id -> !id.startsWith("host/source-") && !id.startsWith("host/memory-lake-"))
                .containsExactlyInAnyOrder("host/access-log-prune", "host/alerts", "host/artifact-prune", "host/bi-refresh-due", "host/bi-run-schedules",
                        "host/bi-run-sweep", "host/bi-store-trim", "host/design-sweep", "host/hot-keeper", "host/hot-tick", "host/hot-warmup",
                        "host/inbox-purge", "host/lake-maintenance-schedules", "host/load-expectations", "host/measure-snapshot",
                        "host/quality-housekeeping", "host/reports-due", "host/subscriptions-due", "host/upload-retention");
    }

    @Test
    void loadsTheReferenceSutras() {
        assertThat(sutras.all()).extracting(s -> s.id())
                .containsExactlyInAnyOrder("book-pnl@1", "fx-swap@2", "irs-vanilla@3", "listed-future@1", "netting-set@1");
        assertThat(sutras.problems()).isEmpty();
    }

    @Test
    void startsWithTheDemoSourceAndServesReferenceEntities() {
        assertThat(registry.plugin("demo")).isPresent();
        assertThat(registry.plugin("file")).isPresent();
        assertThat(router.fetch(EntityRef.of("trade", "IRS-48213")).join().provenance().source()).isEqualTo("aero-risk");
    }
}
