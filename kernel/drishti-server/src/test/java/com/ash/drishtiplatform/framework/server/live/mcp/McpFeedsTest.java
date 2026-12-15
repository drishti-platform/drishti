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
package com.ash.drishtiplatform.framework.server.live.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.ai.api.CallContext;
import com.ash.drishtiplatform.ai.api.LlmException;
import com.ash.drishtiplatform.ai.api.McpClient;
import com.ash.drishtiplatform.ai.api.McpGateway;
import com.ash.drishtiplatform.ai.api.McpRegistry;
import com.ash.drishtiplatform.ai.api.McpServerConfig;
import com.ash.drishtiplatform.ai.api.McpTypes;
import com.ash.drishtiplatform.rachana.live.spi.LiveStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.Mockito;

/**
 * The MCP feeds of the live tables, no network: the {@code streams:} mapping read from a server file's flat settings, every way a feed is off (never an
 * error, always its words), the cap of feeds per server, the host's own identity on every call, one upstream subscription shared by the readers and
 * closed after the linger, and a feed followed end to end through a fake gateway (rows, a change, a deletion, the state).
 */
@Tag("kernel")
@Timeout(value = 60, unit = TimeUnit.SECONDS)
class McpFeedsTest {

    private static final List<String> KEY = List.of("symbol");
    private static final List<String> COLS = List.of("symbol", "last");
    private final List<ScheduledExecutorService> pools = new ArrayList<>();

    @AfterEach
    void stop() {
        pools.forEach(ScheduledExecutorService::shutdownNow);
    }

    /** The flat settings the registry keeps of a server file with a streams mapping. */
    static Map<String, String> settings(String enabled, String... tables) {
        Map<String, String> m = new LinkedHashMap<>();
        if (enabled != null) {
            m.put("streams.enabled", enabled);
        }
        m.put("streams.allowed-tools.0", "fx_quotes_stream");
        m.put("streams.allowed-tools.1", "rates_stream");
        m.put("streams.max-feeds", "2");
        m.put("streams.poll", "250ms");
        m.put("streams.linger", "100ms");
        for (String t : tables) {
            m.put("streams.tables." + t + ".tool", t.startsWith("rates") ? "rates_stream" : t.startsWith("other") ? "other_stream" : "fx_quotes_stream");
            m.put("streams.tables." + t + ".arguments.book", "G10");
        }
        return m;
    }

    /** A gateway with one server file; every call is recorded and answered by the script. */
    static final class FakeGateway implements McpGateway {
        final List<String> calls = new CopyOnWriteArrayList<>();
        final List<CallContext> contexts = new CopyOnWriteArrayList<>();
        final McpRegistry registry = Mockito.mock(McpRegistry.class);
        volatile Supplier<String> answer = () -> "{}";
        volatile LlmException refuse;

        FakeGateway(Map<String, String> settings, List<String> allowedTools) {
            McpServerConfig c = new McpServerConfig("sajha", "streamable-http", true, "https://sajha.example", Map.of(), null, allowedTools, settings);
            Mockito.when(registry.entries()).thenReturn(List.of(new McpRegistry.Entry(c, Mockito.mock(McpClient.class), null, null)));
        }

        @Override
        public McpRegistry registry() {
            return registry;
        }

        @Override
        public List<McpTypes.Tool> tools(CallContext ctx, String server) {
            return List.of();
        }

        @Override
        public McpTypes.Result callTool(CallContext ctx, String server, String tool, Map<String, Object> args) {
            if (refuse != null) {
                throw refuse;
            }
            contexts.add(ctx);
            calls.add(tool + " " + args.get("mode") + (args.containsKey("book") ? " book=" + args.get("book") : ""));
            return new McpTypes.Result(answer.get(), false);
        }

        @Override
        public String readResource(CallContext ctx, String server, String uri) {
            return "";
        }
    }

    private McpFeeds feeds(FakeGateway g, boolean on) {
        ScheduledExecutorService s = Executors.newScheduledThreadPool(2);
        pools.add(s);
        return new McpFeeds(() -> g, on, () -> System.nanoTime() / 1e9, s);
    }

    private static void until(BooleanSupplier c) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!c.getAsBoolean() && System.nanoTime() < end) {
            Thread.sleep(20);
        }
        assertThat(c.getAsBoolean()).isTrue();
    }

    @Test
    void theStreamsMappingIsReadFromTheServerFilesSettings() {
        McpFeeds.Streams s = McpFeeds.streamsOf(settings("true", "fx-quotes", "rates"));
        assertThat(s.enabled()).isTrue();
        assertThat(s.allowedTools()).containsExactlyInAnyOrder("fx_quotes_stream", "rates_stream");
        assertThat(s.maxFeeds()).isEqualTo(2);
        assertThat(s.poll()).isEqualTo(0.25);
        assertThat(s.linger()).isEqualTo(0.1);
        assertThat(s.tables().keySet()).containsExactly("fx-quotes", "rates");
        assertThat(s.tables().get("fx-quotes").tool()).isEqualTo("fx_quotes_stream");
        assertThat(s.tables().get("fx-quotes").arguments()).isEqualTo(Map.of("book", "G10"));
        McpFeeds.Streams none = McpFeeds.streamsOf(Map.of());
        assertThat(none.enabled()).isFalse();
        assertThat(none.allowedTools()).isEmpty();
        assertThat(none.maxFeeds()).isEqualTo(8);
        assertThat(none.poll()).isEqualTo(2.0);
        assertThat(none.linger()).isEqualTo(60.0);
        assertThat(McpFeeds.seconds("2m", 1)).isEqualTo(120.0);
        assertThat(McpFeeds.seconds("garbage", 7)).isEqualTo(7.0);
    }

    @Test
    void nestedArgumentsAndListsAreRebuiltFromTheFlatKeys() {
        Map<String, String> m = new LinkedHashMap<>(settings("true", "fx-quotes"));
        m.put("streams.tables.fx-quotes.arguments.filter.region", "EU");
        m.put("streams.tables.fx-quotes.arguments.pairs.0", "EURUSD");
        m.put("streams.tables.fx-quotes.arguments.pairs.1", "GBPUSD");
        assertThat(McpFeeds.streamsOf(m).tables().get("fx-quotes").arguments())
                .isEqualTo(Map.of("book", "G10", "filter", Map.of("region", "EU"), "pairs", List.of("EURUSD", "GBPUSD")));
    }

    @Test
    void aSourceIsAnMcpFeedOnlyByItsPrefix() {
        assertThat(McpFeeds.names("mcp:fx-quotes")).isTrue();
        assertThat(McpFeeds.names("mcp:")).isFalse();
        assertThat(McpFeeds.names("TRADE")).isFalse();
        assertThat(McpFeeds.names(null)).isFalse();
    }

    @Test
    void everyWayAFeedIsOffGivesTheTableNoRowsAndWordsNeverAnError() throws Exception {
        // MCP off: nothing is read, nothing is called
        FakeGateway g = new FakeGateway(settings("true", "fx-quotes"), List.of());
        McpFeeds off = feeds(g, false);
        assertThat(off.feed("mcp:fx-quotes").state()).isEqualTo("off");
        assertThat(off.feed("mcp:fx-quotes").reason()).isEqualTo("MCP is off (drishti.mcp.enabled)");
        List<Object> told = new ArrayList<>();
        assertThat(off.stream("mcp:fx-quotes", KEY, COLS).subscribe(listener(told))).isNotNull();
        assertThat(told).containsExactly("state false off: MCP is off (drishti.mcp.enabled)");
        List<Map<String, Object>> rows = new ArrayList<>();
        off.snapshot("mcp:fx-quotes", KEY, COLS).read(null, rows::add);
        assertThat(rows).isEmpty();
        assertThat(g.calls).isEmpty();
        // streams not enabled (the default), a tool off the list, a name no file declares, a restricted allowed-tools without the read tool
        assertThat(feeds(new FakeGateway(settings(null, "fx-quotes"), List.of()), true).feed("mcp:fx-quotes").reason()).contains("streams.enabled");
        assertThat(feeds(new FakeGateway(settings("true", "other"), List.of()), true).feed("mcp:other").reason()).contains("other_stream is not on the streams.allowed-tools");
        assertThat(feeds(new FakeGateway(settings("true", "fx-quotes"), List.of()), true).feed("mcp:nope").reason()).contains("no MCP server file declares streams.tables.nope");
        assertThat(feeds(new FakeGateway(settings("true", "fx-quotes"), List.of("fx_quotes_stream")), true).feed("mcp:fx-quotes").reason()).contains("sajha_stream_read");
        assertThat(g.calls).isEmpty();
    }

    @Test
    void theCapOfFeedsPerServerLeavesTheNextOneOffInWords() throws Exception {
        FakeGateway g = new FakeGateway(settings("true", "fx-quotes", "fx-two", "fx-three"), List.of());
        g.answer = () -> "{\"stream_id\":\"s\",\"cursor\":\"c\",\"rows\":[],\"total_keys\":0}";
        McpFeeds f = feeds(g, true);
        f.snapshot("mcp:fx-quotes", KEY, COLS).read(null, r -> { });
        f.snapshot("mcp:fx-two", KEY, COLS).read(null, r -> { });
        f.snapshot("mcp:fx-three", KEY, COLS).read(null, r -> { });
        assertThat(f.feed("mcp:fx-three").state()).isEqualTo("off");
        assertThat(f.feed("mcp:fx-three").reason()).contains("at most 2 feeds");
        assertThat(f.feed("mcp:fx-quotes").state()).isEqualTo("live");
        assertThat(f.feeds().keySet()).containsExactly("mcp:fx-quotes", "mcp:fx-two");
    }

    @Test
    void aPolicyRefusalOfTheGatewayIsAnOffFeedNotAFailure() throws Exception {
        FakeGateway g = new FakeGateway(settings("true", "fx-quotes"), List.of());
        g.refuse = new LlmException(LlmException.Kind.POLICY, "MCP server 'sajha' is not open to your roles");
        McpFeeds f = feeds(g, true);
        List<Map<String, Object>> rows = new ArrayList<>();
        f.snapshot("mcp:fx-quotes", KEY, COLS).read(null, rows::add);
        assertThat(rows).isEmpty();
        assertThat(f.feed("mcp:fx-quotes").state()).isEqualTo("off");
        assertThat(f.feed("mcp:fx-quotes").reason()).contains("not open to your roles");
    }

    private static LiveStream.Listener listener(List<Object> told) {
        return new LiveStream.Listener() {
            @Override
            public void upsert(Map<String, Object> row, String position) {
                told.add("upsert " + row.get("symbol") + "=" + row.get("last"));
            }

            @Override
            public void delete(List<Object> key, String position) {
                told.add("delete " + key);
            }

            @Override
            public void gap(String reason) {
                told.add("gap");
            }

            @Override
            public void state(boolean up, String reason) {
                told.add("state " + up + (reason == null ? "" : " " + reason));
            }
        };
    }

    @Test
    void aFeedIsFollowedEndToEndAsTheHostSharedAndClosedAfterTheLinger() throws Exception {
        FakeGateway g = new FakeGateway(settings("true", "fx-quotes"), List.of());
        java.util.concurrent.atomic.AtomicInteger reads = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicBoolean both = new java.util.concurrent.atomic.AtomicBoolean();     // the events wait until both readers are in
        g.answer = () -> {
            String last = g.calls.get(g.calls.size() - 1);
            if (last.startsWith("fx_quotes_stream state")) {
                return "{\"stream_id\":\"s1\",\"cursor\":\"c1\",\"total_keys\":2,\"rows\":[{\"key\":\"EURUSD\",\"seq\":1,\"data\":{\"symbol\":\"EURUSD\",\"last\":1.08}},"
                        + "{\"key\":\"USDJPY\",\"seq\":2,\"data\":{\"symbol\":\"USDJPY\",\"last\":151.2}}]}";
            }
            if (last.startsWith("sajha_stream_read")) {
                return both.get() && reads.incrementAndGet() == 1 ? "{\"cursor\":\"c2\",\"events\":[{\"seq\":3,\"data\":{\"symbol\":\"EURUSD\",\"last\":1.09}},"
                        + "{\"seq\":4,\"tombstone\":true,\"data\":{\"symbol\":\"USDJPY\"}}]}" : "{\"cursor\":\"c3\",\"events\":[]}";
            }
            return "{}";
        };
        McpFeeds f = feeds(g, true);
        List<Object> one = new CopyOnWriteArrayList<>();
        List<Object> two = new CopyOnWriteArrayList<>();
        List<Map<String, Object>> first = new ArrayList<>();
        f.snapshot("mcp:fx-quotes", KEY, COLS).read(null, first::add);
        assertThat(first).extracting(r -> r.get("symbol")).containsExactly("EURUSD", "USDJPY");
        AutoCloseable a = f.stream("mcp:fx-quotes", KEY, COLS).subscribe(listener(one));
        AutoCloseable b = f.stream("mcp:fx-quotes", KEY, COLS).subscribe(listener(two));
        both.set(true);
        until(() -> one.contains("delete [USDJPY]") && two.contains("delete [USDJPY]"));
        assertThat(one).contains("upsert EURUSD=1.09", "state true");
        assertThat(g.calls.stream().filter(c -> c.startsWith("fx_quotes_stream")).count()).as("one upstream subscription for both readers").isEqualTo(1);
        assertThat(g.calls.get(0)).isEqualTo("fx_quotes_stream state book=G10");
        assertThat(g.contexts).allSatisfy(c -> {
            assertThat(c.user()).isEqualTo("mcp-feeds");
            assertThat(c.roles()).containsExactly("mcp-feeds");
            assertThat(c.feature()).isEqualTo("mcp-feeds");
        });
        assertThat(f.feed("mcp:fx-quotes").state()).isEqualTo("live");
        a.close();
        Thread.sleep(250);
        assertThat(g.calls).as("one reader left: still open").noneMatch(c -> c.startsWith("sajha_stream_close"));
        b.close();
        until(() -> g.calls.stream().anyMatch(c -> c.startsWith("sajha_stream_close")));
    }
}
