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
package com.ash.drishti.server.enginehost;
package com.ash.drishti.server.enginehost;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The reader and the rule of a module's {@code compute.engines} ({@link ModuleEngines}): the new form, the refused old form, the sentences. */
class ModuleEnginesTest {

    private static Map<String, Object> compute(Object... engines) {
        return Map.of("compute", Map.of("engines", List.of(engines)));
    }

    private static Map<String, Object> entry(String id, Object required, Object version) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("id", id);
        if (required != null) {
            m.put("required", required);
        }
        if (version != null) {
            m.put("version", version);
        }
        return m;
    }

    @Test
    void readsTheNewForm() {
        ModuleEngines.Read r = ModuleEngines.read("banking", compute(entry("var", true, ">=1.0"), entry("simm", false, "")));
        assertThat(r.problems()).isEmpty();
        assertThat(r.needs()).containsExactly(new ModuleEngines.Need("banking", "var", true, ">=1.0"), new ModuleEngines.Need("banking", "simm", false, ""));
    }

    @Test
    void aModuleWithoutEnginesNeedsNone() {
        assertThat(ModuleEngines.read("market-data", Map.of()).needs()).isEmpty();
        assertThat(ModuleEngines.read("market-data", null).problems()).isEmpty();
    }

    @Test
    void theOldIdsOnlyFormIsRefusedAndNamesTheNewForm() {
        ModuleEngines.Read bare = ModuleEngines.read("banking", compute("var"));
        ModuleEngines.Read idOnly = ModuleEngines.read("banking", compute(entry("var", null, null)));
        for (ModuleEngines.Read r : List.of(bare, idOnly)) {
            assertThat(r.needs()).isEmpty();
            assertThat(r.problems()).singleElement().asString().contains("module banking").contains("'var'").contains("old ids-only form")
                    .contains("{id: var, required: true, version: '>=1.0'}");
        }
    }

    @Test
    void halfTheNewFormAndABadRangeAreRefused() {
        assertThat(ModuleEngines.read("banking", compute(entry("var", true, null))).problems()).singleElement().asString().contains("`required: true` or `false`");
        assertThat(ModuleEngines.read("banking", compute(entry("var", true, 1.0))).problems()).singleElement().asString().contains("quoted range");
        assertThat(ModuleEngines.read("banking", compute(entry("var", true, "^1.x"))).problems()).singleElement().asString().contains("not a range");
    }

    @Test
    void aMissingRequiredEngineRefusesNamingTheEngineAndTheVersionsWanted() {
        ModuleEngines.Result r = ModuleEngines.check(List.of(new ModuleEngines.Need("banking", "var", true, ">=1.0 <2")), n -> null, "/opt/drishti/lib/engines");
        assertThat(r.refusals()).singleElement().asString().contains("module banking requires the engine 'var'").contains("not installed")
                .contains("found: none").contains("wanted: >=1.0 <2").contains("/opt/drishti/lib/engines");
        assertThat(r.notes()).isEmpty();
    }

    @Test
    void aRequiredEngineOfTheWrongVersionRefusesNamingTheVersionFoundAndWanted() {
        ModuleEngines.Result r = ModuleEngines.check(List.of(new ModuleEngines.Need("banking", "var", true, ">=1.0 <2")), n -> "2.1.0", "lib/engines");
        assertThat(r.refusals()).singleElement().asString().contains("'var'").contains("found: 2.1.0").contains("wanted: >=1.0 <2");
    }

    @Test
    void anEngineInItsRangeIsAccepted() {
        assertThat(ModuleEngines.check(List.of(new ModuleEngines.Need("banking", "var", true, ">=1.0 <2")), n -> "1.4.0-SNAPSHOT", "x").refusals()).isEmpty();
        assertThat(ModuleEngines.check(List.of(new ModuleEngines.Need("banking", "var", true, "")), n -> "0.0.1", "x").refusals()).isEmpty();
    }

    @Test
    void anOptionalEngineThatIsMissingOnlyTurnsItsFeatureOff() {
        ModuleEngines.Result r = ModuleEngines.check(List.of(new ModuleEngines.Need("banking", "simm", false, ">=1.0")), n -> null, "x");
        assertThat(r.refusals()).isEmpty();
        assertThat(r.notes()).singleElement().asString().contains("optional engine 'simm'").contains("stays off");
    }

    /** Every manifest of the repository is in the new form: the old one has no alias. */
    @Test
    void everyModuleManifestOfTheRepositoryIsInTheNewForm() throws IOException {
        Path root = Path.of("").toAbsolutePath();
        while (root != null && !Files.isRegularFile(root.resolve("modules/banking/module.yaml"))) {
            root = root.getParent();
        }
        assertThat(root).as("the repository root").isNotNull();
        ObjectMapper yaml = new ObjectMapper(new YAMLFactory());
        List<Path> manifests;
        try (Stream<Path> s = Files.list(root.resolve("modules"))) {
            manifests = s.map(d -> d.resolve("module.yaml")).filter(Files::isRegularFile).toList();
        }
        assertThat(manifests).isNotEmpty();
        int engines = 0;
        for (Path p : manifests) {
            @SuppressWarnings("unchecked")
            Map<String, Object> doc = yaml.readValue(p.toFile(), Map.class);
            ModuleEngines.Read r = ModuleEngines.read(String.valueOf(doc.get("id")), doc);
            assertThat(r.problems()).as(p.toString()).isEmpty();
            engines += r.needs().size();
        }
        assertThat(engines).as("banking's six engines").isGreaterThanOrEqualTo(6);
    }
}
