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
package com.ash.drishtiplatform.framework.server.switches;

import com.ash.drishtiplatform.framework.identity.SwitchLedger;
import java.util.Optional;

/**
 * The engine and connector switches as the engines and the connectors read them live (i9b lane C, decision S1): entries of the switch
 * ledger, never a file. An engine is switched for this node (the grantee is its node key, {@link com.ash.drishtiplatform.framework.server.net.NodeKey}); a
 * connector for the whole cluster. What the server starts with is read once, before the context, by {@link SwitchLedgerBoot}. Only the
 * Admin controllers write the ledger (guard mk-g10). {@link #of} is the one store; a test of the engines or the connectors passes its own.
 */
public interface Switchboard {

    /** The ledger's word on an engine here: this node's entry, else the entry for every node; null when neither says. */
    Optional<SwitchLedger.Entry> engine(String id);

    /** The ledger's word on a connector (the entry for the whole cluster); empty when it has none. */
    Optional<SwitchLedger.Entry> connector(String name);

    /** This node's key: the grantee of its engine entries. */
    String node();

    /** The switch ledger itself, for the node {@code node}. */
    static Switchboard of(SwitchLedger ledger, String node) {
        return new Switchboard() {
            @Override
            public Optional<SwitchLedger.Entry> engine(String id) {
                Optional<SwitchLedger.Entry> mine = node.isBlank() ? Optional.empty() : ledger.find(SwitchLedger.ENGINE, id, node);
                return mine.isPresent() ? mine : ledger.find(SwitchLedger.ENGINE, id);
            }

            @Override
            public Optional<SwitchLedger.Entry> connector(String name) {
                return ledger.find(SwitchLedger.CONNECTOR, name);
            }

            @Override
            public String node() {
                return node;
            }
        };
    }
}
