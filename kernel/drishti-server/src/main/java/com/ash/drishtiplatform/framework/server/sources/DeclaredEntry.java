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
import java.util.List;
import java.util.Map;

/**
 * One declared table: a file under an approved source root, the columns the person kept (names and declared types, never inferred at query time),
 * the fingerprint taken when it was declared or last refreshed, and what the last refresh found.
 *
 * @param name a personal table's local name ({@code sales} for {@code personal:sales}) or a shared table's {@code <domain>.<name>}
 * @param owner the owner of a personal table, or null for a shared one (published by an administrator)
 * @param root the source root's name
 * @param path the path under the root, as the person wrote it: a file, a folder, a glob ({@code trades/*.csv}) or a Delta or Iceberg table folder
 * @param format {@code parquet}, {@code csv}, {@code jsonl}, {@code delta} or {@code iceberg}
 * @param columns declared column name to declared type, in order
 * @param fingerprint the file as it was when the columns were last confirmed
 * @param drift what the last refresh found different (or {@link Drift#NONE})
 * @param says what one row is, in words, or null
 * @param declaredBy who declared it
 * @param declaredAt ISO instant
 * @param refreshedAt ISO instant of the last refresh (the declaration's own time at first)
 */
public record DeclaredEntry(String name, String owner, String root, String path, String format, Map<String, String> columns, Fingerprint fingerprint,
        Drift drift, String says, String declaredBy, String declaredAt, String refreshedAt) {

    public DeclaredEntry {
        columns = columns == null ? Map.of() : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(columns));
        drift = drift == null ? Drift.NONE : drift;
    }

    public TableScope scope() {
        return owner == null ? TableScope.SHARED : TableScope.personal(owner);
    }

    /** The table's id in the catalogue: {@code personal:<name>} or the shared name. */
    public String id() {
        return owner == null ? name : TableScope.personalId(name);
    }

    /** True when the last refresh found a removed or retyped column. */
    public boolean drifted() {
        return drift.breaking();
    }

    /** The drift in words, the table's id and the file's path named. */
    public List<String> driftWords() {
        return drift.words(id(), root + ":" + path);
    }

    DeclaredEntry with(Map<String, String> cols, Fingerprint fp, Drift d, String refreshed) {
        return new DeclaredEntry(name, owner, root, path, format, cols, fp, d, says, declaredBy, declaredAt, refreshed);
    }
}
