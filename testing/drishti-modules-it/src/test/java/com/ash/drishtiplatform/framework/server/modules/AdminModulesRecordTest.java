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


import com.ash.drishtiplatform.tools.codec.Hashes;
import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.net.digest.Digest;
import com.ash.drishtiplatform.framework.registry.ModuleState;
import com.ash.drishtiplatform.framework.testroots.RecordedAnswers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The recorded Admin → Modules answer ({@code GET /api/v1/admin/modules}, contract {@value ModuleClusterView#CONTRACT}, KERNEL_AND_MODULES.md
 * section 4.2.2) that the console's Admin → Modules page (mock-up C) is built and tested against: {@code
 * drishti-console/tests/answers/admin-modules.json}, made by the server's own code ({@link ModuleClusterView}, the switch rows of
 * {@link ModuleAdminController}, then {@link ModuleSetView#extend} as the endpoint does) over the mock-up's example: three nodes, ten modules; trading booted with other content on drishti-c,
 * capitalmarkets stale, source_swapone refused, library copies in market_data and economy. {@code -Ddrishti.record=true} writes it again.
 */
@Tag("module")
@Tag("module-trading-systems")
class AdminModulesRecordTest {

    /** The recorded answer is the framework console's: {@code drishti-console/tests/answers/admin-modules.json} of this repository. */
    static final Path REPO = Path.of(com.ash.drishtiplatform.lake.tck.TestRoots.repo());

    static final String KERNEL = "2.9.11.i9";

    @Test
    void theRecordedAdminModulesAnswerIsTheServers() throws Exception {
        Map<String, Object> answer = example();
        // the contract's promises, checked on the example
        assertThat(answer.get("contract")).isEqualTo(ModuleClusterView.CONTRACT);
        @SuppressWarnings("unchecked")
        Map<String, Object> counts = (Map<String, Object>) answer.get("counts");
        assertThat(counts).containsEntry("modules", 10).containsEntry("nodes", 3).containsEntry("nodesAgree", 2).containsEntry("nodesDiffer", 1)
                .containsEntry("stale", 1).containsEntry("notLoaded", 1);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> disagree = (List<Map<String, Object>>) answer.get("disagree");
        assertThat(disagree).singleElement().satisfies(d -> assertThat(d).containsEntry("module", "trading").containsEntry("differing", List.of("drishti-c")));

        ObjectMapper json = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
        RecordedAnswers rec = RecordedAnswers.under(REPO, "");
        rec.keep("admin-modules.json", json.writeValueAsString(answer) + "\n");
        rec.assertCurrent();
    }

    /** The mock-up's cluster as Admin → Modules on drishti-main answers it. */
    static Map<String, Object> example() {
        List<ModuleState> states = List.of(
                on("banking", "Banking", "risk"),
                on("capitalmarkets", "Capital markets", "risk"),
                on("economy", "Economy", "public-sector"),
                off("sample-domain", "Sample domain", "sample-domain"),
                on("market_data", "Market data", "risk"),
                off("source_calypso", "Calypso", "sources"),
                on("source_endur", "Endur", "sources"),
                on("source_murex", "Murex", "sources"),
                off("source_swapone", "SwapOne", "sources"),
                on("trading", "Trading", "risk"));
        List<Map<String, Object>> rows = new ArrayList<>();
        rows.add(ModuleAdminController.switchRow(states.get(0), true));
        rows.add(ModuleAdminController.switchRow(states.get(1), false));
        rows.add(ModuleAdminController.switchRow(states.get(2), true));
        rows.add(ModuleAdminController.switchRow(states.get(3), false));
        rows.add(ModuleAdminController.switchRow(states.get(4), true));
        rows.add(ModuleAdminController.switchRow(states.get(5), false));
        rows.add(ModuleAdminController.switchRow(states.get(6), true));
        rows.add(ModuleAdminController.switchRow(states.get(7), true));
        rows.add(ModuleAdminController.switchRow(states.get(8), false));
        rows.add(ModuleAdminController.switchRow(states.get(9), true));
        Map<String, Object> switches = new LinkedHashMap<>();
        switches.put("modules", rows);
        Map<String, Object> licence = new LinkedHashMap<>();             // ordered: the recording is compared byte for byte
        licence.put("customer", "example");
        licence.put("modules", List.of());
        licence.put("signed", false);
        licence.put("development", true);
        licence.put("source", "none");
        switches.put("licence", licence);
        switches.put("lenses", List.of());
        switches.put("store", new LinkedHashMap<>());
        switches.put("warnings", List.of());

        List<ModuleClusterView.NodeModules> nodes = List.of(
                new ModuleClusterView.NodeModules("drishti-main", true, true, sha("fingerprint main"), node("drishti-main", "trading")),
                new ModuleClusterView.NodeModules("drishti-b", false, true, sha("fingerprint main"), node("drishti-b", "trading")),
                new ModuleClusterView.NodeModules("drishti-c", false, true, sha("fingerprint c"), node("drishti-c", "trading on c")));
        Map<String, Object> answer = ModuleClusterView.fill(switches, "drishti-main", KERNEL, "/opt/drishti/modules", nodes);
        return ModuleSetView.extend(answer, coordinator(states), true);          // what the endpoint does (ModuleAdminController.modules)
    }

    /**
     * The coordinator the endpoint asks, as the mock-up's server has it: the ten modules installed, none requiring another, no runtime behind
     * add and remove (the module set service is not there), no four eyes, nothing in the modules folder, a cluster of three.
     */
    static ModuleSetCoordinator coordinator(List<ModuleState> states) {
        Map<String, ModuleState> installed = new LinkedHashMap<>();
        states.forEach(s -> installed.put(s.id(), s));
        Path folder = Path.of("/opt/drishti/modules");
        return new ModuleSetCoordinator(() -> installed, id -> List.of(), () -> List.of(folder), () -> ModuleSetService.UNAVAILABLE, () -> false,
                (user, action, target, detail) -> { }, new ModuleSetProposals(Path.of("/opt/drishti/data/modules/proposals.json")), Clock.systemUTC(), () -> 3);
    }

    /** What one node booted: every module of the example, trading of the given content. */
    static List<Digest.ModuleEntry> node(String node, String trading) {
        List<Digest.ModuleEntry> out = new ArrayList<>();
        out.add(loaded("banking", List.of("api", "compute", "console")));
        out.add(new Digest.ModuleEntry("capitalmarkets", null, null, null, "stale", List.of(), List.of(new Digest.Problem("stale", "problem",
                "capitalmarkets 2.9.11.i6: built for kernel 2.9.11.i6, this is " + KERNEL + ": install the matching module"))));
        out.add(withProblem(loaded("economy", List.of("api", "console")), new Digest.Problem("library", "warning", "economy " + KERNEL
                + " carries jackson-databind 2.17.2 (lib/jackson-databind-2.17.2.jar); the kernel's jackson-databind 2.18.2 is used instead. "
                + "Remove the jar from the module and compile against the kernel's (scope provided).")));
        out.add(new Digest.ModuleEntry("sample-domain", "0.3.0", sha("sample-domain"), "third-party", "off", List.of(), List.of()));
        out.add(withProblem(loaded("market_data", List.of("api", "console")), new Digest.Problem("library", "warning", "market_data " + KERNEL
                + " carries guava 32.1.3-jre (lib/guava-32.1.3-jre.jar); the kernel's guava 33.4.0-jre is used instead. "
                + "Remove the jar from the module and compile against the kernel's (scope provided).")));
        out.add(new Digest.ModuleEntry("source_calypso", KERNEL, sha("source_calypso"), "first-party", "off", List.of(), List.of()));
        out.add(loaded("source_endur", List.of("api")));
        out.add(loaded("source_murex", List.of("api")));
        out.add(new Digest.ModuleEntry("source_swapone", null, null, null, "refused", List.of(), List.of(new Digest.Problem("refused", "problem",
                "source_swapone-1.2.0.dmod: V2: the hash list does not match the files (lib/swapone-client.jar changed): build the package again"))));
        out.add(new Digest.ModuleEntry("trading", KERNEL, sha(trading), "first-party", "loaded",
                node.equals("drishti-c") ? List.of("api") : List.of("api", "console"), List.of()));
        return out;
    }

    static Digest.ModuleEntry loaded(String id, List<String> parts) {
        return new Digest.ModuleEntry(id, KERNEL, sha(id), "first-party", "loaded", parts, List.of());
    }

    static Digest.ModuleEntry withProblem(Digest.ModuleEntry e, Digest.Problem p) {
        return new Digest.ModuleEntry(e.id(), e.version(), e.contentHash(), e.origin(), e.state(), e.parts(), List.of(p));
    }

    static ModuleState on(String id, String title, String domain) {
        return new ModuleState(id, title, domain, true, true, true, true, "", "shipped");
    }

    static ModuleState off(String id, String title, String domain) {
        return new ModuleState(id, title, domain, true, true, false, false, "switched off by an administrator", "config/modules/" + id + ".yaml");
    }

    /** A stable example hash: the SHA-256 of the words. */
    static String sha(String words) {
        return Hashes.sha256Hex(words);
    }
}
