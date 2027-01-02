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
package com.ash.drishtiplatform.framework.server.modules.host;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.ash.drishtiplatform.api.analytics.preview.PivotProvider;
import com.ash.drishtiplatform.api.analytics.preview.PivotSourceProvider;
import com.ash.drishtiplatform.api.analytics.preview.PivotView;
import com.ash.drishtiplatform.api.analytics.preview.Viewer;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.engines.analytics.cache.StateCache;
import com.ash.drishtiplatform.engines.analytics.core.PivotCore;
import com.ash.drishtiplatform.engines.analytics.rows.RowsProvider;
import com.ash.drishtiplatform.framework.module.runtime.Contributions;
import com.ash.drishtiplatform.framework.module.runtime.LoadedModule;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

/**
 * A module's pivot sources follow the module's entitlement, in one place for every module: a person who may not use the module finds no source
 * of it in the field list, and its source name, fields and values are answered exactly as a name that does not exist. A person who may use
 * it sees what the module offers, unchanged. A server that cannot say who may use the module offers its sources to nobody.
 */
@Tag("kernel")
class ModulePivotSourcesTest {

    private static final String MODULE = "restricted";
    private static final String SOURCE = "restricted-book";
    private static final Principal DESK = new Principal("dana", List.of("desk"), null);
    private static final Principal OUTSIDER = new Principal("omar", List.of("viewer"), null);
    private static final BiPredicate<Principal, String> DESK_ONLY = (p, m) -> !MODULE.equals(m) || p.roles().contains("desk");

    private final List<Runnable> withdrawals = new ArrayList<>();
    private final ModuleCallGuard guard = new ModuleCallGuard(ModuleCallGuard.Settings.defaults());
    private AnnotationConfigApplicationContext child;

    @AfterEach
    void withdraw() {
        withdrawals.forEach(Runnable::run);
        guard.close();
        if (child != null) {
            child.close();
        }
    }

    /** The module's own provider: one source it lists, with a book field and a figure. */
    private static PivotProvider restricted() {
        List<PivotProvider.Field> fields = List.of(new PivotProvider.Field("book", "string", "Book", ""),
                new PivotProvider.Field("pnl", "number", "P&L", ""));
        List<Object[]> rows = List.of(new Object[] {"SECRET-BOOK-A", 10.0}, new Object[] {"SECRET-BOOK-B", 5.0});
        RowsProvider answers = new RowsProvider(SOURCE, "Restricted book", fields, rows);
        return (PivotProvider) java.lang.reflect.Proxy.newProxyInstance(PivotProvider.class.getClassLoader(), new Class<?>[] {PivotProvider.class},
                (proxy, method, args) -> {
                    if ("sources".equals(method.getName())) {
                        return Map.of(SOURCE, "Restricted book");
                    }
                    try {
                        return method.invoke(answers, args);
                    } catch (java.lang.reflect.InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }

    /** Connects a module that contributes the provider through the bridge, with the rule, and gives the pivot engine that reads it. */
    private PivotCore connected(java.util.function.Supplier<BiPredicate<Principal, String>> rule) {
        PivotProvider inner = restricted();
        child = new AnnotationConfigApplicationContext();
        child.registerBean("restrictedPivot", PivotSourceProvider.class, () -> () -> inner);
        child.refresh();
        ModuleBridge bridge = new ModuleBridge(() -> null, () -> null, (m, p) -> Map.of(), () -> null, guard);
        bridge.entitled(rule);
        Contributions contributions = new Contributions();
        LoadedModule m = org.mockito.Mockito.mock(LoadedModule.class);
        org.mockito.Mockito.when(m.id()).thenReturn(MODULE);
        org.mockito.Mockito.when(m.context()).thenReturn(child);
        bridge.connect(m, contributions);
        contributions.of(MODULE).forEach(c -> withdrawals.add(c.withdraw()));
        return new PivotCore(List.of(), StateCache.none(), PivotCore.Settings.defaults());
    }

    private static Viewer as(Principal p) {
        return new Viewer(p.user(), p);
    }

    private static List<Object> listed(PivotCore core, Viewer v) {
        return core.sources(v).stream().map(s -> s.get("source")).toList();
    }

    private static PivotView byBook(String source) {
        return PivotView.parse(Map.of("source", source, "rows", List.of("book"), "values", List.of(Map.of("measure", "sum(pnl)", "as", "P"))));
    }

    /** What the engine says for a call, as (code, words); the same pair for a hidden source and a source that does not exist. */
    private static List<Object> refusal(Function<String, Object> call, String source) {
        DrishtiException e = catchThrowableOfType(DrishtiException.class, () -> call.apply(source));
        assertThat(e).as("refused: " + source).isNotNull();
        return List.of(e.errorCode(), e.getMessage().replace(source, "<source>"));
    }

    @Test
    void aPersonWhoMayNotUseTheModuleFindsItsSourceAbsent() {
        PivotCore core = connected(() -> DESK_ONLY);
        Viewer outsider = as(OUTSIDER);

        assertThat(listed(core, outsider)).doesNotContain(SOURCE);
        for (Function<Viewer, Function<String, Object>> call : List.<Function<Viewer, Function<String, Object>>>of(
                v -> s -> core.catalogue(v, s, null),
                v -> s -> core.query(v, byBook(s)),
                v -> s -> core.drill(v, byBook(s), Map.of("book", "SECRET-BOOK-A"), 0, 10))) {
            assertThat(refusal(call.apply(outsider), SOURCE)).isEqualTo(refusal(call.apply(outsider), "no-such-source"));
        }
    }

    @Test
    void aPersonWhoMayUseTheModuleSeesItUnchanged() {
        Viewer desk = as(DESK);
        PivotCore direct = new PivotCore(List.of(restricted()), StateCache.none(), PivotCore.Settings.defaults());
        Object fields = direct.catalogue(desk, SOURCE, null).get("fields");
        Object cells = direct.query(desk, byBook(SOURCE)).get("cells");

        PivotCore core = connected(() -> DESK_ONLY);
        assertThat(listed(core, desk)).containsExactly(SOURCE);
        assertThat(core.catalogue(desk, SOURCE, null).get("fields")).isEqualTo(fields);
        assertThat(core.query(desk, byBook(SOURCE)).get("cells")).isEqualTo(cells).asString().contains("SECRET-BOOK-A");
    }

    @Test
    void nobodySignedInFindsItAbsent() {
        PivotCore core = connected(() -> DESK_ONLY);
        assertThat(listed(core, Viewer.of("anonymous"))).doesNotContain(SOURCE);
        assertThat(refusal(s -> core.catalogue(Viewer.of("anonymous"), s, null), SOURCE))
                .isEqualTo(refusal(s -> core.catalogue(Viewer.of("anonymous"), s, null), "no-such-source"));
    }

    @Test
    void aServerWithoutTheRuleOffersItToNobody() {
        PivotCore core = connected(() -> null);
        assertThat(listed(core, as(DESK))).doesNotContain(SOURCE);
        assertThat(refusal(s -> core.catalogue(as(DESK), s, null), SOURCE)).isEqualTo(refusal(s -> core.catalogue(as(DESK), s, null), "no-such-source"));
    }
}
