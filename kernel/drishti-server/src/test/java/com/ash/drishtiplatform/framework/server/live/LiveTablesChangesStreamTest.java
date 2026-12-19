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
import com.ash.drishtiplatform.rachana.live.LiveTables;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The live-table change stream ({@code /api/v1/rdp/changes}) as readers meet it: a reader that stops reading never delays another
 * (back-pressure, i12 live data L0), two readers with different row rules each get only their own rows (session isolation), and a
 * reader that goes releases its subscription.
 */
@Tag("kernel")
@Timeout(value = 120, unit = TimeUnit.SECONDS)
class LiveTablesChangesStreamTest {

    /** Writes of a request marked {@code X-Slow} block while {@link #stall} is held: a reader whose connection has stopped draining. */
    static final class Stalling extends OncePerRequestFilter {
        final CountDownLatch stall = new CountDownLatch(1);
        volatile boolean armed;

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws java.io.IOException, jakarta.servlet.ServletException {
            chain.doFilter(request, request.getHeader("X-Slow") == null ? response : new HttpServletResponseWrapper(response) {
                @Override
                public ServletOutputStream getOutputStream() throws IOException {
                    ServletOutputStream real = super.getOutputStream();
                    return new ServletOutputStream() {
                        public boolean isReady() { return real.isReady(); }
                        public void setWriteListener(WriteListener l) { real.setWriteListener(l); }
                        public void write(int b) throws IOException { hold(); real.write(b); }
                        public void write(byte[] b, int off, int len) throws IOException { hold(); real.write(b, off, len); }
                        public void flush() throws IOException { real.flush(); }
                        private void hold() throws IOException {
                            if (armed) {
                                try {
                                    stall.await();
                                } catch (InterruptedException e) {
                                    Thread.currentThread().interrupt();
                                    throw new IOException(e);
                                }
                            }
                        }
                    };
                }
            });
        }
    }

    private static String text(MvcResult r) {
        try {
            return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    @Test
    void aSlowReaderDoesNotDelayAnotherReader() throws Exception {
        LiveTablesAdapterTest.Bindings b = new LiveTablesAdapterTest.Bindings();
        b.docs.add(LiveTablesAdapterTest.trade("T0", 1, "B0", null));
        LiveTables lt = LiveArrowChannelTest.engine(b);
        LiveTablesController c = new LiveTablesController(lt, null, null, null, b, LiveArrowChannelTest.JSON);
        Stalling stalling = new Stalling();
        MockMvc mvc = MockMvcBuilders.standaloneSetup(c).addFilters(stalling).build();
        Principal who = LiveArrowChannelTest.MASKED;
        Map<String, Object> at = lt.version("trade", who);
        String after = at.get("epoch") + ":" + at.get("seq");
        MvcResult slow = mvc.perform(get("/api/v1/rdp/changes").param("table", "trade").param("after", after).header("X-Slow", "1")
                .header("Accept", "text/event-stream").requestAttr(Principal.ATTRIBUTE, who)).andReturn();
        MvcResult fast = mvc.perform(get("/api/v1/rdp/changes").param("table", "trade").param("after", after)
                .header("Accept", "text/event-stream").requestAttr(Principal.ATTRIBUTE, who)).andReturn();
        stalling.armed = true;                                          // from now on the slow reader's connection takes nothing
        Thread writer = new Thread(() -> {
            for (int v = 2; v <= 2_001; v++) {
                b.live(LiveTablesAdapterTest.trade("T0", v, "B0", null));
            }
        }, "l0-writer");
        writer.setDaemon(true);
        writer.start();
        try {
            writer.join(10_000);
            assertThat(writer.isAlive()).as("the source is never held up by a reader that stopped reading").isFalse();
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
            while (System.nanoTime() < end && !text(fast).contains("\"VERSION\":2001")) {
                Thread.sleep(10);
            }
            assertThat(text(fast)).as("the other reader has the newest version within a second of the last write").contains("\"VERSION\":2001");
            assertThat(text(slow)).isNotNull();
        } finally {
            stalling.stall.countDown();
            lt.close();
        }
    }

    @Test
    void twoUsersWithDifferentRowRulesSeeOnlyTheirRows() throws Exception {
        LiveTablesAdapterTest.Bindings b = LiveIsolationTest.trades(false);
        LiveTables lt = LiveIsolationTest.engine(b);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new LiveTablesController(lt, null, null, null, b, LiveArrowChannelTest.JSON)).build();
        MvcResult ann = mvc.perform(get("/api/v1/rdp/changes").param("table", "trade").header("Accept", "text/event-stream")
                .requestAttr(Principal.ATTRIBUTE, LiveIsolationTest.ANN)).andReturn();
        MvcResult bob = mvc.perform(get("/api/v1/rdp/changes").param("table", "trade").header("Accept", "text/event-stream")
                .requestAttr(Principal.ATTRIBUTE, LiveIsolationTest.BOB)).andReturn();
        b.live(LiveIsolationTest.trade("T5", "EUR", "RATES"));
        b.live(LiveIsolationTest.trade("T6", "EUR", "FX"));
        LiveArrowChannelTest.await(() -> text(ann).contains("T6") && text(bob).contains("T5"));
        assertThat(text(ann)).contains("T6").doesNotContain("T5").doesNotContain("RATES");
        assertThat(text(bob)).contains("T5").doesNotContain("T6").doesNotContain("\"FX\"");
        lt.close();
    }

    @Test
    void aClosedReaderReleasesItsSubscription() throws Exception {
        LiveTablesAdapterTest.Bindings b = new LiveTablesAdapterTest.Bindings();
        b.docs.add(LiveTablesAdapterTest.trade("T0", 1, "B0", null));
        LiveTables lt = LiveArrowChannelTest.engine(b);
        LiveTablesController c = new LiveTablesController(lt, null, null, null, b, LiveArrowChannelTest.JSON);
        c.heartbeatMs(30);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(c).build();
        Principal who = LiveArrowChannelTest.MASKED;
        Map<String, Object> at = lt.version("trade", who);
        MvcResult sse = mvc.perform(get("/api/v1/rdp/changes").param("table", "trade").param("after", at.get("epoch") + ":" + at.get("seq"))
                .header("Accept", "text/event-stream").requestAttr(Principal.ATTRIBUTE, who)).andReturn();
        assertThat(lt.describe().get(0)).containsEntry("readers", 1);
        sse.getRequest().getAsyncContext().complete();                  // the reader has gone
        LiveArrowChannelTest.await(() -> Integer.valueOf(0).equals(lt.describe().get(0).get("readers")));
        assertThat(lt.describe().get(0)).as("a closed reader leaves no subscription").containsEntry("readers", 0);
        lt.close();
    }

    @Test
    void aFullQueueEndsWithAGapFrame() throws Exception {
        LiveTablesAdapterTest.Bindings b = new LiveTablesAdapterTest.Bindings();
        b.docs.add(LiveTablesAdapterTest.trade("T0", 1, "B0", null));
        LiveTables lt = LiveArrowChannelTest.engine(b);
        LiveTablesController c = new LiveTablesController(lt, null, null, null, b, LiveArrowChannelTest.JSON);
        c.queueLimit(20);
        Stalling stalling = new Stalling();
        MockMvc mvc = MockMvcBuilders.standaloneSetup(c).addFilters(stalling).build();
        Principal who = LiveArrowChannelTest.MASKED;
        Map<String, Object> at = lt.version("trade", who);
        MvcResult slow = mvc.perform(get("/api/v1/rdp/changes").param("table", "trade").param("after", at.get("epoch") + ":" + at.get("seq"))
                .header("X-Slow", "1").header("Accept", "text/event-stream").requestAttr(Principal.ATTRIBUTE, who)).andReturn();
        stalling.armed = true;
        for (int v = 2; v <= 500; v++) {
            b.live(LiveTablesAdapterTest.trade("T" + v, 1, "B0", null));       // a new row each: nothing to merge
            Thread.sleep(1);
        }
        stalling.stall.countDown();                                     // the reader reads again
        LiveArrowChannelTest.await(() -> text(slow).contains("gap"));
        assertThat(text(slow)).as("the reader that fell behind is told the gap, and ends").contains("gap");
        LiveArrowChannelTest.await(() -> Integer.valueOf(0).equals(lt.describe().get(0).get("readers")));
        assertThat(lt.describe().get(0)).as("its subscription is given back").containsEntry("readers", 0);
        lt.close();
    }

    @Test
    void conflationKeepsTheNewestVersionPerKey() throws Exception {
        LiveTablesAdapterTest.Bindings b = new LiveTablesAdapterTest.Bindings();
        b.docs.add(LiveTablesAdapterTest.trade("T0", 1, "B0", null));
        LiveTables lt = LiveArrowChannelTest.engine(b);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new LiveTablesController(lt, null, null, null, b, LiveArrowChannelTest.JSON)).build();
        Principal who = LiveArrowChannelTest.MASKED;
        Map<String, Object> at = lt.version("trade", who);
        MvcResult sse = mvc.perform(get("/api/v1/rdp/changes").param("table", "trade").param("after", at.get("epoch") + ":" + at.get("seq"))
                .param("everyMs", "250").header("Accept", "text/event-stream").requestAttr(Principal.ATTRIBUTE, who)).andReturn();
        for (int v = 2; v <= 51; v++) {                                 // 50 versions of one key, well inside one interval
            b.live(LiveTablesAdapterTest.trade("T0", v, "B0", null));
        }
        LiveArrowChannelTest.await(() -> text(sse).contains("\"VERSION\":51"));
        assertThat(text(sse)).as("the newest version arrives").contains("\"VERSION\":51");
        int told = text(sse).split("\"VERSION\":", -1).length - 1;
        assertThat(told).as("conflated: %d of 50 versions were pushed", told).isLessThanOrEqualTo(5);
        lt.close();
    }

    @Test
    void aLiveTableStreamTakesAndReturnsASlot() throws Exception {
        LiveTablesAdapterTest.Bindings b = new LiveTablesAdapterTest.Bindings();
        b.docs.add(LiveTablesAdapterTest.trade("T0", 1, "B0", null));
        LiveTables lt = LiveArrowChannelTest.engine(b);
        LiveTablesController c = new LiveTablesController(lt, null, null, null, b, LiveArrowChannelTest.JSON);
        com.ash.drishtiplatform.framework.engine.live.LiveStreamSlots slots = new com.ash.drishtiplatform.framework.engine.live.LiveStreamSlots(
                new com.ash.drishtiplatform.framework.engine.live.LiveProperties(null, null, 5, null, null, 2));
        c.streamSlots(slots);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(c).build();
        Principal who = LiveArrowChannelTest.MASKED;
        Map<String, Object> at = lt.version("trade", who);
        String after = at.get("epoch") + ":" + at.get("seq");
        MvcResult one = mvc.perform(get("/api/v1/rdp/changes").param("table", "trade").param("after", after).header("Accept", "text/event-stream")
                .requestAttr(Principal.ATTRIBUTE, who)).andReturn();
        mvc.perform(get("/api/v1/rdp/changes").param("table", "trade").param("after", after).header("Accept", "text/event-stream")
                .requestAttr(Principal.ATTRIBUTE, who)).andReturn();
        assertThat(slots.open()).as("each open change stream holds a slot").isEqualTo(2);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> mvc.perform(get("/api/v1/rdp/changes").param("table", "trade").param("after", after)
                .header("Accept", "text/event-stream").requestAttr(Principal.ATTRIBUTE, who)))
                .hasRootCauseInstanceOf(com.ash.drishtiplatform.api.error.DrishtiException.class);
        assertThat(slots.open()).as("a refused stream holds nothing").isEqualTo(2);
        one.getRequest().getAsyncContext().complete();                  // one reader goes: its slot comes back
        LiveArrowChannelTest.await(() -> slots.open() == 1);
        assertThat(slots.open()).isEqualTo(1);
        lt.close();
    }
}
