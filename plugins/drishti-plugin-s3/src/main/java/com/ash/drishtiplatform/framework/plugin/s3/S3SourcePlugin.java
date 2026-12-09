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
package com.ash.drishtiplatform.framework.plugin.s3;

import com.ash.drishtiplatform.api.DrishtiTools;
import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.framework.common.support.DatedHitIndex;
import com.ash.drishtiplatform.framework.common.support.HitIndex;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.tools.net.ProxySettings;
import com.ash.drishtiplatform.tools.net.TlsException;
import com.ash.drishtiplatform.tools.net.TlsMaterial;
import com.ash.drishtiplatform.tools.net.TlsSettings;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.http.apache5.Apache5HttpClient;
import software.amazon.awssdk.http.urlconnection.ProxyConfiguration;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.model.CommonPrefix;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Object;

/**
 * Entity documents in Amazon S3 or any S3-compatible store (MinIO, Ceph, on-prem appliances), laid out as the file
 * connector's folders: {@code <prefix><kind>/<id>.json}, and by business date {@code <prefix><yyyy-MM-dd>/<kind>/<id>.json}.
 * A picked date reads the newest dated folder on or before it (within {@code lookback-days}), then the undated one.
 *
 * <p>Settings: {@code bucket}, {@code prefix} (optional, e.g. {@code risk/}), {@code region} ({@code us-east-1}),
 * {@code endpoint} (for S3-compatible stores; path-style addressing then), {@code access-key} / {@code secret-key}
 * (otherwise the standard AWS credential chain: environment, profile, instance role), {@code rescan-seconds} (60: how
 * often identifiers and dates are listed for search), {@code cache-seconds} (30), {@code lookback-days} (10). Every call
 * is a plain HTTPS request, so there is no connection to lose; failures show in health and the next call retries.
 */
public final class S3SourcePlugin implements SourcePlugin {

    private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    private S3Client s3;
    private TlsMaterial tls;
    private ProxySettings proxy = ProxySettings.none();
    private String proxyTarget;
    private String bucket;
    private String prefix;
    private String sourceName;
    private int lookbackDays;
    private SourceContext context;
    private final HitIndex index = new HitIndex();
    private volatile DatedHitIndex dated = new DatedHitIndex(Map.of(), null);   // past days (index.days > 1), set at start
    private volatile List<LocalDate> dates = List.of();            // dated folders, newest first
    private volatile Set<String> kinds = Set.of();
    private volatile String lastError;
    /** Why the last listing failed (a successful read does not clear it: only the next good listing does). */
    private volatile String listingError;
    private Cache<String, Optional<EntityDocument>> cache;
    private final com.ash.drishtiplatform.tools.concurrent.SingleFlight<String> reads = new com.ash.drishtiplatform.tools.concurrent.SingleFlight<>();

    @Override
    public PluginManifest manifest() {
        return new PluginManifest(sourceName == null ? "s3" : sourceName, "1.0", kinds, new SourceCapabilities(false, false, true, true));
    }

    @Override
    public void start(SourceContext ctx) {
        this.context = ctx;
        this.sourceName = ctx.setting("source-name", "s3");
        this.dated = new DatedHitIndex(ctx.settings(), this::dayHits);
        this.bucket = ctx.setting("bucket", "");
        if (bucket.isBlank()) {
            throw new IllegalStateException("s3 plugin needs settings.bucket");
        }
        String p = ctx.setting("prefix", "");
        this.prefix = p.isEmpty() || p.endsWith("/") ? p : p + "/";
        this.lookbackDays = Integer.parseInt(ctx.setting("lookback-days", "10"));
        String endpoint = ctx.setting("endpoint", "");
        this.tls = tlsMaterial(ctx.settings(), endpoint);          // fails the start, naming the setting and the file
        String region = ctx.setting("region", "us-east-1");
        this.proxyTarget = endpoint.isBlank() ? "https://s3." + region + ".amazonaws.com" : endpoint;
        this.proxy = ProxySettings.resolve(ctx.settings(), proxyTarget);
        String targetHost = endpoint.isBlank() ? "s3." + region + ".amazonaws.com" : URI.create(endpoint).getHost();
        software.amazon.awssdk.http.SdkHttpClient.Builder<?> http;
        if (proxy.appliesTo(targetHost)) {
            // The JDK's URL-connection client cannot answer a proxy's login when it tunnels (CONNECT) an https endpoint, so a proxied
            // endpoint is reached with the Apache client, which does; https endpoints keep their own TLS through the tunnel.
            var ap = Apache5HttpClient.builder().connectionTimeout(Duration.ofSeconds(5)).socketTimeout(Duration.ofSeconds(20));
            if (tls != null) {
                ap.tlsTrustManagersProvider(tls::trustManagers).tlsKeyManagersProvider(tls::keyManagers);
            }
            var pc = software.amazon.awssdk.http.apache5.ProxyConfiguration.builder().endpoint(proxy.uri()).useSystemPropertyValues(false)
                    .useEnvironmentVariableValues(false);
            if (proxy.hasCredentials()) {
                pc.username(proxy.username()).password(proxy.password()).preemptiveBasicAuthenticationEnabled(true);
            }
            http = ap.proxyConfiguration(pc.build());
        } else {
            UrlConnectionHttpClient.Builder uc = UrlConnectionHttpClient.builder().connectionTimeout(Duration.ofSeconds(5)).socketTimeout(Duration.ofSeconds(20));
            if (tls != null) {
                uc.tlsTrustManagersProvider(tls::trustManagers).tlsKeyManagersProvider(tls::keyManagers);
            }
            if (proxy.decided()) {                                  // decided here (none, or a no-proxy host): the JVM's own proxy properties do not override it
                uc.proxyConfiguration(ProxyConfiguration.builder().useSystemPropertyValues(false).useEnvironmentVariablesValues(false).build());
            }
            http = uc;
        }
        S3ClientBuilder b = S3Client.builder().region(Region.of(region)).httpClientBuilder(http);
        if (!endpoint.isBlank()) {
            b.endpointOverride(URI.create(endpoint)).forcePathStyle(Boolean.parseBoolean(ctx.setting("path-style", "true")));
        }
        String key = ctx.setting("access-key", "");
        b.credentialsProvider(key.isBlank() ? DefaultCredentialsProvider.builder().build()
                : StaticCredentialsProvider.create(AwsBasicCredentials.create(key, ctx.setting("secret-key", ""))));
        this.s3 = b.build();
        this.cache = Caffeine.newBuilder().maximumSize(Long.parseLong(ctx.setting("cache-entries", "10000")))
                .expireAfterWrite(Duration.ofSeconds(Long.parseLong(ctx.setting("cache-seconds", "30")))).build();
        rescan();
        long every = Long.parseLong(ctx.setting("rescan-seconds", "60"));
        ctx.scheduler().scheduleWithFixedDelay(this::rescan, every, every, TimeUnit.SECONDS);
    }

    /**
     * The TLS material for this endpoint, or null for plain HTTP or the SDK's own defaults. An {@code https://} endpoint, or
     * {@code tls.*} against the default AWS endpoint, builds the shared module's context (a private CA for MinIO, Ceph or an
     * internal gateway; a client certificate for a gateway that asks for one). The SDK's URL-connection client always checks the
     * host name, so {@code tls.verify-hostname: false} is refused here rather than silently ignored.
     */
    static TlsMaterial tlsMaterial(java.util.Map<String, String> settings, String endpoint) {
        TlsSettings ts = TlsSettings.from(settings);
        if (endpoint.isBlank()) {
            if (!TlsSettings.anyGiven(settings, "tls.")) {
                return null;                                      // AWS itself: the SDK's defaults
            }
        } else if (!endpoint.regionMatches(true, 0, "https://", 0, 8)) {
            if (ts.enabled()) {
                throw new TlsException("tls.enabled is true but endpoint is not https:// (" + endpoint + ")");
            }
            if (TlsSettings.anyGiven(settings, "tls.")) {
                throw new TlsException("tls.* is set but endpoint is not https:// (" + endpoint + "): use an https:// endpoint");
            }
            return null;
        }
        if (!ts.verifyHostname()) {
            throw new TlsException("tls.verify-hostname: false is not supported by the s3 connector (the AWS client always checks the host "
                    + "name): give the endpoint a name the certificate carries, or use a certificate with the endpoint's name as a SAN");
        }
        return DrishtiTools.tls(ts);
    }

    /** The ids of one kind in one dated folder (the type-ahead index reloads a day from this); S3 has no version for a day. */
    private List<EntityHit> dayHits(String kind, LocalDate day) {
        List<EntityHit> out = new ArrayList<>();
        String folder = prefix + day + "/" + kind + "/";
        for (var page : s3.listObjectsV2Paginator(ListObjectsV2Request.builder().bucket(bucket).prefix(folder).build())) {
            for (S3Object o : page.contents()) {
                String name = o.key().substring(folder.length());
                if (name.endsWith(".json") && name.indexOf('/') < 0) {
                    EntityRef ref = EntityRef.of(kind, name.substring(0, name.length() - 5));
                    out.add(new EntityHit(ref, ref.id(), ref.kind() + " · " + sourceName));
                }
            }
        }
        return out;
    }

    /** Lists the dated folders and every object, for dated reads and search; keeps the last good listing on failure. */
    void rescan() {
        try {
            List<LocalDate> found = new ArrayList<>();
            ListObjectsV2Request top = ListObjectsV2Request.builder().bucket(bucket).prefix(prefix).delimiter("/").build();
            for (var page : s3.listObjectsV2Paginator(top)) {
                for (CommonPrefix cp : page.commonPrefixes()) {
                    String name = cp.prefix().substring(prefix.length()).replace("/", "");
                    if (DATE.matcher(name).matches()) {
                        try {
                            found.add(LocalDate.parse(name));
                        } catch (java.time.DateTimeException e) {
                            // a folder named like a date that is not one (2026-13-01): ignored, not fatal to the listing
                        }
                    }
                }
            }
            found.sort(Comparator.reverseOrder());
            Map<EntityRef, EntityHit> hits = new LinkedHashMap<>();
            Set<String> ks = new HashSet<>();
            // the dated folders inside the widest window: their ids per kind and day, from this one listing
            Map<String, Map<LocalDate, List<EntityHit>>> window = new java.util.TreeMap<>();
            Set<String> windowDays = dated.enabled()
                    ? found.subList(0, Math.min(found.size(), dated.maxDays())).stream().map(LocalDate::toString).collect(java.util.stream.Collectors.toSet())
                    : Set.of();
            for (var page : s3.listObjectsV2Paginator(ListObjectsV2Request.builder().bucket(bucket).prefix(prefix).build())) {
                for (S3Object o : page.contents()) {
                    String[] parts = o.key().substring(prefix.length()).split("/");
                    String[] kindAndFile = parts.length == 3 && DATE.matcher(parts[0]).matches() ? new String[] {parts[1], parts[2]}
                            : parts.length == 2 ? parts : null;
                    if (kindAndFile == null || !kindAndFile[1].endsWith(".json")) {
                        continue;
                    }
                    EntityRef ref = EntityRef.of(kindAndFile[0], kindAndFile[1].substring(0, kindAndFile[1].length() - 5));
                    ks.add(ref.kind());
                    hits.putIfAbsent(ref, new EntityHit(ref, ref.id(), ref.kind() + " · " + sourceName));
                    if (!windowDays.isEmpty() && parts.length == 3 && windowDays.contains(parts[0])) {
                        window.computeIfAbsent(ref.kind(), k -> new java.util.TreeMap<>()).computeIfAbsent(LocalDate.parse(parts[0]), d -> new ArrayList<>())
                                .add(hits.get(ref));
                    }
                }
            }
            dates = List.copyOf(found);
            kinds = Set.copyOf(ks);
            index.replaceAll(new ArrayList<>(hits.values()));
            window.forEach((kind, byDay) -> {
                byDay.forEach((day, list) -> dated.putDay(kind, day, list));        // a rewritten past day is rebuilt by this listing
                dated.plan(kind, new java.util.TreeSet<>(byDay.keySet()));
            });
            listingError = null;
        } catch (RuntimeException e) {
            listingError = e.getClass().getSimpleName() + ": " + e.getMessage();
        }
    }

    @Override
    public Optional<EntityDocument> fetch(EntityRef ref) throws Exception {
        return fetch(ref, AsOf.LATEST);
    }

    @Override
    public Optional<EntityDocument> fetch(EntityRef ref, AsOf asOf) throws Exception {
        if (!safe(ref.kind()) || !safe(ref.id())) {
            return Optional.empty();                                   // an id cannot reach outside its folder
        }
        LocalDate want = asOf.businessDate();
        for (LocalDate d : dates) {
            if (want != null && (d.isAfter(want) || d.isBefore(want.minusDays(lookbackDays)))) {
                continue;
            }
            Optional<EntityDocument> hit = read(ref, prefix + d + "/", d);
            if (hit.isPresent()) {
                return hit;
            }
        }
        return read(ref, prefix, null);
    }

    private Optional<EntityDocument> read(EntityRef ref, String base, LocalDate date) {
        String key = base + ref.kind() + "/" + ref.id() + ".json";
        return reads.get(key, cache::getIfPresent, k -> {          // not Cache.get(key, loader): that blocks inside synchronized (pins a virtual thread on Java 21)
            try (ResponseInputStream<GetObjectResponse> in = s3.getObject(GetObjectRequest.builder().bucket(bucket).key(k).build())) {
                Instant modified = in.response().lastModified();
                EntityDocument d = new EntityDocument(ref, context.parseJson((InputStream) in),
                        new Provenance(sourceName, modified == null ? 0 : modified.toEpochMilli(), Instant.now(), false, date));
                lastError = null;
                return Optional.of(d);
            } catch (NoSuchKeyException e) {
                return Optional.empty();
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            } catch (RuntimeException e) {
                lastError = e.getClass().getSimpleName() + ": " + e.getMessage();
                throw e;
            }
        }, cache::put);
    }

    private static boolean safe(String part) {
        return !part.isEmpty() && !part.contains("/") && !part.contains("\\") && !part.equals(".") && !part.equals("..");
    }

    @Override
    public List<EntityHit> search(String kind, String text, int limit) {
        return index.search(kind, text, limit);
    }

    @Override
    public List<EntityHit> search(String kind, String text, int limit, AsOf asOf) {
        if (dated.enabled()) {
            var hits = dated.search(kind, text, limit, asOf == null ? null : asOf.businessDate());
            if (hits.isPresent()) {
                return hits.get();
            }
        }
        return index.search(kind, text, limit);
    }

    @Override
    public java.util.Optional<com.ash.drishtiplatform.api.TypeAheadIndex> typeAheadIndex() {
        return dated.enabled() ? java.util.Optional.of(dated) : java.util.Optional.empty();
    }

    @Override
    public Map<String, Object> cacheStats() {
        Map<String, Object> m = new java.util.LinkedHashMap<>(Map.of("cachedObjects", cache.estimatedSize(), "indexed", index.size(), "datedFolders", dates.size()));
        if (dated.enabled()) {
            m.putAll(dated.health());
        }
        return m;
    }

    @Override
    public void purgeCaches() {
        cache.invalidateAll();
    }

    @Override
    public com.ash.drishtiplatform.api.engine.Health health() {
        java.time.Instant now = java.time.Instant.now();
        String e = listingError != null ? listingError : lastError;
        if (e != null) {
            return com.ash.drishtiplatform.framework.common.lifecycle.ConnectionNotes.down(now, proxy, proxyTarget, e + " (retrying)");
        }
        return com.ash.drishtiplatform.framework.common.lifecycle.ConnectionNotes.up(now, tls, proxy, proxyTarget, dated.enabled() ? List.of(dated.summary()) : List.of());
    }

    @Override
    public void close() {
        if (s3 != null) {
            s3.close();
        }
    }
}
