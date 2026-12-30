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

import com.ash.drishtiplatform.api.kernel.preview.ActionHandler;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.User;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.server.api.UserAdministration;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

/**
 * The kernel's user-administration handlers (KV-D1 sections 3 and 6, amended 12-29): the self and last-administrator guards, a new user with
 * no roles and no packs, role and pack changes approved by a second administrator unless the site lowers it, confirm-access as one audit event.
 */
@Tag("kernel")
class UserActionHandlersTest {

    static final Principal ADA = new Principal("ada", List.of("admin"));
    static final Principal CAL = new Principal("cal", List.of("analyst"));

    final UserService users = Mockito.mock(UserService.class);
    final UserAdministration admin = Mockito.mock(UserAdministration.class);
    final Entitlements entitlements = Mockito.mock(Entitlements.class);
    final PackAccess packs = Mockito.mock(PackAccess.class);
    final AccessChangePolicy four = new AccessChangePolicy("one");
    final AccessChangePolicy lowered = new AccessChangePolicy("none");
    final Map<String, User> people = new LinkedHashMap<>();

    static User user(String name, boolean enabled, String... roles) {
        Instant t = Instant.parse("2026-12-01T00:00:00Z");
        return new User(name, name, null, null, Set.of(roles), enabled, false, "hash", 0, null, t, t, null, null, Set.of());
    }

    @BeforeEach
    void setUp() {
        people.put("ada", user("ada", true, "admin"));
        people.put("eve", user("eve", true, "analyst"));
        Mockito.when(entitlements.isAdmin(Mockito.any())).thenAnswer(i -> ((Principal) i.getArgument(0)).roles().contains("admin"));
        Mockito.when(users.find(Mockito.anyString())).thenAnswer(i -> Optional.ofNullable(people.get((String) i.getArgument(0))));
        Mockito.when(users.require(Mockito.anyString())).thenAnswer(i -> people.get((String) i.getArgument(0)));
        Mockito.when(users.list(Mockito.anyString())).thenAnswer(i -> List.copyOf(people.values()));
        Mockito.when(users.knownRoles()).thenReturn(Set.of("admin", "analyst", "viewer"));
    }

    static ActionHandler.Input in(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return new ActionHandler.Input(m, Set.of("password"));
    }

    static List<String> messages(List<ActionHandler.Problem> l) {
        return l.stream().map(ActionHandler.Problem::message).toList();
    }

    @Test
    void onlyAnAdministratorChangesAccounts() {
        var h = new UserActionHandlers.SetEnabled(users, admin, entitlements, packs);
        assertThat(messages(h.check(CAL, in("username", "eve", "enabled", false)))).containsExactly("only an administrator changes user accounts");
    }

    @Test
    void theLastAdministratorAndOnesOwnAdminRoleAreKept() {
        var roles = new UserActionHandlers.SetRoles(users, admin, entitlements, packs, four);
        assertThat(messages(roles.check(ADA, in("username", "ada", "roles", List.of("analyst"))))).containsExactly("you cannot remove your own admin role");
        assertThat(messages(roles.check(ADA, in("username", "eve", "roles", List.of("wizard"))))).anyMatch(m -> m.startsWith("unknown role wizard"));
        people.put("bob", user("bob", true, "admin"));
        Principal bob = new Principal("bob", List.of("admin"));
        people.put("ada", user("ada", true, "admin"));
        assertThat(roles.check(bob, in("username", "ada", "roles", List.of("analyst")))).as("another administrator remains").isEmpty();
        people.remove("bob");
        Principal root = new Principal("root", List.of("admin"));        // a token-less operator not in the store
        assertThat(messages(roles.check(root, in("username", "ada", "roles", List.of("analyst"))))).anyMatch(m -> m.contains("last"));
        var disable = new UserActionHandlers.SetEnabled(users, admin, entitlements, packs);
        assertThat(disable.check(ADA, in("username", "ada", "enabled", false))).isNotEmpty();
        var delete = new UserActionHandlers.Delete(users, admin, entitlements, packs);
        assertThat(delete.check(ADA, in("username", "ada"))).isNotEmpty();
    }

    @Test
    void roleAndPackChangesNeedASecondAdministratorUnlessTheSiteLowersIt() {
        assertThat(new UserActionHandlers.SetRoles(users, admin, entitlements, packs, four).approval(1)).isEqualTo(1);
        assertThat(new UserActionHandlers.SetPacks(users, admin, entitlements, packs, four).approval(1)).isEqualTo(1);
        var low = new UserActionHandlers.SetRoles(users, admin, entitlements, packs, lowered);
        assertThat(low.approval(1)).isZero();
        assertThat(low.approvalSetting()).isEqualTo(AccessChangePolicy.SETTING);
        assertThat(new UserActionHandlers.SetEnabled(users, admin, entitlements, packs).approval(0)).isZero();
        assertThat(new UserActionHandlers.SetRoles(users, admin, entitlements, packs, four).approval(0)).as("no contract drops four eyes").isEqualTo(1);
        assertThat(new UserActionHandlers.SetPacks(users, admin, entitlements, packs, four).approval(0)).isEqualTo(1);
        assertThat(new UserActionHandlers.SetRoles(users, admin, entitlements, packs, four).owner()).isEqualTo("core");
    }

    @Test
    void aNewUserHasNoRolesAndNoPacks() {
        var create = new UserActionHandlers.Create(users, admin, entitlements, packs);
        Mockito.when(admin.create(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any())).thenReturn(user("zed", true));
        ActionHandler.Input input = in("username", "zed", "password", "Marker-Secret-77x");
        assertThat(create.summary(ADA, input)).endsWith("with no roles and no packs").doesNotContain("Marker");
        assertThat(create.apply(ADA, input, ActionHandler.Run.NONE).done()).isTrue();
        ArgumentCaptor<UserService.Profile> profile = ArgumentCaptor.forClass(UserService.Profile.class);
        Mockito.verify(admin).create(Mockito.eq("ada"), Mockito.eq("zed"), profile.capture(), Mockito.eq("Marker-Secret-77x"), Mockito.any());
        assertThat(profile.getValue().roles()).isEmpty();
        assertThat(profile.getValue().packs()).as("empty, not null: null would mean the site's default packs").isEmpty();
        assertThat(input.toString()).doesNotContain("Marker");
    }

    @Test
    void confirmAccessIsOneAuditEventAndNothingElse() {
        Mockito.when(packs.assigned("eve")).thenReturn(Set.of());
        var confirm = new UserActionHandlers.ConfirmAccess(users, admin, entitlements, packs);
        assertThat(confirm.apply(ADA, in("username", "eve"), ActionHandler.Run.NONE).done()).isTrue();
        Mockito.verify(users).recordAudit("ada", UserActionHandlers.ConfirmAccess.CONFIRMED, "eve", "roles analyst; packs (none)");
        Mockito.verifyNoInteractions(admin);
    }
}
