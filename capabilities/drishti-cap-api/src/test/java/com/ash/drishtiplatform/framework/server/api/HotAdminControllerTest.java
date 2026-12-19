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
package com.ash.drishtiplatform.framework.server.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.hot.Tier;
import com.ash.drishtiplatform.api.kernel.hot.DeleteResult;
import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.api.kernel.hot.HotMemory;
import com.ash.drishtiplatform.api.kernel.hot.ScheduleId;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.RoleStore;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.RoleCatalog;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

/** The hot admin API: admin only, every change audited with target, date and variant, delete needs a filter. */
@Tag("kernel")
class HotAdminControllerTest {

    Principal admin = new Principal("ada", List.of("admin"), null);
    Principal analyst = new Principal("bob", List.of("analyst"), null);
    HotMemory hot = Mockito.mock(HotMemory.class);
    UserService users = Mockito.mock(UserService.class);
    HotAdminController c;

    @BeforeEach
    void setUp() {
        SecurityProperties props = new SecurityProperties(true, null, null, Map.of(), null, null, null, null, null, null, null, null, null);
        c = new HotAdminController(hot, new Entitlements(props, null, new RoleCatalog(props, Mockito.mock(RoleStore.class))), users);
    }

    @Test
    void everyRouteRefusesANonAdminAndChangesNothing() {
        assertThatThrownBy(() -> c.status(null, null, null, null, analyst)).isInstanceOf(DrishtiException.class);
        assertThatThrownBy(() -> c.schedules(analyst)).isInstanceOf(DrishtiException.class);
        assertThatThrownBy(() -> c.load("var", "2026-12-01", null, "mapped", null, analyst)).isInstanceOf(DrishtiException.class);
        assertThatThrownBy(() -> c.pin("var", "2026-12-01", "resident", analyst)).isInstanceOf(DrishtiException.class);
        assertThatThrownBy(() -> c.unpin("var", "2026-12-01", analyst)).isInstanceOf(DrishtiException.class);
        assertThatThrownBy(() -> c.delete(null, "var", null, null, false, analyst)).isInstanceOf(DrishtiException.class);
        Mockito.verifyNoInteractions(users);
        Mockito.verify(hot, Mockito.never()).pin(Mockito.any(), Mockito.any(), Mockito.any());
        Mockito.verify(hot, Mockito.never()).delete(Mockito.any());
    }

    @Test
    void loadPinUnpinScheduleAreAuditedWithVariantAndDate() {
        Mockito.when(hot.warm("var", LocalDate.parse("2026-12-01"), "eur")).thenReturn(new CompletableFuture<>());
        assertThat(c.load("var", "2026-12-01", "eur", "mapped", null, admin)).containsEntry("state", "warming").containsEntry("variant", "eur");
        Mockito.verify(users).recordAudit("ada", "hot-loaded", "var", "date=2026-12-01 variant=eur warm");

        c.pin("var", "2026-12-01", "resident", admin);
        Mockito.verify(hot).pin("var", LocalDate.parse("2026-12-01"), Tier.RESIDENT);
        Mockito.verify(users).recordAudit("ada", "hot-pinned", "var", "date=2026-12-01 RESIDENT");

        c.unpin("var", "2026-12-01", admin);
        Mockito.verify(hot).unpin("var", LocalDate.parse("2026-12-01"));
        Mockito.verify(users).recordAudit("ada", "hot-unpinned", "var", "date=2026-12-01");

        Instant at = Instant.parse("2026-12-31T22:00:00Z");
        Mockito.when(hot.schedule("var", LocalDate.parse("2026-12-31"), Tier.MAPPED, at)).thenReturn(new ScheduleId("S-1"));
        assertThat(c.load("var", "2026-12-31", null, "mapped", "2026-12-31T22:00:00Z", admin)).containsEntry("scheduled", "S-1");
        Mockito.verify(users).recordAudit("ada", "hot-scheduled", "var", "date=2026-12-31 MAPPED at " + at);
    }

    @Test
    void deleteNeedsAFilterOrAllAndCarriesTheVariantAndIsAudited() {
        assertThatThrownBy(() -> c.delete(null, null, null, null, false, admin)).isInstanceOf(DrishtiException.class).hasMessageContaining("all=true");
        Mockito.when(hot.delete(Mockito.any())).thenReturn(new DeleteResult(2, 1, 4096, List.of()));
        Map<String, Object> r = c.delete(null, "var", "2026-12-01", "eur", false, admin);
        assertThat(r).containsEntry("deleted", 2).containsEntry("marked", 1).containsEntry("bytes", 4096L);
        ArgumentCaptor<HotFilter> f = ArgumentCaptor.forClass(HotFilter.class);
        Mockito.verify(hot).delete(f.capture());
        assertThat(f.getValue().variant()).contains("eur");
        assertThat(f.getValue().date()).contains(LocalDate.parse("2026-12-01"));
        Mockito.verify(users).recordAudit(Mockito.eq("ada"), Mockito.eq("hot-deleted"), Mockito.eq("var"), Mockito.contains("variant=eur"));
        c.delete(null, null, null, null, true, admin);
        Mockito.verify(users).recordAudit(Mockito.eq("ada"), Mockito.eq("hot-deleted"), Mockito.eq("*"), Mockito.anyString());
    }

    @Test
    void badInputIsARefusalNotAnError() {
        assertThatThrownBy(() -> c.pin("var", "yesterday", "resident", admin)).isInstanceOf(DrishtiException.class);
        assertThatThrownBy(() -> c.pin("var", "2026-12-01", "cold", admin)).isInstanceOf(DrishtiException.class);
        Mockito.doThrow(new IllegalArgumentException("no target nope")).when(hot).pin(Mockito.eq("nope"), Mockito.any(), Mockito.any());
        assertThatThrownBy(() -> c.pin("nope", "2026-12-01", "mapped", admin)).isInstanceOf(DrishtiException.class).hasMessageContaining("no target");
        Mockito.verify(users, Mockito.never()).recordAudit(Mockito.eq("ada"), Mockito.eq("hot-pinned"), Mockito.eq("nope"), Mockito.anyString());
    }

    @Test
    void budgetsAreTheHotSettingsInBytes() {
        org.springframework.mock.env.MockEnvironment env = new org.springframework.mock.env.MockEnvironment()
                .withProperty("drishti.hot.resident.max-mb", "512").withProperty("drishti.hot.disk.max-gb", "20").withProperty("drishti.hot.disk.min-free-pct", "15");
        c.setEnvironment(env);
        Map<String, Object> b = c.budgets(admin);
        assertThat(b.get("residentMaxBytes")).isEqualTo(512L << 20);
        assertThat(b.get("diskMaxGb")).isEqualTo(20.0);
        assertThat(b.get("diskMinFreePct")).isEqualTo(15);
        assertThatThrownBy(() -> c.budgets(analyst)).isInstanceOf(DrishtiException.class);
    }
}
