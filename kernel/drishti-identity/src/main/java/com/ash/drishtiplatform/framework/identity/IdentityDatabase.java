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
package com.ash.drishtiplatform.framework.identity;

import com.ash.drishtiplatform.framework.identity.db.IdentityRepositories;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManagerFactory;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The identity database: SQLite (default, a single file) or PostgreSQL, chosen by {@code drishti.identity.database-url}.
 * Its schema is {@code db/schema-sqlite.sql} or {@code db/schema-postgres.sql}, each complete, so there are no migrations. At start-up the
 * database is compared with the file ({@link #applySchema}): verify-only (the production default) changes nothing and refuses a difference
 * with the statements that fix it; otherwise the file is applied first. Hibernate never changes the schema (on PostgreSQL it checks that the
 * entities match it). Users, roles, preferences
 * and the audit trail are reached only through the JPA entities and Spring Data repositories in
 * {@code com.ash.drishtiplatform.framework.identity.db}.
 */
@Configuration(proxyBeanMethods = false)
@EnableJpaRepositories(basePackageClasses = IdentityRepositories.class, considerNestedRepositories = true,
        entityManagerFactoryRef = "identityEntityManagerFactory", transactionManagerRef = "identityTransactionManager")
public class IdentityDatabase {

    private static final Logger LOG = LoggerFactory.getLogger(IdentityDatabase.class);

    @Bean(destroyMethod = "close")
    public HikariDataSource identityDataSource(IdentityProperties props, org.springframework.core.env.Environment env) {
        HikariConfig c = new HikariConfig();
        c.setPoolName("drishti-identity");
        c.setJdbcUrl(props.databaseUrl());
        if (props.sqlite()) {
            Path file = Path.of(props.databaseUrl().substring("jdbc:sqlite:".length()).replaceFirst("\\?.*$", ""));
            try {
                if (file.getParent() != null) {
                    Files.createDirectories(file.toAbsolutePath().getParent());
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            // WAL: readers never wait for the writer; writers wait (busy_timeout) rather than fail; cascades need foreign keys.
            c.addDataSourceProperty("journal_mode", "WAL");
            c.addDataSourceProperty("busy_timeout", "10000");
            c.addDataSourceProperty("foreign_keys", "true");
            c.addDataSourceProperty("synchronous", "NORMAL");
            // A transaction that reads and then writes must take the write lock when it begins: two that both read first
            // would each wait for the other to finish reading, and SQLite fails one at once (SQLITE_BUSY) rather than wait.
            c.addDataSourceProperty("transaction_mode", "IMMEDIATE");
        } else {
            c.setUsername(props.databaseUser());
            c.setPassword(props.databasePassword());
        }
        applyPool(c, props, env);
        // Start even when PostgreSQL is not up yet (the pool connects on first use); the schema step below then waits.
        c.setInitializationFailTimeout(-1);
        HikariDataSource ds = new HikariDataSource(c);
        applySchema(ds, props, env.getProperty(VERIFY_ONLY, Boolean.class, false));
        return ds;
    }

    /**
     * The pool: {@code drishti.identity.database-pool-size}, else the site default {@code drishti.db.pool.size} (20) on
     * PostgreSQL; SQLite is an embedded file with one writer at a time, so it keeps a small pool (8) and is exempt from the site
     * default. The times are the site's {@code drishti.db.pool.*} too. A connection is borrowed per transaction and returned at
     * once; one held past {@code leak-threshold} is logged by Hikari with the borrower's stack.
     */
    static void applyPool(HikariConfig c, IdentityProperties props, org.springframework.core.env.Environment env) {
        String p = "drishti.db.pool.";
        int size = props.databasePoolSize() != null ? props.databasePoolSize() : props.sqlite() ? 8 : env.getProperty(p + "size", Integer.class, 20);
        c.setMaximumPoolSize(size);
        c.setMinimumIdle(Math.min(size, env.getProperty(p + "min-idle", Integer.class, 2)));
        c.setIdleTimeout(millis(env, p + "idle-timeout", 600_000));
        c.setMaxLifetime(millis(env, p + "max-lifetime", 1_800_000));
        c.setConnectionTimeout(Math.max(250, millis(env, p + "connection-timeout", 10_000)));
        c.setLeakDetectionThreshold(millis(env, p + "leak-threshold", 60_000));
        long statement = millis(env, p + "statement-timeout", 300_000);
        if (!props.sqlite() && statement > 0) {
            c.addDataSourceProperty("options", "-c statement_timeout=" + statement);
        }
    }

    private static long millis(org.springframework.core.env.Environment env, String key, long fallback) {
        String v = env.getProperty(key);
        if (v == null || v.isBlank()) {
            return fallback;
        }
        String t = v.strip().toLowerCase(java.util.Locale.ROOT);
        try {
            if (t.endsWith("ms")) {
                return Long.parseLong(t.substring(0, t.length() - 2).strip());
            }
            long unit = t.endsWith("h") ? 3_600_000 : t.endsWith("m") ? 60_000 : 1_000;
            return Long.parseLong(t.replaceAll("[hms]$", "").strip()) * unit;
        } catch (NumberFormatException e) {
            throw new IllegalStateException(key + " must be a time such as 30, 500ms, 30s, 10m or 1h, not '" + v + "'");
        }
    }

    /** The setting that keeps the server from changing the identity schema: it only compares it with the file and refuses on a difference. */
    public static final String VERIFY_ONLY = "drishti.identity.schema-verify-only";

    /**
     * The start check of the identity schema (docs/admin/PRODUCTION_STANDARD.md, rule U1). Verify-only ({@link #VERIFY_ONLY}, the production
     * default): the database is compared with the release's file and nothing is changed; any difference refuses the start, naming each with
     * the statements that fix it. Otherwise the file is run (each statement {@code IF NOT EXISTS}), a column the database still lacks is
     * added, and what is left (a column of another type or NOT NULL, PostgreSQL only) is a warning with the same list; Hibernate's check of
     * the entities still refuses a type they cannot read.
     */
    static void applySchema(DataSource ds, IdentityProperties props, boolean verifyOnly) {
        boolean postgres = !props.sqlite();
        String file = IdentitySchema.file(postgres);
        IdentitySchema want = IdentitySchema.of(postgres);
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator(new ClassPathResource(file));
        populator.setSqlScriptEncoding("UTF-8");
        long backoff = 1_000;
        List<SchemaDiff.Difference> diffs;
        for (int attempt = 1; ; attempt++) {
            try {
                if (!verifyOnly) {
                    populator.execute(ds);
                }
                diffs = differences(ds, want, postgres);
                break;
            } catch (RuntimeException e) {
                if (attempt >= 30) {
                    throw e;
                }
                LOG.warn("identity database not reachable yet ({}); retrying in {} ms", e.getMessage(), backoff);
                try {
                    Thread.sleep(backoff);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
                backoff = Math.min(backoff * 2, 10_000);
            }
        }
        if (!verifyOnly && diffs.stream().anyMatch(SchemaDiff.Difference::additive)) {
            // SQLite has no "ADD COLUMN IF NOT EXISTS": a table made by an earlier release gets the columns the file has added since
            run(ds, diffs.stream().filter(SchemaDiff.Difference::additive).toList());
            diffs = differences(ds, want, postgres);
        }
        if (!diffs.isEmpty() && verifyOnly) {
            throw new IllegalStateException(SchemaDiff.refusal(redact(props.databaseUrl()), file, diffs, true));
        }
        if (!diffs.isEmpty()) {
            LOG.warn("{}", SchemaDiff.refusal(redact(props.databaseUrl()), file, diffs, false));
        }
        LOG.info("identity database ready: {} ({}{})", redact(props.databaseUrl()), file, verifyOnly ? ", verified only" : "");
    }

    private static List<SchemaDiff.Difference> differences(DataSource ds, IdentitySchema want, boolean postgres) {
        try (java.sql.Connection c = ds.getConnection()) {
            IdentitySchema have = IdentitySchema.read(c, postgres);
            List<String> extra = SchemaDiff.extras(want, have);
            if (!extra.isEmpty()) {
                LOG.info("identity database holds what this release's schema does not name (left alone): {}", String.join(", ", extra));
            }
            return SchemaDiff.between(want, have);
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException("could not read the identity database's catalogue: " + e.getMessage(), e);
        }
    }

    private static void run(DataSource ds, List<SchemaDiff.Difference> diffs) {
        try (java.sql.Connection c = ds.getConnection(); java.sql.Statement st = c.createStatement()) {
            for (SchemaDiff.Difference d : diffs) {
                for (String sql : SchemaDiff.split(d.statement())) {
                    st.execute(sql);
                }
                LOG.info("identity database: {}, added", d.what());
            }
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException("could not update the identity database: " + e.getMessage(), e);
        }
    }

    private static String redact(String url) {
        return url.replaceAll("(?i)(password=)[^&]*", "$1***");
    }

    @Bean
    public LocalContainerEntityManagerFactoryBean identityEntityManagerFactory(HikariDataSource identityDataSource, IdentityProperties props) {
        LocalContainerEntityManagerFactoryBean f = new LocalContainerEntityManagerFactoryBean();
        f.setPersistenceUnitName("drishti-identity");
        f.setDataSource(identityDataSource);
        f.setPackagesToScan(IdentityRepositories.class.getPackageName());
        f.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        f.setJpaPropertyMap(Map.of(
                // PostgreSQL: the entities must match the schema file, or start-up fails. SQLite types columns by value, not
                // by declaration (its auto-numbered key must be INTEGER, never BIGINT), so the type check cannot apply;
                // the identity tests round-trip every mapped column on both databases instead.
                "hibernate.hbm2ddl.auto", props.sqlite() ? "none" : "validate",
                "hibernate.dialect", props.sqlite() ? "org.hibernate.community.dialect.SQLiteDialect" : "org.hibernate.dialect.PostgreSQLDialect",
                "hibernate.jdbc.time_zone", "UTC",
                // SQLite: TIMESTAMP with the UTC zone above (a calendar of its own per read). TIMESTAMP_UTC reads through one static
                // calendar for the whole JVM and the SQLite driver sets each row's time on it, so two reads at once in two databases
                // (the nodes of an in-JVM cluster) could swap their times. Both store the same epoch milliseconds.
                "hibernate.type.preferred_instant_jdbc_type", props.sqlite() ? "TIMESTAMP" : "TIMESTAMP_UTC",
                "hibernate.boot.allow_jdbc_metadata_access", "false",
                "hibernate.hbm2ddl.jdbc_metadata_extraction_strategy", "individually"));
        return f;
    }

    @Bean
    public PlatformTransactionManager identityTransactionManager(EntityManagerFactory identityEntityManagerFactory) {
        return new JpaTransactionManager(identityEntityManagerFactory);
    }

    @Bean
    public TransactionTemplate identityTransactions(PlatformTransactionManager identityTransactionManager) {
        return new TransactionTemplate(identityTransactionManager);
    }
}
