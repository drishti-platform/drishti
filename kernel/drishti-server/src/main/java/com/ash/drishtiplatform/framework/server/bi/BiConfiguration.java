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
package com.ash.drishtiplatform.framework.server.bi;

import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.identity.bi.BiStore;
import com.ash.drishtiplatform.framework.server.bi.gov.ImpactAnalyzer;
import com.ash.drishtiplatform.framework.server.collab.InboxHub;
import com.ash.drishtiplatform.framework.server.collab.InboxService;
import com.ash.drishtiplatform.framework.server.collab.Principals;
import com.ash.drishtiplatform.framework.server.governance.GovernanceProperties;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import com.ash.drishtiplatform.framework.server.security.RoleCatalog;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import com.ash.drishtiplatform.framework.server.analytics.host.BiNotifier;

/** Beans of business intelligence phases 1 and 4: the powers, the BI folder reader, the service, and publishing and governance. */
@Configuration
@EnableConfigurationProperties({BiProperties.class, BiGovProperties.class, com.ash.drishtiplatform.framework.server.bi.ai.BiAiProperties.class})
public class BiConfiguration {

    /** The BI items a pack carries, in the upload check of Admin -> Packs. */
    @Bean
    public com.ash.drishtiplatform.framework.server.deploy.PackPart biPackPart() {
        return new com.ash.drishtiplatform.framework.server.deploy.PackPart() {
            @Override
            public String key() {
                return "bi";
            }

            @Override
            public Object summary(java.nio.file.Path root, String pack) {
                return PackBi.summary(root, pack);
            }
        };
    }

    @Bean
    public BiAccess biAccess(SecurityProperties security, RoleCatalog roles) {
        return new BiAccess(security, roles);
    }

    @Bean(initMethod = "start", destroyMethod = "close")
    public BiFolder biFolder(BiProperties props, org.springframework.core.env.Environment env) {
        var dirs = com.ash.drishtiplatform.framework.packs.PackPaths.resourceDirs(env);      // the one resolution's folders
        var tables = dirs.get("tables");
        var bi = dirs.get("bi");
        return new BiFolder(props.dir(), tables.site().toString(), props.folderRefresh(), props.watch())
                .withDefaults(bi.kernel(), tables.kernel())                    // the release's folders, apart from the site's (the files themselves come from the resolution)
                .withModuleDirs(kind -> com.ash.drishtiplatform.framework.packs.PackPaths.moduleDirs(env, kind))                 // the modules' own bi and tables folders are watched too
                .withResolution(kind -> com.ash.drishtiplatform.framework.packs.PackPaths.scan(env, kind), dirs)                                              // the shipped BI and table files: module, site, kernel (a name is unique across them)
                .withUploads(java.nio.file.Path.of(com.ash.drishtiplatform.framework.server.data.UploadFolders.dir(env), "bi"),
                        java.nio.file.Path.of(com.ash.drishtiplatform.framework.server.data.UploadFolders.dir(env), "tables"))       // Drishti's own: BI files uploaded in Admin
                .withDomains(com.ash.drishtiplatform.framework.server.modules.DomainFolders.on(env));
    }

    /** The module set changed (i9f MM06): the module BI and tables folders watched follow it, and the files are read again. */
    @Bean
    @org.springframework.core.annotation.Order(1)
    public com.ash.drishtiplatform.framework.server.modules.ModuleSetFollower biFolderFollower(BiFolder folder) {
        return new com.ash.drishtiplatform.framework.server.modules.ModuleSetFollower() {
            @Override
            public String name() {
                return "bi-folders";
            }

            @Override
            public void modulesChanged() {
                folder.modulesChanged();
            }
        };
    }

    @Bean
    public ImpactAnalyzer biImpact(BiStore store, BiFolder folder) {
        return new ImpactAnalyzer(store, folder);
    }

    @Bean
    public BiNotifier biNotifier(BiGovProperties props, InboxService inbox, InboxHub hub, UserService users, Principals principals, BiAccess access, Entitlements entitlements,
            BiStore store) {
        return new BiNotifier(props::tellPeople, inbox, hub, users, principals, access::has, r -> BiAccess.rank(r) >= BiAccess.rank("member"), entitlements, store);
    }

    @Bean
    public BiService biService(BiProperties props, BiStore store, BiFolder folder, BiAccess access, AuditLog audit, UserService users, RoleCatalog roles,
            PackAccess packs, Entitlements entitlements, GovernanceProperties governance, SecurityProperties security, BiGovProperties gov, ImpactAnalyzer impact,
            BiNotifier notifier) {
        return new BiService(props, store, folder, access, audit, users, roles, packs, entitlements, governance, security, gov, impact, notifier);
    }

    @Bean
    public PackBi packBi(BiBundles bundles, BiStore store, BiGovProperties gov, AuditLog audit) {
        return new PackBi(bundles, store, gov, audit);
    }

    @Bean
    public ImportLog importLog(BiGovProperties gov, org.springframework.core.env.Environment env) {
        String dir = gov.importsDir().isBlank() ? java.nio.file.Path.of(env.getProperty("drishti.data.dir", com.ash.drishtiplatform.framework.common.support.Roots.data()), "bi", "imports").toString() : gov.importsDir();
        return new ImportLog(java.nio.file.Path.of(dir), gov.importsKeep());
    }

    @Bean
    public BiBundles biBundles(BiService bi, BiStore store, BiAccess access, ImpactAnalyzer impact, BiGovProperties gov, BiProperties props, AuditLog audit, UserService users,
            RoleCatalog roles, PackAccess packs, ImportLog importLog) {
        return new BiBundles(bi, store, access, impact, gov, props, audit, users, roles, packs, importLog);
    }
}
