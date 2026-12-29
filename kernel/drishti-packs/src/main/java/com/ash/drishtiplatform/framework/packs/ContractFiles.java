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
package com.ash.drishtiplatform.framework.packs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The one reader of a pack's data contract files ({@code contracts/<kind>.contract.yaml}) for the server's readers (the data views, the data
 * map, the bindings, the live tables). A file that is not there, or holds nothing, is no contract. A file that does not parse is no contract
 * either, and the server says so: one warning per file, naming it and the parse error, so a broken contract never reads as a silently empty one.
 */
public final class ContractFiles {

    private static final Logger LOG = LoggerFactory.getLogger(ContractFiles.class);
    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
    /** The files already warned about: a reader asked on every request warns once per file. */
    private static final Set<Path> WARNED = ConcurrentHashMap.newKeySet();

    private ContractFiles() {
    }

    /** The tree of one contract file; empty when it is not there, holds nothing, or does not parse (then with one warning naming the file). */
    public static Optional<JsonNode> read(Path file) {
        if (file == null || !Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            JsonNode n = YAML.readTree(Files.readAllBytes(file));
            return n == null || n.isMissingNode() || n.isNull() ? Optional.empty() : Optional.of(n);
        } catch (IOException e) {
            if (WARNED.add(file.toAbsolutePath().normalize())) {
                LOG.warn(warning(file, e));
            }
            return Optional.empty();
        }
    }

    /** The words of the warning: the file and the parser's own message on one line. */
    static String warning(Path file, Exception e) {
        return "contract " + file + " does not parse and is read as no contract (its kind's titles, fields and links are missing until it is fixed): "
                + String.join(" ", String.valueOf(e.getMessage()).split("\\s+"));
    }

    /** Whether the server has warned about this file (tests). */
    static boolean warned(Path file) {
        return file != null && WARNED.contains(file.toAbsolutePath().normalize());
    }
}
