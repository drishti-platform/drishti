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

import com.ash.drishtiplatform.ai.api.CallContext;
import com.ash.drishtiplatform.ai.api.LlmException;
import com.ash.drishtiplatform.ai.api.McpGateway;
import com.ash.drishtiplatform.ai.api.McpRegistry;
import com.ash.drishtiplatform.ai.api.McpServerConfig;
import com.ash.drishtiplatform.ai.api.McpTypes;
import com.ash.drishtiplatform.rachana.live.spi.LiveStream;
import com.ash.drishtiplatform.rachana.live.spi.SnapshotSource;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.function.DoubleSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The MCP feeds of the host's live tables: reads the {@code streams:} mapping of each MCP server file (the files the Drishti AI registry reads from
 * {@code drishti.mcp.dir}, never a second file), and gives a live table whose declaration names {@code snapshot: mcp:<table>} and
 * {@code stream: mcp:<table>} its {@link SnapshotSource} and {@link LiveStream}: a third source behind the same SPI as the Kafka and kind feeds.
 *
 * <pre>
 * streams:
 *   enabled: false            # default; while false no stream tool is called
 *   allowed-tools: []         # exact tool names; empty = none
 *   max-feeds: 8              # live tables fed from this server at once
 *   poll: 2s                  # read interval
 *   linger: 60s               # a feed with no reader closes after this
 *   tables:                   # live table feed name -> {tool, arguments}
 *     fx-quotes: { tool: fx_quotes_stream, arguments: { book: G10 } }
 * </pre>
 *
 * <p>Off by default and never an error: MCP off ({@code drishti.mcp.enabled=false}), a server that is not there or not available, streams not
 * enabled, a tool not on the allow-list or more feeds than {@code max-feeds} each leave the table declared, empty, with
 * {@link #feed} {@code off} and the reason in words. The calls are the host's, as the user {@value #HOST_USER} with the role and the feature of
 * the same name (the gateway's policy and audit see exactly that; a server that restricts roles or features names it), never a person's token. One
 * upstream subscription per table, shared by every reader: nothing per person is held here (the readers' views, row rules and masks are the live
 * tables' own). Drishti kinds never go through an MCP server: a table of a kind is read from the kinds, not from here.
 */
public final class McpFeeds implements AutoCloseable {

    /** The prefix of the source a declaration names for an MCP feed: {@code snapshot: mcp:fx-quotes}. */
    public static final String PREFIX = "mcp:";
    /** The identity of the host's own calls: the gateway's user, its one role and its one feature. */
    public static final String HOST_USER = "mcp-feeds";
    /** The host's context for a call (audited as the host; the gateway's role and feature policy decide on it). */
    public static final CallContext HOST = new CallContext(HOST_USER, Set.of(HOST_USER), HOST_USER);

    private static final ObjectMapper JSON = new ObjectMapper();

    /** One feed of a server file: the tool and its fixed arguments (text). */
    public record Table(String tool, Map<String, Object> arguments) {}

    /** The {@code streams:} mapping of one server file. */
    public record Streams(boolean enabled, Set<String> allowedTools, int maxFeeds, double poll, double linger, Map<String, Table> tables) {}

    private final Supplier<McpGateway> gateway;
    private final boolean mcpEnabled;
    private final DoubleSupplier clock;
    private final ScheduledExecutorService scheduler;
    private final McpLiveStream.Waiters waiters = new McpLiveStream.Waiters(4);
    private final Map<String, Opened> opened = new LinkedHashMap<>();

    private record Opened(String signature, String server, McpLiveStream stream) {}

    public McpFeeds(Supplier<McpGateway> gateway, boolean mcpEnabled) {
        this(gateway, mcpEnabled, () -> System.currentTimeMillis() / 1000.0, daemons());
    }

    McpFeeds(Supplier<McpGateway> gateway, boolean mcpEnabled, DoubleSupplier clock, ScheduledExecutorService scheduler) {
        this.gateway = gateway;
        this.mcpEnabled = mcpEnabled;
        this.clock = clock;
        this.scheduler = scheduler;
    }

    private static ScheduledExecutorService daemons() {
        ScheduledThreadPoolExecutor s = new ScheduledThreadPoolExecutor(6, r -> {
            Thread t = new Thread(r, "drishti-mcp-feeds");
            t.setDaemon(true);
            return t;
        });
        s.setRemoveOnCancelPolicy(true);
        return s;
    }

    /** Whether a declaration's {@code snapshot:} or {@code stream:} names an MCP feed. */
    public static boolean names(String source) {
        return source != null && source.startsWith(PREFIX) && source.length() > PREFIX.length();
    }

    // ---- the configuration ---------------------------------------------------------------------------------------------------------

    /** The {@code streams:} mapping of a server file, from the flat settings the registry keeps ({@code streams.tables.<name>.tool}, ...). */
    public static Streams streamsOf(Map<String, String> settings) {
        Set<String> allowed = new java.util.LinkedHashSet<>();
        Map<String, Table> tables = new TreeMap<>();
        for (Map.Entry<String, String> e : settings.entrySet()) {
            String k = e.getKey();
            if (k.startsWith("streams.allowed-tools.")) {
                allowed.add(e.getValue().strip());
            } else if (k.startsWith("streams.tables.") && k.endsWith(".tool") && !k.contains(".arguments.")) {   // an argument named "tool" is an argument
                String name = k.substring("streams.tables.".length(), k.length() - ".tool".length());
                tables.put(name, new Table(e.getValue().strip(), arguments(settings, "streams.tables." + name + ".arguments.")));
            }
        }
        return new Streams("true".equalsIgnoreCase(settings.getOrDefault("streams.enabled", "false").strip()), Set.copyOf(allowed),
                integer(settings.get("streams.max-feeds"), 8), seconds(settings.get("streams.poll"), 2.0), seconds(settings.get("streams.linger"), 60.0), tables);
    }

    private static int integer(String s, int dflt) {
        try {
            return s == null || s.isBlank() ? dflt : Math.max(0, Integer.parseInt(s.strip()));
        } catch (NumberFormatException e) {
            return dflt;
        }
    }

    /** A duration in seconds: {@code 500ms}, {@code 2s}, {@code 1m}, {@code 1h}, or a plain number of seconds. */
    static double seconds(String s, double dflt) {
        if (s == null || s.isBlank()) {
            return dflt;
        }
        String t = s.strip().toLowerCase(Locale.ROOT);
        try {
            if (t.endsWith("ms")) {
                return Double.parseDouble(t.substring(0, t.length() - 2)) / 1000.0;
            }
            if (t.endsWith("s")) {
                return Double.parseDouble(t.substring(0, t.length() - 1));
            }
            if (t.endsWith("m")) {
                return Double.parseDouble(t.substring(0, t.length() - 1)) * 60.0;
            }
            if (t.endsWith("h")) {
                return Double.parseDouble(t.substring(0, t.length() - 1)) * 3600.0;
            }
            return Double.parseDouble(t);
        } catch (NumberFormatException e) {
            return dflt;
        }
    }

    /** The arguments under a prefix as nested maps (a mapping whose keys are 0..n-1 is a list); every value is the text the file holds. */
    private static Map<String, Object> arguments(Map<String, String> settings, String prefix) {
        Map<String, Object> root = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : new TreeMap<>(settings).entrySet()) {
            if (!e.getKey().startsWith(prefix)) {
                continue;
            }
            String[] path = e.getKey().substring(prefix.length()).split("\\.");
            Map<String, Object> at = root;
            for (int i = 0; i < path.length - 1; i++) {
                Object next = at.get(path[i]);
                if (!(next instanceof Map)) {
                    next = new LinkedHashMap<String, Object>();
                    at.put(path[i], next);
                }
                @SuppressWarnings("unchecked")
                Map<String, Object> m = (Map<String, Object>) next;
                at = m;
            }
            at.put(path[path.length - 1], e.getValue());
        }
        return lists(root);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> lists(Map<String, Object> m) {
        for (Map.Entry<String, Object> e : m.entrySet()) {
            if (e.getValue() instanceof Map<?, ?> inner) {
                Map<String, Object> deeper = lists((Map<String, Object>) inner);
                boolean seq = !deeper.isEmpty();
                for (int i = 0; i < deeper.size() && seq; i++) {
                    seq = deeper.containsKey(String.valueOf(i));
                }
                e.setValue(seq ? new ArrayList<>(deeper.values()) : deeper);
            }
        }
        return m;
    }

    // ---- the sources ---------------------------------------------------------------------------------------------------------------

    /** The state view of the feed a declaration names ({@code mcp:<table>}), or an empty source when the feed is off. */
    public SnapshotSource snapshot(String source, List<String> key, List<String> columns) {
        McpLiveStream s = open(source, key, columns);
        return s == null ? new Off.Snapshot() : new McpSnapshotSource(s);
    }

    /** The stream of the feed a declaration names ({@code mcp:<table>}), or one that says why the feed is off. */
    public LiveStream stream(String source, List<String> key, List<String> columns) {
        McpLiveStream s = open(source, key, columns);
        return s == null ? new Off.Stream(why(source)) : s;
    }

    /** Whether an MCP server file of this host declares the feed (false while MCP is off: no file is read then). */
    public synchronized boolean declares(String source) {
        if (!mcpEnabled || !names(source)) {
            return false;
        }
        McpGateway g = gateway.get();
        McpRegistry reg = g == null ? null : g.registry();
        String name = source.substring(PREFIX.length());
        return reg != null && reg.entries().stream().anyMatch(e -> streamsOf(e.config().settings()).tables().containsKey(name));
    }

    /** The state of the feed a declaration names, for a page: never null; {@code off} with its reason when the feed cannot run. */
    public McpLiveStream.Feed feed(String source) {
        synchronized (this) {
            Opened o = opened.get(source);
            if (o != null) {
                return o.stream().feed();
            }
        }
        String off = why(source);
        return off == null ? new McpLiveStream.Feed("waiting", 0, "not opened yet") : new McpLiveStream.Feed("off", 0, off);
    }

    /** The state of every feed this host has opened, by source name. */
    public synchronized Map<String, McpLiveStream.Feed> feeds() {
        Map<String, McpLiveStream.Feed> out = new TreeMap<>();
        opened.forEach((k, v) -> out.put(k, v.stream().feed()));
        return out;
    }

    /** The feeds this host opened that are closed with no reader (nothing is wrong with them). */
    public synchronized Set<String> idleFeeds() {
        Set<String> out = new java.util.TreeSet<>();
        opened.forEach((k, v) -> {
            if (v.stream().idle()) {
                out.add(k);
            }
        });
        return out;
    }

    private final Map<String, String> reasons = new java.util.concurrent.ConcurrentHashMap<>();

    private synchronized String why(String source) {
        Found f = find(source);
        return f.off != null ? f.off : reasons.get(source);
    }

    private synchronized McpLiveStream open(String source, List<String> key, List<String> columns) {
        Found f = find(source);
        if (f.off != null) {
            reasons.put(source, f.off);
            stopLater(closeOf(source));
            return null;
        }
        String signature = f.server + "|" + f.table.tool() + "|" + new TreeMap<>(f.table.arguments()) + "|" + key + "|" + columns + "|" + f.streams.poll() + "|" + f.streams.linger() + "|" + f.waitMs();
        Opened o = opened.get(source);
        if (o != null && o.signature().equals(signature)) {
            return o.stream();
        }
        stopLater(closeOf(source));
        long onServer = opened.values().stream().filter(x -> x.server().equals(f.server)).count();
        if (onServer >= f.streams.maxFeeds()) {
            reasons.put(source, "the host follows at most " + f.streams.maxFeeds() + " feeds from MCP server " + f.server + " (streams.max-feeds)");
            return null;
        }
        reasons.remove(source);
        McpLiveStream s = new McpLiveStream(new GatewayTools(gateway, f.server), McpLiveStream.Config.of(f.table.tool(), f.table.arguments(), key, columns,
                f.streams.poll(), f.streams.linger(), f.waitMs()), waiters, clock, scheduler);
        opened.put(source, new Opened(signature, f.server, s));
        return s;
    }

    /** Takes the feed out of the map (under the monitor); the caller hands it to {@link #stopLater}: closing it is a call to the server, never made under the monitor. */
    private McpLiveStream closeOf(String source) {
        Opened old = opened.remove(source);
        return old == null ? null : old.stream();
    }

    private void stopLater(McpLiveStream old) {
        if (old == null) {
            return;
        }
        try {
            scheduler.execute(old::stop);
        } catch (java.util.concurrent.RejectedExecutionException e) {
            // the host is shutting down: SAJHA's idle expiry closes it
        }
    }

    /** What a lookup found: the server, its streams mapping and the table, or why the feed is off. */
    private record Found(String server, Streams streams, Table table, String off, long timeoutMs) {

        /** The long poll's wait: 15 s, and always 5 s less than the server's call timeout (a held read must answer before it); with under 1 s of room the reads are timed ones (0). */
        int waitMs() {
            long w = Math.min(15000L, timeoutMs - 5000L);
            return w < 1000 ? 0 : (int) w;
        }
    }

    private Found find(String source) {
        String name = source.startsWith(PREFIX) ? source.substring(PREFIX.length()) : source;
        if (!mcpEnabled) {
            return off("MCP is off (drishti.mcp.enabled)");
        }
        McpGateway g = gateway.get();
        McpRegistry reg = g == null ? null : g.registry();
        if (reg == null) {
            return off("MCP is not available");
        }
        for (McpRegistry.Entry e : reg.entries()) {
            McpServerConfig c = e.config();
            Streams st = streamsOf(c.settings());
            Table t = st.tables().get(name);
            if (t == null) {
                continue;
            }
            if (!e.usable()) {
                return off("MCP server " + c.name() + " is not available");              // the registry's error words are the administrator's (Health shows the server)
            }
            if (!st.enabled()) {
                return off("streams are off for MCP server " + c.name() + " (streams.enabled)");
            }
            if (!st.allowedTools().contains(t.tool())) {
                return off("tool " + t.tool() + " is not on the streams.allowed-tools of MCP server " + c.name());
            }
            for (String need : List.of(t.tool(), McpLiveStream.READ_TOOL, McpLiveStream.CLOSE_TOOL)) {
                if (!c.toolAllowed(need)) {
                    return off("tool " + need + " is not on the allowed-tools of MCP server " + c.name());
                }
            }
            return new Found(c.name(), st, t, null, c.timeout().toMillis());
        }
        return off("no MCP server file declares streams.tables." + name);
    }

    private static Found off(String why) {
        return new Found(null, null, null, why, 0);
    }

    @Override
    public synchronized void close() {
        for (Opened o : List.copyOf(opened.values())) {
            o.stream().stop();
        }
        opened.clear();
        scheduler.shutdownNow();
    }

    // ---- the host's calls ----------------------------------------------------------------------------------------------------------

    /** The tools of one server as the host: through the gateway (policy and audit), the answer's text as the tool's own object. */
    private record GatewayTools(Supplier<McpGateway> gateway, String server) implements McpLiveStream.Tools {

        @Override
        public Map<String, Object> call(String tool, Map<String, Object> arguments) throws Exception {
            McpTypes.Result r;
            try {
                r = gateway.get().callTool(HOST, server, tool, arguments);
            } catch (LlmException e) {
                if (e.kind() == LlmException.Kind.POLICY || e.kind() == LlmException.Kind.NOT_FOUND || e.kind() == LlmException.Kind.CONFIG) {
                    throw new McpLiveStream.FeedException("off", "not configured: " + e.getMessage());
                }
                throw e;
            }
            if (r.error()) {
                throw new IllegalStateException(r.text() == null || r.text().isBlank() ? "tool error" : r.text());
            }
            String text = r.text() == null ? "" : r.text().strip();
            if (!text.startsWith("{")) {
                throw new IllegalStateException("the tool did not answer JSON");
            }
            return JSON.readValue(text, new TypeReference<LinkedHashMap<String, Object>>() { });
        }
    }

    /** The sources of a feed that is off: no rows, and the reason as the table's paused words. */
    static final class Off {
        private Off() {}

        static final class Snapshot implements SnapshotSource {
            @Override
            public Tier tier() {
                return Tier.WHOLE;
            }

            @Override
            public void read(Object filter, Consumer<Map<String, Object>> sink) {
                // nothing: the feed is off
            }
        }

        record Stream(String reason) implements LiveStream {
            @Override
            public AutoCloseable subscribe(Listener l) {
                l.state(false, "off: " + (reason == null ? "not configured" : reason));
                return () -> { };
            }
        }
    }
}
