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
package com.ash.drishtiplatform.framework.server.modules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.registry.ModuleState;
import com.ash.drishtiplatform.framework.server.modules.ModuleSetProposals.Proposal;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Module add and remove (MM08): the requests are checked in words, the four eyes of a production installation make a proposal a second
 * administrator decides, every step is audited, and with no runtime behind the service every action is refused in words (503, DRS-1032)
 * with nothing changed: no fake success. With a runtime (a fake here) the same calls answer what it did.
 */
@Tag("kernel")
class ModuleSetCoordinatorTest {

    @TempDir Path dir;
    final Map<String, ModuleState> installed = new LinkedHashMap<>();
    final Map<String, List<String>> requires = new LinkedHashMap<>();
    final List<String> audit = new ArrayList<>();
    final List<String> calls = new ArrayList<>();
    boolean fourEyes;
    boolean runtime;
    int members = 1;
    Path folder;

    /** A runtime that records what it was asked and says what it did. */
    final ModuleSetService fake = new ModuleSetService() {
        @Override public boolean available() {
            return runtime;
        }
        @Override public Outcome add(Add r, String actor) {
            calls.add("add " + r.module() + " by " + actor + " entitle " + r.entitle());
            return new Outcome("add", r.module(), "1.0.0", "active", r.module() + " is added");
        }
        @Override public Outcome remove(Remove r, String actor) {
            calls.add("remove " + r.module() + " by " + actor);
            return new Outcome("remove", r.module(), null, "leaving", r.module() + " is leaving");
        }
    };

    ModuleSetCoordinator c;

    @BeforeEach
    void setUp() throws IOException {
        folder = Files.createDirectories(dir.resolve("modules"));
        install("core", true);
        install("geography", true);
        dmod(folder, "acme", "1.0.0", "geography");
        dmod(folder, "geography", "1.0.0");                       // installed: not offered
        c = new ModuleSetCoordinator(() -> installed, id -> requires.getOrDefault(id, List.of()), () -> List.of(folder),
                () -> runtime ? fake : ModuleSetService.UNAVAILABLE, () -> fourEyes, (u, a, t, d) -> audit.add(u + " " + a + " " + t + " " + d),
                new ModuleSetProposals(dir.resolve("data/modules/proposals.json")), Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneOffset.UTC),
                () -> members);
    }

    void install(String id, boolean on) {
        installed.put(id, new ModuleState(id, id, "d", true, true, on, on, "", "shipped"));
    }

    static Path dmod(Path folder, String id, String version, String... requires) throws IOException {
        StringBuilder y = new StringBuilder("format: 1\nid: " + id + "\nversion: " + version + "\ntitle: " + id + "\nabout: A\ndomain: d\n"
                + "publisher: {name: P, id: p}\nlicence: {feature: " + id + "}\nkernel: \">=0.1\"\nrachana: \">=1.0\"\ncontracts: \">=1.0\"\n"
                + "plugin-api: \">=2.0\"\nelements: \">=2.4\"\n");
        if (requires.length > 0) {
            y.append("requires:\n");
            for (String r : requires) {
                y.append("  ").append(r).append(": \">=1.0\"\n");
            }
        }
        Path f = folder.resolve(id + "-" + version + ".dmod");
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(f))) {
            z.putNextEntry(new ZipEntry("module.yaml"));
            z.write(y.toString().getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
        }
        return f;
    }

    static ModuleSetService.Add add(String module, String reason) {
        return new ModuleSetService.Add(module, null, null, reason, null);
    }

    @Test
    void theAvailableListIsThePackagesTheSetDoesNotName() {
        assertThat(c.available()).extracting(ModuleSetCoordinator.Available::id).containsExactly("acme");
        ModuleSetCoordinator.Available a = c.available().get(0);
        assertThat(a.version()).isEqualTo("1.0.0");
        assertThat(a.requires()).containsExactly("geography");
        assertThat(a.sha256()).hasSize(64);
        assertThat(a.problem()).isNull();
    }

    @Test
    void aPackageThatDoesNotReadIsListedWithItsProblemAndCannotBeAdded() throws IOException {
        Files.writeString(folder.resolve("broken-1.0.0.dmod"), "not a zip");
        assertThat(c.available()).anySatisfy(a -> assertThat(a.problem()).contains("does not read"));
        runtime = true;
        Path f = folder.resolve("broken-1.0.0.dmod");
        assertThatThrownBy(() -> c.add(new ModuleSetService.Add(null, f.toString(), null, "try", null), "ana"))
                .isInstanceOf(DrishtiException.class).hasMessageContaining("does not read");
        assertThat(calls).isEmpty();
    }

    @Test
    void anAddNeedsAReasonAndOneOfModuleOrFile() {
        runtime = true;
        assertThatThrownBy(() -> c.add(add("acme", " "), "ana")).hasMessageContaining("needs a reason");
        assertThatThrownBy(() -> c.add(add(null, "why"), "ana")).hasMessageContaining("one of the two");
        assertThatThrownBy(() -> c.add(new ModuleSetService.Add("acme", folder.resolve("acme-1.0.0.dmod").toString(), null, "why", null), "ana"))
                .hasMessageContaining("one of the two");
        assertThatThrownBy(() -> c.add(new ModuleSetService.Add(null, "relative/x.dmod", null, "why", null), "ana")).hasMessageContaining("absolute");
        assertThatThrownBy(() -> c.add(new ModuleSetService.Add(null, dir.resolve("x.zip").toString(), null, "why", null), "ana"))
                .hasMessageContaining("is not a .dmod");
        assertThatThrownBy(() -> c.add(new ModuleSetService.Add(null, dir.resolve("none.dmod").toString(), null, "why", null), "ana"))
                .hasMessageContaining("nothing is uploaded");
        assertThatThrownBy(() -> c.add(add("nosuch", "why"), "ana")).isInstanceOf(DrishtiException.class).hasMessageContaining("no available package");
        assertThatThrownBy(() -> c.add(add("geography", "why"), "ana")).hasMessageContaining("already installed");
        assertThat(calls).isEmpty();
    }

    @Test
    void entitlementIsAdminsEveryoneOrRoles() {
        assertThat(ModuleSetCoordinator.entitle(null)).isEqualTo("admins");
        assertThat(ModuleSetCoordinator.entitle("everyone")).isEqualTo("everyone");
        assertThat(ModuleSetCoordinator.entitle(" risk , ops ")).isEqualTo("risk,ops");
        assertThatThrownBy(() -> ModuleSetCoordinator.entitle("admins,risk")).hasMessageContaining("not a mixture");
        assertThatThrownBy(() -> ModuleSetCoordinator.entitle("bad role")).hasMessageContaining("not a role name");
    }

    @Test
    void anAddRefusesWhatItRequiresUntilItIsInstalled() throws IOException {
        runtime = true;
        dmod(folder, "esg", "1.0.0", "climate");
        assertThatThrownBy(() -> c.add(add("esg", "why"), "ana")).isInstanceOf(DrishtiException.class)
                .hasMessageContaining("requires climate").hasMessageContaining("add it first");
    }

    @Test
    void withNoRuntimeBehindItAnAddIsRefusedInWordsAndNothingChanges() {
        runtime = false;
        assertThatThrownBy(() -> c.add(add("acme", "the desk needs it"), "ana")).isInstanceOfSatisfying(DrishtiException.class,
                e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.MODULE_PART_UNAVAILABLE)).hasMessageContaining("not available on this server (it has no module set service");
        assertThatThrownBy(() -> c.remove(new ModuleSetService.Remove("geography", "tidy"), "ana"))
                .hasMessageContaining("not available on this server (it has no module set service");
        assertThat(audit).as("a refused action is not audited as done").isEmpty();
        assertThat(c.proposals()).isEmpty();
    }

    @Test
    void withNoRuntimeFourEyesDoesNotQueueAProposalThatCouldNeverRun() {
        fourEyes = true;
        runtime = false;
        assertThatThrownBy(() -> c.add(add("acme", "the desk needs it"), "ana")).hasMessageContaining("not available on this server (it has no module set service");
        assertThat(c.proposals()).isEmpty();
    }

    @Test
    void aRuntimeAddAndRemoveAnswerWhatItDidAndAreAudited() {
        runtime = true;
        ModuleSetCoordinator.Result r = c.add(new ModuleSetService.Add("acme", null, "risk,ops", "the desk needs it", null), "ana");
        assertThat(r.mode()).isEqualTo("applied");
        assertThat(r.state()).isEqualTo("active");
        assertThat(calls).containsExactly("add acme by ana entitle risk,ops");
        assertThat(audit).anyMatch(a -> a.startsWith("ana module-add module/acme active | the desk needs it"));

        install("acme", true);
        requires.put("acme", List.of("geography"));
        assertThat(c.remove(new ModuleSetService.Remove("acme", "left the desk"), "ana").state()).isEqualTo("leaving");
        assertThat(calls).contains("remove acme by ana");
        assertThat(audit).anyMatch(a -> a.contains("module-remove module/acme leaving"));
    }

    @Test
    void aRemoveRefusesTheCoreWhatIsRequiredAndWhatIsNotThere() {
        runtime = true;
        install("acme", true);
        requires.put("acme", List.of("geography"));
        assertThatThrownBy(() -> c.remove(new ModuleSetService.Remove("core", "x"), "ana")).hasMessageContaining("always on");
        assertThatThrownBy(() -> c.remove(new ModuleSetService.Remove("geography", "x"), "ana")).isInstanceOfSatisfying(DrishtiException.class,
                e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.LIFECYCLE_REFUSED)).hasMessageContaining("required by acme");
        assertThatThrownBy(() -> c.remove(new ModuleSetService.Remove("nosuch", "x"), "ana")).isInstanceOfSatisfying(DrishtiException.class,
                e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.MODULE_OFF));
        assertThatThrownBy(() -> c.remove(new ModuleSetService.Remove("acme", ""), "ana")).hasMessageContaining("needs a reason");
        assertThat(c.removal("geography")).containsEntry("removable", false).containsEntry("requiredBy", List.of("acme"));
        assertThat(c.removal("acme")).containsEntry("removable", true);
        assertThat(c.removal("core")).containsEntry("required", true);
        assertThat(calls).isEmpty();
    }

    @Test
    void onProductionAnAddIsAProposalASecondAdministratorDecides() {
        fourEyes = true;
        runtime = true;
        ModuleSetCoordinator.Result r = c.add(add("acme", "the desk needs it"), "ana");
        assertThat(r.mode()).isEqualTo("proposed");
        assertThat(calls).as("nothing runs before the second administrator").isEmpty();
        Proposal p = r.proposal();
        assertThat(p.pending()).isTrue();
        assertThat(c.proposals()).hasSize(1);
        assertThatThrownBy(() -> c.add(add("acme", "again"), "ana")).isInstanceOfSatisfying(DrishtiException.class,
                e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.PROPOSAL_CONFLICT));

        assertThatThrownBy(() -> c.decide(p.id(), true, "", "ana")).isInstanceOfSatisfying(DrishtiException.class,
                e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.FOUR_EYES));
        assertThatThrownBy(() -> c.decide(p.id(), false, "", "rui")).hasMessageContaining("say why");
        Proposal done = c.decide(p.id(), true, "ok", "rui");
        assertThat(done.state()).isEqualTo("approved");
        assertThat(done.decidedBy()).isEqualTo("rui");
        assertThat(calls).containsExactly("add acme by ana entitle admins");
        assertThat(audit).anyMatch(a -> a.contains("module-proposed")).anyMatch(a -> a.startsWith("rui module-approved module/acme"));
        assertThatThrownBy(() -> c.decide(p.id(), true, "", "rui")).hasMessageContaining("already approved");
    }

    @Test
    void anApprovalThatTheRuntimeRefusesLeavesTheProposalWaiting() {
        fourEyes = true;
        runtime = true;
        Proposal p = c.add(add("acme", "why"), "ana").proposal();
        runtime = false;                                              // the runtime went away between the proposal and the approval
        assertThatThrownBy(() -> c.decide(p.id(), true, "", "rui")).hasMessageContaining("not available on this server (it has no module set service");
        assertThat(c.proposal(p.id()).pending()).isTrue();
    }

    @Test
    void aRejectionAndAWithdrawalNeedNoRuntimeAndDoNothing() {
        fourEyes = true;
        runtime = true;
        Proposal p = c.add(add("acme", "why"), "ana").proposal();
        assertThat(c.decide(p.id(), false, "not this quarter", "rui").state()).isEqualTo("rejected");
        install("acme", true);
        Proposal q = c.remove(new ModuleSetService.Remove("acme", "gone"), "ana").proposal();
        assertThatThrownBy(() -> c.withdraw(q.id(), "rui")).hasMessageContaining("only its proposer");
        assertThat(c.withdraw(q.id(), "ana").state()).isEqualTo("withdrawn");
        assertThat(calls).isEmpty();
    }

    @Test
    void theAnswerIsTheDocumentedContract() {
        runtime = true;
        Map<String, Object> m = c.add(add("acme", "why"), "ana").toMap();
        assertThat(m.keySet()).containsExactly("contract", "action", "module", "version", "mode", "state", "message", "proposal");
        assertThat(m).containsEntry("contract", "admin-modules/2").containsEntry("mode", "applied");
    }

    @Test
    @SuppressWarnings("unchecked")
    void theAdminAnswerGainsTheVersionTwoFields() {
        install("trading", true);
        requires.put("trading", List.of("geography"));
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", "geography");
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("modules", new ArrayList<>(List.of(row)));
        answer.put("install", new LinkedHashMap<String, Object>());
        Map<String, Object> out = ModuleSetView.extend(answer, c, true);
        assertThat(row).containsEntry("required", false).containsEntry("removable", false).containsEntry("requiredBy", List.of("trading"));
        assertThat((String) row.get("removeNote")).contains("required by trading");
        assertThat((List<Object>) out.get("available")).hasSize(1);
        assertThat((List<Object>) out.get("pending")).isEmpty();
        Map<String, Object> install = (Map<String, Object>) out.get("install");
        assertThat(install).containsEntry("mayInstall", true).containsEntry("fourEyes", false).containsKeys("runtime", "folders", "commands");
        assertThat((Map<String, Object>) install.get("runtime")).containsEntry("available", false);
        assertThat(String.valueOf(((Map<String, Object>) install.get("runtime")).get("says"))).contains("not available on this server (it has no module set service");
    }
    /**
     * The console's recorded Admin → Modules answer ({@code drishti-console/tests/answers/admin-modules.json}, three nodes) says what the
     * server's own {@link ModuleSetView} says on a cluster of three whose node runs the module set service: the refusal in words, never the
     * stale "not available yet (MM06)".
     */
    @Test
    @SuppressWarnings("unchecked")
    void theRecordedAdminAnswerSaysWhatTheServerSays() throws IOException {
        runtime = true;
        members = 3;
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("modules", new ArrayList<>());
        answer.put("install", new LinkedHashMap<String, Object>());
        Map<String, Object> runtimeNow = (Map<String, Object>) ((Map<String, Object>) ModuleSetView.extend(answer, c, true).get("install")).get("runtime");
        Path recorded = Path.of(com.ash.drishtiplatform.lake.tck.TestRoots.repo(), "drishti-console", "tests", "answers", "admin-modules.json");
        Map<String, Object> file = new com.fasterxml.jackson.databind.ObjectMapper().readValue(Files.readString(recorded, StandardCharsets.UTF_8), Map.class);
        assertThat(((Map<String, Object>) file.get("install")).get("runtime")).isEqualTo(runtimeNow);
        assertThat(runtimeNow).containsEntry("available", false).containsEntry("cluster", true);
    }

    /** One node keeps working: the runtime stands behind add and remove, and the page says so. */
    @Test
    @SuppressWarnings("unchecked")
    void aSingleNodeSaysItAddsAndRemovesWhileItRuns() {
        runtime = true;
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("modules", new ArrayList<>());
        answer.put("install", new LinkedHashMap<String, Object>());
        Map<String, Object> r = (Map<String, Object>) ((Map<String, Object>) ModuleSetView.extend(answer, c, true).get("install")).get("runtime");
        assertThat(r).containsEntry("available", true).containsEntry("cluster", false).containsEntry("says", "a module is added and removed while the server runs");
    }

    /** On a cluster an add, a remove and an approval are refused in words (409 DRS-1033), with nothing called, proposed or audited. */
    @Test
    void aClusterRefusesARunTimeAddRemoveAndApprovalInWords() {
        runtime = true;
        members = 3;
        for (Runnable call : List.<Runnable>of(() -> c.add(add("acme", "why"), "ana"),
                () -> c.remove(new ModuleSetService.Remove("geography", "why"), "ana"))) {
            assertThatThrownBy(call::run).isInstanceOfSatisfying(DrishtiException.class, e -> {
                assertThat(e.errorCode()).isEqualTo(com.ash.drishtiplatform.api.error.ErrorCode.MODULE_SET_CLUSTER);
                assertThat(e.errorCode().code()).isEqualTo("DRS-1033");
                assertThat(e.errorCode().httpStatus()).isEqualTo(409);
                assertThat(e.getMessage()).contains("one of 3 in a cluster").contains("comes in a later release").contains("restart the nodes one at a time");
            });
        }
        fourEyes = true;
        assertThatThrownBy(() -> c.add(add("acme", "why"), "ana")).hasMessageContaining("later release");
        assertThat(c.proposals()).isEmpty();
        assertThat(calls).isEmpty();
        members = 1;                                              // alone again: it works
        fourEyes = false;
        assertThat(c.add(add("acme", "why"), "ana").state()).isEqualTo("active");
        assertThat(calls).hasSize(1);
    }

    @Test
    void aNodeConfiguredIntoAClusterIsNeverAloneWhenItsPeerHasLeft() {
        assertThat(ModuleSetCoordinator.members(1, true)).isEqualTo(2);       // G-BC S1: rolling restart of two nodes
        assertThat(ModuleSetCoordinator.members(3, true)).isEqualTo(3);
        assertThat(ModuleSetCoordinator.members(1, false)).isEqualTo(1);
    }

    @Test
    void theClusterWordsNameTheDistributionFileWhenOneIsNamed() {
        assertThat(ModuleSetCoordinator.clusterWords(2)).doesNotContain("list it under modules:");
        assertThat(c.distribution("/etc/drishti/app.yaml").clusterWords()).contains("list it under modules: in /etc/drishti/app.yaml");
    }
}
