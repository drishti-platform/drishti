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
package com.ash.drishti.packs.distribution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.lake.tck.TestRoots;
import java.io.IOException;
import java.util.List;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The application manifest's {@code required} key (i9f manifest keys): one meaning, every listed module must be present; required only fixes it. */
@Tag("kernel")
class DistributionRequiredTest {

    @TempDir
    Path tmp;

    private Distribution read(String modules) throws IOException {
        Path f = tmp.resolve("drishti.acme.yaml");
        Files.writeString(f, "distribution: drishti.acme\nbrand: {product: Acme}\nmodules:\n" + modules);
        return Distributions.read(f, tmp.resolve("kernel.yaml"), com.ash.drishti.api.resolution.ModuleHomes.source(Path.of(TestRoots.repo())), tmp.resolve("packs"));
    }

    @Test
    void everyListedModuleMustBePresentWhateverRequiredSays() throws IOException {
        assertThat(read("  - {id: market_data}\n  - {id: reference_data, required: true}\n").modules()).contains("market_data", "reference_data");
        for (String entry : List.of("{id: nothing-here}", "{id: nothing-here, required: false}", "{id: nothing-here, required: true}")) {
            assertThatThrownBy(() -> read("  - " + entry + "\n")).hasMessageContaining("nothing-here").hasMessageContaining("not among the modules");
        }
    }

    @Test
    void aRequiredModuleCannotAlsoBeLeftOut() {
        assertThatThrownBy(() -> read("  - {id: market_data, required: true, enabled: false}\n"))
                .hasMessageContaining("required: true and enabled: false");
    }

    /** The shipped Finance distribution switches the risk words off by name, for a console that has a risk application's plugin installed. */
    @Test
    void financeSwitchesTheRiskWordsOff() throws IOException {
        Path repo = Path.of(TestRoots.repo());
        Distribution d = Distributions.read(repo.resolve("config/distributions/drishti.finance.yaml"), repo.resolve("config/distributions/kernel.yaml"),
                com.ash.drishti.api.resolution.ModuleHomes.source(repo), repo.resolve("config/packs"));
        com.fasterxml.jackson.databind.JsonNode words = d.editionSpec().path("commands").path("words");
        for (String w : List.of("VAR", "EXP", "FRSA", "SIMM", "SMAT", "PLAY", "VRES")) {
            assertThat(words.path(w).asText()).as(w).isIn("off", "false");   // YAML reads a bare off as false
        }
        assertThat(words.has("USEQ")).isFalse();
    }
}
