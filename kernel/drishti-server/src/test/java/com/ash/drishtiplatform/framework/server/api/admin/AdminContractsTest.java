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
package com.ash.drishtiplatform.framework.server.api.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.kernel.preview.ActionContract;
import com.ash.drishtiplatform.api.kernel.preview.ActionHandler;
import com.ash.drishtiplatform.api.kernel.preview.ReadContract;
import com.ash.drishtiplatform.api.kernel.preview.ReadProvider;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.api.kernel.services.Kernel;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.SessionStore;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.identity.collab.Notice;
import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import com.ash.drishtiplatform.framework.registry.ModuleState;
import com.ash.drishtiplatform.framework.server.api.ApiTokenController;
import com.ash.drishtiplatform.framework.identity.ApiTokenStore;
import com.ash.drishtiplatform.framework.server.api.CacheController;
import com.ash.drishtiplatform.framework.server.api.PackAdminController;
import com.ash.drishtiplatform.framework.server.api.access.ApprovalPolicy;
import com.ash.drishtiplatform.framework.server.collab.ModuleNotices;
import com.ash.drishtiplatform.framework.server.modules.ModuleAdminController;
import com.ash.drishtiplatform.framework.server.net.NetAdminController;
import com.ash.drishtiplatform.framework.server.net.NetService;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.ObjectProvider;

/**
 * The kernel's administration contracts: both files load with the module readers; every action names
 * a handler that exists, of the core, and every read a provider; each handler asks the route's own rule and changes through the route's own
 * method; a token's text is shown once and never in words; reads give an administrator rows and anyone else none (two sessions, two answers),
 * never a token's text or a session's id; a Java module's notices refused in the service's words with the code's status.
 */
@Tag("kernel")
class AdminContractsTest {

    static final Principal ADA = new Principal("ada", List.of("admin"));
    static final Principal CAL = new Principal("cal", List.of("analyst"));

    final Entitlements entitlements = Mockito.mock(Entitlements.class);
    final ApprovalPolicy contract = ApprovalPolicy.operations("contract");
    final ApprovalPolicy lowered = ApprovalPolicy.operations("none");
    final ApprovalPolicy access = ApprovalPolicy.access("one");

    @BeforeEach
    void setUp() {
        Mockito.when(entitlements.isAdmin(Mockito.any())).thenAnswer(i -> ((Principal) i.getArgument(0)).roles().contains("admin"));
    }

    static ActionHandler.Input in(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return new ActionHandler.Input(m, Set.of());
    }

    static <T> Supplier<T> of(T t) {
        return () -> t;
    }

    @Test
    void bothFilesLoadAndEveryContractHasItsHandlerOrProvider() {
        AdminContracts.Declared admin = AdminContracts.read(AdminContracts.ADMIN, "kernel");
        AdminContracts.Declared loads = AdminContracts.read(AdminContracts.LOADS, "loads");
        assertThat(admin.module()).isEqualTo("core");
        assertThat(admin.reads().stream().map(r -> r.table("kernel")).toList()).containsExactly("kernel.tokens", "kernel.modules", "kernel.packs",
                "kernel.caches", "kernel.memory", "kernel.health", "kernel.members", "kernel.audit", "kernel.sessions", "kernel.jobs");
        assertThat(loads.reads().stream().map(r -> r.table("loads")).toList()).containsExactly("loads.history", "loads.expectations");
        Map<String, ActionContract> byId = new LinkedHashMap<>();
        admin.actions().forEach(a -> byId.put(a.id(), a));
        loads.actions().forEach(a -> byId.put(a.id(), a));
        assertThat(byId.get("loads.file").mode()).isEqualTo("upload");
        assertThat(byId.get("loads.preview").mode()).isEqualTo("compute");
        assertThat(byId.get("loads.push").isJob()).isTrue();
        assertThat(byId.get("loads.run").job().changes()).isTrue();
        assertThat(byId.get("kernel.caches.warm").isJob()).isTrue();
        assertThat(byId.get("kernel.tokens.issue").approval()).isZero();
        assertThat(byId.get("kernel.tokens.issue").once()).isEqualTo("The token's text");
        assertThat(byId.get("kernel.modules.set-enabled").approval()).isEqualTo(1);
        assertThat(byId.get("kernel.members.remove").approval()).isEqualTo(2);

        List<ActionHandler> handlers = handlers();
        Map<String, ActionHandler> hs = new LinkedHashMap<>();
        handlers.forEach(h -> hs.put(h.id(), h));
        byId.values().stream().filter(a -> a.handler() != null && !a.handler().startsWith("loads.")).forEach(a -> {
            assertThat(hs).as(a.id()).containsKey(a.handler());
            assertThat(hs.get(a.handler()).owner()).isEqualTo("core");
        });
        Set<String> providers = Set.of("kernel.tokens", "kernel.modules", "kernel.packs", "kernel.caches", "kernel.memory", "kernel.health",
                "kernel.members", "kernel.audit", "kernel.sessions", "kernel.jobs");
        assertThat(admin.reads().stream().map(ReadContract::provider).toList()).containsExactlyInAnyOrderElementsOf(providers);
        assertThat(loads.reads().stream().map(ReadContract::provider).toList()).containsExactly("loads.history", "loads.expectations");
    }

    @SuppressWarnings("unchecked")
    static <T> ObjectProvider<T> none() {
        ObjectProvider<T> p = Mockito.mock(ObjectProvider.class);
        return p;
    }

    List<ActionHandler> handlers() {
        AdminActionHandlers c = new AdminActionHandlers();
        List<ActionHandler> out = new ArrayList<>();
        ApiTokenStore tokens = Mockito.mock(ApiTokenStore.class);
        AccessRegistry registry = Mockito.mock(AccessRegistry.class);
        out.add(c.kernelTokensIssueHandler(none(), tokens, entitlements));
        out.add(c.kernelTokensRevokeHandler(none(), tokens, entitlements));
        out.add(c.kernelModulesSetEnabledHandler(none(), registry, entitlements, contract));
        out.add(c.kernelModulesSetAccessHandler(none(), registry, entitlements, access));
        out.add(c.kernelPacksSetEnabledHandler(none(), entitlements, contract));
        out.add(c.kernelCachesClearHandler(none(), entitlements));
        out.add(c.kernelCachesWarmHandler(none(), entitlements));
        out.add(c.kernelMembersRemoveHandler(none(), none(), entitlements, contract));
        out.add(c.kernelMembersSetDrainedHandler(none(), entitlements, contract));
        out.add(c.kernelSessionsEndHandler(Mockito.mock(SessionStore.class), Mockito.mock(UserService.class), entitlements));
        out.add(c.kernelJobsRunHandler(none(), none(), entitlements));
        out.add(c.kernelJobsPauseHandler(none(), none(), entitlements));
        out.add(c.kernelJobsResumeHandler(none(), none(), entitlements));
        out.add(c.kernelJobsSkipNextHandler(none(), none(), entitlements));
        return out;
    }

    @Test
    void aTokenIsIssuedByTheRoutesRulesAndItsTextShownOnce() {
        ApiTokenController route = Mockito.mock(ApiTokenController.class);
        ApiTokenStore tokens = Mockito.mock(ApiTokenStore.class);
        Mockito.when(route.writeScopes(Mockito.any(), Mockito.any())).thenReturn(List.of());
        Instant t = Instant.parse("2026-12-30T00:00:00Z");
        ApiTokenStore.TokenView view = new ApiTokenStore.TokenView("tk1", "cal", "Risk notebook", t, null, null, null, true, List.of());
        Mockito.when(tokens.create("cal", "Risk notebook", null, List.of())).thenReturn(new ApiTokenStore.Created(view, "drk_SECRETMARKER"));
        var issue = new AdminActionHandlers.IssueToken(of(route), tokens, entitlements);
        var input = in("name", "Risk notebook");
        assertThat(issue.check(CAL, input)).as("anyone makes a token for themself").isEmpty();
        assertThat(issue.entity(input)).as("the audit names no free-text record").isNull();
        assertThat(issue.summary(CAL, input)).contains("Risk notebook").contains("read only").doesNotContain("SECRET");
        ActionHandler.Outcome o = issue.apply(CAL, input, ActionHandler.Run.NONE);
        assertThat(o.once()).isEqualTo("drk_SECRETMARKER");
        assertThat(o.words() + o.output() + o).doesNotContain("SECRETMARKER");

        Mockito.when(route.writeScopes(Mockito.any(), Mockito.any())).thenThrow(new com.ash.drishtiplatform.api.error.DrishtiException(
                com.ash.drishtiplatform.api.error.ErrorCode.BAD_REQUEST, "a token with a write scope must expire within 90 days"));
        assertThat(issue.check(CAL, in("name", "w", "scopes", List.of("design:write"))))
                .extracting(ActionHandler.Problem::message).containsExactly("a token with a write scope must expire within 90 days");
    }

    @Test
    void aTokenIsRevokedByItsOwnerOrAnAdministratorOnly() {
        ApiTokenController route = Mockito.mock(ApiTokenController.class);
        ApiTokenStore tokens = Mockito.mock(ApiTokenStore.class);
        Instant t = Instant.parse("2026-12-30T00:00:00Z");
        var mine = new ApiTokenStore.TokenView("tk1", "cal", "n", t, null, null, null, true, List.of());
        var other = new ApiTokenStore.TokenView("tk2", "eve", "n", t, null, null, null, true, List.of());
        Mockito.when(tokens.of("cal")).thenReturn(List.of(mine));
        Mockito.when(tokens.of("ada")).thenReturn(List.of());
        Mockito.when(tokens.all()).thenReturn(List.of(mine, other));
        var revoke = new AdminActionHandlers.RevokeToken(of(route), tokens, entitlements);
        assertThat(revoke.check(CAL, in("id", "tk1"))).isEmpty();
        assertThat(revoke.check(CAL, in("id", "tk2"))).extracting(ActionHandler.Problem::message).containsExactly("no active token tk2 of yours");
        assertThat(revoke.check(ADA, in("id", "tk2"))).isEmpty();
        revoke.apply(CAL, in("id", "tk1"), ActionHandler.Run.NONE);
        Mockito.verify(route).revokeMine("tk1", CAL);
        revoke.apply(ADA, in("id", "tk2"), ActionHandler.Run.NONE);
        Mockito.verify(route).revoke("tk2", ADA);
    }

    @Test
    void aModuleSwitchGoesThroughTheRouteAndNeverTouchesTheCore() {
        ModuleAdminController route = Mockito.mock(ModuleAdminController.class);
        AccessRegistry registry = Mockito.mock(AccessRegistry.class);
        Mockito.when(registry.module("banking")).thenReturn(Optional.of(new ModuleState("banking", "Banking", "risk", true, true, true, true, null, "ledger")));
        Mockito.when(registry.module("nope")).thenReturn(Optional.empty());
        Mockito.when(route.change(Mockito.any(), Mockito.any())).thenReturn(Map.of("enabled", false, "on", false));
        var h = new AdminActionHandlers.SetModuleEnabled(of(route), registry, entitlements, contract);
        assertThat(h.check(CAL, in("module", "banking", "enabled", false, "reason", "r"))).extracting(ActionHandler.Problem::message)
                .containsExactly("only an administrator makes this change");
        assertThat(h.check(ADA, in("module", "core", "enabled", false, "reason", "r"))).extracting(ActionHandler.Problem::message)
                .containsExactly("the core is always on");
        assertThat(h.check(ADA, in("module", "nope", "enabled", false, "reason", "r"))).hasSize(1);
        var input = in("module", "banking", "enabled", false, "reason", "quarter end");
        assertThat(h.check(ADA, input)).isEmpty();
        assertThat(h.summary(ADA, input)).isEqualTo("Switch Banking (banking) off on every node, because: quarter end");
        assertThat(h.apply(ADA, input, ActionHandler.Run.NONE).done()).isTrue();
        Mockito.verify(route).change(new ModuleAdminController.Change("banking", false, "quarter end"), ADA);
        assertThat(h.approval(1)).isEqualTo(1);
        assertThat(new AdminActionHandlers.SetModuleEnabled(of(route), registry, entitlements, lowered).approval(1)).isZero();
        assertThat(new AdminActionHandlers.SetModuleEnabled(of(route), registry, entitlements, lowered).approvalSetting())
                .isEqualTo(ApprovalPolicy.OPERATIONS);
        assertThatThrownBy(() -> ApprovalPolicy.operations("two")).hasMessageContaining("contract or none");
        assertThatThrownBy(() -> ApprovalPolicy.access("contract")).hasMessageContaining("one or none");
        var grant = new AdminActionHandlers.SetModuleAccess(of(route), registry, entitlements, ApprovalPolicy.access("one"));
        assertThat(grant.approval(0)).as("module access is access: at least one approval, as roles and packs").isEqualTo(1);
        assertThat(new AdminActionHandlers.SetModuleAccess(of(route), registry, entitlements, ApprovalPolicy.access("none")).approvalSetting())
                .as("lowered only by the access setting").isEqualTo(ApprovalPolicy.ACCESS);
    }

    @Test
    void packsCachesMembersAndSessionsChangeThroughTheirRoutes() {
        PackAdminController packs = Mockito.mock(PackAdminController.class);
        Mockito.when(packs.change(Mockito.eq("fx"), Mockito.any(), Mockito.eq(ADA))).thenReturn(Map.of("name", "fx", "enabled", true));
        assertThat(new AdminActionHandlers.SetPackEnabled(of(packs), entitlements, contract).apply(ADA, in("pack", "fx", "enabled", true),
                ActionHandler.Run.NONE).words()).isEqualTo("The pack fx is on");

        CacheController caches = Mockito.mock(CacheController.class);
        Mockito.when(caches.purge("engine", "2026-12-29", "cluster", ADA)).thenReturn(Map.of("purged", List.of("engine")));
        var clear = new AdminActionHandlers.ClearCache(of(caches), entitlements);
        var ci = in("cache", "engine", "date", "2026-12-29", "everywhere", true);
        assertThat(clear.summary(ADA, ci)).isEqualTo("Purge the cache engine for 2026-12-29 on every member of the cluster");
        assertThat(clear.apply(ADA, ci, ActionHandler.Run.NONE).output()).containsEntry("purged", 1);

        NetAdminController net = Mockito.mock(NetAdminController.class);
        NetService service = Mockito.mock(NetService.class);
        Mockito.when(service.running()).thenReturn(true);
        Mockito.when(service.nodeId()).thenReturn("node-a");
        var remove = new AdminActionHandlers.RemoveMember(of(net), of(service), entitlements, contract);
        assertThat(remove.check(ADA, in("node", "node-a"))).extracting(ActionHandler.Problem::message).first().asString().contains("cannot take itself out");
        assertThat(remove.check(ADA, in("node", "node-b"))).isEmpty();
        remove.apply(ADA, in("node", "node-b"), ActionHandler.Run.NONE);
        Mockito.verify(net).remove("node-b", ADA);
        new AdminActionHandlers.SetDrained(of(net), entitlements, contract).apply(ADA, in("drained", true), ActionHandler.Run.NONE);
        Mockito.verify(net).drain(ADA);

        SessionStore sessions = Mockito.mock(SessionStore.class);
        UserService users = Mockito.mock(UserService.class);
        Instant at = Instant.parse("2026-12-01T00:00:00Z");
        Mockito.when(users.find("eve")).thenReturn(Optional.of(new com.ash.drishtiplatform.framework.identity.User("eve", "eve", null, null, Set.of("analyst"),
                true, false, "hash", 0, null, at, at, null, null, Set.of())));
        Mockito.when(sessions.endAll("eve", "ada", "signed out by an administrator")).thenReturn(2L);
        var end = new AdminActionHandlers.EndSessions(sessions, users, entitlements);
        assertThat(end.check(ADA, in("username", "ada"))).extracting(ActionHandler.Problem::message).containsExactly("this would sign you out: sign out instead");
        assertThat(end.check(ADA, in("username", "Eve"))).isEmpty();
        assertThat(end.apply(ADA, in("username", "Eve"), ActionHandler.Run.NONE).words()).isEqualTo("eve: 2 sessions ended");
    }

    @Test
    void theJobsReadAndActionsGoThroughTheJobsRouteAndAnswerAnAdministratorOnly(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        try (var t = new com.ash.drishtiplatform.framework.server.TestJobs(dir, Instant.parse("2027-02-01T12:00:00Z"))) {
            var jobs = t.jobs;
            jobs.register(com.ash.drishtiplatform.api.kernel.preview.JobDefinition.hostChore("host/purge", "Purge", com.ash.drishtiplatform.api.kernel.preview
                    .JobSchedule.at("daily 06:00", java.time.ZoneOffset.UTC), com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Target.host("purge"),
                    com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Where.EVERY_NODE), ctx -> com.ash.drishtiplatform.api.kernel.preview.JobResult.ok(""));
            jobs.register(com.ash.drishtiplatform.api.kernel.preview.JobDefinition.hostChore("host/sweep", "Sweep", com.ash.drishtiplatform.api.kernel.preview
                    .JobSchedule.at("daily 07:00", java.time.ZoneOffset.UTC), com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Target.host("sweep"),
                    com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Where.EVERY_NODE), ctx -> com.ash.drishtiplatform.api.kernel.preview.JobResult.ok(""));
            var route = new com.ash.drishtiplatform.framework.server.jobs.JobsAdminController(jobs, entitlements);
            var pause = new AdminActionHandlers.JobAction("pause", of(route), of(jobs), entitlements);
            assertThat(pause.check(CAL, in("job", "host/purge"))).as("an administrator's").isNotEmpty();
            assertThat(pause.check(ADA, in("job", "host/none"))).extracting(ActionHandler.Problem::message).containsExactly("there is no job host/none on this server");
            assertThat(pause.check(ADA, in("job", "host/purge"))).isEmpty();
            assertThat(pause.summary(ADA, in("job", "host/purge"))).startsWith("Pause the job host/purge");
            pause.apply(ADA, in("job", "host/purge", "reason", "month end"), null);
            assertThat(jobs.show("host/purge").state()).as("the route's own method").isEqualTo("paused");

            var read = new AdminReadProviders.Jobs(of(jobs), entitlements);
            assertThat(read.rows(CAL, read("jobs"), all()).rows()).isEmpty();
            List<Map<String, Object>> rows = read.rows(ADA, read("jobs"), all()).rows();
            assertThat(rows).extracting(r -> r.get("id")).containsExactlyInAnyOrder("host/purge", "host/sweep");
            assertThat(rows).allSatisfy(r -> assertThat(r.get("moduleHealth")).isEqualTo("2 jobs: 1 paused"));
            assertThat(rows).allSatisfy(r -> assertThat(r.keySet()).containsExactlyElementsOf(read("jobs").columns().keySet()));

            var resume = new AdminActionHandlers.JobAction("resume", of(route), of(jobs), entitlements);
            resume.apply(ADA, in("job", "host/purge"), null);
            assertThat(jobs.show("host/purge").state()).isEqualTo("active");

            jobs.register(com.ash.drishtiplatform.api.kernel.preview.JobDefinition.hostChore("host/off", "Off", com.ash.drishtiplatform.api.kernel.preview
                    .JobSchedule.at("daily 08:00", java.time.ZoneOffset.UTC), com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Target.host("off"),
                    com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Where.EVERY_NODE).enabled(false),
                    ctx -> com.ash.drishtiplatform.api.kernel.preview.JobResult.ok(""));
            var run = new AdminActionHandlers.JobAction("run", of(route), of(jobs), entitlements);
            var refused = run.apply(ADA, in("job", "host/off"), null);
            assertThat(refused.done()).as("a refused Run now is not said as started").isFalse();
            assertThat(refused.problems()).extracting(ActionHandler.Problem::message)
                    .containsExactly("host/off did not run (refused): not active: the job is declared off");
            var started = run.apply(ADA, in("job", "host/purge"), null);
            assertThat(started.done()).isTrue();
            assertThat(started.words()).startsWith("host/purge started (run ");
        }
    }

    static ReadProvider.Query all() {
        return new ReadProvider.Query(0, 500, List.of(), Map.of(), "");
    }

    static ReadContract read(String name) {
        return AdminContracts.read(AdminContracts.ADMIN, "kernel").reads().stream().filter(r -> r.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void readsAnswerAnAdministratorAndNobodyElseAndNeverASecret() {
        ApiTokenStore tokens = Mockito.mock(ApiTokenStore.class);
        Instant t = Instant.parse("2026-12-30T00:00:00Z");
        var mine = new ApiTokenStore.TokenView("tk1", "cal", "n", t, null, null, null, true, List.of());
        var other = new ApiTokenStore.TokenView("tk2", "eve", "n", t, null, null, null, true, List.of("design:write"));
        Mockito.when(tokens.of("cal")).thenReturn(List.of(mine));
        Mockito.when(tokens.all()).thenReturn(List.of(mine, other));
        var tk = new AdminReadProviders.Tokens(tokens, entitlements);
        assertThat(tk.rows(CAL, read("tokens"), all()).rows()).extracting(r -> r.get("id")).containsExactly("tk1");
        assertThat(tk.rows(ADA, read("tokens"), all()).rows()).hasSize(2).allSatisfy(r -> assertThat(r).doesNotContainKey("secret"));

        SessionStore sessions = Mockito.mock(SessionStore.class);
        String hash = "a".repeat(64);
        Mockito.when(sessions.standing()).thenReturn(List.of(new SessionStore.Stored(hash, "eve", t, t.plusSeconds(3600))));
        var s = new AdminReadProviders.Sessions(sessions, entitlements);
        assertThat(s.rows(CAL, read("sessions"), all()).rows()).as("two sessions, two answers").isEmpty();
        Map<String, Object> row = s.rows(ADA, read("sessions"), all()).rows().get(0);
        assertThat(row.get("key")).isEqualTo("a".repeat(12));
        assertThat(row.toString()).doesNotContain(hash);

        UserService users = Mockito.mock(UserService.class);
        Mockito.when(users.audit(1000, "")).thenReturn(List.of(new AuditLog.Event(t, "ada", "token-revoked", "eve", "tk2")));
        var audit = new AdminReadProviders.Audit(users, entitlements);
        assertThat(audit.rows(ADA, read("audit"), all()).rows()).extracting(r -> r.get("action")).containsExactly("token-revoked");
        assertThat(audit.rows(CAL, read("audit"), all()).rows()).isEmpty();

        AccessRegistry registry = Mockito.mock(AccessRegistry.class);
        Mockito.when(registry.modules()).thenReturn(List.of(new ModuleState("core", "Core", "", true, true, true, true, null, "always"),
                new ModuleState("banking", "Banking", "risk", true, true, false, false, "switched off", "ledger")));
        var modules = new AdminReadProviders.Modules(registry, entitlements);
        List<Map<String, Object>> rows = modules.rows(ADA, read("modules"), all()).rows();
        Map<Object, Map<String, Object>> byId = new LinkedHashMap<>();
        rows.forEach(r -> byId.put(r.get("id"), r));
        assertThat(byId.get("core")).containsEntry("core", true);
        assertThat(byId.get("banking")).containsEntry("core", false).containsEntry("on", false).containsEntry("reason", "switched off");
    }

    @Test
    void aJavaModuleRaisesOnlyItsOwnNoticesWithTheServicesWords() {
        ModuleNotices notices = Mockito.mock(ModuleNotices.class);
        Notice n = new Notice(41, "eve", Instant.EPOCH, Notice.MODULE, "loads", "loads.failed", null, null, null, null, "loads", null, "loads.failed", "{}");
        Mockito.when(notices.raise("loads", "loads.failed", "eve", Map.of())).thenReturn(Optional.of(n));
        Mockito.when(notices.raise("banking", "loads.failed", "eve", Map.of()))
                .thenThrow(new ModuleNotices.Refused("ACT-403", "the notice kind loads.failed belongs to module loads"));
        ObjectProvider<ModuleNotices> p = AdminContractsTest.<ModuleNotices>none();
        Mockito.when(p.getIfAvailable()).thenReturn(notices);
        var door = new AdminContracts().moduleNoticesDoor(p);
        assertThat(door.forModule("loads").raise("loads.failed", "eve", Map.of())).contains(41L);
        assertThatThrownBy(() -> door.forModule("banking").raise("loads.failed", "eve", Map.of()))
                .isInstanceOfSatisfying(Kernel.Refused.class, r -> {
                    assertThat(r.status()).isEqualTo(403);
                    assertThat(r.code()).isEqualTo("ACT-403");
                });
        ObjectProvider<ModuleNotices> gone = AdminContractsTest.<ModuleNotices>none();
        assertThatThrownBy(() -> new AdminContracts().moduleNoticesDoor(gone).forModule("loads").raise("loads.failed", "eve", Map.of()))
                .isInstanceOfSatisfying(Kernel.Refused.class, r -> assertThat(r.code()).isEqualTo("ACT-503"));
    }
}
