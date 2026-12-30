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
package com.ash.drishtiplatform.framework.server.genui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AccessLog;
import com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted;
import com.ash.drishtiplatform.framework.server.genui.sandbox.BundleStore;
import com.ash.drishtiplatform.framework.server.genui.sandbox.CodeCheck;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import com.zaxxer.hikari.HikariDataSource;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * The console screens' two reads ({@link GenUiAppPagesController}): a page's compiled view only of a version the caller may see and a page
 * whose {@code requires} they hold (a draft its author's alone, a proposal its author's and the approvers'); the code report only for the
 * author and the approvers; each read audited with names and hashes, never a script or a file's text. The compile and the view pipeline are
 * stood in for: their own rules are proven in Rachana and the view tests.
 */
@Tag("kernel")
class GenUiAppPagesTest {

    @TempDir static java.nio.file.Path dbDir;
    private static HikariDataSource pool;
    private static int seq;

    static final Principal ANA = GenUiAppStoreTest.ANA;                  // author (cal holds genui:code)
    static final Principal BEN = GenUiAppStoreTest.BEN;                  // approver
    static final Principal RAE = GenUiAppStoreTest.RAE;                  // reader without limits.admin
    static final Principal REX = new Principal("rex", List.of("reader"));
    static final Principal CAL = new Principal("cal", List.of("author"));
    static final Principal COD = GenUiAppStoreTest.COD;
    static final String SCRIPT = "drishti.render(drishti.h('svg', {}));\n";

    private final AtomicLong now = new AtomicLong(1_800_000_000_000L);
    private final List<AccessLog.Event> events = new CopyOnWriteArrayList<>();

    private static synchronized HikariDataSource db() {
        if (pool == null) {
            pool = new HikariDataSource();
            pool.setJdbcUrl("jdbc:sqlite:" + dbDir.resolve("identity.db"));
            pool.setMaximumPoolSize(8);
            pool.addDataSourceProperty("journal_mode", "WAL");
            pool.addDataSourceProperty("busy_timeout", "10000");
            pool.addDataSourceProperty("transaction_mode", "IMMEDIATE");
            new ResourceDatabasePopulator(new ClassPathResource("db/schema-sqlite.sql")).execute(pool);
        }
        return pool;
    }

    @AfterAll
    static void close() {
        if (pool != null) {
            pool.close();
        }
    }

    final GenUiApps.Rights rights = new GenUiApps.Rights() {
        @Override public boolean signInOn() { return true; }
        @Override public boolean mayAuthor(Principal p) { return p.roles().contains("author"); }
        @Override public boolean mayApprove(Principal p) { return p.roles().contains("checker"); }
        @Override public boolean holds(Principal p, String permission) {
            return switch (permission) {
                case "limits.read" -> true;
                case "limits.admin" -> !p.user().equals("rae") && !p.user().equals("rex");
                case GenUiApps.CODE_AUTHOR -> p.user().equals("cal");
                case GenUiApps.CODE_APPROVER -> p.roles().contains("code-approver");
                default -> false;
            };
        }
    };

    List<String> layerWords = List.of("sutra", "code");

    GenUiApps apps() {
        GenUiLayers layers = new GenUiLayers(layerWords, () -> new GenUiLayers.Sandbox(true, null), () -> true);
        GenUiAppCheck check = new GenUiAppCheck(p -> Set.of("limit_use", "limits"), p -> Map.of("limits.propose", Map.of("module", "banking", "contract", "c2")),
                () -> Map.of("bi.report", "k1"), layers, GenUiPromoteTest.COMPILES, GenUiAppFolder.Limits.defaults()).storable(GenUiAppStoreTest.SITE_ROLES);
        return new GenUiApps(db(), now::incrementAndGet, rights, check);
    }

    final List<String> compiledPages = new CopyOnWriteArrayList<>();
    boolean compiles = true;
    final ViewModel model = mock(ViewModel.class);

    @SuppressWarnings("unchecked")
    GenUiAppPagesController controller(GenUiApps apps) {
        GenUiAppCompiler compiler = mock(GenUiAppCompiler.class);
        when(compiler.page(any(), anyString())).thenAnswer(i -> {
            compiledPages.add(i.getArgument(1));
            return compiles ? mock(Sutra.class) : null;
        });
        when(compiler.declarations(any(), anyString())).thenAnswer(i -> compiles
                ? Map.of("curve", Map.of("id", "curve", "kind", "code", "bundle", BundleStore.name(SCRIPT))) : null);
        GenUiBoardView views = mock(GenUiBoardView.class);
        when(views.viewOf(any(), anyString(), any())).thenReturn(model);
        GenUiPromoted promoted = mock(GenUiPromoted.class);
        when(promoted.open(any(), anyString())).thenReturn(Optional.empty());
        CodeCheck check = new CodeCheck() {
            @Override public Result check(String script, Map<String, Object> panel) {
                return new Result(true, BundleStore.name(script), List.of());
            }

            @Override public String version() { return "test-1"; }
        };
        ObjectProvider<CodeCheck> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable(any(Supplier.class))).thenReturn(check);
        return new GenUiAppPagesController(apps, new GenUiAudit(events::add, events::add, () -> Instant.EPOCH), promoted, compiler, views,
                new BundleStore(db(), now::get), provider);
    }

    static synchronized String name() {
        return "pages-" + (++seq);
    }

    static int status(Runnable r) {
        try {
            r.run();
            return 200;
        } catch (GenUiException e) {
            return e.status();
        }
    }

    @Test
    void theViewIsOfAVersionTheCallerMaySeeAndAPageTheyMayRead() {
        GenUiApps apps = apps();
        GenUiAppPagesController c = controller(apps);
        String n = name();
        GenUiApps.Version draft = apps.store(ANA, apps.checker().check(ANA, GenUiAppStoreTest.folder(n, GenUiAppStoreTest.PLAIN), Map.of()), null, "");
        assertThat(c.view(n, "list", draft.hash(), ANA)).as("the author sees their draft").isSameAs(model);
        assertThat(status(() -> c.view(n, "list", draft.hash(), BEN))).as("a draft is its author's alone, even to an approver").isEqualTo(404);
        assertThat(status(() -> c.view(n, "list", null, REX))).as("nothing approved yet").isEqualTo(404);

        apps.propose(ANA, n, draft.hash(), "");
        assertThat(c.view(n, "list", draft.hash(), BEN)).as("an approver reviews a proposal").isSameAs(model);
        assertThat(status(() -> c.view(n, "list", draft.hash(), REX))).as("a reader does not see a proposal").isEqualTo(404);

        apps.approve(BEN, n, draft.hash(), "ok");
        assertThat(c.view(n, "list", null, REX)).as("the approved version by default").isSameAs(model);
        assertThat(status(() -> c.view(n, "detail", null, REX))).as("a page whose requires the reader lacks is unknown").isEqualTo(404);
        assertThat(c.view(n, "detail", null, BEN)).isSameAs(model);
        assertThat(status(() -> c.view(n, "nope", null, REX))).isEqualTo(404);
        assertThat(status(() -> c.view(n, "../x", null, REX))).isEqualTo(404);
        compiles = false;
        assertThat(status(() -> c.view(n, "list", null, REX))).as("a page that does not compile here").isEqualTo(422);
        assertThat(compiledPages).allMatch(f -> f.startsWith("pages/"));

        List<AccessLog.Event> views = events.stream().filter(e -> e.action().equals("genui.app.view")).toList();
        assertThat(views).isNotEmpty().allSatisfy(e -> {
            assertThat(e.kind()).isEqualTo("genui-app");
            assertThat(e.detail()).contains("page=").doesNotContain("panels:").doesNotContain("table: limits").doesNotContain("rachana:");
        });
    }

    @Test
    void aLayerSwitchedOffSinceTheApprovalStopsTheViewOfItsPages() {
        layerWords = List.of("sutra", "elements");                     // review S15 R1 2.3: the view judges the layers at every draw
        GenUiApps apps = apps();
        String n = name();
        GenUiApps.Version v = apps.store(ANA, apps.checker().check(ANA, GenUiAppStoreTest.folder(n, GenUiAppStoreTest.ELEMENTS), Map.of()), null, "");
        apps.propose(ANA, n, v.hash(), "");
        apps.approve(BEN, n, v.hash(), "ok");
        assertThat(controller(apps).view(n, "list", null, REX)).isSameAs(model);
        layerWords = List.of("sutra");
        GenUiAppPagesController off = controller(apps());
        compiledPages.clear();
        assertThatThrownBy(() -> off.view(n, "list", null, REX)).isInstanceOf(GenUiException.class)
                .satisfies(e -> assertThat(((GenUiException) e).code()).isEqualTo("RGK-214")).hasMessageContaining("elements layer is off");
        assertThat(compiledPages).as("refused before any compile").isEmpty();
        assertThat(off.view(n, "detail", null, BEN)).as("a page of the same version without element panels is still drawn").isSameAs(model);
        assertThat(events.stream().filter(e -> e.action().equals("genui.app.view")).map(AccessLog.Event::detail)).anyMatch(d -> d.contains("verdict=RGK-214"));
    }

    @Test
    void theCodeReportIsForTheAuthorAndTheApproversOnlyAndAuditsNoScript() {
        GenUiApps apps = apps();
        GenUiAppPagesController c = controller(apps);
        String bundle = BundleStore.name(SCRIPT);
        new BundleStore(db(), now::get).put(SCRIPT, "0".repeat(64), "test-1", "cal");
        String n = name();
        String page = GenUiAppStoreTest.CODE.replace("\"curve@5f1c\"", "\"" + bundle + "\"");
        GenUiApps.Version v = apps.store(CAL, apps.checker().check(CAL, GenUiAppStoreTest.folder(n, page), Map.of()), null, "");

        Map<String, Object> mine = c.code(n, v.hash(), CAL);
        assertThat(mine).containsEntry("version", v.hash());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> panels = (List<Map<String, Object>>) mine.get("panels");
        assertThat(panels).singleElement().satisfies(p -> {
            assertThat(p).containsEntry("file", "pages/" + n + "-list.sutra.yaml").containsEntry("panel", "curve").containsEntry("script", SCRIPT);
            assertThat(p.get("report").toString()).contains("ok=true").contains("checker=test-1");
        });
        assertThat(status(() -> c.code(n, v.hash(), BEN))).as("a draft: the author's alone").isEqualTo(404);
        apps.propose(CAL, n, v.hash(), "");
        assertThat(c.code(n, v.hash(), BEN).get("panels")).as("an approver reviews the code of a proposal").asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST).hasSize(1);
        apps.approve(COD, n, v.hash(), "ok");
        assertThat(status(() -> c.code(n, v.hash(), REX))).as("a reader of the approved version is not a reviewer of its code").isEqualTo(404);
        assertThat(c.code(n, v.hash(), CAL).get("panels")).as("its author still").asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST).hasSize(1);

        compiles = false;
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> refused = (List<Map<String, Object>>) c.code(n, v.hash(), CAL).get("panels");
        assertThat(refused.get(0).get("report").toString()).contains("ok=false").contains("RGK-172");

        List<AccessLog.Event> code = events.stream().filter(e -> e.action().equals("genui.app.code")).toList();
        assertThat(code).isNotEmpty().allSatisfy(e -> assertThat(e.detail()).contains("version=" + v.hash()).doesNotContain("drishti.render").doesNotContain("svg"));
        assertThat(new ArrayList<>(events)).noneMatch(e -> e.detail() != null && e.detail().contains("drishti.render"));
    }
}
