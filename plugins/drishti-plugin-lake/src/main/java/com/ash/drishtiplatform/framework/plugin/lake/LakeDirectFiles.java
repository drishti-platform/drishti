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
package com.ash.drishtiplatform.framework.plugin.lake;

import com.ash.drishtiplatform.lake.read.DataFile;
import com.ash.drishtiplatform.lake.read.DayFiles;
import com.ash.drishtiplatform.lake.read.TableSnapshot;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.LakeFiles;
import com.ash.drishtiplatform.api.RowEstimate;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A Delta table's files for the pivot engine's direct lake route (docs/architecture/ARCHITECTURE.md section 26.4): the Parquet files of the
 * date's snapshot and the promoted columns, only for a snapshot table (one partition holds the date) on a local disk, without deletion
 * vectors (a reader of the bare files would see deleted rows). No data file is read: the layout is the cached one.
 */
final class LakeDirectFiles {

    private LakeDirectFiles() {}

    static Optional<LakeFiles> of(LakeSourcePlugin plugin, String kind, AsOf asOf) {
        if ("effective".equals(plugin.modes.get(kind)) || !plugin.tables.containsKey(kind)) {
            return Optional.empty();
        }
        Optional<TableSnapshot> l = plugin.lakeTables.readableLayout(kind, asOf.knownAt());
        if (l.isEmpty() || l.get().deletes()) {
            return Optional.empty();
        }
        List<LocalDate> dates = plugin.lakeTables.candidates(kind, l.get(), asOf.businessDate());
        if (dates.isEmpty()) {
            return Optional.empty();
        }
        LocalDate d = dates.get(0);
        Optional<DayFiles> day = l.get().day(d);
        if (day.isEmpty() || day.get().deletes()) {
            return Optional.empty();
        }
        List<String> files = new ArrayList<>();
        long bytes = 0;
        for (DataFile f : day.get().files()) {
            if (f.format() != com.ash.drishtiplatform.lake.read.FileFormat.PARQUET) {
                return Optional.empty();                       // a reader of the bare files reads Parquet only
            }
            Optional<java.nio.file.Path> local = f.local();
            if (local.isEmpty()) {
                return Optional.empty();                       // an object store: the connector reads it
            }
            files.add(local.get().toString());
            bytes += f.size();
        }
        if (files.isEmpty()) {
            return Optional.empty();
        }
        long rows;
        try {
            rows = plugin.rowEstimate(kind, d).map(RowEstimate::rows).orElse(-1L);
        } catch (RuntimeException e) {
            rows = -1;
        }
        return Optional.of(new LakeFiles(plugin.lakeFilesFormat(), files, plugin.lakeTables.promotedColumns(kind, l.get()), l.get().idColumn(), d, bytes, rows));
    }
}
