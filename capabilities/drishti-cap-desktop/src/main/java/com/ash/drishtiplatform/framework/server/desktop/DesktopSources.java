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

import com.ash.drishtiplatform.api.extension.Extensions;
import com.ash.drishtiplatform.api.kernel.preview.DesktopSource;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.server.data.DataViewController;
import com.ash.drishtiplatform.framework.server.data.DataViewService;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Every desktop source: the built-in {@code kind:<kind>} of each stored kind the Data view serves (internal-only datasets are left out: their
 * sources' terms restrict reuse), then those the loaded modules register ({@link DesktopSource} beans and service entries, collected while
 * the module is loaded). A module's source may not take a {@code kind:} id.
 */
final class DesktopSources {

    private final DataViewService data;
    private final DataViewController dataView;
    private final SourceRouter router;
    private final Entitlements entitlements;
    private final Supplier<List<DesktopSource>> modules;

    DesktopSources(DataViewService data, DataViewController dataView, SourceRouter router, Entitlements entitlements) {
        this(data, dataView, router, entitlements, () -> Extensions.of(DesktopSource.class));
    }

    DesktopSources(DataViewService data, DataViewController dataView, SourceRouter router, Entitlements entitlements,
            Supplier<List<DesktopSource>> modules) {
        this.data = data;
        this.dataView = dataView;
        this.router = router;
        this.entitlements = entitlements;
        this.modules = modules;
    }

    /** Every source, built-in first. */
    List<DesktopSource> all() {
        List<DesktopSource> out = new ArrayList<>();
        for (DataViewService.Dataset d : data.datasets()) {
            if (!d.internalOnly() && (dataView == null || dataView.holds(d.kind()))) {
                out.add(new KindDesktopSource(d, data, router, entitlements));
            }
        }
        for (DesktopSource s : modules.get()) {
            if (s.id() != null && !s.id().startsWith(KindDesktopSource.PREFIX)) {
                out.add(s);
            }
        }
        return out;
    }

    /** The source of this id. */
    Optional<DesktopSource> find(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        if (id.startsWith(KindDesktopSource.PREFIX)) {
            String kind = id.substring(KindDesktopSource.PREFIX.length());
            return data.datasets().stream().filter(d -> d.kind().equals(kind) && !d.internalOnly() && (dataView == null || dataView.holds(kind)))
                    .findFirst().map(d -> (DesktopSource) new KindDesktopSource(data.dataset(kind), data, router, entitlements));
        }
        return modules.get().stream().filter(s -> id.equals(s.id())).findFirst();
    }
}
