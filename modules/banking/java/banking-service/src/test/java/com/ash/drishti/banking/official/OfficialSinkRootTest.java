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
package com.ash.drishti.banking.official;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.lake.config.Lake;
import com.ash.lake.config.Lakes;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * An explicitly set official root wins over the lake file's {@code uri:} (the publisher's {@code drishti.var.official.root},
 * {@code drishti.ccr.exposure.official.root}); with the lake's own root (the default) the lake file's uri is used, as before.
 */
@Tag("module")
@Tag("module-banking")
class OfficialSinkRootTest {

    @TempDir
    Path tmp;

    private Lake lake(Path root) throws Exception {
        Path dir = Files.createDirectories(tmp.resolve("lakes"));
        Files.writeString(dir.resolve("var-official.yaml"), "lake: var-official\nformat: delta\nroot: " + root + "\ntables:\n"
                + "  risk-results.var-official:\n    uri: \"${lake.root}/risk-results/var-official\"\n    contract: var-official@1\n");
        return Lakes.read(dir, k -> null).find("var-official").orElseThrow();
    }

    @Test
    void anExplicitRootWinsOverTheLakeFilesUri() throws Exception {
        Path own = tmp.resolve("lake-root");
        Path set = tmp.resolve("explicit-root");
        Lake l = lake(own);
        List<String> tables = List.of("var-official");
        Map<String, String> byDefault = OfficialSink.uris(l, tables, own.toString() + "/");
        assertThat(byDefault).as("the lake's own root: the lake file's uri, as before").containsKey("var-official");
        OfficialSink sink = OfficialSink.of("delta", set.toString(), Map.of(), 7, OfficialSink.uris(l, tables, set.toString()));
        assertThat(sink.where("var-official")).as("an explicit root: the results go under it").isEqualTo(set + "/risk-results/var-official");
    }
}
