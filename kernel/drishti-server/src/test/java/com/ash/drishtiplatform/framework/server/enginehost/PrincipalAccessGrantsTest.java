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
package com.ash.drishtiplatform.framework.server.enginehost;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.ash.drishtiplatform.api.engine.Visibility;
import com.ash.drishtiplatform.api.engine.host.EngineFile;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.enginehost.ViewerAccess;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/**
 * A caller's node grants (engine specification 8.6 rule 8) as the host builds them: the entries {@code drishti.var.access.<role>[<node>]} bound by
 * name as a module binds them, the union over the roles (positions beats aggregate), a role without an entry by {@code unlisted}, every node with
 * security off and for the server itself.
 */
@Tag("kernel")
class PrincipalAccessGrantsTest {

    private static final EngineFile.GrantsFrom NONE = new EngineFile.GrantsFrom("drishti.var.access", "none", null);
    private static final EngineFile.GrantsFrom ALL = new EngineFile.GrantsFrom("drishti.var.access", "all", null);

    private static GrantEntries entries(boolean security) {
        MockEnvironment env = new MockEnvironment().withProperty("drishti.security.enabled", String.valueOf(security))
                .withProperty("drishti.var.access.desk-y[MGMT~DESK-Y]", "positions")
                .withProperty("drishti.var.access.desk-y-sum[MGMT~DESK-Y]", "aggregate")
                .withProperty("drishti.var.access.desk-y-sum[LEGAL~LE-B]", "Aggregate")
                .withProperty("drishti.var.access.both[MGMT~DESK-X]", "anything");
        return new GrantEntries(env);
    }

    private static Visibility.Grants of(GrantEntries g, EngineFile.GrantsFrom from, String... roles) {
        return new PrincipalAccess(new Principal("u", List.of(roles)), mock(Entitlements.class), null, Map.of(), g).grants(from);
    }

    @Test
    void theEntriesAreBoundByNameWithTheNodeIdWhole() {
        assertThat(entries(true).entries("drishti.var.access")).containsEntry("desk-y", Map.of("MGMT~DESK-Y", "positions"))
                .containsEntry("desk-y-sum", Map.of("MGMT~DESK-Y", "aggregate", "LEGAL~LE-B", "Aggregate"));
    }

    @Test
    void theUnionOverTheRolesTheWiderLevelWins() {
        GrantEntries g = entries(true);
        assertThat(of(g, NONE, "desk-y").levels()).isEqualTo(Map.of("MGMT~DESK-Y", "positions"));
        assertThat(of(g, NONE, "desk-y-sum", "desk-y").levels()).isEqualTo(Map.of("MGMT~DESK-Y", "positions", "LEGAL~LE-B", "aggregate"));
        assertThat(of(g, NONE, "desk-y", "desk-y-sum").levels()).isEqualTo(Map.of("MGMT~DESK-Y", "positions", "LEGAL~LE-B", "aggregate"));
        assertThat(of(g, NONE, "both").levels()).as("a word that is not the widest reads as the narrowest").isEqualTo(Map.of("MGMT~DESK-X", "aggregate"));
        assertThat(of(g, ALL, "desk-y").all()).as("a role with an entry is limited also when unlisted roles see all").isFalse();
    }

    @Test
    void aCallerWithoutAnEntryGetsUnlisted() {
        GrantEntries g = entries(true);
        assertThat(of(g, NONE, "risk")).isEqualTo(Visibility.Grants.NONE);
        assertThat(of(g, ALL, "risk")).isEqualTo(Visibility.Grants.ALL);
        assertThat(of(g, NONE)).isEqualTo(Visibility.Grants.NONE);
    }

    @Test
    void securityOffAndTheServerItselfSeeEveryNode() {
        assertThat(of(entries(false), NONE, "desk-y")).isEqualTo(Visibility.Grants.ALL);
        assertThat(ViewerAccess.system("system:test").grants(NONE)).isEqualTo(Visibility.Grants.ALL);
        assertThat(new PrincipalAccess(new Principal("u", List.of("desk-y")), mock(Entitlements.class), null, Map.of()).grants(NONE))
                .as("no settings to read: no node").isEqualTo(Visibility.Grants.NONE);
    }

    @Test
    void theGrantsSignatureTellsTwoGrantSetsApart() {
        GrantEntries g = entries(true);
        assertThat(of(g, NONE, "desk-y").signature()).isNotEqualTo(of(g, NONE, "desk-y-sum").signature()).isNotEqualTo(Visibility.Grants.ALL.signature());
        assertThat(of(g, NONE, "desk-y", "desk-y").signature()).isEqualTo(of(g, NONE, "desk-y").signature());
    }

    /** Security off: the entries limit nobody, exactly as without them (the module warns at start and on Admin → Health); on, the same entries limit. */
    @Test
    void securityOffWithEntriesIsEveryNodeAsWithoutThem() {
        GrantEntries none = new GrantEntries(new MockEnvironment().withProperty("drishti.security.enabled", "false"));
        assertThat(of(entries(false), NONE, "desk-y")).isEqualTo(of(none, NONE, "desk-y")).isEqualTo(Visibility.Grants.ALL);
        assertThat(of(entries(true), NONE, "desk-y").all()).isFalse();
    }

    /** What Engines.grants answers and what the engine is given are one computation: NodeGrants over the engine file and the same caller. */
    @Test
    void theEnginesGrantsAreTheGrantsTheEngineReceives() {
        EngineFile file = org.mockito.Mockito.mock(EngineFile.class);
        EngineFile.Access access = org.mockito.Mockito.mock(EngineFile.Access.class);
        org.mockito.Mockito.when(file.access()).thenReturn(access);
        org.mockito.Mockito.when(access.grants()).thenReturn(NONE);
        PrincipalAccess caller = new PrincipalAccess(new Principal("u", List.of("desk-y-sum")), mock(Entitlements.class), null, Map.of(), entries(true));
        assertThat(com.ash.drishtiplatform.framework.enginehost.NodeGrants.of(file, caller)).isEqualTo(caller.grants(NONE))
                .isEqualTo(of(entries(true), NONE, "desk-y-sum"));
        org.mockito.Mockito.when(access.grants()).thenReturn(null);
        assertThat(com.ash.drishtiplatform.framework.enginehost.NodeGrants.of(file, caller)).as("a file without grants gives none").isNull();
    }

    /**
     * KernelEngines.nodeLimited, the node-grant part of Entitlements.limitedReader (data quality, issues): limited where an engine binding the kind
     * gives the caller grants short of every node; not where its grants are every node, nor on a kind no engine binds.
     */
    @Test
    void aCallerIsNodeLimitedOnlyWhereAnEngineBindingTheKindLimitsThem() {
        EngineFile file = org.mockito.Mockito.mock(EngineFile.class);
        EngineFile.Access access = org.mockito.Mockito.mock(EngineFile.Access.class);
        org.mockito.Mockito.when(file.access()).thenReturn(access);
        org.mockito.Mockito.when(access.grants()).thenReturn(NONE);
        com.ash.drishtiplatform.framework.enginehost.InputBinder.Bound vectors = org.mockito.Mockito.mock(com.ash.drishtiplatform.framework.enginehost.InputBinder.Bound.class);
        org.mockito.Mockito.when(vectors.kinds()).thenReturn(List.of("value-vector"));
        com.ash.drishtiplatform.framework.enginehost.HostedEngine engine = org.mockito.Mockito.mock(com.ash.drishtiplatform.framework.enginehost.HostedEngine.class);
        org.mockito.Mockito.when(engine.file()).thenReturn(file);
        org.mockito.Mockito.when(engine.binding()).thenReturn(new com.ash.drishtiplatform.framework.enginehost.InputBinder.Binding(Map.of("value-vector", vectors), List.of()));
        com.ash.drishtiplatform.framework.enginehost.EngineHost host = org.mockito.Mockito.mock(com.ash.drishtiplatform.framework.enginehost.EngineHost.class);
        org.mockito.Mockito.when(host.engines()).thenReturn(List.of(engine));
        KernelEngines engines = new KernelEngines(host, mock(Entitlements.class), null, null, entries(true));
        assertThat(engines.nodeLimited(new Principal("u", List.of("desk-y")), "value-vector")).as("grants short of every node").isTrue();
        assertThat(engines.nodeLimited(new Principal("u", List.of("desk-y")), "trade")).as("a kind no engine binds").isFalse();
        org.mockito.Mockito.when(access.grants()).thenReturn(ALL);
        assertThat(engines.nodeLimited(new Principal("u", List.of("risk")), "value-vector")).as("an unlisted role where unlisted roles see all").isFalse();
        assertThat(engines.nodeLimited(new Principal("u", List.of("desk-y")), "value-vector")).as("a listed role stays limited").isTrue();
        org.mockito.Mockito.when(access.grants()).thenReturn(null);
        assertThat(engines.nodeLimited(new Principal("u", List.of("desk-y")), "value-vector")).as("a file without grants limits nobody").isFalse();
    }
}
