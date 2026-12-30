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
package com.ash.drishtiplatform.framework.enginehost;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.engine.Visibility;
import com.ash.drishtiplatform.api.engine.host.EngineFile;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The union of a caller's roles' node grants fails closed: {@code unlisted} is for a caller none of whose roles has an entry, and a role that
 * has one is never widened by it, also when its entry names no usable node.
 */
@Tag("kernel")
class NodeGrantsTest {

    private static final EngineFile.GrantsFrom UNLISTED_ALL = new EngineFile.GrantsFrom("drishti.var.access", "all", null);
    private static final EngineFile.GrantsFrom UNLISTED_NONE = new EngineFile.GrantsFrom("drishti.var.access", "none", null);

    private static Map<String, Map<String, String>> entries() {
        Map<String, String> blank = new HashMap<>();
        blank.put(" ", "positions");
        blank.put("", "aggregate");
        return Map.of("desk-y", Map.of("MGMT~DESK-Y", "positions"), "empty", Map.of(), "blank", blank);
    }

    @Test
    void aListedRoleWithNoUsableNodeSeesNoNodeEvenWhenUnlistedIsAll() {
        Map<String, Map<String, String>> e = entries();
        for (String role : List.of("empty", "blank")) {
            assertThat(NodeGrants.union(UNLISTED_ALL, List.of(role), e::get)).as("%s, unlisted all", role).isEqualTo(Visibility.Grants.NONE);
            assertThat(NodeGrants.union(UNLISTED_NONE, List.of(role), e::get)).as("%s, unlisted none", role).isEqualTo(Visibility.Grants.NONE);
            assertThat(NodeGrants.union(UNLISTED_ALL, List.of(role, "risk"), e::get)).as("%s with an unlisted role", role)
                    .isEqualTo(Visibility.Grants.NONE);
        }
    }

    @Test
    void aRoleWithoutUsableNodesAddsNothingToAnotherRolesNodes() {
        Map<String, Map<String, String>> e = entries();
        Visibility.Grants g = NodeGrants.union(UNLISTED_ALL, List.of("blank", "desk-y"), e::get);
        assertThat(g.all()).isFalse();
        assertThat(g.levels()).isEqualTo(Map.of("MGMT~DESK-Y", "positions"));
    }

    @Test
    void onlyACallerWithNoEntryAtAllGetsUnlisted() {
        Map<String, Map<String, String>> e = entries();
        assertThat(NodeGrants.union(UNLISTED_ALL, List.of("risk"), e::get)).isEqualTo(Visibility.Grants.ALL);
        assertThat(NodeGrants.union(UNLISTED_NONE, List.of("risk"), e::get)).isEqualTo(Visibility.Grants.NONE);
        assertThat(NodeGrants.union(UNLISTED_ALL, List.of(), e::get)).isEqualTo(Visibility.Grants.ALL);
    }

    @Test
    void grantsLimitUnlessAbsentOrEveryNode() {
        assertThat(NodeGrants.limits(null)).as("the engine's file names no grants").isFalse();
        assertThat(NodeGrants.limits(Visibility.Grants.ALL)).isFalse();
        assertThat(NodeGrants.limits(Visibility.Grants.NONE)).isTrue();
        assertThat(NodeGrants.limits(NodeGrants.union(UNLISTED_ALL, List.of("desk-y"), entries()::get))).isTrue();
    }
}
