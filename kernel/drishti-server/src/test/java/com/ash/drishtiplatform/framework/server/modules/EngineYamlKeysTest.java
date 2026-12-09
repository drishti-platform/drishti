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

import com.ash.drishtiplatform.lake.tck.TestRoots;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.FileSystemResource;
import org.yaml.snakeyaml.Yaml;

/**
 * Guard: every engine file that the host reads as properties (a module's engines/*.yaml and the kernel's engines/*.yaml) loads through
 * Spring's YAML loader and carries no key YAML 1.1 reads as a boolean (on, off, yes, no, y, n: written unquoted they become true or false,
 * and the loader refuses the file with "Boolean cannot be cast to String"). Such a key is quoted: { "on": request }.
 */
@Tag("kernel")
class EngineYamlKeysTest {

    @Test
    void everyEngineFileLoadsAsPropertiesWithoutBooleanKeys() throws IOException {
        Path root = Path.of(TestRoots.repo());
        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.walk(root, 7)) {   // deep enough for the kernel's kernel/drishti-server/src/main/resources/engines/*.yaml (the banking module's were the shallow ones found)
            s.filter(p -> p.getFileName().toString().endsWith(".yaml") && p.getParent().getFileName().toString().equals("engines")
                    && !p.toString().contains("/target/") && (p.toString().contains("/modules/") || p.toString().contains("/src/main/resources/")))
                    .forEach(files::add);
        }
        assertThat(files).as("engine files found under %s", root).isNotEmpty();
        List<String> bad = new ArrayList<>();
        YamlPropertySourceLoader loader = new YamlPropertySourceLoader();
        for (Path f : files) {
            try {
                loader.load(f.toString(), new FileSystemResource(f));
            } catch (Exception e) {
                bad.add(f + " does not load as properties: " + e);
            }
            try (java.io.Reader r = Files.newBufferedReader(f)) {
                for (Object doc : new Yaml().loadAll(r)) {
                    booleanKey(doc, f.toString(), bad);
                }
            }
        }
        assertThat(bad).as("quote a key YAML 1.1 reads as a boolean, e.g. \"on\":").isEmpty();
    }

    private static void booleanKey(Object o, String where, List<String> bad) {
        if (o instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (e.getKey() instanceof Boolean) {
                    bad.add(where + ": a key is read as the boolean " + e.getKey() + " (on/off/yes/no/y/n unquoted); quote it");
                }
                booleanKey(e.getValue(), where, bad);
            }
        } else if (o instanceof Iterable<?> l) {
            l.forEach(x -> booleanKey(x, where, bad));
        }
    }
}
