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
package com.ash.drishtiplatform.framework.server.desktop;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * One Arrow stream writer on the server: every Arrow IPC stream of the compute layer, the capabilities and the kernel is written by
 * {@code ArrowStreams.run} (compute): the table answers' {@code ArrowIpcWriter} (its heap {@code Stream} and a desktop grant's
 * {@code Batches}) and the compute exchange's {@code ArrowIpc} are front ends on it.
 */
@Tag("kernel")
class OneArrowStreamWriterGuardTest {

    @Test
    void onlyTheOneStreamWriterBuildsAnArrowStreamWriter() throws IOException {
        Path root = Path.of("").toAbsolutePath();
        while (root != null && !Files.isDirectory(root.resolve("capabilities"))) {
            root = root.getParent();
        }
        assertThat(root).as("the repository root").isNotNull();
        Path repo = root;
        List<String> found;
        try (Stream<Path> files = Stream.of("compute", "capabilities", "kernel").flatMap(d -> walk(repo.resolve(d)))) {
            found = files.filter(f -> f.toString().endsWith(".java") && f.toString().contains("/src/main/")).filter(f -> {
                try {
                    return Files.readString(f).contains("new ArrowStreamWriter(");
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }).map(f -> f.getFileName().toString()).toList();
        }
        assertThat(found).containsExactly("ArrowStreams.java");
    }

    private static Stream<Path> walk(Path dir) {
        try {
            return Files.walk(dir);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
