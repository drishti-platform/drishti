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
package com.ash.drishtiplatform.framework.server.tables;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The one Python runtime as the table editors use it (a port: the compute pool's Python runs and the reads of a model query's inputs belong to the
 * {@code rupaka} module): the sample run of a Python-driven table. On a site without the module the editors say so in words and run nothing.
 */
public interface PythonTableRuns {

    /** What one input read for a sample run: its Arrow stream, rows, and the columns masked for the reader. */
    record Frame(byte[] arrow, int rows, List<String> masked) {
    }

    /** Whether authored code runs on this server, and why not. */
    Optional<String> unavailable();

    /** The packages a build function may import. */
    List<String> packages();

    /** Rows of a table as one Arrow stream. */
    byte[] arrow(List<String> columns, List<List<Object>> rows);

    /** A model-query input read as the reader may see it, at most {@code limit} rows. */
    Frame read(Principal who, JsonNode ask, int limit);

    /** Runs the build function once on the pool (as a Transform) with the frames and returns the answer's body; refused in words when it cannot. */
    Map<String, Object> run(Principal who, Map<String, Object> manifest, Map<String, Object> params, Map<String, byte[]> files, Map<String, Object> how, String subject);
}
