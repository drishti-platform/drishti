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
package com.ash.drishtiplatform.framework.plugin.jdbc;

import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.framework.common.pool.PoolSettings;
import com.ash.drishtiplatform.api.pool.PoolStats;
import com.ash.drishtiplatform.framework.common.pool.ResourcePool;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Reads entities with one parameterised query per kind. The JDBC driver is supplied by the site (on the
 * class path or in the plugin directory).
 *
 * <p>Settings: {@code url}, {@code user}, {@code password} (from the environment), {@code source-name}
 * (default {@code jdbc}), {@code pool-size} (default 20, or the site's {@code drishti.db.pool.size}; with {@code pool-min-idle}, {@code pool-idle-timeout}, {@code pool-max-lifetime}, {@code pool-connection-timeout}, {@code pool-leak-threshold} and {@code statement-timeout}: see {@link JdbcPool}), and {@code query.<kind>}: SQL with one {@code ?}
 * for the id, or named parameters {@code :id} and {@code :asOf} (the business date, a SQL {@code DATE}). A query
 * that uses {@code :asOf} makes the source dated, for example
 * {@code ... WHERE trade_id = :id AND business_date = (SELECT MAX(business_date) FROM trades
 * WHERE trade_id = :id AND business_date <= :asOf)}. The first row becomes the document: each column is a field,
 * except a column named {@code json}, whose JSON text is used as the whole document. A column named
 * {@code generation}, if present, is the version; {@code business_date}, if present, is the date the row is for.
 * More queries per kind ({@code query.<kind>.<part>} for nested parts, {@code ids.<kind>} for type-ahead,
 * {@code columns.<kind>} for searches over a day's promoted fields, {@code reverse.<kind>} for reverse lookups) are
 * described in {@link QueryMode} and {@code plugins/drishti-plugin-jdbc/README.md}.
 * Connections are pooled ({@link JdbcPool}), each opened on first use and replaced whenever it is found broken, so the
 * connector starts while the database is down and recovers by itself when it comes back; every borrow is for one unit of work.
 *
 * <p>A PostgreSQL lake (the loaded, partitioned tables of Drishti Lake) is read by the {@code postgres} plugin ({@code plugin: postgres},
 * {@code lake: <name>}), not here: a {@code table:} setting is refused at start with that pointer.
 */
public final class JdbcSourcePlugin implements SourcePlugin {

    /** The environment as PgConnect reads it: the site's opt-in for {@code tls.insecure-trust-all} is DRISHTI_ALLOW_INSECURE_TLS, as for every connector. */
    private static final java.util.function.Function<String, String> ENV = name ->
            com.ash.drishtiplatform.lake.LakeOptions.ALLOW_INSECURE_TLS.equals(name) ? System.getenv("DRISHTI_ALLOW_INSECURE_TLS") : System.getenv(name);

    /** The retired table mode's setting: refused at start, so not a setting of the catalogue. */
    private static final String RETIRED_TABLE_MODE = "table";

    private QueryMode queryMode;
    private volatile ResourcePool<Connection> pool;
    /** The pool, for query mode. */
    private final JdbcDb db = new JdbcDb() {
        @Override
        public <T> T with(JdbcDb.Work<T> work) throws Exception {
            return withConnection(work::run);
        }
    };
    private volatile String lastError;
    private SourceContext context;
    private String url;
    private com.ash.drishtiplatform.lake.postgres.PgConnect postgres;   // the PostgreSQL way in (Drishti Lake's PgConnect: url, user, password, tls.*)
    private String user;
    private String password;
    private String sourceName;

    @Override
    public PluginManifest manifest() {
        if (queryMode == null) {
            return new PluginManifest("jdbc", "1.0", java.util.Set.of(), new SourceCapabilities(false, false, false, false));
        }
        return new PluginManifest("jdbc", "1.0", queryMode.kinds(),
                new SourceCapabilities(false, queryMode.reverses(), queryMode.searches(), queryMode.dated()));
    }

    @Override
    public Optional<String> writeKey() {
        return Optional.of(JdbcWrites.KEY);
    }

    @Override
    public java.util.List<String> checkWrite(String command, Map<String, Object> block, java.util.Set<String> known) {
        return JdbcWrites.check(command, block, known);
    }

    /** One {@code writes:} command (ADMIN_GUIDE.md section 28.4) on a pooled connection, in its own transaction ({@link JdbcWrites}). */
    @Override
    public com.ash.drishtiplatform.api.write.WriteResult write(com.ash.drishtiplatform.api.write.WriteCommand command) throws Exception {
        return withConnection(c -> JdbcWrites.run(c, command));
    }

    /**
     * Runs {@code work} on a pooled connection: borrowed for this call only and returned at once, whatever happens. A failure to
     * connect fails this call only; the next call tries again.
     */
    private <T> T withConnection(SqlWork<T> work) throws Exception {
        try (var lease = borrow()) {
            Connection c = lease.get();
            try {
                T out = work.run(c);
                lastError = null;
                return out;
            } catch (SQLException e) {
                // the connection died mid-call, or its cached plans predate a table that was dropped and recreated (a reload,
                // SQL state 0A000 "cached plan must not change result type"): the pool closes it instead of reusing it
                boolean broken = !c.isValid(1);
                if ("0A000".equals(e.getSQLState()) || broken) {
                    lease.invalidate();
                }
                if (broken) {
                    lastError = e.getMessage();   // the database went away: DOWN until a call succeeds
                }
                // else a statement failed on a live connection (bad SQL, a missing table): the caller reports it; the source
                // is not down
                throw e;
            }
        }
    }

    private ResourcePool<Connection>.Lease borrow() throws Exception {
        try {
            return pool.borrow();
        } catch (com.ash.drishtiplatform.framework.common.pool.PoolExhaustedException e) {
            throw new SQLException(e.getMessage(), e);
        } catch (SQLException e) {
            lastError = e.getMessage();
            throw e;
        }
    }

    @FunctionalInterface
    private interface SqlWork<T> {
        T run(Connection c) throws Exception;
    }

    @Override
    public java.util.List<com.ash.drishtiplatform.api.EntityRef> reverse(EntityRef target, String kind) {
        return reverse(target, kind, com.ash.drishtiplatform.api.AsOf.LATEST);
    }

    @Override
    public java.util.List<com.ash.drishtiplatform.api.EntityRef> reverse(EntityRef target, String kind, com.ash.drishtiplatform.api.AsOf asOf) {
        if (queryMode == null) {
            return java.util.List.of();
        }
        java.util.List<EntityRef> out = new java.util.ArrayList<>();
        for (String k : kind == null ? queryMode.reverseKinds() : java.util.Set.of(kind)) {
            try {
                queryMode.reverse(k, target.id(), asOf.businessDate()).forEach(i -> out.add(EntityRef.of(k, i)));
            } catch (Exception e) {
                // no referrers from here, not an error page
            }
        }
        return out;
    }

    @Override
    public java.util.List<com.ash.drishtiplatform.api.EntityHit> search(String kind, String text, int limit) {
        return queryMode == null ? java.util.List.of() : queryMode.search(kind, text, limit);
    }

    @Override
    public java.util.List<com.ash.drishtiplatform.api.EntityHit> search(String kind, String text, int limit, com.ash.drishtiplatform.api.AsOf asOf) {
        return search(kind, text, limit);
    }

    @Override
    public void start(SourceContext ctx) throws SQLException {
        this.context = ctx;
        this.url = ctx.setting("url", "");
        if (url.isEmpty()) {
            throw new com.ash.drishtiplatform.api.PluginNotConfigured("jdbc needs settings.url");
        }
        if (!ctx.setting(RETIRED_TABLE_MODE, "").isBlank()) {
            throw new IllegalArgumentException("jdbc: the table mode (settings.table) is gone: a PostgreSQL table of entities is a Drishti Lake table now; load it with the "
                    + "Lake loader (target.format: postgres) and read it with plugin: postgres and lake: <name> (config/lakes.examples/postgres, "
                    + "plugins/drishti-plugin-jdbc/README.md); this connector keeps your own SQL (query.<kind>)");
        }
        JdbcTls.check(ctx.settings(), url);                  // tls.* against a driver that has no hook for it: a start-up error that says where its options go
        this.user = ctx.setting("user", "");
        this.password = ctx.setting("password", "");
        this.sourceName = ctx.setting("source-name", "jdbc");
        java.util.Properties props = new java.util.Properties();
        props.setProperty("user", user);
        props.setProperty("password", password);
        if (JdbcPool.isPostgres(url)) {                      // the one way into PostgreSQL: Drishti Lake's PgConnect (the url, the login, tls.*)
            Map<String, String> given = new LinkedHashMap<>();
            ctx.settings().forEach((k, v) -> {
                if (k.equals("url") || k.equals("user") || k.equals("password") || k.startsWith("tls.")) {
                    given.put(k, v);
                }
            });
            this.postgres = com.ash.drishtiplatform.lake.postgres.PgConnect.of(com.ash.drishtiplatform.lake.postgres.PgConnect.connectorSettings(given, ENV), ENV);
        }
        // pool-size (default 20, or the site's drishti.db.pool.size) and the other pool-* keys; connections open on first use,
        // because the database may still be starting
        this.pool = JdbcPool.create(sourceName, PoolSettings.resolve(ctx.settings()), url, props, postgres);
        // your own SQL, several queries per kind; type-ahead ids now and every refresh-seconds
        queryMode = new QueryMode(ctx, db, sourceName);
        if (queryMode.searches()) {
            Thread.ofVirtual().name("jdbc-ids-" + sourceName).start(queryMode::refreshIds);
            long every = Long.parseLong(ctx.setting("refresh-seconds", "60"));
            if (ctx.scheduler() != null) {
                ctx.scheduler().scheduleWithFixedDelay(queryMode::refreshIds, every, every, TimeUnit.SECONDS);
            }
        }
    }

    @Override
    public java.util.Set<String> columnar(String kind) {
        return queryMode != null ? queryMode.columnar(kind) : java.util.Set.of();
    }

    @Override
    public Optional<com.ash.drishtiplatform.api.ColumnSet> columns(String kind, java.util.Collection<String> paths, com.ash.drishtiplatform.api.AsOf asOf) {
        return queryMode != null ? queryMode.columns(kind, paths, asOf.businessDate()) : Optional.empty();
    }

    @Override
    public Optional<com.ash.drishtiplatform.api.ArrowScan> scan(com.ash.drishtiplatform.api.ScanRequest request) {
        return com.ash.drishtiplatform.framework.common.support.ColumnScans.over(this, request);
    }

    @Override
    public Map<String, Object> cacheStats() {
        return queryMode != null ? queryMode.stats() : Map.of();
    }

    @Override
    public void purgeCaches() {
        if (queryMode != null) {
            queryMode.clear();
        }
    }

    @Override
    public Optional<EntityDocument> fetch(EntityRef ref) throws Exception {
        return fetch(ref, com.ash.drishtiplatform.api.AsOf.LATEST);
    }

    @Override
    public Optional<EntityDocument> fetch(EntityRef ref, com.ash.drishtiplatform.api.AsOf asOf) throws Exception {
        return queryMode == null ? Optional.empty() : queryMode.fetch(ref, asOf.businessDate());
    }

    /** History: day by day through the site's query (the default). */
    @Override
    public com.ash.drishtiplatform.api.HistoryRead history(com.ash.drishtiplatform.api.HistoryRequest r) throws Exception {
        return com.ash.drishtiplatform.api.HistoryReads.perDay(this, r);
    }

    @Override
    public com.ash.drishtiplatform.api.engine.Health health() {
        Instant now = Instant.now();
        String e = lastError;
        if (pool == null) {
            return com.ash.drishtiplatform.api.engine.Health.down(now, "not started");
        }
        com.ash.drishtiplatform.tools.net.TlsMaterial tls = postgres == null ? null : postgres.tls();
        if (e != null) {
            return com.ash.drishtiplatform.api.engine.Health.down(now, e + " (reconnecting)");
        }
        String queries = queryMode == null ? null : queryMode.problem();
        if (queries != null) {
            // a failing query fails every read of its kind: DEGRADED; ids repeated by a columns query are a warning
            return queryMode.degraded() ? com.ash.drishtiplatform.api.engine.Health.degraded(now, queries) : com.ash.drishtiplatform.framework.common.lifecycle.ConnectionNotes.up(now, tls, queries);
        }
        return com.ash.drishtiplatform.framework.common.lifecycle.ConnectionNotes.up(now, tls);
    }

    @Override
    public void close() {
        if (pool != null) {
            pool.close();
        }
        if (postgres != null) {
            postgres.close();
        }
    }

    @Override
    public Optional<PoolStats> poolStats() {
        ResourcePool<Connection> p = pool;
        return p == null ? Optional.empty() : Optional.of(p.stats());
    }
}
