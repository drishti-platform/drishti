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
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Beans contributed by {@code drishti-identity}: users, roles, preferences and the audit trail, all in the identity
 * database ({@link IdentityDatabase}). The server supplies {@link RoleNames}: built-in roles plus administrators' roles.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({IdentityProperties.class, com.ash.drishtiplatform.framework.identity.design.DesignProperties.class,
        com.ash.drishtiplatform.framework.identity.collab.CollabProperties.class})
@Import(IdentityDatabase.class)
public class IdentityConfiguration {

    /**
     * The audit trail: the content store ({@code drishti.audit.store=content}, the default; per-node day segments merged when read,
     * DATA_ARCHITECTURE.md › The content store: user content every node reaches, section 9) or, one node only, the identity database ({@code jpa}).
     */
    @Bean
    public JpaAuditLog auditLog(IdentityRepositories.Audit audit, com.ash.drishtiplatform.framework.identity.collab.Seal.Store seals,
            com.ash.drishtiplatform.framework.identity.content.ContentStore content, org.springframework.core.env.Environment env) {
        JpaAuditLog log = new JpaAuditLog(audit, seals);
        if (!"jpa".equalsIgnoreCase(env.getProperty("drishti.audit.store", "content").trim())) {
            ContentAuditLog c = new ContentAuditLog(content, nodeName(env));
            log.useContent(c);
        }
        return log;
    }

    /** This node's name: {@code drishti.net.node-id}, else host and port. */
    public static String nodeName(org.springframework.core.env.Environment env) {
        String node = env.getProperty("drishti.net.node-id", "");
        return node.isBlank() ? com.ash.drishtiplatform.framework.identity.content.ContentStoreNodes.localName(env.getProperty("server.port", "")) : node;
    }

    @Bean
    public JpaUserStore userStore(IdentityRepositories.Users users, TransactionTemplate identityTransactions) {
        return new JpaUserStore(users, identityTransactions);
    }

    @Bean
    public PreferenceStore preferenceStore(IdentityRepositories.Preferences prefs, TransactionTemplate identityTransactions) {
        return new JpaPreferenceStore(prefs, identityTransactions, 64 * 1024, 50);
    }

    /**
     * The content store (docs/architecture/DATA_ARCHITECTURE.md): user content every node of a cluster can reach, configured in its own file
     * ({@code drishti.store.file}, {@code config/store/store.yaml}).
     */
    @Bean(destroyMethod = "close")
    @org.springframework.context.annotation.Primary
    public com.ash.drishtiplatform.framework.identity.content.ContentStore contentStore(org.springframework.core.env.Environment env) {
        java.nio.file.Path file = java.nio.file.Path.of(env.getProperty("drishti.store.file", com.ash.drishtiplatform.api.pluginkit.Roots.config("store/store.yaml")));
        java.nio.file.Path data = java.nio.file.Path.of(env.getProperty("drishti.data.dir", com.ash.drishtiplatform.api.pluginkit.Roots.data()));
        com.ash.drishtiplatform.framework.identity.content.ContentStoreSettings s = com.ash.drishtiplatform.framework.identity.content.ContentStoreSettings.load(file, data, env::resolvePlaceholders);
        String root = env.getProperty("drishti.store.root", "");
        if (!root.isBlank()) {
            s = s.withFsRoot(com.ash.drishtiplatform.api.pluginkit.Roots.anchored(root));   // relative: under the install folder
        }
        com.ash.drishtiplatform.framework.identity.content.ContentStore store = s.open();
        String node = env.getProperty("drishti.net.node-id", "");
        com.ash.drishtiplatform.framework.identity.content.ContentStoreNodes.announce(store,
                node.isBlank() ? com.ash.drishtiplatform.framework.identity.content.ContentStoreNodes.localName(env.getProperty("server.port", "")) : node);
        org.slf4j.LoggerFactory.getLogger(IdentityConfiguration.class).info("content store: {} (settings {})", store.root(), s.origin());
        return store;
    }

    /**
     * The node's one poller of the content store's changes (DATA_ARCHITECTURE.md › The content store: user content every node reaches, section 11): the shared configuration overlays and the
     * pack state listen to it, so an edit made on one node is applied on every node within {@code drishti.store.watch-ms}.
     */
    @Bean(destroyMethod = "close")
    public com.ash.drishtiplatform.framework.identity.content.ContentWatch contentWatch(com.ash.drishtiplatform.framework.identity.content.ContentStore store,
            org.springframework.core.env.Environment env) {
        return new com.ash.drishtiplatform.framework.identity.content.ContentWatch(store, env.getProperty("drishti.store.watch-ms", Long.class, 2000L)).start();
    }

    /**
     * The Build workbench's Designs: the content store ({@code drishti.builder.designs.store=content}, the default), or, one node only, files ({@code file}) or this database ({@code jpa}).
     */
    @Bean
    public com.ash.drishtiplatform.framework.identity.design.DesignStore designStore(com.ash.drishtiplatform.framework.identity.design.DesignProperties props,
            IdentityRepositories.Designs designs, IdentityRepositories.DesignSamples samples, TransactionTemplate identityTransactions,
            com.ash.drishtiplatform.framework.identity.content.ContentStore content) {
        com.ash.drishtiplatform.framework.identity.design.JpaDesignStore jpa = new com.ash.drishtiplatform.framework.identity.design.JpaDesignStore(designs, samples, identityTransactions);
        if (props.content()) {
            com.ash.drishtiplatform.framework.identity.design.ContentDesignStore store = new com.ash.drishtiplatform.framework.identity.design.ContentDesignStore(content);
            return store;
        }
        return props.jpa() ? jpa : new com.ash.drishtiplatform.framework.identity.design.FileDesignStore(java.nio.file.Path.of(props.dir()));
    }

    @Bean
    public com.ash.drishtiplatform.framework.identity.design.DesignService designService(com.ash.drishtiplatform.framework.identity.design.DesignStore store,
            com.ash.drishtiplatform.framework.identity.design.DesignProperties props) {
        return new com.ash.drishtiplatform.framework.identity.design.DesignService(store, props);
    }

    @Bean(destroyMethod = "close")
    public com.ash.drishtiplatform.framework.identity.design.DesignSweeper designSweeper(com.ash.drishtiplatform.framework.identity.design.DesignService designs,
            com.ash.drishtiplatform.framework.identity.design.DesignProperties props,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.jobs.JobService> jobs) {
        return new com.ash.drishtiplatform.framework.identity.design.DesignSweeper(designs, props.sweepInterval(), jobs.getIfAvailable());
    }

    /**
     * The content store with multi-document transactions (DATA_ARCHITECTURE.md › The content store: user content every node reaches, section 9): what collaboration and the admin data write
     * through. Interrupted commits on any node are finished at start and on the identity refresh interval.
     */
    @Bean
    public com.ash.drishtiplatform.framework.identity.content.TxContentStore contentTransactions(com.ash.drishtiplatform.framework.identity.content.ContentStore content) {
        com.ash.drishtiplatform.framework.identity.content.TxContentStore tx = new com.ash.drishtiplatform.framework.identity.content.TxContentStore(content);
        tx.recover();
        return tx;
    }

    /** Collaboration in the content store ({@code drishti.collab.store=content}, the default). Empty for {@code jpa} and {@code file}. */
    @Bean
    public com.ash.drishtiplatform.framework.identity.collab.CollabContent.Content collabContent(com.ash.drishtiplatform.framework.identity.collab.CollabProperties props,
            com.ash.drishtiplatform.framework.identity.content.TxContentStore content) {
        if (!props.content()) {
            return new com.ash.drishtiplatform.framework.identity.collab.CollabContent.Content(null);
        }
        com.ash.drishtiplatform.framework.identity.collab.CollabContent.Target target = com.ash.drishtiplatform.framework.identity.collab.CollabContent.Target.of(content);
        return new com.ash.drishtiplatform.framework.identity.collab.CollabContent.Content(new com.ash.drishtiplatform.framework.identity.collab.CollabContent.Target(content, target.threads(), target.shares(),
                new com.ash.drishtiplatform.framework.identity.collab.ContentInboxStore(content, props.inbox().keep()), target.outbox(), target.holds(), target.seals()));
    }

    /**
     * Where collaboration is kept ({@code drishti.collab.store}): the content store (default, every node of a cluster), or, for one
     * node only, the identity database ({@code jpa}) or files ({@code file}). Files are refused beside a shared (PostgreSQL) database.
     */
    @Bean
    public com.ash.drishtiplatform.framework.identity.collab.CollabTx collabTx(com.ash.drishtiplatform.framework.identity.collab.CollabProperties props, IdentityProperties id,
            TransactionTemplate identityTransactions, com.ash.drishtiplatform.framework.identity.collab.CollabContent.Content collabContent) {
        requireSingleServerForFiles(props, id);
        if (collabContent.isPresent()) {
            return com.ash.drishtiplatform.framework.identity.collab.CollabTx.of(collabContent.get().store());
        }
        return props.jpa() ? com.ash.drishtiplatform.framework.identity.collab.CollabTx.of(identityTransactions) : com.ash.drishtiplatform.framework.identity.collab.CollabTx.serial();
    }

    /** Tamper-evidence seals for threads, comment rows, holds and the audit trail, next to the rows they cover. */
    @Bean
    public com.ash.drishtiplatform.framework.identity.collab.Seal.Store sealStore(com.ash.drishtiplatform.framework.identity.collab.CollabProperties props,
            IdentityRepositories.Seals seals, TransactionTemplate identityTransactions, com.ash.drishtiplatform.framework.identity.collab.CollabContent.Content collabContent) {
        if (collabContent.isPresent()) {
            return collabContent.get().seals();
        }
        return props.jpa() ? new com.ash.drishtiplatform.framework.identity.collab.JpaSealStore(seals, identityTransactions)
                : new com.ash.drishtiplatform.framework.identity.collab.FileSealStore(java.nio.file.Path.of(props.dir()));
    }

    @Bean
    public com.ash.drishtiplatform.framework.identity.collab.ShareStore shareStore(com.ash.drishtiplatform.framework.identity.collab.CollabProperties props,
            IdentityRepositories.Shares shares, IdentityRepositories.ShareRecipients recipients, TransactionTemplate identityTransactions,
            com.ash.drishtiplatform.framework.identity.collab.CollabContent.Content collabContent) {
        if (collabContent.isPresent()) {
            return collabContent.get().shares();
        }
        return props.jpa() ? new com.ash.drishtiplatform.framework.identity.collab.JpaShareStore(shares, recipients, identityTransactions)
                : new com.ash.drishtiplatform.framework.identity.collab.FileShareStore(java.nio.file.Path.of(props.dir()));
    }

    @Bean
    public com.ash.drishtiplatform.framework.identity.collab.InboxStore inboxStore(com.ash.drishtiplatform.framework.identity.collab.CollabProperties props,
            IdentityRepositories.Inbox inbox, TransactionTemplate identityTransactions, com.ash.drishtiplatform.framework.identity.collab.CollabContent.Content collabContent) {
        if (collabContent.isPresent()) {
            return collabContent.get().inbox();
        }
        return props.jpa() ? new com.ash.drishtiplatform.framework.identity.collab.JpaInboxStore(inbox, identityTransactions)
                : new com.ash.drishtiplatform.framework.identity.collab.FileInboxStore(java.nio.file.Path.of(props.dir()), props.inbox().keep());
    }

    @Bean
    public com.ash.drishtiplatform.framework.identity.collab.OutboxStore outboxStore(com.ash.drishtiplatform.framework.identity.collab.CollabProperties props,
            IdentityRepositories.Outbox outbox, TransactionTemplate identityTransactions, com.ash.drishtiplatform.framework.identity.collab.CollabContent.Content collabContent) {
        if (collabContent.isPresent()) {
            return collabContent.get().outbox();
        }
        return props.jpa() ? new com.ash.drishtiplatform.framework.identity.collab.JpaOutboxStore(outbox, identityTransactions)
                : new com.ash.drishtiplatform.framework.identity.collab.FileOutboxStore(java.nio.file.Path.of(props.dir()));
    }

    @Bean
    public com.ash.drishtiplatform.framework.identity.collab.ThreadStore threadStore(com.ash.drishtiplatform.framework.identity.collab.CollabProperties props,
            IdentityRepositories.Threads threads, IdentityRepositories.Comments comments, IdentityRepositories.Revisions revisions,
            IdentityRepositories.Mentions mentions, IdentityRepositories.Follows follows,
            TransactionTemplate identityTransactions, com.ash.drishtiplatform.framework.identity.collab.Seal.Store seals, com.ash.drishtiplatform.framework.identity.collab.CollabContent.Content collabContent) {
        com.ash.drishtiplatform.framework.identity.collab.ThreadStore inner = collabContent.isPresent() ? collabContent.get().threads()
                : props.jpa() ? new com.ash.drishtiplatform.framework.identity.collab.JpaThreadStore(threads, comments, revisions, mentions, follows, identityTransactions)
                : new com.ash.drishtiplatform.framework.identity.collab.FileThreadStore(java.nio.file.Path.of(props.dir()));
        return com.ash.drishtiplatform.framework.identity.collab.Seals.sealing(inner, seals);
    }

    @Bean
    public com.ash.drishtiplatform.framework.identity.collab.HoldStore holdStore(com.ash.drishtiplatform.framework.identity.collab.CollabProperties props,
            IdentityRepositories.Holds holds, TransactionTemplate identityTransactions, com.ash.drishtiplatform.framework.identity.collab.Seal.Store seals,
            com.ash.drishtiplatform.framework.identity.collab.CollabContent.Content collabContent) {
        com.ash.drishtiplatform.framework.identity.collab.HoldStore inner = collabContent.isPresent() ? collabContent.get().holds()
                : props.jpa() ? new com.ash.drishtiplatform.framework.identity.collab.JpaHoldStore(holds, identityTransactions) : new com.ash.drishtiplatform.framework.identity.collab.FileHoldStore(java.nio.file.Path.of(props.dir()));
        return com.ash.drishtiplatform.framework.identity.collab.Seals.sealing(inner, seals);
    }

    public static void requireSingleServerForFiles(com.ash.drishtiplatform.framework.identity.collab.CollabProperties props, IdentityProperties id) {
        if ("file".equals(props.store()) && !id.sqlite()) {
            throw new IllegalStateException("drishti.collab.store=file keeps shares on this server only, but drishti.identity.database-url "
                    + "is a shared database: use drishti.collab.store=jpa");
        }
    }

    /**
     * Business intelligence (Rupaka): workspaces, items, versions and marks. {@code drishti.items.store: content} (the default) keeps them in the content
     * store, which every node of a cluster reaches; {@code jpa} keeps them in
     * this node's identity database (docs/architecture/DATA_ARCHITECTURE.md › The content store: user content every node reaches, section 9).
     */
    @Bean
    public com.ash.drishtiplatform.framework.identity.items.ItemStore biStore(IdentityRepositories.BiWorkspaces workspaces, IdentityRepositories.BiMembers members,
            IdentityRepositories.BiItems items, IdentityRepositories.BiVersions versions, IdentityRepositories.BiRevisions revisions,
            IdentityRepositories.BiEvents events, IdentityRepositories.BiUserItems marks, IdentityRepositories.BiUsages usage, IdentityRepositories.BiSettings settings,
            TransactionTemplate identityTransactions, com.ash.drishtiplatform.framework.identity.content.ContentStore content, org.springframework.core.env.Environment env) {
        com.ash.drishtiplatform.framework.identity.items.JpaItemStore jpa = new com.ash.drishtiplatform.framework.identity.items.JpaItemStore(workspaces, members, items, versions, revisions, events, marks,
                usage, settings, identityTransactions);
        String raw = env.getProperty("drishti.items.store", "content").trim();
        if (raw.equals(System.getenv("DRISHTI_ITEMS_STORE")) && !"jpa".equalsIgnoreCase(raw) && !"content".equalsIgnoreCase(raw)) {
            raw = "content";        // DRISHTI_ITEMS_STORE is the BI store folder (drishti.analytics.query.store-dir); relaxed binding also offers it here
        }
        String kind = raw.toLowerCase(java.util.Locale.ROOT);
        if ("jpa".equals(kind)) {
            return jpa;
        }
        if (!"content".equals(kind)) {
            throw new IllegalStateException("drishti.items.store is '" + kind + "': use content (the default) or jpa");
        }
        String node = env.getProperty("drishti.net.node-id", "");
        com.ash.drishtiplatform.framework.identity.items.ContentItemStore store = new com.ash.drishtiplatform.framework.identity.items.ContentItemStore(content,
                node.isBlank() ? com.ash.drishtiplatform.framework.identity.content.ContentStoreNodes.localName(env.getProperty("server.port", "")) : node,
                org.springframework.boot.convert.DurationStyle.detectAndParse(env.getProperty("drishti.items.store-list-ttl", "1s")).toMillis());
        return store;
    }

    @Bean
    public RoleStore roleStore(IdentityRepositories.Roles roles, TransactionTemplate identityTransactions, JpaAuditLog auditLog) {
        return new RoleStore(roles, identityTransactions, auditLog);
    }

    @Bean
    public ApiTokenStore apiTokenStore(IdentityRepositories.ApiTokens tokens, TransactionTemplate identityTransactions, JpaAuditLog auditLog) {
        return new ApiTokenStore(tokens, identityTransactions, auditLog);
    }

    /** Console sign-in sessions: opened at sign-in, checked per request by the console, ended at sign-out. */
    @Bean
    public SessionStore sessionStore(IdentityRepositories.Sessions sessions, TransactionTemplate identityTransactions, JpaAuditLog auditLog) {
        return new SessionStore(sessions, identityTransactions, auditLog);
    }

    /** Who read what ({@code drishti.access-log.keep-days}, 90; {@code queue}, 100000 events waiting at most). */
    @Bean(destroyMethod = "close")
    public AccessLog accessLog(IdentityRepositories.Access access, TransactionTemplate identityTransactions,
            @org.springframework.beans.factory.annotation.Value("${drishti.access-log.keep-days:90}") int keepDays,
            @org.springframework.beans.factory.annotation.Value("${drishti.access-log.queue:100000}") int queue,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.jobs.JobService> jobs) {
        AccessLog log = new AccessLog(access, identityTransactions, keepDays, queue);
        log.schedulePrune(jobs.getIfAvailable());
        return log;
    }

    /**
     * The administrators' switches of commands and packs (docs/guides/ADMIN_GUIDE.md): this database is their system of record; Drishti*net
     * spreads them (the server wires the gossip and names the node).
     */
    @Bean
    public SwitchLedger switchLedger(IdentityRepositories.Switches switches, IdentityRepositories.SwitchLog switchLog,
            TransactionTemplate identityTransactions, org.springframework.core.env.Environment env, OverrideStore overrides) {
        SwitchLedger ledger = new SwitchLedger(switches, switchLog, identityTransactions, nodeName(env), java.time.Clock.systemUTC());
        ledger.companion(overrides);                        // the Admin-edited documents travel with the switches (one hash, one pull)
        return ledger;
    }

    /**
     * The documents administrators edit in Admin (a connector's override): this database holds them, the server never writes the operator's
     * files. Drishti*net spreads them like the switches ({@code drishti.overrides.keep}: how many earlier texts of a document are kept).
     */
    @Bean
    public OverrideStore overrideStore(IdentityRepositories.Overrides overrides, IdentityRepositories.OverrideLog overrideLog,
            TransactionTemplate identityTransactions, org.springframework.core.env.Environment env,
            @org.springframework.beans.factory.annotation.Value("${drishti.overrides.keep:50}") int keep) {
        return OverrideStore.jpa(overrides, overrideLog, identityTransactions, nodeName(env), java.time.Clock.systemUTC(), keep);
    }

    @Bean
    public PackStateStore packStateStore(JpaAuditLog auditLog, SwitchLedger switches) {
        return new PackStateStore(auditLog, switches);
    }

    /** Host applications for embedded views (Drishti Elements); the limits are the defaults a new registration gets. */
    @Bean
    public EmbedAppStore embedAppStore(IdentityRepositories.EmbedApps apps, TransactionTemplate identityTransactions, JpaAuditLog auditLog,
            org.springframework.core.env.Environment env, com.ash.drishtiplatform.framework.identity.content.ContentStore content) {
        EmbedAppRows rows = EmbedAppRows.of(apps);
        if (!"jpa".equalsIgnoreCase(env.getProperty("drishti.embed.store", "content").trim())) {
            rows = new EmbedAppRows.Content(content);
        }
        return new EmbedAppStore(rows, identityTransactions, auditLog,
                Boolean.parseBoolean(env.getProperty("drishti.embed.allow-wildcard-origins", "false")),
                Integer.parseInt(env.getProperty("drishti.embed.token-max-seconds", "900")),
                Integer.parseInt(env.getProperty("drishti.embed.limits.views-per-minute", "600")),
                Integer.parseInt(env.getProperty("drishti.embed.limits.views-per-user-per-minute", "60")));
    }

    /**
     * Servers that share one database (PostgreSQL) see each other's role and pack changes within
     * {@code drishti.identity.refresh-seconds} (15): the snapshots every check reads are re-read on that interval.
     */
    @Bean(destroyMethod = "shutdownNow")
    public java.util.concurrent.ScheduledExecutorService identityRefresher(RoleStore roles, EmbedAppStore embedApps,
            org.springframework.core.env.Environment env, com.ash.drishtiplatform.framework.identity.content.TxContentStore contentTransactions, SwitchLedger switches) {
        long every = Long.parseLong(env.getProperty("drishti.identity.refresh-seconds", "15"));
        var exec = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().name("drishti-identity-refresh").factory());
        exec.scheduleWithFixedDelay(() -> {
            try {
                roles.refresh();
                switches.refresh();
                embedApps.refresh();
                contentTransactions.recover();
            } catch (RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger(IdentityConfiguration.class).warn("identity refresh failed: {}", e.getMessage());
            }
        }, every, every, java.util.concurrent.TimeUnit.SECONDS);
        return exec;
    }

    @Bean
    public UserService userService(JpaUserStore store, JpaAuditLog auditLog, PreferenceStore preferences, IdentityProperties props,
            RoleNames roles) {
        UserService s = new UserService(store, new PasswordHasher(props.iterations()), auditLog, props, roles);
        s.seedIfEmpty();
        return s;
    }
}
