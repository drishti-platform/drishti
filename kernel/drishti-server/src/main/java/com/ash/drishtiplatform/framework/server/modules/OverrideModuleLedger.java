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
package com.ash.drishtiplatform.framework.server.modules;

import com.ash.drishtiplatform.framework.identity.OverrideStore;
import com.ash.drishtiplatform.api.kernel.api.ledger.StampedDocument;
import com.ash.drishtiplatform.framework.module.runtime.ModuleSetStore;
import java.util.List;

/**
 * The module set's ledger port ({@link ModuleSetStore.Ledger}) over the cluster's override store: the module runtime reads and writes the
 * rows of scope {@code module} through it, so the store's merge, log and gossip are the only ones, and the runtime never depends on identity.
 */
public final class OverrideModuleLedger implements ModuleSetStore.Ledger {

    private final OverrideStore store;

    public OverrideModuleLedger(OverrideStore store) {
        this.store = store;
    }

    @Override
    public List<? extends StampedDocument> entries() {
        return store.entries();
    }

    @Override
    public StampedDocument set(String scope, String name, String document, boolean removed, String reason, String actor) {
        return store.set(scope, name, document, removed, reason, actor);
    }
}
