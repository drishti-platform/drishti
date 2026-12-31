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
package com.ash.drishtiplatform.framework.server.doors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.DoorGate;
import com.ash.drishtiplatform.framework.identity.RoleDefinition;
import com.ash.drishtiplatform.framework.server.analytics.items.BiConfiguration;
import com.ash.drishtiplatform.framework.server.items.ItemAccess;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.RoleCatalog;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The BI door gate and the doors endpoints (S15 module doors): who is answered what, and when a door says no. */
@Tag("kernel")
class ModuleDoorsEndpointsTest {

    private static final Principal ANA = new Principal("ana", List.of("analyst"));

    @Test
    void theBiPagesAreClosedToAPersonWithoutTheBiPowerAsAPrefix() {
        RoleCatalog roles = mock(RoleCatalog.class);
        RoleDefinition author = mock(RoleDefinition.class);
        when(author.bi()).thenReturn(Set.of(ItemAccess.AUTHOR));
        RoleDefinition plain = mock(RoleDefinition.class);
        when(plain.bi()).thenReturn(Set.of());
        when(roles.find("author")).thenReturn(Optional.of(author));
        when(roles.find("analyst")).thenReturn(Optional.of(plain));
        ItemAccess access = new ItemAccess(new SecurityProperties(true, null, null, null, null, null, null, null, null, null, null, null, null), roles);
        DoorGate gate = new BiConfiguration().biDoors(access);
        List<DoorGate.Closed> closed = gate.closed(ANA);
        assertThat(closed).containsExactly(new DoorGate.Closed("/bi/", true, "needs the bi power: an administrator grants it on a role"));   // the pinned set (F3)
        assertThat(closed.get(0).prefix()).isTrue();
        assertThat(closed.get(0).covers("/bi/catalogue?kind=report")).isTrue();
        assertThat(closed.get(0).reason()).contains("bi power");
        assertThat(gate.closed(new Principal("wes", List.of("author")))).isEmpty();
    }

    @Test
    void theEndpointsAnswerTheTableTheRecordAndTheAdministratorsList() {
        ModuleDoors doors = mock(ModuleDoors.class);
        Entitlements ent = mock(Entitlements.class);
        var open = new ModuleDoors.Row("m", "menu", "Latest", "Latest", "/doors/open?module=m&kind=menu&id=Latest", "open", null, null);
        var gone = new ModuleDoors.Row("m", "menu", "Gone", "Gone", null, "missing", "names the route absent", "declare it");
        var unknown = new ModuleDoors.Row("m", "home", "m", "m", "/home/m", "unknown", "the search did not answer", null);
        when(doors.of(ANA)).thenReturn(List.of(open, gone, unknown));
        when(doors.site()).thenReturn(List.of(open, gone));
        when(doors.open(ANA, "m", "menu", "Latest")).thenReturn(Optional.of("/m/m/rec/G-2"));
        when(doors.open(ANA, "m", "menu", "Gone")).thenReturn(Optional.empty());
        var c = new ModuleDoorsController(doors, ent);

        Map<String, Object> mine = c.mine(ANA);
        assertThat((List<?>) mine.get("doors")).hasSize(3);
        assertThat((List<?>) mine.get("missing")).hasSize(1);
        assertThat(mine.get("counts")).isEqualTo(Map.of("open", 1L, "missing", 1L, "unknown", 1L));

        assertThat(c.open(ANA, "M", "menu", "Latest")).containsEntry("address", "/m/m/rec/G-2");   // the module id is case-free
        assertThatThrownBy(() -> c.open(ANA, "m", "menu", "Gone")).isInstanceOf(DrishtiException.class).hasMessageContaining("offers you no menu Gone");
        var refusedRow = new ModuleDoors.Row("m", "menu", "Trades", "Trades", "/doors/open?module=m&kind=menu&id=Trades", "not-for-you",
                "you may not open trade records: an administrator grants the kind on a role", null);
        when(doors.of(ANA)).thenReturn(List.of(open, gone, unknown, refusedRow));
        when(doors.open(ANA, "m", "menu", "Trades")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> c.open(ANA, "m", "menu", "Trades")).isInstanceOfSatisfying(DrishtiException.class,
                e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.FORBIDDEN)).hasMessageContaining("may not open trade records");
        when(doors.of(ANA)).thenReturn(List.of(open, gone, unknown));

        doThrow(new DrishtiException(ErrorCode.FORBIDDEN, "administrators only")).when(ent).requireAdmin(any());
        assertThatThrownBy(() -> c.admin(ANA)).isInstanceOf(DrishtiException.class);
        org.mockito.Mockito.reset(ent);
        assertThat((List<?>) c.admin(ANA).get("missing")).hasSize(1);
        assertThat((List<?>) c.site().get("doors")).hasSize(2);
    }
}
