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
package com.ash.drishtiplatform.framework.server.modules.host;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The kernel's tool surfaces are host kinds a Sutra of ours may place: they join the drishti profile with the server and leave with it. */
@Tag("kernel")
class KernelHostKindsTest {

    @Test
    void theBiReportTheDesignerAndThePivotWorkbenchJoinAndLeave() {
        // the kinds are the process's: a server of an earlier test in this JVM (a cached Spring context) may already hold them, and they then stay
        boolean heldBefore = DrishtiRachana.hostKinds().stream().anyMatch(k -> k.kind().equals("bi.report"));
        KernelHostKinds kinds = new KernelHostKinds();
        kinds.join();
        try {
            assertThat(DrishtiRachana.hostKinds()).extracting(com.ash.drishtiplatform.rachana.model.HostKind::kind).contains("bi.report", "bi.designer", "pivot.workbench");
            var report = DrishtiRachana.hostKinds().stream().filter(k -> k.kind().equals("bi.report")).findFirst().orElseThrow();
            assertThat(report.options()).containsKeys("report", "page");
            assertThat(report.options().get("report").required()).isTrue();
            assertThat(report.events()).contains("visual-click");
            assertThat(report.alt()).isNotBlank();
            var parsed = DrishtiRachana.parser().parse("""
                    rachana: 1.4
                    sutra: tool-surface
                    version: 1
                    match: { kind: trade, priority: 1 }
                    title: { id: "'Tool'" }
                    panels:
                      - { id: r, kind: bi.report, report: daily }
                      - { id: w, kind: pivot.workbench, table: trades, rows: [ DESK ] }
                    """, "tool-surface.sutra.yaml", "test");
            assertThat(parsed.panels()).hasSize(2);
        } finally {
            kinds.leave();
        }
        var after = DrishtiRachana.hostKinds().stream().map(com.ash.drishtiplatform.rachana.model.HostKind::kind).toList();
        if (heldBefore) {
            assertThat(after).as("another server in this JVM still holds the kinds").contains("bi.report", "bi.designer", "pivot.workbench");
        } else {
            assertThat(after).doesNotContain("bi.report", "bi.designer", "pivot.workbench");
        }
    }
}
