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
package com.ash.drishtiplatform.framework.server.loads;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.engine.source.RowPredicate;
import com.ash.drishtiplatform.framework.identity.User;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.server.collab.Principals;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.ObjectProvider;

/**
 * A load's row count is a count of every row of the kind and date: the loads list and one load show it to a reader no row rule or limit
 * touches on the kind, never to a row-ruled one; load notices go only to people who may open the kind whole.
 */
@Tag("kernel")
class LoadCountsAccessTest {

    private static final LocalDate D = LocalDate.of(2026, 12, 24);
    private static final Principal OPS = new Principal("ops", List.of("ops"));
    private static final Principal DESK = new Principal("desk", List.of("desk"));

    @TempDir
    Path dir;
    Entitlements ent;
    LoadController api;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ent = mock(Entitlements.class);
        when(ent.mayOpen(any(), eq("trade"))).thenReturn(true);            // a site whose gate lets the row-ruled reader reach the list
        when(ent.rowRule(eq(DESK), eq("trade"))).thenReturn(Optional.of(mock(RowPredicate.class)));
        when(ent.limited(eq(DESK), eq("trade"))).thenReturn(true);
        LoadRecord r = new LoadRecord("L-1", "sample", "trade", D, LoadRecord.READY, 48_213L, 17L, "feed", "b1", null, Instant.parse("2026-12-24T06:00:00Z"),
                "loader", 1, false, "verified", 48_196L, 0, 1, List.of(new LoadRecord.Step("verify", "ok", "48,196 entities of trade found on " + D, 3)), 40, true);
        LoadStore store = mock(LoadStore.class);
        when(store.list(eq("sample"), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(List.of(r));
        when(store.find("sample", "L-1")).thenReturn(Optional.of(r));
        LoadService loads = mock(LoadService.class);
        when(loads.store()).thenReturn(store);
        when(loads.pack("sample")).thenReturn(new Pack("sample", "1", "Sample", "", dir, Map.of("kinds", List.of("trade"))));
        api = new LoadController(loads, mock(ExpectationService.class), ent, null, mock(ObjectProvider.class));
    }

    @Test
    void aRowRuledReaderSeesNoRowCountInTheLoadsListOrALoad() {
        String asDesk = String.valueOf(api.history("sample", null, null, null, 100, DESK)) + api.one("sample", "L-1", DESK);
        assertThat(asDesk).doesNotContain("48").doesNotContain("rows=").doesNotContain("rejected=").doesNotContain("entities=")
                .contains("trade for 2026-12-24 loaded").contains("not shown: your access covers part of the rows");
        String asOps = String.valueOf(api.history("sample", null, null, null, 100, OPS)) + api.one("sample", "L-1", OPS);
        assertThat(asOps).contains("rows=48213").contains("48,213 rows").contains("48,196 entities");
    }

    @Test
    void loadNoticesGoOnlyToPeopleWhoMayOpenTheKindWhole() {
        Entitlements gate = mock(Entitlements.class);                        // mayOpen refuses a row-ruled reader (Entitlements.mayOpen)
        when(gate.mayOpen(any(), anyString())).thenAnswer(a -> !"desk".equals(((Principal) a.getArgument(0)).user()));
        UserService users = mock(UserService.class);
        User ops = mock(User.class);
        when(ops.username()).thenReturn("ops");
        when(ops.roles()).thenReturn(java.util.Set.of("ops"));
        when(ops.enabled()).thenReturn(true);
        User desk = mock(User.class);
        when(desk.username()).thenReturn("desk");
        when(desk.roles()).thenReturn(java.util.Set.of("ops"));
        when(desk.enabled()).thenReturn(true);
        when(users.list("")).thenReturn(List.of(ops, desk));
        Principals principals = mock(Principals.class);
        when(principals.of("ops")).thenReturn(OPS);
        when(principals.of("desk")).thenReturn(DESK);
        LoadsConfig cfg = new LoadsConfig(List.of("ops"), List.of(), false, 0, Map.of(), "test");
        LoadNotifier n = new LoadNotifier(users, principals, gate, null, null, null, java.time.Clock.systemUTC());
        assertThat(n.recipients(cfg, "trade")).containsExactly("ops");
    }
}
