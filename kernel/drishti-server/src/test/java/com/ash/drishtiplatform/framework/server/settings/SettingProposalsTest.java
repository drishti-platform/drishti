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
package com.ash.drishtiplatform.framework.server.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.OverrideStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Admin → Configuration's proposals: four eyes, nothing live until approved, secrets refused, an approval is a row of the override store, no file. */
@Tag("kernel")
class SettingProposalsTest {

    @TempDir
    Path dir;

    private final List<String> audited = new ArrayList<>();
    private SettingProposals proposals;
    private OverrideStore overrides;

    @BeforeEach
    void setUp() {
        AuditLog audit = new AuditLog() {
            @Override
            public void recordAllOrThrow(java.util.List<com.ash.drishtiplatform.framework.identity.AuditLog.Event> events) {
                recordAll(events);
            }

            @Override
            public void record(String actor, String action, String subject, String detail) {
                audited.add(actor + " " + action + " " + subject);
            }

            @Override
            public List<Event> recent(int limit, String subject) {
                return List.of();
            }
        };
        overrides = OverrideStore.inMemory("n1");
        proposals = new SettingProposals(dir.resolve("settings/proposals.json"), overrides, audit,
                Clock.fixed(Instant.parse("2026-11-07T10:00:00Z"), ZoneOffset.UTC));
    }

    private List<String> files() throws Exception {
        try (var s = Files.walk(dir)) {
            return s.filter(Files::isRegularFile).map(f -> dir.relativize(f).toString().replace('\\', '/')).toList();
        }
    }

    @Test
    void aProposalChangesNothingUntilASecondAdministratorApprovesItThenItIsARowAndNoFile() throws Exception {
        SettingProposals.Proposal p = proposals.propose("drishti.module.banking.var.confidence", "engines", "0.975", "0.99", "the board asked", "mara");
        assertThat(p.state()).isEqualTo("proposed");
        assertThat(overrides.entries()).isEmpty();
        assertThatThrownBy(() -> proposals.decide(p.id(), true, "", "mara"))
                .isInstanceOfSatisfying(DrishtiException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.FOUR_EYES));
        SettingProposals.Proposal done = proposals.decide(p.id(), true, "ok", "li");
        assertThat(done.state()).isEqualTo("approved");
        assertThat(done.applied()).isTrue();
        var row = overrides.find(OverrideStore.SETTING, "engines/drishti.module.banking.var.confidence").orElseThrow();
        assertThat(row.document()).isEqualTo("0.975");
        assertThat(row.actor()).isEqualTo("li");
        assertThat(proposals.active("engines")).extracting(SettingProposals.Active::key, SettingProposals.Active::value)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("drishti.module.banking.var.confidence", "0.975"));
        assertThat(files()).as("only the proposals file: no application.local.yaml, nothing else").containsExactly("settings/proposals.json");
        assertThat(audited).containsExactly("mara setting-proposed setting/drishti.module.banking.var.confidence", "li setting-approved setting/drishti.module.banking.var.confidence");
    }

    @Test
    void aSecondApprovalOfTheSameKeyReplacesTheValueAndKeepsTheEarlierOne() {
        String first = proposals.propose("drishti.lenses", "server", "risk,world", "", "two lenses", "mara").id();
        proposals.decide(first, true, "", "li");
        String second = proposals.propose("drishti.lenses", "server", "risk", "risk,world", "one lens", "mara").id();
        proposals.decide(second, true, "", "li");
        assertThat(proposals.active("server")).extracting(SettingProposals.Active::value).containsExactly("risk");
        assertThat(proposals.history("server", "drishti.lenses")).extracting(SettingProposals.Earlier::value).containsExactly("risk", "risk,world");
    }

    @Test
    void resetAndRestoreAreProposalsAppliedOnlyWhenASecondAdministratorApprovesThem() {
        proposals.decide(proposals.propose("ui.placeholder", "console", "TRD ...", "", "shorter", "mara").id(), true, "", "li");
        proposals.decide(proposals.propose("ui.placeholder", "console", "SEARCH", "TRD ...", "clearer", "mara").id(), true, "", "li");
        // a reset is a proposal: the override stays in force until another administrator approves
        SettingProposals.Proposal reset = proposals.proposeReset("console", "ui.placeholder", "back to the file", "li");
        assertThat(reset.kindOrSet()).isEqualTo("reset");
        assertThat(reset.state()).isEqualTo("proposed");
        assertThat(reset.was()).isEqualTo("SEARCH");
        assertThat(proposals.active("console")).extracting(SettingProposals.Active::value).containsExactly("SEARCH");
        assertThatThrownBy(() -> proposals.decide(reset.id(), true, "", "li"))
                .isInstanceOfSatisfying(DrishtiException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.FOUR_EYES));
        assertThat(proposals.active("console")).hasSize(1);
        assertThatThrownBy(() -> proposals.proposeReset("console", "ui.placeholder", "again", "mara")).isInstanceOfSatisfying(DrishtiException.class,
                e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.PROPOSAL_CONFLICT));
        assertThatThrownBy(() -> proposals.proposeReset("console", "ui.placeholder", " ", "mara")).isInstanceOf(DrishtiException.class);
        assertThat(proposals.decide(reset.id(), true, "ok", "mara").applied()).isTrue();
        assertThat(proposals.active("console")).isEmpty();
        assertThatThrownBy(() -> proposals.proposeReset("console", "ui.placeholder", "nothing left", "li")).isInstanceOf(DrishtiException.class);
        var earlier = proposals.history("console", "ui.placeholder");
        assertThat(earlier).extracting(SettingProposals.Earlier::reset).containsExactly(true, false, false);
        // a restore is a proposal too
        String trd = earlier.stream().filter(e -> "TRD ...".equals(e.value())).findFirst().orElseThrow().id();
        SettingProposals.Proposal restore = proposals.proposeRestore("console", "ui.placeholder", trd, "the first was better", "li");
        assertThat(restore.kindOrSet()).isEqualTo("restore");
        assertThat(restore.value()).isEqualTo("TRD ...");
        assertThat(proposals.active("console")).as("not applied before approval").isEmpty();
        proposals.decide(restore.id(), true, "", "mara");
        assertThat(proposals.active("console")).extracting(SettingProposals.Active::value).containsExactly("TRD ...");
        assertThatThrownBy(() -> proposals.proposeRestore("console", "ui.placeholder", "no-such", "why", "li")).isInstanceOf(DrishtiException.class);
        // a rejected or withdrawn reset changes nothing
        String rej = proposals.proposeReset("console", "ui.placeholder", "no", "li").id();
        proposals.decide(rej, false, "", "mara");
        String wd = proposals.proposeReset("console", "ui.placeholder", "no", "li").id();
        proposals.withdraw(wd, "li");
        assertThat(proposals.active("console")).hasSize(1);
        assertThat(audited).contains("li setting-proposed setting/ui.placeholder", "mara setting-approved setting/ui.placeholder",
                "mara setting-rejected setting/ui.placeholder", "li setting-withdrawn setting/ui.placeholder");
    }

    @Test
    void secretsOtherAreasAndASecondOpenProposalAreRefused() {
        assertThatThrownBy(() -> proposals.propose("drishti.security.secret", "server", "x", "", "why", "mara"))
                .isInstanceOfSatisfying(DrishtiException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.BAD_REQUEST));
        assertThatThrownBy(() -> proposals.propose("url", "connectors", "x", "", "why", "mara")).isInstanceOf(DrishtiException.class);
        assertThatThrownBy(() -> proposals.propose("drishti.module.banking.var.confidence", "engines", "0.9", "", " ", "mara")).isInstanceOf(DrishtiException.class);
        proposals.propose("drishti.module.banking.var.confidence", "engines", "0.9", "", "why", "mara");
        assertThatThrownBy(() -> proposals.propose("drishti.module.banking.var.confidence", "engines", "0.95", "", "why", "li"))
                .isInstanceOfSatisfying(DrishtiException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.PROPOSAL_CONFLICT));
    }

    @Test
    void aRejectionOrAWithdrawalWritesNoRow() {
        String b = proposals.propose("drishti.module.banking.var.window", "engines", "500", "250", "longer", "mara").id();
        assertThat(proposals.decide(b, false, "not now", "li").state()).isEqualTo("rejected");
        String c = proposals.propose("drishti.module.banking.var.window", "engines", "260", "250", "a bit longer", "mara").id();
        assertThatThrownBy(() -> proposals.withdraw(c, "li")).isInstanceOf(DrishtiException.class);
        assertThat(proposals.withdraw(c, "mara").state()).isEqualTo("withdrawn");
        assertThat(overrides.entries()).isEmpty();
        assertThat(proposals.list()).extracting(SettingProposals.Proposal::id).containsExactly(c, b);
    }

    @Test
    void theSnapshotTheServerReadsAtStartCarriesTheServerAndEngineRowsOnly() {
        proposals.decide(proposals.propose("drishti.history.max-days", "server", "30", "", "r", "mara").id(), true, "", "li");
        proposals.decide(proposals.propose("ui.placeholder", "console", "x", "", "r", "mara").id(), true, "", "li");
        var docs = overrides.entries().stream().map(d -> new com.ash.drishtiplatform.framework.common.resolution.SwitchSnapshot.Document(d.scope(), d.name(), d.document(), d.removed())).toList();
        var snap = new com.ash.drishtiplatform.framework.common.resolution.SwitchSnapshot("n", "x", List.of(), docs);
        assertThat(snap.settingOverrides("server", "engines")).containsOnlyKeys("drishti.history.max-days").containsEntry("drishti.history.max-days", "30");
    }
}
