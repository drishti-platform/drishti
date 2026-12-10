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
package com.ash.drishtiplatform.framework.plugin.feeds;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.pluginkit.HitIndex;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * A public data feed as a source: one connector per feed, each switched on or off in configuration and off by
 * default. The feed is fetched at start and every {@code refresh-minutes}; its dated observations are kept, so a
 * picked business date shows that day's fixing, rates or curve. Entities carry the feed in their identifier
 * ({@code FIX-SOFR-NYFED}, {@code FX-EURUSD-ECB}, {@code CRV-USD-UST}, {@code FIX-ESTR-ECB}, {@code FIX-FRED-DGS10}),
 * so real data is never confused with the samples.
 *
 * <p>Settings: {@code feed} ({@code nyfed-sofr}, {@code ecb-estr}, {@code ecb-fx}, {@code us-treasury},
 * {@code fred}), {@code refresh-minutes} (60), {@code timeout-seconds} (20), {@code url} (override; {@code file:}
 * URLs are read directly), {@code api-key} and {@code series} (FRED), {@code source-name}.
 */
public final class FeedSourcePlugin implements SourcePlugin {

    private static final ObjectMapper JSON = new ObjectMapper();
    private final Map<EntityRef, Feed.Series> series = new ConcurrentHashMap<>();
    private final HitIndex index = new HitIndex();
    private HttpClient http = com.ash.drishtiplatform.api.pluginkit.DrishtiTools.httpBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build();
    private com.ash.drishtiplatform.tools.net.TlsMaterial tls;
    private com.ash.drishtiplatform.tools.net.ProxySettings proxy = com.ash.drishtiplatform.tools.net.ProxySettings.none();
    private String proxyTarget;
    private Feed feed;
    private SourceContext context;
    private String userAgent = "public-data-feed-connector";
    private String sourceName = "feed";
    private volatile com.ash.drishtiplatform.api.engine.Health health = com.ash.drishtiplatform.api.engine.Health.down(Instant.now(), "not fetched yet");
    /** The last refresh that brought data. */
    private volatile java.time.Instant lastUpdate;

    @Override
    public java.time.Instant lastUpdate() {
        return lastUpdate;
    }
    private volatile Instant fetchedAt = Instant.EPOCH;
    private int timeoutSeconds;

    @Override
    public PluginManifest manifest() {
        return new PluginManifest(sourceName, "1.0", feed == null ? java.util.Set.of() : new HashSet<>(feed.kinds()),
                new SourceCapabilities(false, false, true, true));
    }

    @Override
    public void start(SourceContext ctx) {
        this.context = ctx;
        if (ctx.setting("feed", "").isBlank()) {
            throw new com.ash.drishtiplatform.api.PluginNotConfigured("feed needs settings.feed (nyfed-sofr, ecb-estr, ecb-fx, us-treasury, fred)");
        }
        this.feed = Feeds.named(ctx.setting("feed", ""));
        this.sourceName = ctx.setting("source-name", ctx.setting("feed", "feed"));
        this.timeoutSeconds = Integer.parseInt(ctx.setting("timeout-seconds", "20"));
        this.userAgent = ctx.setting("user-agent", userAgent);       // the pack sets it (product name and version)
        String override = ctx.setting("url", "");
        // the proxy (proxy.* or the site default) applies to the built-in feeds too; https targets are tunnelled with CONNECT
        this.proxyTarget = override.startsWith("http") ? override : "https://";
        this.proxy = com.ash.drishtiplatform.tools.net.ProxySettings.resolve(ctx.settings(), proxyTarget);
        HttpClient.Builder hb = com.ash.drishtiplatform.api.pluginkit.DrishtiTools.httpBuilder(proxy).connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL);
        if (override.startsWith("http") || com.ash.drishtiplatform.tools.net.TlsSettings.anyGiven(ctx.settings(), "tls.")) {
            // an https mirror on a private CA: the shared tls.* settings; the built-in feeds use the JVM's authorities
            this.tls = com.ash.drishtiplatform.api.pluginkit.DrishtiTools.tlsMaterial(ctx.settings(), override.isEmpty() ? "https://(the built-in feed)" : override, "url");
            if (tls != null) {
                hb = com.ash.drishtiplatform.tools.net.TlsHttp.apply(hb, tls);
            }
        }
        this.http = hb.build();
        refresh();
        long every = Long.parseLong(ctx.setting("refresh-minutes", "60"));
        ctx.scheduler().scheduleWithFixedDelay(this::refresh, every, every, TimeUnit.MINUTES);
    }

    /** Fetches the feed and replaces what is served; on failure keeps the last good data and reports it in health. */
    void refresh() {
        try {
            List<String> bodies = new ArrayList<>();
            for (String url : feed.urls(context.settings(), LocalDate.now(ZoneId.of("America/New_York")))) {
                bodies.add(get(url));
            }
            List<Feed.Series> parsed = feed.parse(bodies, context.settings());
            parsed = parsed.stream().filter(x -> !x.observations().isEmpty()).toList();   // a series without a single row is no answer
            if (parsed.isEmpty()) {                            // an answer with no rows: keep serving the last good data
                health = com.ash.drishtiplatform.api.engine.Health.down(Instant.now(), series.isEmpty() ? "the feed returned no data" : "the feed returned no data (serving the last data)");
                return;
            }
            List<EntityHit> hits = new ArrayList<>();
            for (Feed.Series s : parsed) {
                EntityRef ref = EntityRef.of(s.kind(), s.id());
                series.put(ref, s);
                hits.add(new EntityHit(ref, s.id(), s.kind() + " · " + sourceName + " (public feed)"));
            }
            index.replaceAll(hits);
            fetchedAt = Instant.now();
            health = com.ash.drishtiplatform.framework.common.lifecycle.ConnectionNotes.up(Instant.now(), tls, proxy, proxyTarget, List.of());
            lastUpdate = java.time.Instant.now();
        } catch (Exception e) {
            health = com.ash.drishtiplatform.framework.common.lifecycle.ConnectionNotes.down(Instant.now(), proxy, proxyTarget, e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private String get(String url) throws Exception {
        if (url.startsWith("file:")) {
            return Files.readString(Path.of(URI.create(url)));
        }
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(timeoutSeconds))
                .header("User-Agent", userAgent).GET().build();
        HttpResponse<String> r = proxy.send(http, req, HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() / 100 != 2) {
            throw new IllegalStateException("HTTP " + r.statusCode() + " from " + URI.create(url).getHost());
        }
        return r.body();
    }

    @Override
    public Optional<EntityDocument> fetch(EntityRef ref) throws Exception {
        return fetch(ref, AsOf.LATEST);
    }

    @Override
    public Optional<EntityDocument> fetch(EntityRef ref, AsOf asOf) throws Exception {
        Feed.Series s = series.get(ref);
        if (s == null || s.observations().isEmpty()) {
            return Optional.empty();
        }
        LocalDate on = asOf.businessDate() == null ? s.observations().lastKey() : asOf.businessDate();
        LocalDate dataDate = s.observations().floorKey(on);
        if (dataDate == null) {
            return Optional.empty();
        }
        Map<String, Object> doc = feed.document(s, on);
        if (doc == null) {
            return Optional.empty();
        }
        DataNode data = context.parseJson(new ByteArrayInputStream(JSON.writeValueAsBytes(com.ash.drishtiplatform.framework.common.UpperSnake.keys(doc))));
        return Optional.of(new EntityDocument(ref, data, new Provenance(sourceName, fetchedAt.toEpochMilli(), fetchedAt, false, dataDate)));
    }

    @Override
    public List<EntityHit> search(String kind, String text, int limit) {
        return index.search(kind, text, limit);
    }

    @Override
    public Map<String, Object> cacheStats() {
        return Map.of("series", series.size(), "observations", series.values().stream().mapToInt(s -> s.observations().size()).sum(),
                "fetchedAt", fetchedAt.toString());
    }

    /** Drops the feed's data and fetches it again now. */
    @Override
    public void purgeCaches() {
        series.clear();
        refresh();
    }

    @Override
    public com.ash.drishtiplatform.api.engine.Health health() {
        return health;
    }
}
