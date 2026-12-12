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
package com.ash.drishtiplatform.framework.server.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.rachana.live.LiveTables;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.Mockito;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * The live stream carries the stale mark (i10b, one live path): when the source of the table is past its stale-after the stream says
 * {@code event: stale} with {@code staleSince} (epoch ms, the registry's own {@code staleSince}, the one the answers' marks use), and
 * {@code staleSince: null} when it is fresh again. A healthy stream carries none.
 */
@Tag("kernel")
@Timeout(value = 60, unit = TimeUnit.SECONDS)
class LiveStaleStreamTest {

    @Test
    void theStreamSaysSinceWhenTheSourceIsStaleAndClearsItWhenFresh() throws Exception {
        LiveTablesAdapterTest.Bindings b = new LiveTablesAdapterTest.Bindings();
        b.docs.add(LiveTablesAdapterTest.trade("T0", 1, "B0", null));
        LiveTables lt = LiveArrowChannelTest.engine(b);
        LiveTablesController c = new LiveTablesController(lt, null, null, null, b, LiveArrowChannelTest.JSON);
        c.heartbeatMs(30);
        Instant since = Instant.parse("2026-12-12T06:00:00Z");
        AtomicReference<Optional<Instant>> source = new AtomicReference<>(Optional.of(since));
        SourceRegistry registry = Mockito.mock(SourceRegistry.class);
        Mockito.when(registry.staleSince(Mockito.anyString())).thenAnswer(i -> source.get());
        c.staleSource(registry);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(c).build();
        Principal who = LiveArrowChannelTest.MASKED;
        Map<String, Object> at = lt.version("trade", who);
        MvcResult sse = mvc.perform(get("/api/v1/rdp/changes").param("table", "trade").param("after", at.get("epoch") + ":" + at.get("seq"))
                .header("Accept", "text/event-stream").requestAttr(Principal.ATTRIBUTE, who)).andReturn();
        LiveArrowChannelTest.await(() -> text(sse).contains("event:stale"));
        assertThat(text(sse)).contains("\"staleSince\":" + since.toEpochMilli());
        source.set(Optional.empty());
        LiveArrowChannelTest.await(() -> text(sse).contains("\"staleSince\":null"));
        assertThat(text(sse).split("event:stale", -1)).as("said once when stale, once when fresh: only changes are told").hasSize(3);
    }

    @Test
    void aStreamWithNoRegistryOrAFreshSourceSaysNothing() throws Exception {
        LiveTablesAdapterTest.Bindings b = new LiveTablesAdapterTest.Bindings();
        b.docs.add(LiveTablesAdapterTest.trade("T0", 1, "B0", null));
        LiveTables lt = LiveArrowChannelTest.engine(b);
        LiveTablesController c = new LiveTablesController(lt, null, null, null, b, LiveArrowChannelTest.JSON);
        c.heartbeatMs(30);
        SourceRegistry registry = Mockito.mock(SourceRegistry.class);
        Mockito.when(registry.staleSince(Mockito.anyString())).thenReturn(Optional.empty());
        c.staleSource(registry);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(c).build();
        Principal who = LiveArrowChannelTest.MASKED;
        Map<String, Object> at = lt.version("trade", who);
        MvcResult sse = mvc.perform(get("/api/v1/rdp/changes").param("table", "trade").param("after", at.get("epoch") + ":" + at.get("seq"))
                .header("Accept", "text/event-stream").requestAttr(Principal.ATTRIBUTE, who)).andReturn();
        Thread.sleep(300);
        assertThat(text(sse)).doesNotContain("event:stale");
    }

    private static String text(MvcResult r) {
        try {
            return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }
}
