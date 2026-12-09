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
package com.ash.drishtiplatform.framework.enginehost;

import com.ash.drishtiplatform.api.engine.TableFiles;
import com.ash.drishtiplatform.api.engine.host.Budget;
import com.ash.drishtiplatform.api.engine.host.BudgetPool;
import com.ash.drishtiplatform.api.engine.host.arrow.ArrowTableFiles;
import java.nio.file.Path;

/**
 * The host's table files for its engines (engine API 0.1.3, {@code EngineContext.tableFiles()}): one {@link ArrowTableFiles} an instance,
 * every call's reservation held on ONE direct-memory budget the host names ({@code drishti.engine-lib.table-files-mb}), never on an
 * instance's heap slice: the bytes are Arrow buffers, children of the allocators the host passes (the server passes children of its one
 * root, so busy protection sees them), outside the heap. The budget is a pool every instance joins with a floor of nothing and the whole
 * pool as its ceiling, so engines share it first come first served and a call the pool cannot hold is {@code ENG-5002} in words.
 *
 * <p>Arrow's version is a host fact: the library this host runs must be the one the pinned engine API was built with
 * ({@code arrow} in drishti-engine-host.properties, from the root pom); a different one fails the host's wiring in words.
 */
public final class TableFileWiring {

    private final ArrowTableFiles.Allocators allocators;
    private final BudgetPool pool;

    /**
     * @param allocators the host's allocators (children of its one Arrow root)
     * @param totalBytes the direct-memory budget of every engine's table files together; at least 1
     */
    public TableFileWiring(ArrowTableFiles.Allocators allocators, long totalBytes) {
        guardArrowVersion(org.apache.arrow.vector.VectorSchemaRoot.class.getPackage().getImplementationVersion(), EngineHostSettings.arrowPinned());
        if (allocators == null || totalBytes < 1) {
            throw new IllegalArgumentException("table files need allocators and a budget of at least one byte");
        }
        this.allocators = allocators;
        this.pool = new BudgetPool(totalBytes);
    }

    /** Refuses in words when the Arrow on the class path is not the pinned one (a null loaded version, a shaded copy, is not judged). */
    static void guardArrowVersion(String loaded, String pinned) {
        if (loaded != null && pinned != null && !loaded.equals(pinned)) {
            throw new IllegalStateException("Arrow " + loaded + " is on this host's class path but the engine API this build pins was made with Arrow " + pinned
                    + ": table files are off until arrow.version in the root pom names " + pinned + " again");
        }
    }

    /** One instance's table files and the budget they reserve on; {@link #leave} when its generation ends. */
    public record Wired(Budget budget, TableFiles files) {
        /** The instance's generation ended: its budget leaves the pool (what a call still holds stays counted until it ends). */
        public void leave() {
            budget.leave();
        }
    }

    /** The table files of instance {@code id}, writing and reading only under {@code work}. */
    public Wired open(String id, Path work) {
        Budget b = new Budget(0, pool.total(), pool);
        return new Wired(b, new ArrowTableFiles(b, work, id, allocators));
    }

    /** Bytes held by table-file calls now. */
    public long usedBytes() {
        return pool.used();
    }

    /** The budget's size. */
    public long maximumBytes() {
        return pool.total();
    }
}
