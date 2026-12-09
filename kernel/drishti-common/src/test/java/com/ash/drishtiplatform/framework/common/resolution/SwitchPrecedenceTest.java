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
package com.ash.drishtiplatform.framework.common.resolution;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.common.resolution.SwitchPrecedence.Effective;
import com.ash.drishtiplatform.framework.common.resolution.SwitchPrecedence.Levels;
import com.ash.drishtiplatform.framework.common.resolution.SwitchPrecedence.Source;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * S-T4 (i9b lane C), its pure part: the six levels of a switch, highest first, a reset that leads back to the file, and the words Admin
 * shows ({@code source}, {@code differs}, what overrides it). The Admin JSON and the file watcher under a ledger entry follow after i9a merges.
 */
@Tag("kernel")
class SwitchPrecedenceTest {

    private static SwitchSnapshot.Entry entry(String scope, String name, String grantee, Boolean on) {
        return new SwitchSnapshot.Entry(scope, name, grantee, on, "why", "ann", 42L << 16, "n-aaaaaaaaaa", Instant.parse("2026-11-30T10:00:00Z"));
    }

    private static Effective decide(Boolean setting, SwitchSnapshot.Entry node, SwitchSnapshot.Entry all, Boolean site, Boolean release, Boolean shipped) {
        return SwitchPrecedence.decide(new Levels(setting, setting == null ? null : "-Ddrishti.engines.blas.enabled", node, all, site, release, shipped));
    }

    @Test
    void eachLevelWinsOverEveryLevelBelowIt() {
        SwitchSnapshot.Entry nodeOff = entry("engine", "blas", "n-aaaaaaaaaa", false);
        SwitchSnapshot.Entry allOn = entry("engine", "blas", "*", true);

        Effective s = decide(true, nodeOff, allOn, false, false, false);
        assertThat(s.on()).isTrue();
        assertThat(s.source()).isEqualTo(Source.SETTING);
        assertThat(s.overriddenBy()).as("Admin says what overrides it, and where").isEqualTo("-Ddrishti.engines.blas.enabled");

        Effective n = decide(null, nodeOff, allOn, true, true, true);
        assertThat(n.on()).isFalse();
        assertThat(n.source()).isEqualTo(Source.LEDGER_NODE);
        assertThat(n.overriddenBy()).isNull();

        Effective a = decide(null, null, allOn, false, false, false);
        assertThat(a.on()).isTrue();
        assertThat(a.source()).isEqualTo(Source.LEDGER_ALL);

        assertThat(decide(null, null, null, false, true, true)).extracting(Effective::on, Effective::source).containsExactly(false, Source.SITE_FILE);
        assertThat(decide(null, null, null, null, false, true)).extracting(Effective::on, Effective::source).containsExactly(false, Source.RELEASE_FILE);
        assertThat(decide(null, null, null, null, null, false)).extracting(Effective::on, Effective::source).containsExactly(false, Source.SHIPPED);
        assertThat(decide(null, null, null, null, null, null)).as("nothing says: on").extracting(Effective::on).isEqualTo(true);
    }

    @Test
    void aResetHasNoOpinionSoTheFileDecidesAgain() {
        SwitchSnapshot.Entry reset = entry("module", "market-risk", "*", null);
        assertThat(reset.reset()).isTrue();
        Effective e = decide(null, null, reset, false, true, true);
        assertThat(e.on()).isFalse();
        assertThat(e.source()).isEqualTo(Source.SITE_FILE);
        assertThat(e.ledger()).isNull();
        assertThat(e.differs()).isFalse();

        // a reset of this node's engine entry falls to the entry for every node, not to the file
        Effective n = decide(null, entry("engine", "blas", "n-aaaaaaaaaa", null), entry("engine", "blas", "*", false), true, null, null);
        assertThat(n.on()).isFalse();
        assertThat(n.source()).isEqualTo(Source.LEDGER_ALL);
    }

    @Test
    void differsIsSetWhenTheLedgerDecidesAgainstTheFile() {
        Effective d = decide(null, null, entry("module", "market-risk", "*", true), false, null, null);
        assertThat(d.on()).isTrue();
        assertThat(d.differs()).as("file says off, ledger says on: the ledger wins").isTrue();
        assertThat(d.file()).isFalse();
        assertThat(d.source().words()).isEqualTo("ledger: all nodes");
        assertThat(d.ledger().actor()).isEqualTo("ann");

        assertThat(decide(null, null, entry("module", "m", "*", true), null, true, null).differs()).as("the release file agrees").isFalse();
        assertThat(decide(null, null, entry("module", "m", "*", true), null, null, false).differs())
                .as("the shipped default is not a file").isFalse();
    }

    @Test
    void theSnapshotKeepsModulesClusterWideAndEnginesPerNode() {
        SwitchSnapshot s = new SwitchSnapshot("n-aaaaaaaaaa", "test", List.of(
                entry("module", "market-risk", "*", false),
                entry("module", "credit", "n-aaaaaaaaaa", false),          // a module entry for one node is not a module switch (S1)
                entry("module", "reset-one", "*", null),
                entry("engine", "blas", "n-aaaaaaaaaa", false),
                entry("engine", "blas", "*", true),
                entry("engine", "pivot", "n-bbbbbbbbbb", false),            // another node's entry is ignored
                entry("engine", "pivot", "*", true),
                entry("engine", "native", "n-bbbbbbbbbb", false),
                entry("connector", "trades", "*", false)));

        assertThat(s.module("market-risk")).isFalse();
        assertThat(s.module("credit")).isNull();
        assertThat(s.module("reset-one")).isNull();
        assertThat(s.modules()).containsOnlyKeys("market-risk");
        assertThat(s.connector("trades")).isFalse();
        assertThat(s.engine("blas")).isFalse();
        assertThat(s.engine("pivot")).isTrue();
        assertThat(s.engine("native")).isNull();
        assertThat(s.engineSettings()).containsExactlyInAnyOrderEntriesOf(java.util.Map.of(
                "drishti.engines.blas.enabled", "false", "drishti.engines.pivot.enabled", "true"));

        SwitchSnapshot unknownNode = new SwitchSnapshot("", "test", s.entries());
        assertThat(unknownNode.engine("blas")).as("no node key: only the entry for every node").isTrue();
        assertThat(SwitchSnapshot.EMPTY.engineSettings()).isEmpty();
    }
}
