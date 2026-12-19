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
package com.ash.drishtiplatform.framework.server.feeds;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.framework.enginehost.EngineHost;
import com.ash.drishtiplatform.framework.enginehost.HostedEngine;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.RequestClass;
import com.ash.drishtiplatform.api.engine.host.EngineFile;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The hosted-engine branch of {@link ModuleRecompute}: a hosted engine whose id is the name of a {@code functions.yaml} row runs the named asks
 * whose outputs include the kind, and only those; no such ask, a failing ask, or no hosted engine of that name fails in words.
 */
@Tag("kernel")
class ModuleRecomputeHostedTest {

    private static final LocalDate DATE = LocalDate.parse("2026-12-07");

    private static ModuleFeedRefresh.Spec spec(String kind) {
        return new ModuleFeedRefresh.Spec("energy_analytics_py", "Energy analytics", "06:30", "daily", List.of(kind), true,
                List.of(new ModuleFeedRefresh.Engine("price-profile-engine", "energy_analytics.engines:PriceProfile", kind)));
    }

    private static EngineFile.NamedAsk ask(String... outputs) {
        return new EngineFile.NamedAsk(List.of(outputs), Map.of(), Map.of(), "BATCH");
    }

    private static HostedEngine engine(Map<String, EngineFile.NamedAsk> asks) {
        EngineFile file = mock(EngineFile.class);
        when(file.asks()).thenReturn(asks);
        HostedEngine h = mock(HostedEngine.class);
        when(h.id()).thenReturn("price-profile-engine");
        when(h.file()).thenReturn(file);
        return h;
    }

    private static ModuleRecompute recompute(HostedEngine h) {
        EngineHost host = mock(EngineHost.class);
        when(host.engine("price-profile-engine")).thenReturn(Optional.ofNullable(h));
        return new ModuleRecompute(List::of, () -> host);
    }

    @Test
    void theNamedAsksThatAnswerTheKindRunAndNoOthers() throws Exception {
        Map<String, EngineFile.NamedAsk> asks = new LinkedHashMap<>();
        asks.put("profile", ask("price-profile"));
        asks.put("profile-and-mix", ask("price-profile", "mix-share"));
        asks.put("mix", ask("mix-share"));
        HostedEngine h = engine(asks);

        String words = recompute(h).run(spec("price-profile"), DATE, "schedule");

        verify(h).runAsks(List.of("profile", "profile-and-mix"), RequestClass.BATCH);
        assertThat(words).contains("price-profile: price-profile-engine asks [profile, profile-and-mix] ran");
    }

    @Test
    void anEngineWithNoAskThatAnswersTheKindFailsInWords() throws Exception {
        HostedEngine h = engine(Map.of("mix", ask("mix-share")));
        assertThatThrownBy(() -> recompute(h).run(spec("price-profile"), DATE, "admin"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("price-profile-engine has no named ask that answers price-profile");
        verify(h, never()).runAsks(any(), any());
    }

    @Test
    void aFailingAskFailsTheRefreshWithTheEnginesWords() throws Exception {
        HostedEngine h = engine(Map.of("profile", ask("price-profile")));
        when(h.runAsks(eq(List.of("profile")), any())).thenThrow(new EngineException("ENG-1", EngineException.Kind.UNAVAILABLE, "the price source is empty"));
        assertThatThrownBy(() -> recompute(h).run(spec("price-profile"), DATE, "admin"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("price-profile-engine: ").hasMessageContaining("the price source is empty");
    }

    @Test
    void noHostedEngineOfTheRowsNameAndNoConnectorFailsAsNotRunningHere() {
        assertThatThrownBy(() -> recompute(null).run(spec("price-profile"), DATE, "admin"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("price-profile-engine is not running here");
    }

    @Test
    void anEngineTheModuleShipsIsFoundByTheKindItsAskStoresNotByTheRowsName() throws Exception {
        HostedEngine h = engine(Map.of("refresh", ask("price-profile")));
        when(h.descriptor()).thenReturn(mock(com.ash.drishtiplatform.api.engine.Descriptor.class));
        EngineHost host = mock(EngineHost.class);
        when(host.engine("price-profile-engine")).thenReturn(Optional.empty());
        when(host.engines()).thenReturn(List.of(h));

        String words = new ModuleRecompute(List::of, () -> host).run(spec("price-profile"), DATE, "schedule");

        verify(h).runAsks(List.of("refresh"), RequestClass.BATCH);
        assertThat(words).contains("price-profile: price-profile-engine asks [refresh] ran");
    }
}
