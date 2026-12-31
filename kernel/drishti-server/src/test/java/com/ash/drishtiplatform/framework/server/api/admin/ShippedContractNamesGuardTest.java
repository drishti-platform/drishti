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
package com.ash.drishtiplatform.framework.server.api.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.preview.ActionContract;
import com.ash.drishtiplatform.api.kernel.preview.ActionInput;
import com.ash.drishtiplatform.framework.server.api.access.KernelContracts;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * Every shipped action contract loads through the real loader (the kernel's three files and every module manifest of this repository), and
 * every input name of every one is a name both sides take: the server's ({@link ActionInput#NAME}) and a Sutra's {@code with:} key (Rachana's
 * {@code ^[A-Za-z][A-Za-z0-9_]{0,31}$}). A name only one side takes starts the server but no page can pass it.
 */
@Tag("kernel")
class ShippedContractNamesGuardTest {

    /** Rachana's rule for an action contract's input names and the keys of {@code with:}. */
    static final Pattern RACHANA = Pattern.compile("^[A-Za-z][A-Za-z0-9_]{0,31}$");

    static List<ActionContract> shipped() throws IOException {
        List<ActionContract> all = new ArrayList<>(new KernelContracts().actions());
        all.addAll(AdminContracts.read(AdminContracts.ADMIN, "kernel").actions());
        all.addAll(AdminContracts.read(AdminContracts.LOADS, "loads").actions());
        Path root = Path.of("").toAbsolutePath();
        while (root != null && !Files.isDirectory(root.resolve("modules"))) {
            root = root.getParent();
        }
        assertThat(root).as("the repository's modules folder").isNotNull();
        try (Stream<Path> s = Files.list(root.resolve("modules"))) {
            for (Path m : s.map(d -> d.resolve("module.yaml")).filter(Files::isRegularFile).sorted().toList()) {
                try (InputStream in = Files.newInputStream(m)) {
                    Object doc = new Yaml(new SafeConstructor(new LoaderOptions())).load(in);
                    if (doc instanceof Map<?, ?> map) {
                        all.addAll(ActionContract.listOf(map.get("actions"), m.toString()));
                    }
                }
            }
        }
        return all;
    }

    @Test
    void everyShippedInputNameIsOneBothSidesTake() throws IOException {
        List<ActionContract> all = shipped();
        assertThat(all).extracting(ActionContract::id).contains("kernel.users.create", "kernel.tokens.issue", "loads.push", "kernel.notices.mark-read");
        List<String> bad = new ArrayList<>();
        for (ActionContract a : all) {
            for (ActionInput i : a.inputs().values()) {
                names(a.id(), i, bad);
            }
        }
        assertThat(bad).as("input names neither a Sutra's with: nor the server takes").isEmpty();
    }

    private static void names(String action, ActionInput i, List<String> bad) {
        if (!RACHANA.matcher(i.name()).matches() || !ActionInput.NAME.matcher(i.name()).matches()) {
            bad.add(action + ": " + i.name());
        }
        for (ActionInput f : i.of() == null ? List.<ActionInput>of() : i.of().values()) {
            names(action, f, bad);
        }
    }
}
