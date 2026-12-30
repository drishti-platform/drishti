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
package com.ash.drishtiplatform.framework.server.genui;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.preview.ActionContract;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import com.ash.drishtiplatform.rachana.app.ActionContracts;
import com.ash.drishtiplatform.rachana.model.Form;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.Sutra;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * Golden application 1 (banking {@code var-temp-limit}) passes {@code checkApp} with the banking module's real action contracts, as the host
 * makes them from its write forms ({@link GenUiActions#rachanaContract}: the record key {@code id} and {@code reason} added in one place),
 * never hand-patched. The banking module is another repository: the test runs where {@code DRISHTI_BANKING_MODULE} names its
 * {@code modules/banking} folder, and is skipped elsewhere.
 */
class GenUiGoldenAppTest {

    static final String APP = "var-temp-limit";

    @Test
    void goldenAppOnePassesCheckAppWithTheModulesRealContracts() throws IOException {
        String where = System.getenv("DRISHTI_BANKING_MODULE");
        Assumptions.assumeTrue(where != null && Files.isDirectory(Path.of(where)), "DRISHTI_BANKING_MODULE names no banking module folder");
        Path module = Path.of(where);
        Map<?, ?> manifest = new Yaml().load(Files.readString(module.resolve("module.yaml"), StandardCharsets.UTF_8));
        List<ActionContract> actions = ActionContract.listOf(manifest.get("actions"), "banking module.yaml");
        assertThat(actions).isNotEmpty();
        List<ActionContracts.Contract> contracts = new ArrayList<>();
        for (ActionContract a : actions) {
            Sutra form = sutra(module, a.sutra()).orElseThrow(() -> new AssertionError("no Sutra " + a.sutra() + " in the module"));
            Panel p = form.panels().stream().filter(x -> x.id().equals(a.panel())).findFirst().orElseThrow(() -> new AssertionError("no panel " + a.form()));
            Form f = p.form().orElseThrow(() -> new AssertionError(a.form() + " is not a form"));
            List<Form.Field> fields = new ArrayList<>();
            for (String id : a.input()) {
                fields.add(f.field(id).orElseThrow(() -> new AssertionError(a.form() + " has no field " + id)));
            }
            contracts.add(GenUiActions.rachanaContract(a, fields, f.save()));
        }
        assertThat(contracts).allSatisfy(c -> assertThat(c.input()).containsKeys(GenUiActions.RECORD_KEY, GenUiActions.REASON_INPUT));

        Path app = module.resolve("examples/apps/" + APP);
        Map<String, String> files = new TreeMap<>();
        files.put(APP + ".app.yaml", Files.readString(app.resolve(APP + ".app.yaml"), StandardCharsets.UTF_8));
        try (Stream<Path> pages = Files.list(app.resolve("pages"))) {
            for (Path page : pages.toList()) {                    // the folder's names: pages/<name>.sutra.yaml (Rachana's <name>.v<N> is made again)
                String name = page.getFileName().toString().replaceFirst("\\.v[0-9]+\\.sutra\\.yaml$", ".sutra.yaml");
                files.put("pages/" + name, Files.readString(page, StandardCharsets.UTF_8));
            }
        }
        GenUiAppCompiler compiler = new GenUiAppCompiler(() -> DrishtiRachana.current().grammar(), DrishtiRachana::compiler, null,
                () -> ActionContracts.of(contracts));
        List<GenUiAppFolder.Problem> problems = compiler.check(new Principal("ana", List.of("author")), files);
        assertThat(problems).as("checkApp with the module's own contracts, nothing hand-patched").isEmpty();
    }

    /** The module's Sutra of that name (its highest version), parsed by the host. */
    static Optional<Sutra> sutra(Path module, String name) throws IOException {
        try (Stream<Path> all = Files.walk(module)) {
            Optional<Path> file = all.filter(f -> f.getFileName().toString().matches(java.util.regex.Pattern.quote(name) + "\\.v[0-9]+\\.sutra\\.yaml"))
                    .filter(f -> !f.toString().contains("/examples/")).sorted(java.util.Comparator.reverseOrder()).findFirst();
            if (file.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(DrishtiRachana.parser().parse(Files.readString(file.get(), StandardCharsets.UTF_8), file.get().getFileName().toString(), "banking"));
        }
    }
}
