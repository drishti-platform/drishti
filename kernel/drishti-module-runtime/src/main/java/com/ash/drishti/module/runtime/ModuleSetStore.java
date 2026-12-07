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

    /**
     * The hash of the module rows held (i9f MM07): each row's name, stamp, node and whether it is withdrawn, in name order. Two nodes hold the
     * same rows exactly when their hashes are equal; a follower's digest says which rows it last built from ({@code applied}) beside it.
     * No row has a hash too (never empty: empty is a follower that has built from nothing yet).
     */
    public String rowsHash() {
        java.util.TreeSet<String> lines = new java.util.TreeSet<>();
        for (StampedDocument d : rows()) {
            lines.add(d.name() + " " + d.stamp() + " " + d.node() + " " + (d.removed() ? 1 : 0));
        }
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest(String.join("\n", lines).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(h, 0, 8);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is part of every JVM", e);
        }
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

    /**
     * The text of a withdrawn row that withdraws the module's document itself rather than the module (i9f MM06 fix R3): the set reads such a
     * row as no row at all, so the base decides again. The ledger never deletes a row; this is how a change is taken back to "no document".
     */
    public static final String UNSET = "unset";

    /** True for a row that says "no document" ({@link #UNSET}). */
    public static boolean unset(StampedDocument row) {
        return row != null && row.removed() && UNSET.equals(row.document());
    }

    /** The newest row of a module now held (withdrawn and unset rows included), or empty when it has none. */
    public java.util.Optional<StampedDocument> row(String id) {
        StampedDocument best = null;
        for (StampedDocument d : rows()) {
            if (id.equals(d.name()) && (best == null || d.newerThan(best))) {
                best = d;
            }
        }
        return java.util.Optional.ofNullable(best);
    }

    /**
     * Writes back the row a module had before a change (a take-back, fix R3): its document, its withdrawn row, or, when it had none, an
     * {@link #UNSET unset} row, never a withdrawn one that would keep the id out for ever.
     */
    public StampedDocument restore(String id, StampedDocument before, String reason, String actor) {
        if (!ModuleIds.isValid(id)) {
            throw new IllegalArgumentException("the module id `" + id + "` is not valid: " + ModuleIds.MESSAGE);
        }
        if (before == null) {
            return store.set(StampedDocument.MODULE_SCOPE, id, UNSET, true, reason, actor);
        }
        return store.set(StampedDocument.MODULE_SCOPE, id, before.document(), before.removed(), reason, actor);
    }

    /** The set of the rows now held, over a distribution (null: none named). */
    public ModuleSet set(java.util.Collection<String> distributionModules, java.util.Collection<String> requiredIds,
            java.util.Collection<ModuleSet.Offered> packagesOffered) {
        return ModuleSet.of(distributionModules, requiredIds, rows(), packagesOffered);
    }
}
