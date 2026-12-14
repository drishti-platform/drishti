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
package com.ash.drishtiplatform.framework.compute.functions;

import com.ash.drishtiplatform.api.engine.Columns;
import com.ash.drishtiplatform.api.engine.FunctionResult;
import com.ash.drishtiplatform.api.engine.Lease;
import com.ash.drishtiplatform.api.engine.MappedInput;
import com.ash.drishtiplatform.api.engine.Table;
import com.ash.drishtiplatform.api.engine.host.arrow.MappedColumns;
import com.ash.drishtiplatform.framework.compute.arrow.ArrowIpc;
import com.ash.drishtiplatform.framework.compute.worker.ReadOnly;
import com.ash.drishtiplatform.math.arrow.MappedArrowFile;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A pack function's answer held as the worker wrote it: one Arrow IPC file in a folder of the host's, mapped in place (engine API 0.1.7). The
 * views ({@link #columns}) read the file's pages without a copy and live until {@link #close()}, which ends their lease, unmaps what it can and
 * deletes the folder; {@link #input} hands the file on as the next call's lease. {@link #tables()} is the compatibility form: a copy on the
 * heap, made the first time it is asked for and kept. A folder that cannot be deleted at once (Windows keeps a mapped file) is left for the
 * sweep at the next start and logged once.
 */
final class MappedFunctionResult implements FunctionResult {

    private static final Logger LOG = LoggerFactory.getLogger(MappedFunctionResult.class);
    /** The one table a pack function answers. */
    static final String TABLE = "result";

    private final Path dir;
    private final Path file;
    private final MappedArrowFile map;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final Lease lease = new Lease() {
        @Override
        public String version() {
            return "";
        }

        @Override
        public boolean open() {
            return !closed.get();
        }
    };
    private volatile Map<String, Table> copied;

    /** Maps {@code file}, the result file inside {@code dir}; the folder is deleted by {@link #close()}. */
    MappedFunctionResult(Path dir, Path file, MappedArrowFile map) {
        this.dir = dir;
        this.file = file;
        this.map = map;
    }

    @Override
    public synchronized Map<String, Table> tables() {
        open();
        if (copied == null) {
            try {
                copied = Map.of(TABLE, EngineTables.of(ArrowIpc.readFile(file)));
            } catch (IOException e) {
                throw new UncheckedIOException("the result file cannot be read: " + e.getMessage(), e);
            }
        }
        return copied;
    }

    @Override
    public Object value() {
        return null;
    }

    @Override
    public List<Columns> columns(String table) {
        if (!TABLE.equals(table)) {
            return null;
        }
        open();
        return MappedColumns.of(map, lease);
    }

    @Override
    public MappedInput input(String table) {
        if (!TABLE.equals(table)) {
            return null;
        }
        open();
        return MappedInput.arrowFile(file);
    }

    private void open() {
        if (closed.get()) {
            throw new IllegalStateException("ENG-5024 the result was closed: ask again");
        }
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        map.close();
        try {
            ReadOnly.delete(dir);
        } catch (IOException e) {
            LOG.warn("functions: the result folder {} could not be removed now ({}); the next start removes it", dir, e.getMessage());
        }
    }
}
