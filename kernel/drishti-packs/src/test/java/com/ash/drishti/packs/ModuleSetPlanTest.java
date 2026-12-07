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
package com.ash.drishti.packs;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishti.kernel.api.ledger.StampedDocument;
import com.ash.drishti.module.runtime.Dmod;
import com.ash.drishti.module.runtime.ModuleSet;
import com.ash.drishti.module.runtime.ModuleSetDocument;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Named distributions decide at start (i9f MM06, review point 6): the base set is the distribution file's {@code modules:} (with what each
 * requires); {@code modules: all} or no file is every offered package; {@code required: true} entries are fixed; a package the set does not
 * hold is available with the words that add it; a document adds an available package through the same build, and that build equals a
 * fresh one of the same set (restart equivalence). Pure: no server, no snapshot published.
 */
@Tag("kernel")
class ModuleSetPlanTest {

    @TempDir
    Path tmp;

    private record Row(String scope, String name, String document, boolean removed, long version, long stamp, String node, String actor,
            String reason, Instant at) implements StampedDocument {}

    private void pack(Path folder, String id, String requires) {
        Path src = tmp.resolve("src").resolve(id);
        Dmod.write(src.resolve("module.yaml"), """
                format: 1
                id: %s
                version: 1.0.0
                title: Test %s
                about: A module built in tests
                domain: testing
                publisher: {name: Drishti tests, id: drishti-tests}
                licence: {feature: %s}
                kernel: ">=0.4"
                rachana: ">=1.0"
                contracts: ">=1.0"
                plugin-api: ">=2.0"
                elements: ">=2.4 <3"
                requires: {%s}
                """.formatted(id, id, id, requires == null ? "" : requires + ": \">=1.0\""));
        Dmod.pack(src, folder.resolve(Dmod.fileName(id, "1.0.0")));
    }

    private Path distribution(String modules) throws Exception {
        Path f = tmp.resolve("drishti.test.yaml");
        Files.writeString(f, "format: 1\ndistribution: drishti.test\nmodules: " + modules + "\n");
        return f;
    }

    private ModuleSetPlan.Plan plan(Path fw, ModuleSetPlan.Base base) {
        return new ModuleSetPlan.Plan(List.of(fw), tmp.resolve("data/modules/added"), tmp.resolve("data"), false, List.of(),
                tmp.resolve("data/overrides/modules"), base);
    }

    @Test
    void theDistributionFileIsTheBaseSet() throws Exception {
        assertThat(ModuleSetPlan.base(null)).isEqualTo(ModuleSetPlan.Base.ALL);
        assertThat(ModuleSetPlan.base(tmp.resolve("missing.yaml"))).isEqualTo(ModuleSetPlan.Base.ALL);
        assertThat(ModuleSetPlan.base(distribution("all")).modules()).as("modules: all is every offered package").isNull();
        ModuleSetPlan.Base b = ModuleSetPlan.base(distribution("[alpha, {id: beta, required: true}, {id: gamma, enabled: false}]"));
        assertThat(b.modules()).containsExactly("alpha", "beta");
        assertThat(b.required()).containsExactly("beta");
        assertThat(ModuleSetPlan.base(distribution("[]")).modules()).as("the Shell: an empty base set").isEmpty();
    }

    @Test
    void aNamedDistributionInstallsItsListAndOffersTheRestWithTheAddCommand() throws Exception {
        Path fw = Files.createDirectories(tmp.resolve("fw/modules"));
        pack(fw, "alpha", null);
        pack(fw, "beta", "alpha");
        pack(fw, "gamma", null);
        ModuleSetPlan.Next n = ModuleSetPlan.build(plan(fw, ModuleSetPlan.base(distribution("[beta]"))), null, true);
        assertThat(n.set().installed()).as("beta brings alpha, which it requires").containsExactly("alpha", "beta");
        assertThat(n.boot().modules().keySet()).containsExactly("alpha", "beta");
        assertThat(n.homes().homes().keySet()).containsExactly("alpha", "beta");
        assertThat(n.set().state("gamma")).isEqualTo(ModuleSet.Status.AVAILABLE);
        assertThat(n.report()).contains("available gamma 1.0.0: offered, not in the module set; add it with python tools/drishti.py module add gamma");

        ModuleSetPlan.Next shell = ModuleSetPlan.build(plan(fw, ModuleSetPlan.base(distribution("[]"))), null, false);
        assertThat(shell.boot().modules()).as("the Shell loads nothing it was not given").isEmpty();
        assertThat(shell.set().available()).extracting(ModuleSet.Offered::id).containsExactly("alpha", "beta", "gamma");

        ModuleSetPlan.Next all = ModuleSetPlan.build(plan(fw, ModuleSetPlan.Base.ALL), null, false);
        assertThat(all.boot().modules().keySet()).as("no distribution: every offered package, as always").containsExactly("alpha", "beta", "gamma");
    }

    @Test
    void aDocumentAddsAnAvailablePackageAndTheBuildEqualsAFreshStartOfThatSet() throws Exception {
        Path fw = Files.createDirectories(tmp.resolve("fw/modules"));
        pack(fw, "alpha", null);
        pack(fw, "gamma", null);
        ModuleSetPlan.Plan p = plan(fw, ModuleSetPlan.base(distribution("[alpha]")));
        ModuleSetPlan.Next start = ModuleSetPlan.build(p, null, true);
        ModuleSet.Offered gamma = start.set().available().get(0);
        Row doc = new Row(StampedDocument.MODULE_SCOPE, "gamma", new ModuleSetDocument("gamma", gamma.version(), gamma.contentHash(), "",
                ModuleSetDocument.State.ACTIVE, "admins", "needed", "ana").toJson(), false, 1, 1, "local", "ana", "needed", Instant.EPOCH);
        ModuleSetPlan.Next added = ModuleSetPlan.build(p, List.of(doc), false);
        assertThat(added.boot().modules().keySet()).containsExactly("alpha", "gamma");
        ModuleSetPlan.Next again = ModuleSetPlan.build(p, List.of(doc), true);           // a restart of that set: the start's own build, swept
        assertThat(again.homes()).isEqualTo(added.homes());
        assertThat(again.set().fingerprint()).isEqualTo(added.set().fingerprint());
        assertThat(again.homes().fingerprint()).isEqualTo(added.homes().fingerprint());

        Row gone = new Row(StampedDocument.MODULE_SCOPE, "gamma", "", true, 2, 2, "local", "ana", "tidy", Instant.EPOCH);
        assertThat(ModuleSetPlan.build(p, List.of(doc, gone), false).boot().modules().keySet()).as("a withdrawn row takes it out again")
                .containsExactly("alpha");
    }

    @Test
    void theAddedFolderIsReadWithNoModulesFolder() throws Exception {
        Path added = Files.createDirectories(tmp.resolve("data/modules/added"));
        ModuleSetPlan.Plan p = new ModuleSetPlan.Plan(List.of(), added, tmp.resolve("data"), false, List.of(), tmp.resolve("data/overrides/modules"),
                ModuleSetPlan.Base.ALL);
        assertThat(ModuleSetPlan.build(p, null, false).boot()).as("an empty added folder: no module, as always").isNull();
        pack(added, "alpha", null);
        assertThat(ModuleSetPlan.build(p, null, false).boot().modules().keySet()).containsExactly("alpha");
    }
}
