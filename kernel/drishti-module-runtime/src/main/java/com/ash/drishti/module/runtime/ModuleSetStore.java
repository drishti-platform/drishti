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

import com.ash.drishti.kernel.api.ledger.StampedDocument;
import java.util.List;

/**
 * The adapter between the module set and a replicated ledger: reads the rows of scope {@link StampedDocument#MODULE_SCOPE} and writes a document
 * as one row (name = the module id). The row's merge, log and gossip are the ledger's own (the server wires the identity module's override
 * store as the {@link Ledger}); this class adds no rule.
 */
public final class ModuleSetStore {

    /** The port to the ledger that holds the rows; implemented by the server over the override store. */
    public interface Ledger {
        /** Every row of every scope, withdrawn ones included. */
        List<? extends StampedDocument> entries();

        /** Writes a row (a withdrawn one when {@code removed}); the row written. */
        StampedDocument set(String scope, String name, String document, boolean removed, String reason, String actor);
    }

    private final Ledger store;

    public ModuleSetStore(Ledger store) {
        this.store = store;
    }

    /** Every row of the scope, withdrawn ones included (the set needs them to take a base module out). */
    public List<StampedDocument> rows() {
        return store.entries().stream().filter(d -> StampedDocument.MODULE_SCOPE.equals(d.scope())).map(d -> (StampedDocument) d).toList();
    }

    /** Writes or replaces a module's document; the row written. Refused (IllegalArgumentException) when the document is not valid. */
    public StampedDocument put(ModuleSetDocument doc, String reason, String actor) {
        List<String> p = doc.problems();
        if (!p.isEmpty()) {
            throw new IllegalArgumentException("a module set document is not valid: " + String.join("; ", p));
        }
        return store.set(StampedDocument.MODULE_SCOPE, doc.id(), doc.toJson(), false, reason, actor);
    }

    /** Takes a module out of the set (a withdrawn row); the row written. */
    public StampedDocument remove(String id, String reason, String actor) {
        if (!ModuleIds.isValid(id)) {
            throw new IllegalArgumentException("the module id `" + id + "` is not valid: " + ModuleIds.MESSAGE);
        }
        return store.set(StampedDocument.MODULE_SCOPE, id, "", true, reason, actor);
    }

    /** The set of the rows now held, over a distribution (null: none named). */
    public ModuleSet set(java.util.Collection<String> distributionModules, java.util.Collection<String> requiredIds,
            java.util.Collection<ModuleSet.Offered> packagesOffered) {
        return ModuleSet.of(distributionModules, requiredIds, rows(), packagesOffered);
    }
}
