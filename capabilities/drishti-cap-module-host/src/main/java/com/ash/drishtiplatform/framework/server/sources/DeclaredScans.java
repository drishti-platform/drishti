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
package com.ash.drishtiplatform.framework.server.sources;

import com.ash.drishtiplatform.api.kernel.data.TableScope;
import com.ash.drishtiplatform.framework.common.sources.SourceRoots;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The columnar read branch of declared tables (plans/i10-external-models.md, k4): a table declared over files under a source root, as the Parquet
 * files the query engine scans in place. Parquet files are themselves; CSV and JSON Lines files are read through a rebuildable Parquet layer (decision
 * D4) under the data folder, keyed by the scope and each file's fingerprint; a Delta or Iceberg table's current files come from its log or metadata.
 * The server's implementation is the declared-entry store's: the root and the path come <b>only</b> from the entry (never from a table definition's
 * {@code from:}), and are resolved through the source roots and the path guard at every scan, for every file.
 */
public interface DeclaredScans {

    /** No declared tables (no store on this server, a unit test). */
    DeclaredScans NONE = (who, user, scope, table) -> Optional.empty();

    /**
     * The scan of {@code table} in {@code scope} for {@code user}; empty when it is no declared entry of that scope. Refused in words (never a server
     * path) when the user may no longer read under the root, a file is gone or too large, or the files drifted from the declared columns in a way the
     * declaration does not allow (D9).
     *
     * @param who the reader's present permissions (the root's permission is checked again)
     */
    Optional<Scan> scan(SourceRoots.Access who, String user, TableScope scope, String table);

    /**
     * One scan.
     *
     * @param table the table's id ({@code personal:<name>})
     * @param format the declared format ({@code parquet}, {@code csv}, {@code jsonl}, {@code delta}, {@code iceberg})
     * @param files the Parquet files to read (the layer's for CSV and JSON Lines), sorted; empty: no rows
     * @param hive true when {@code name=value} folders of the files are columns
     * @param columns the declared columns the scan gives, name to declared type, in order
     * @param refused columns the declaration has that the files no longer give as declared, with the words of the refusal; a query that uses one
     *     is refused with them
     * @param version what changes the rows: the scope, the declaration and every file's fingerprint (part of every cache key)
     * @param bytes the files' bytes
     * @param route what the provenance says of the route, in words
     */
    record Scan(String table, String format, List<Path> files, boolean hive, Map<String, String> columns, Map<String, String> refused, String version,
            long bytes, String route) {

        public Scan {
            files = List.copyOf(files);
            columns = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(columns));
            refused = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(refused));
        }
    }
}
