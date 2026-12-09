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
package com.ash.drishtiplatform.framework.module.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.api.ledger.StampedDocument;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The set decides, the folders offer (i9f MM05b, plan 1.4 rule 1 and 8.3): a distribution that names two of three offered packages installs
 * two and lists the third as available (offered, not loaded); a set document naming the content hash of one of two packages of one id boots
 * that one and lists the other as available; with no document both are refused, in MM03's words; no distribution installs every package.
 */
@Tag("kernel")
class ModuleSetBootTest {

    @TempDir
    Path tmp;

    private Path fw;
    private Path app;
    private Path cache;
    private final KernelFacts facts = new KernelFacts(Map.of("kernel", "0.5"), Set.of(), Set.of(), null, f -> true, 0, false, true, KernelLibraries.none(),
            null, null);

    private record Row(String scope, String name, String document, boolean removed, long version, long stamp, String node, String actor,
            String reason, Instant at) implements StampedDocument {}

    @BeforeEach
    void folders() throws IOException {
        fw = Files.createDirectories(tmp.resolve("fw").resolve("modules"));
        app = Files.createDirectories(tmp.resolve("app").resolve("modules"));
        cache = tmp.resolve("data").resolve("cache").resolve("modules");
    }

    @Test
    void aDistributionNamingTwoOfThreeInstallsTwoAndOffersTheThird() {
        pack(fw, "alpha", "1.0.0");
        pack(fw, "beta", "1.0.0");
        pack(fw, "gamma", "1.0.0");
        ModuleBoot.Result booted = ModuleBoot.boot(List.of(fw), null, cache, true, facts, List.of());

        ModuleSet set = ModuleSnapshots.setOf(booted, List.of("alpha", "beta"), List.of(), List.of());
        ModuleBoot.Result r = ModuleSnapshots.decide(booted, set);

        assertThat(set.installed()).containsExactly("alpha", "beta");
        assertThat(set.state("gamma")).isEqualTo(ModuleSet.Status.AVAILABLE);
        assertThat(r.modules().keySet()).containsExactly("alpha", "beta");
        assertThat(r.available()).extracting(ModuleSet.Offered::id).containsExactly("gamma");
        assertThat(r.homes().homes().keySet()).as("an available package is shown, not loaded: no home").containsExactly("alpha", "beta");
        assertThat(r.report()).contains("available gamma 1.0.0: offered, not in the module set");
    }

    @Test
    void noDistributionInstallsEveryOfferedPackageAsAlways() {
        pack(fw, "alpha", "1.0.0");
        pack(fw, "beta", "1.0.0");
        ModuleBoot.Result booted = ModuleBoot.boot(List.of(fw), null, cache, true, facts, List.of());

        ModuleSet set = ModuleSnapshots.setOf(booted, null, null, null);

        assertThat(set.installed()).containsExactly("alpha", "beta");
        assertThat(ModuleSnapshots.decide(booted, set)).isSameAs(booted);
        assertThat(booted.report()).doesNotContain("available");
    }

    @Test
    void aDocumentNamingOneHashOfTwoPackagesBootsThatOneAndOffersTheOther() {
        Path one = pack(fw, "alpha", "1.0.0");
        Path two = pack(app, "alpha", "2.0.0");
        String hashTwo = ModuleFiles.contentHash(two);
        assertThat(hashTwo).isNotEqualTo(ModuleFiles.contentHash(one));
        Row doc = new Row(StampedDocument.MODULE_SCOPE, "alpha", new ModuleSetDocument("alpha", "2.0.0", hashTwo, "", ModuleSetDocument.State.ACTIVE,
                "", "the newer one", "ash").toJson(), false, 1, 5, "n1", "ash", "the newer one", Instant.EPOCH);

        ModuleBoot.Result r = ModuleBoot.boot(List.of(fw, app), null, cache, true, facts, List.of(), ModuleSnapshots.chosen(List.of(doc)));
        ModuleSet set = ModuleSnapshots.setOf(r, null, null, List.of(doc));

        assertThat(r.refused()).isEmpty();
        assertThat(r.module("alpha").orElseThrow().version()).isEqualTo("2.0.0");
        assertThat(r.module("alpha").orElseThrow().contentHash()).isEqualTo(hashTwo);
        assertThat(r.available()).extracting(ModuleSet.Offered::version).containsExactly("1.0.0");
        assertThat(set.installed()).containsExactly("alpha");
        assertThat(set.packageOf("alpha").orElseThrow().contentHash()).isEqualTo(hashTwo);
        assertThat(set.available()).extracting(ModuleSet.Offered::version).containsExactly("1.0.0");
    }

    @Test
    void withNoDocumentTwoPackagesOfOneIdAreBothRefusedInMm03sWords() {
        Path one = pack(fw, "alpha", "1.0.0");
        Path two = pack(app, "alpha", "2.0.0");

        ModuleBoot.Result r = ModuleBoot.boot(List.of(fw, app), null, cache, true, facts, List.of(), ModuleSnapshots.chosen(List.of()));

        assertThat(r.modules()).doesNotContainKey("alpha");
        assertThat(r.refused().get("alpha")).contains(one.toString()).contains(two.toString()).contains("both are refused");
        assertThat(r.available()).isEmpty();
    }

    private Path pack(Path folder, String id, String version) {
        Path src = tmp.resolve("src").resolve(folder.getParent().getFileName() + "-" + id + "-" + version);
        Dmod.write(src.resolve("module.yaml"), """
                format: 1
                id: %s
                version: %s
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
                """.formatted(id, version, id, id));
        Dmod.write(src.resolve("packs/" + id + "/kind.yaml"), "kind: " + id + "\n");
        return Dmod.pack(src, folder.resolve(Dmod.fileName(id, version)));
    }
}
