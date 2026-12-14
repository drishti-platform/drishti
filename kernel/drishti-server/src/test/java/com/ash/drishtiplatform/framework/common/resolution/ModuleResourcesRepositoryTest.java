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
package com.ash.drishtiplatform.framework.common.resolution;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.lake.tck.TestRoots;
import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Proof 1 of i9e phase 0 (the resolution dump), before and after the file moves: the checkout's module resources, as the resolver answers them
 * ({@link ConfigResolution#repository}, the {@code resolve --json --root} document), are exactly the files each kind's readers read from
 * their folder, the site's and each module's, walked here the way each reader walks it (DataFeeds, KernelLenses/EditionConfiguration, HomeCatalogue, ItemFolder's
 * tables and BI kinds, the regulatory report definitions, the lake files, the engine files, the acceptance checks tools/doctor.py reads). The feed folder's notes ({@code *.md}) are the
 * one addition: they travel with their feed. After the moves the same {@code (kind, name)} set must come back with only the layer and the
 * path changed; {@link #DUMP} writes the dump when asked ({@code -Dresources.dump=<file>}) so the two can be compared.
 */
@Tag("kernel")
class ModuleResourcesRepositoryTest {

    static final Path REPO = Path.of(TestRoots.repo()).toAbsolutePath().normalize();
    static final String DUMP = "resources.dump";
    /** The kinds no stock module and no site file of the framework ships (a domain application brings its own reports). */
    static final Set<String> NONE_SHIPPED = Set.of("reports");

    @Test
    void theCheckoutsResourcesAreWhatTheReadersReadToday() throws IOException {
        ConfigResolution r = ConfigResolution.repository(REPO);
        ModuleResources.Result res = r.resources();
        Path c = REPO.resolve("config");
        Map<String, Set<Path>> readers = new java.util.LinkedHashMap<>();
        readers.put("feeds", list(c.resolve("feeds"), 1, f -> f.endsWith(".yaml") || f.endsWith(".md")));
        readers.put("lenses", list(c.resolve("lenses"), 2, f -> f.endsWith(".yaml")));
        readers.put("homes", list(c.resolve("homes"), Integer.MAX_VALUE, f -> f.endsWith(".home.yaml") || f.endsWith(".measures.yaml") || f.endsWith(".panels.yaml")));
        readers.put("tables", domainFiles(c.resolve("tables"), f -> f.endsWith(".table.yaml") || f.endsWith(".model.yaml")));
        readers.put("rupaka", bi(c.resolve("rupaka")));
        readers.put("reports", list(c.resolve("reports"), 2, f -> f.endsWith(".yaml")));
        readers.put("lakes", list(c.resolve("lakes"), 2, f -> f.endsWith(".yaml")));
        readers.put("engines", list(c.resolve("engines"), 1, f -> f.endsWith(".yaml")));
        // tools/doctor.py --acceptance: the release's own checks (config/acceptance) and each module's (tests/<id>.acceptance.yaml)
        readers.put("acceptance", list(c.resolve("acceptance"), 1, f -> f.endsWith(".acceptance.yaml")));
        // the files that moved into the modules (i9e phase 0 R5): each module's folder of the kind, walked the same way
        {   // the module homes the resolution found (the walk below is the readers' own, file by file)
            for (Path m : r.packs().modules().values().stream().map(PackResolver.Module::home).sorted().toList()) {
                readers.get("feeds").addAll(list(m.resolve("feeds"), 1, f -> f.endsWith(".yaml") || f.endsWith(".md")));
                readers.get("lenses").addAll(list(m.resolve("lenses"), 2, f -> f.endsWith(".yaml")));
                readers.get("homes").addAll(list(m.resolve("homes"), Integer.MAX_VALUE,
                        f -> f.endsWith(".home.yaml") || f.endsWith(".measures.yaml") || f.endsWith(".panels.yaml")));
                readers.get("tables").addAll(list(m.resolve("tables"), 1, f -> f.endsWith(".table.yaml") || f.endsWith(".model.yaml")));
                readers.get("rupaka").addAll(bi(m.resolve("rupaka")));
                readers.get("reports").addAll(list(m.resolve("reports"), 2, f -> f.endsWith(".yaml")));
                readers.get("lakes").addAll(list(m.resolve("lakes"), 2, f -> f.endsWith(".yaml")));
                readers.get("engines").addAll(list(m.resolve("engines"), 1, f -> f.endsWith(".yaml")));
                readers.get("acceptance").addAll(list(m.resolve("tests"), 1, f -> f.endsWith(".acceptance.yaml")));
            }
        }
        assertThat(res.read().keySet()).containsExactlyInAnyOrderElementsOf(readers.keySet());
        for (Map.Entry<String, Set<Path>> e : readers.entrySet()) {
            Set<Path> given = res.all(e.getKey()).stream().map(ModuleResources.Located::path).collect(Collectors.toCollection(TreeSet::new));
            assertThat(given).as("the %s files the resolver gives against the readers' own walk", e.getKey()).isEqualTo(e.getValue());
            if (!NONE_SHIPPED.contains(e.getKey())) {
                assertThat(e.getValue()).as("%s has files", e.getKey()).isNotEmpty();
            }
        }
        assertThat(res.clashes()).isEmpty();
        assertThat(res.problems()).isEmpty();
        assertThat(res.upgrade()).isEmpty();
        String dump = System.getProperty(DUMP);
        if (dump != null && !dump.isBlank()) {
            StringBuilder b = new StringBuilder();
            res.read().forEach((k, files) -> files.forEach(l -> b.append(k).append('\t').append(l.name()).append('\t').append(l.origin()).append('\t')
                    .append(REPO.relativize(l.path()).toString().replace('\\', '/')).append('\n')));
            Files.writeString(Path.of(dump), b.toString());
        }
    }

    /** A folder's files to a depth, by name (the walk of DataFeeds, the lens readers, HomeCatalogue, the lake and engine files). */
    private static Set<Path> list(Path dir, int depth, Predicate<String> name) throws IOException {
        if (!Files.isDirectory(dir)) {
            return new TreeSet<>();
        }
        try (Stream<Path> s = Files.walk(dir, depth, FileVisitOption.FOLLOW_LINKS)) {
            return s.filter(Files::isRegularFile).filter(f -> name.test(f.getFileName().toString())).map(p -> p.toAbsolutePath().normalize())
                    .collect(Collectors.toCollection(TreeSet::new));
        }
    }

    /** ItemFolder's table walk: the files of each domain folder under the tables root. */
    private static Set<Path> domainFiles(Path root, Predicate<String> name) throws IOException {
        Set<Path> out = new TreeSet<>();
        try (Stream<Path> domains = Files.list(root)) {
            for (Path d : domains.filter(Files::isDirectory).toList()) {
                out.addAll(list(d, 1, name));
            }
        }
        return out;
    }

    /** ItemFolder's kinds: each kind's folder, its own files and one domain folder's, by the kind's suffix. */
    private static Set<Path> bi(Path root) throws IOException {
        Set<Path> out = new TreeSet<>();
        for (Map.Entry<String, String> k : Map.of("reports", "report", "boards", "board", "notebooks", "notebook", "python", "python", "themes", "theme").entrySet()) {
            out.addAll(list(root.resolve(k.getKey()), 2, f -> f.endsWith("." + k.getValue() + ".yaml")));
        }
        return out;
    }

    @Test
    void theKernelOnlyCheckoutHasNoModuleResource() {
        ConfigResolution r = ConfigResolution.build(new ResolutionSettings(REPO.resolve("config/packs"), REPO.resolve("none"), REPO.resolve("config/packs/core"),
                null, List.of(), ModuleHomes.none(), ModuleResources.dirsOf(REPO.resolve("config"))), id -> false);
        assertThat(r.resources().read().values().stream().flatMap(List::stream)).noneMatch(l -> l.layer() == PackResolver.Layer.MODULE);
    }
}
