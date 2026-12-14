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
package com.ash.drishtiplatform.framework.server.model.mq;

import com.ash.drishtiplatform.api.kernel.data.TableScope;
import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;

/**
 * The owner scope ({@link TableScope}) of a model or dataset's answers: personal when anything it reads is a personal table ({@code personal:<name>}:
 * its name, a table's kind or source, a composed or derived dataset's inputs), else shared. A personal answer is its reader's alone, so the result
 * cache and the security signature key it with the reader's scope. Pure.
 */
public final class DatasetScope {

    private DatasetScope() {}

    /** True when {@code d} reads a personal table anywhere. */
    public static boolean readsPersonal(Dataset d) {
        if (d == null) {
            return false;
        }
        if (TableScope.isPersonal(d.name())) {
            return true;
        }
        for (Dataset.Table t : d.tables().values()) {
            if (TableScope.isPersonal(t.name()) || TableScope.isPersonal(t.kind()) || TableScope.isPersonal(t.of()) || TableScope.isPersonal(t.connector())) {
                return true;
            }
        }
        // a composed or derived dataset names its sources in its own records: any personal id among them makes the answer personal
        return d.compose() != null && String.valueOf(d.compose()).contains(TableScope.PERSONAL_PREFIX)
                || d.derived() != null && String.valueOf(d.derived()).contains(TableScope.PERSONAL_PREFIX);
    }

    /**
     * The scope of {@code reader}'s answers from {@code d}: their personal scope when it reads a personal table, else shared.
     *
     * @throws IllegalArgumentException when it reads a personal table and there is no signed-in reader
     */
    public static TableScope of(Dataset d, String reader) {
        return readsPersonal(d) ? TableScope.personal(reader) : TableScope.SHARED;
    }
}
