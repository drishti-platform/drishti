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
package com.ash.drishti.kernel.api.ledger;

/**
 * The shape of one replicated ledger document that the kernel needs to merge: its scope and name, the text, whether it is withdrawn, and
 * the hybrid-logical-clock stamp and node that order two copies. The identity module's override store implements it with its own record;
 * the module runtime reads module set rows through it, so the framework never depends upward on the store.
 */
public interface StampedDocument {

    /** The scope of the module set documents (the name is the module id). */
    String MODULE_SCOPE = "module";

    String scope();

    String name();

    String document();

    boolean removed();

    long stamp();

    String node();

    /** The merge rule, the ledger's own: the higher stamp wins; at the same stamp the greater node id. A null other is always older. */
    default boolean newerThan(StampedDocument o) {
        return o == null || stamp() > o.stamp() || stamp() == o.stamp() && node().compareTo(o.node()) > 0;
    }
}
