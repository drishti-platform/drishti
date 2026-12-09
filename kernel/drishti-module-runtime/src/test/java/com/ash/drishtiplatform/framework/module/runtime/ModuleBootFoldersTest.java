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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.common.resolution.ModuleHomes;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link ModuleBoot} over a list of modules folders and the added folder (i9f MM03, KERNEL_AND_MODULES.md 4.1): the folders in order, the
 * added one last, one id in two folders refusing both packages, a first-party list vouching for its own folder only, a relative entry
 * refused in words, one folder giving what it always gave, and the cluster fingerprint covering every folder.
 */
@Tag("kernel")
class ModuleBootFoldersTest {

    @TempDir
    Path tmp;

    private Path fw;
    private Path app;
    private Path added;
    private Path cache;
    private final KernelFacts facts = new KernelFacts(Map.of("kernel", "0.5"), Set.of(), Set.of(), null, f -> true, 0, false, true, KernelLibraries.none(),
            null, null);

    @BeforeEach
    void folders() throws IOException {
        fw = Files.createDirectories(tmp.resolve("fw").resolve("modules"));
        app = Files.createDirectories(tmp.resolve("app").resolve("modules"));
        added = Files.createDirectories(tmp.resolve("data").resolve("modules").resolve("added"));
        cache = tmp.resolve("data").resolve("cache").resolve("modules");
    }

    @Test
    void twoFoldersAndTheAddedOneAreReadInOrder() {
        pack(fw, "alpha", "1.0.0", false);
        pack(app, "beta", "1.0.0", false);
        pack(added, "gamma", "1.0.0", false);

        ModuleBoot.Result r = ModuleBoot.boot(List.of(fw, app), added, cache, true, facts, List.of());

        assertThat(r.refused()).isEmpty();
        assertThat(r.modules().keySet()).containsExactly("alpha", "beta", "gamma");
        assertThat(r.module("alpha").orElseThrow().folder()).isEqualTo(fw);
        assertThat(r.module("beta").orElseThrow().folder()).isEqualTo(app);
        assertThat(r.module("gamma").orElseThrow().folder()).isEqualTo(added);
        assertThat(r.notes()).anySatisfy(n -> assertThat(n).contains("modules folders, in order: " + fw + ", " + app + ", " + added + " (added)"));
    }

    @Test
    void oneIdInTwoFoldersRefusesBothAndNamesBothFiles() {
        Path a = pack(fw, "alpha", "1.0.0", false);
        Path b = pack(app, "alpha", "2.0.0", false);

        ModuleBoot.Result r = ModuleBoot.boot(List.of(fw, app), added, cache, true, facts, List.of());

        assertThat(r.modules()).doesNotContainKey("alpha");
        assertThat(r.refused().get("alpha")).contains(a.toString()).contains(b.toString()).contains("both are refused");
    }

    @Test
    void oneIdInTheListAndTheAddedFolderRefusesBoth() {
        Path a = pack(fw, "alpha", "1.0.0", false);
        Path b = pack(added, "alpha", "1.0.0", false);

        ModuleBoot.Result r = ModuleBoot.boot(List.of(fw), added, cache, true, facts, List.of());

        assertThat(r.refused().get("alpha")).contains(a.toString()).contains(b.toString());
    }

    @Test
    void aFirstPartyListVouchesOnlyForItsOwnFolder() {
        Path src = pack(fw, "alpha", "1.0.0", true);
        Dmod.write(fw.resolve(ModuleBoot.FIRST_PARTY_FILE), FirstParty.write(List.of(src)));
        pack(app, "beta", "1.0.0", true);                     // claims first-party; its own folder has no list
        pack(added, "gamma", "1.0.0", true);                  // the added folder never has one

        ModuleBoot.Result r = ModuleBoot.boot(List.of(fw, app), added, cache, true, facts, List.of());

        assertThat(r.module("alpha").orElseThrow().origin()).isEqualTo(ModuleHomes.Origin.FIRST_PARTY);
        assertThat(r.module("beta").orElseThrow().origin()).isEqualTo(ModuleHomes.Origin.THIRD_PARTY);
        assertThat(r.module("gamma").orElseThrow().origin()).isEqualTo(ModuleHomes.Origin.THIRD_PARTY);
        assertThat(r.facts().firstParty().origin(r.module("beta").orElseThrow().manifest(), r.module("beta").orElseThrow().dir()).firstParty()).isFalse();
        assertThat(r.notes()).anySatisfy(n -> assertThat(n).contains("no first-party.yaml in the modules folder " + app));
    }

    @Test
    void aListOfOneFolderGivesWhatItAlwaysGave() {
        pack(fw, "alpha", "1.0.0", false);

        ModuleBoot.Result one = ModuleBoot.boot(fw, cache, true, facts, List.of());
        ModuleBoot.Result list = ModuleBoot.boot(List.of(fw), null, cache, true, facts, List.of());

        assertThat(list.report()).isEqualTo(one.report());
        assertThat(list.report()).doesNotContain("modules folders, in order");
        // the server's real call: it always passes the added folder, absent, then empty
        Path absent = tmp.resolve("data").resolve("modules").resolve("never-made");
        assertThat(ModuleBoot.boot(List.of(fw), absent, cache, true, facts, List.of()).report()).isEqualTo(one.report());
        assertThat(ModuleBoot.boot(List.of(fw), added, cache, true, facts, List.of()).report()).isEqualTo(one.report());   // exists, empty
    }

    @Test
    void theFingerprintCoversEveryFolder() {
        pack(fw, "alpha", "1.0.0", false);
        pack(app, "beta", "1.0.0", false);

        String both = ModuleBoot.boot(List.of(fw, app), null, cache, true, facts, List.of()).homes().fingerprint();
        String reversed = ModuleBoot.boot(List.of(app, fw), null, cache, true, facts, List.of()).homes().fingerprint();
        String firstOnly = ModuleBoot.boot(List.of(fw), null, cache, true, facts, List.of()).homes().fingerprint();

        assertThat(both).isEqualTo(reversed).isNotEqualTo(firstOnly);          // order-independent over the booted set
    }

    @Test
    void foldersAreParsedAsAList() {
        assertThat(ModuleBoot.parseFolders(fw + " , " + app + ",")).containsExactly(fw, app);
        assertThat(ModuleBoot.parseFolders("none")).isEmpty();
        assertThat(ModuleBoot.parseFolders("  ")).isEmpty();
        assertThat(ModuleBoot.processHomes(k -> k.equals(ModuleBoot.HOME_SETTING) ? fw + "," + app : null)).containsExactly(fw, app);
        assertThat(ModuleBoot.processHomes(k -> null)).isEmpty();
        assertThat(ModuleBoot.addedOf(k -> k.equals(ModuleBoot.ADDED_SETTING) ? added.toString() : null)).isEqualTo(added);
        assertThat(ModuleBoot.addedOf(k -> "none")).isNull();
    }

    @Test
    void aRelativeEntryInAListIsRefusedInWords() {
        assertThatThrownBy(() -> ModuleBoot.parseFolders(fw + ",modules/relative"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("modules/relative").hasMessageContaining("relative path")
                .hasMessageContaining("absolute");
        assertThatThrownBy(() -> ModuleBoot.parseFolders(fw + ",none")).hasMessageContaining("none");
    }

    private Path pack(Path folder, String id, String version, boolean claimsFirstParty) {
        Path src = tmp.resolve("src").resolve(folder.getParent().getFileName().toString() + "-" + id + "-" + version);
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
                %s""".formatted(id, version, id, id, claimsFirstParty ? "origin: first-party\n" : ""));
        Dmod.write(src.resolve("packs/" + id + "/kind.yaml"), "kind: " + id + "\n");
        Dmod.pack(src, folder.resolve(Dmod.fileName(id, version)));
        return claimsFirstParty ? src : folder.resolve(Dmod.fileName(id, version));
    }
}
