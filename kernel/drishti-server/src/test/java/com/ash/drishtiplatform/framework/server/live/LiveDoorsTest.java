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
package com.ash.drishtiplatform.framework.server.live;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.DoorGate;
import com.ash.drishtiplatform.rachana.live.LiveTables;
import com.ash.drishtiplatform.rachana.table.LiveTableSpec;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The live tables' door gate (S15 module doors): a table the authoriser refuses the person is a closed address, with its words. */
@Tag("kernel")
class LiveDoorsTest {

    /** Bob may not open trade records; Ann may. */
    static DrishtiAuthoriser.Rights refusing() {
        return new DrishtiAuthoriser.Rights() {
            public boolean mayOpen(Principal p, String kind) { return !"bob".equals(p.user()); }
            public String signature(Principal p) { return p.securitySignature(); }
            public DrishtiAuthoriser.RowRule rows(Principal p, String kind) { return null; }
            public UnaryOperator<Map<String, Object>> redact(Principal p) { return null; }
            public boolean masked(Principal p, String field) { return false; }
            public String readOnly(Principal p, LiveTableSpec spec) { return "read only"; }
            public List<String> formRoles(Principal p) { return p.roles(); }
        };
    }

    @Test
    void aTableTheAuthoriserRefusesIsClosedWithItsWordsAndNoOtherIs() throws Exception {
        try (LiveTables lt = LiveIsolationTest.engine(LiveIsolationTest.trades(false))) {
            Map<String, LiveTableSpec> specs = new LinkedHashMap<>();
            lt.specs().forEach(s -> specs.put(s.name(), s));
            DrishtiLiveTables.AUTHORISERS.put(lt, new DrishtiAuthoriser(specs::get, refusing()));
            try {
                DoorGate gate = new DrishtiLiveTables().liveDoors(lt);
                List<DoorGate.Closed> bob = gate.closed(new Principal("bob", List.of("analyst")));
                assertThat(bob).hasSize(1);
                assertThat(bob.get(0).address()).isEqualTo("/live/trade");
                assertThat(bob.get(0).prefix()).isFalse();
                assertThat(bob.get(0).reason()).contains("may not open trade records");
                assertThat(bob.get(0).covers("/live/trade")).isTrue();
                assertThat(bob.get(0).covers("/live/trades")).isFalse();
                assertThat(gate.closed(new Principal("ann", List.of("analyst")))).isEmpty();
                assertThat(gate.closed(null)).isEmpty();
            } finally {
                DrishtiLiveTables.AUTHORISERS.remove(lt);
            }
            assertThat(DrishtiLiveTables.closed(lt, new Principal("bob", List.of()))).isEmpty();   // no authoriser: nothing closed here
        }
    }
}
