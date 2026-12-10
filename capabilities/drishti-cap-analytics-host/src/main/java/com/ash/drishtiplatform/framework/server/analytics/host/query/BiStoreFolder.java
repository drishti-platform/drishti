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
package com.ash.drishtiplatform.framework.server.analytics.host.query;

import com.ash.drishtiplatform.framework.server.disk.DiskBudget;
import java.nio.file.Path;
import org.springframework.beans.factory.ObjectProvider;

/** The BI store (its layers) in the disk budget: capped by {@code drishti.bi.query.store-max-gb}, freed by its retention. */
public final class BiStoreFolder implements DiskBudget.Folder {
    private final ObjectProvider<QueryService> bi;

    public BiStoreFolder(ObjectProvider<QueryService> bi) {
        this.bi = bi;
    }

    @Override
    public String name() {
        return "bi-store";
    }

    @Override
    public Path path() {
        QueryService q = bi.getIfAvailable();
        return q == null ? Path.of(com.ash.drishtiplatform.framework.common.support.DataDir.under("bi-store")) : q.layers().root();
    }

    @Override
    public long limitBytes() {
        QueryService q = bi.getIfAvailable();
        return q == null ? 0 : (long) (q.props().storeMaxGb() * (1L << 30));
    }

    @Override
    public long usedBytes() {
        return DiskBudget.bytes(path());
    }

    @Override
    public long free(long target) {
        QueryService q = bi.getIfAvailable();
        return q == null ? 0 : q.layers().trim(target, q.props().storeMaxDates()).freedBytes();
    }
}
