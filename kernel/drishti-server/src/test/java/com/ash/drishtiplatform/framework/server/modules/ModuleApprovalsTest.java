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
package com.ash.drishtiplatform.framework.server.modules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.api.approvals.ApprovalSource;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.ash.drishtiplatform.framework.registry.ModuleState;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The module proposals in the one Approvals queue: the maker sees theirs, an administrator holding modules:install sees and decides all,
 * never their own; a person without the permission sees nothing of other people's.
 */
@Tag("kernel")
class ModuleApprovalsTest {

    @TempDir Path dir;
    static final Principal ANA = new Principal("ana", List.of("admin"));
    static final Principal RUI = new Principal("rui", List.of("admin"));
    static final Principal EVE = new Principal("eve", List.of("viewer"));

    @Test
    void aProposalIsDecidedByTheSecondAdministratorThroughTheQueue() throws Exception {
        Path folder = Files.createDirectories(dir.resolve("m"));
        ModuleSetCoordinatorTest.dmod(folder, "acme", "1.0.0");
        List<String> ran = new java.util.ArrayList<>();
        ModuleSetService svc = new ModuleSetService() {
            @Override public boolean available() { return true; }
            @Override public Outcome add(Add r, String actor) { ran.add("add " + r.module()); return new Outcome("add", r.module(), "1.0.0", "active", "ok"); }
            @Override public Outcome remove(Remove r, String actor) { return new Outcome("remove", r.module(), null, "leaving", "ok"); }
        };
        ModuleSetCoordinator c = new ModuleSetCoordinator(() -> Map.of("core", new ModuleState("core", "c", "d", true, true, true, true, "", "")),
                id -> List.of(), () -> List.of(folder), () -> svc, () -> true, (u, a, t, d) -> { }, new ModuleSetProposals(dir.resolve("p.json")),
                Clock.systemUTC());
        ModuleApprovals q = new ModuleApprovals(c, p -> p.roles().contains("admin"));

        String id = c.add(new ModuleSetService.Add("acme", null, null, "needed", null), "ana").proposal().id();
        assertThat(q.items(ANA, 10)).singleElement().satisfies(i -> {
            assertThat(i.kind()).isEqualTo("module");
            assertThat(i.title()).isEqualTo("Add acme 1.0.0");
            assertThat(i.mine()).isTrue();
            assertThat(i.mayDecide()).as("never the maker").isFalse();
            assertThat(i.mayWithdraw()).isTrue();
        });
        assertThat(q.items(RUI, 10)).singleElement().satisfies(i -> assertThat(i.mayDecide()).isTrue());
        assertThat(q.items(EVE, 10)).isEmpty();
        assertThatThrownBy(() -> q.detail(id, EVE)).isInstanceOf(DrishtiException.class);
        assertThat(q.detail(id, RUI).diff()).containsEntry("format", "fields");
        assertThatThrownBy(() -> q.decide(id, "approve", "", Map.of(), ANA)).hasMessageContaining("second administrator");
        assertThat(q.decide(id, "approve", "ok", Map.of(), RUI).status()).isEqualTo("approved");
        assertThat(ran).containsExactly("add acme");
        assertThat(ApprovalSource.actions(q.items(RUI, 10).get(0))).isEmpty();
    }
}
