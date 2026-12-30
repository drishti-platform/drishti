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
package com.ash.drishtiplatform.framework.server.api.access;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.preview.ActionContract;
import com.ash.drishtiplatform.api.kernel.preview.ActionHandler;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.User;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.server.api.UserAdministration;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * {@code kernel.users.set-roles-many} (KV-D1 amended 12-29, ruling 2; pulled into S16 12-30): checked as a whole, one call of the one
 * transactional service method (never single writes), every user a subject, owned by the core, at least one approval, 200 records at most.
 */
@Tag("kernel")
class SetRolesManyTest {

    static final Principal ADA = UserActionHandlersTest.ADA;

    final UserService users = Mockito.mock(UserService.class);
    final UserAdministration admin = Mockito.mock(UserAdministration.class);
    final Entitlements entitlements = Mockito.mock(Entitlements.class);
    final PackAccess packs = Mockito.mock(PackAccess.class);
    final Map<String, User> people = new LinkedHashMap<>();
    SetRolesMany.Handler many;

    @BeforeEach
    void setUp() {
        people.put("ada", UserActionHandlersTest.user("ada", true, "admin"));
        people.put("eve", UserActionHandlersTest.user("eve", true, "analyst"));
        people.put("fay", UserActionHandlersTest.user("fay", true, "viewer"));
        Mockito.when(entitlements.isAdmin(Mockito.any())).thenAnswer(i -> ((Principal) i.getArgument(0)).roles().contains("admin"));
        Mockito.when(users.find(Mockito.anyString())).thenAnswer(i -> Optional.ofNullable(people.get((String) i.getArgument(0))));
        Mockito.when(users.list(Mockito.anyString())).thenAnswer(i -> List.copyOf(people.values()));
        Mockito.when(users.knownRoles()).thenReturn(Set.of("admin", "analyst", "viewer"));
        many = new SetRolesMany.Handler(users, admin, entitlements, packs, new AccessChangePolicy("one"));
    }

    static ActionHandler.Input in(List<Map<String, Object>> changes) {
        return UserActionHandlersTest.in("changes", changes);
    }

    final List<Map<String, Object>> changes = List.of(Map.of("username", "eve", "roles", List.of("viewer")), Map.of("username", "Fay", "roles", List.of("analyst")));

    @Test
    void oneCallOfTheTransactionalServiceNeverSingleWrites() {
        Mockito.when(admin.setRolesMany(Mockito.any(), Mockito.any())).thenReturn(List.of(people.get("eve"), people.get("fay")));
        assertThat(many.check(ADA, in(changes))).isEmpty();
        assertThat(many.apply(ADA, in(changes), ActionHandler.Run.NONE).done()).isTrue();
        Mockito.verify(admin).setRolesMany("ada", Map.of("eve", Set.of("viewer"), "fay", Set.of("analyst")));
        Mockito.verify(admin, Mockito.never()).update(Mockito.any(), Mockito.any(), Mockito.any());
    }

    @Test
    void aRefusalOfTheServiceChangesNothing() {
        Mockito.when(admin.setRolesMany(Mockito.any(), Mockito.any())).thenThrow(new DrishtiException(ErrorCode.LAST_ADMIN, "the batch would leave no enabled admin"));
        ActionHandler.Outcome out = many.apply(ADA, in(changes), ActionHandler.Run.NONE);
        assertThat(out.done()).isFalse();
        assertThat(out.problems().get(0).message()).contains("nothing was changed");
    }

    @Test
    void everyUserIsASubjectAndTheRulesOfAnAccessChangeHold() {
        assertThat(many.subjects(in(changes))).containsExactly("eve", "fay");
        assertThat(many.entity(in(changes))).isNull();
        assertThat(many.owner()).isEqualTo("core");
        assertThat(many.approval(0)).as("no contract drops four eyes").isEqualTo(1);
        List<Map<String, Object>> twice = List.of(Map.of("username", "eve", "roles", List.of()), Map.of("username", "EVE", "roles", List.of()));
        assertThat(many.check(ADA, in(twice))).extracting(ActionHandler.Problem::message).anyMatch(m -> m.contains("a second time"));
        List<Map<String, Object>> self = List.of(Map.of("username", "ada", "roles", List.of("viewer")));
        assertThat(many.check(ADA, in(self))).extracting(ActionHandler.Problem::message).contains("you cannot remove your own admin role");
    }

    @Test
    void theContractTakesTwoHundredRecordsAndRefusesTwoHundredAndOne() {
        ActionContract c = new KernelContracts().actions().stream().filter(a -> a.id().equals("kernel.users.set-roles-many")).findFirst().orElseThrow();
        assertThat(c.approval()).isEqualTo(1);
        List<Map<String, Object>> batch = new ArrayList<>();
        for (int i = 0; i < 201; i++) {
            batch.add(Map.of("username", "u" + i, "roles", List.of("viewer")));
        }
        assertThat(c.inputs().get("changes").problem(batch)).as("201 records").isNotNull();
        assertThat(c.inputs().get("changes").problem(batch.subList(0, 200))).as("200 records").isNull();
        assertThat(many.check(ADA, in(batch)).get(0).message()).contains("at most 200");
    }
}
