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
package com.ash.drishti.module.runtime;

import com.ash.drishti.identity.OverrideStore;
import java.util.List;

/**
 * The adapter between the module set and the override store: reads the rows of scope {@link OverrideStore#MODULE} and writes a document
 * as one row (name = the module id). The row's merge, log and gossip are the store's own; this class adds no rule.
 */
public final class ModuleSetStore {

    private final OverrideStore store;

    public ModuleSetStore(OverrideStore store) {
        this.store = store;
    }

    /** Every row of the scope, withdrawn ones included (the set needs them to take a base module out). */
    public List<OverrideStore.Doc> rows() {
        return store.entries().stream().filter(d -> OverrideStore.MODULE.equals(d.scope())).toList();
    }

    /** Writes or replaces a module's document; the row written. Refused (IllegalArgumentException) when the document is not valid. */
    public OverrideStore.Doc put(ModuleSetDocument doc, String reason, String actor) {
        List<String> p = doc.problems();
        if (!p.isEmpty()) {
            throw new IllegalArgumentException("a module set document is not valid: " + String.join("; ", p));
        }
        return store.set(OverrideStore.MODULE, doc.id(), doc.toJson(), false, reason, actor);
    }

    /** Takes a module out of the set (a withdrawn row); the row written. */
    public OverrideStore.Doc remove(String id, String reason, String actor) {
        if (!ModuleIds.isValid(id)) {
            throw new IllegalArgumentException("the module id `" + id + "` is not valid: " + ModuleIds.MESSAGE);
        }
        return store.set(OverrideStore.MODULE, id, "", true, reason, actor);
    }

    /** The set of the rows now held, over a distribution (null: none named). */
    public ModuleSet set(java.util.Collection<String> distributionModules, java.util.Collection<String> requiredIds,
            java.util.Collection<ModuleSet.Offered> packagesOffered) {
        return ModuleSet.of(distributionModules, requiredIds, rows(), packagesOffered);
    }
}
