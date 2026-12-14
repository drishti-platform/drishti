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
package com.ash.drishtiplatform.framework.server.model.layer;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.server.model.dataset.DatasetParser;
import com.ash.drishtiplatform.lake.tck.TestRoots;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The tables and models of the tutorials' sample folder (docs/tutorials/data) are the table layer's ({@code rachana: 3}): each table parses, each model
 * parses and checks clean over the tables it names (no {@code DRS-9196}, no problem of level error).
 */
@Tag("kernel")
class TutorialDataTest {

    static final Path DATA = Path.of(TestRoots.repo(), "docs", "tutorials", "data");

    private static List<Path> files(String suffix) throws IOException {
        try (Stream<Path> s = Files.list(DATA)) {
            return s.filter(p -> p.getFileName().toString().endsWith(suffix)).sorted().toList();
        }
    }

    @Test
    void everyTutorialTableAndModelIsReadByTheServersParsers() throws IOException {
        Map<String, DatasetDef> tables = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        for (Path p : files(".table.yaml")) {
            DatasetDefParser.Result r = DatasetDefParser.parse(Files.readString(p));
            r.problems().stream().filter(DatasetParser.Problem::error).forEach(x -> errors.add(p.getFileName() + " " + x.code() + " " + x.path() + ": " + x.message()));
            if (r.dataset() != null) {
                tables.put(r.dataset().name(), r.dataset());
            }
        }
        List<Path> models = files(".model.yaml");
        assertThat(models).isNotEmpty();
        for (Path p : models) {
            ModelDefParser.Result r = ModelDefParser.parse(Files.readString(p));
            r.problems().stream().filter(DatasetParser.Problem::error).forEach(x -> errors.add(p.getFileName() + " " + x.code() + " " + x.path() + ": " + x.message()));
            if (r.model() == null) {
                continue;
            }
            Map<String, ResolvedDataset> resolved = new LinkedHashMap<>();
            r.model().datasets().forEach((alias, use) -> {
                DatasetDef t = tables.get(use.dataset());
                if (t == null) {
                    errors.add(p.getFileName() + " alias " + alias + ": table " + use.dataset() + " is not a table of the folder");
                } else {
                    resolved.put(alias, ResolvedDataset.of(t));
                }
            });
            ModelChecker.check(r.model(), resolved).stream().filter(DatasetParser.Problem::error)
                    .forEach(x -> errors.add(p.getFileName() + " check " + x.code() + " " + x.path() + ": " + x.message()));
        }
        assertThat(errors).isEmpty();
    }
}
