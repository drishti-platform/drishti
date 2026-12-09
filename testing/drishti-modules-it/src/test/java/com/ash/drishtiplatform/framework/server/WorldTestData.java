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
package com.ash.drishtiplatform.framework.server;

import com.ash.drishtiplatform.lake.tck.TestRoots;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

/**
 * The world-economy pack's full documents for a test: the committed snapshot in {@code data/testdata/world-economy/<kind>/}, the data
 * the packs' lakes are loaded from. The pack's own {@code samples/} keep only two documents a kind (a package carries no public data), so a
 * test that needs the whole world (every country, every region) reads it here, the way the product's lake does.
 */
public final class WorldTestData {

    /** Every kind of the pack that has a snapshot. */
    public static final List<String> KINDS = List.of("economy", "macro-indicator", "economic-forecast", "fiscal-position", "jurisdiction",
            "labour-market", "election", "office-holder", "party", "region", "region-economy", "social-indicator");

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    private WorldTestData() {
    }

    /** The kind's snapshot (its newest dated file) as JSON Lines, blank lines left out. */
    public static List<String> lines(String kind) throws IOException {
        Path dir = Path.of(TestRoots.repo(), "data", "testdata", "world-economy", kind);
        Path file;
        try (Stream<Path> files = Files.list(dir)) {
            file = files.filter(f -> f.getFileName().toString().endsWith(".jsonl.gz")).sorted().reduce((a, b) -> b).orElseThrow();
        }
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(Files.newInputStream(file)), StandardCharsets.UTF_8))) {
            return r.lines().filter(l -> !l.isBlank()).toList();
        }
    }

    /** The field that holds a kind's id: the first key of its contract (the pack found through the repository's one resolver). */
    public static String idField(String kind) throws IOException {
        Path pack = com.ash.drishtiplatform.framework.common.resolution.ConfigResolution.repository(Path.of(TestRoots.repo())).packDir("world-economy");
        return YAML.readTree(Files.readString(pack.resolve("contracts").resolve(kind + ".contract.yaml"))).path("key").get(0).asText();
    }
}
