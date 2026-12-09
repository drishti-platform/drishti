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
package com.ash.drishtiplatform.framework.packs;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.common.resolution.ModuleHomes;
import com.ash.drishtiplatform.framework.module.runtime.Dmod;
import com.ash.drishtiplatform.framework.module.runtime.ModuleBoot;
import com.ash.drishtiplatform.framework.module.runtime.ModuleSnapshotRestore;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

/**
 * Golden (i9f MM05b): with no distribution named and one modules folder, the boot of the live snapshot gives exactly what the boot gave before
 * the snapshot existed ({@code a23adbf67d}): the same report, the same fingerprint, the same property. The temporary folder is written
 * {@code <tmp>} so the values are stable.
 */
@Tag("kernel")
@ExtendWith(ModuleSnapshotRestore.class)
class ModuleSnapshotGoldenTest {

    static final String REPORT = """
            Modules: alpha
              alpha 1.0.0  alpha-1.0.0.dmod <hash16>  third-party
              note: no first-party.yaml in the modules folder: every module loads as third-party (python tools/drishti.py build modules writes it)""";

    static final String FINGERPRINT = "bcf3564145788d2caf4ae3818ce1ca29a284de28ef00cdbb5393f9847fb14f2a";

    static final String PROPERTY = "alpha:1.0.0:<content>:THIRD_PARTY:<tmp>%2Fdata%2Fcache%2Fmodules%2Falpha%2F1.0.0-<hash16>";

    @Test
    void oneFolderAndNoDistributionGiveWhatTheyAlwaysGave(@TempDir Path tmp) throws Exception {
        Path fw = Files.createDirectories(tmp.resolve("fw/modules"));
        Path src = tmp.resolve("src/alpha");
        Dmod.write(src.resolve("module.yaml"), """
                format: 1
                id: alpha
                version: 1.0.0
                title: Test alpha
                about: A module built in tests
                domain: testing
                publisher: {name: Drishti tests, id: drishti-tests}
                licence: {feature: alpha}
                kernel: ">=0.4"
                rachana: ">=1.0"
                contracts: ">=1.0"
                plugin-api: ">=2.0"
                elements: ">=2.4 <3"
                """);
        Dmod.write(src.resolve("packs/alpha/kind.yaml"), "kind: alpha\n");
        Dmod.pack(src, fw.resolve(Dmod.fileName("alpha", "1.0.0")));

        LaunchRoots.Booted b = LaunchRoots.bootModules(List.of(fw), null, tmp.resolve("data"), false, List.of(), tmp.resolve("data/overrides/modules"),
                true);

        ModuleBoot.Result r = ModuleBoot.current().orElseThrow();
        ModuleHomes homes = ModuleHomes.current().orElseThrow();
        String hash16 = r.module("alpha").orElseThrow().hash16();
        String content = r.module("alpha").orElseThrow().contentHash();
        String t = tmp.toAbsolutePath().normalize().toString();
        assertThat(r.report().replace(hash16, "<hash16>")).isEqualTo(REPORT);
        assertThat(homes.toProperty().replace(URLEncoder.encode(t, StandardCharsets.UTF_8), "<tmp>").replace(hash16, "<hash16>").replace(content, "<content>"))
                .isEqualTo(PROPERTY);
        assertThat(homes).isEqualTo(b.homes());
        assertThat(content).as("the content hash is the module's identity").isEqualTo(GOLDEN_CONTENT);
        assertThat(homes.fingerprint()).isEqualTo(GOLDEN_FINGERPRINT);
    }

    /** The content hash of the fixture package (the SHA-256 of its hash list): the same on every machine. */
    static final String GOLDEN_CONTENT = "ea90cd6d7372dd9b1e4de240d7adecea43b2991dfa9f9a8da97a3130bb5f294b";

    /** The fingerprint the base gave for that one module. */
    static final String GOLDEN_FINGERPRINT = FINGERPRINT;
}
