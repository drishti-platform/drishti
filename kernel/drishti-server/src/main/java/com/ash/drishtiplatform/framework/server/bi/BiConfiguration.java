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
@EnableConfigurationProperties({BiProperties.class, BiGovProperties.class})
public class BiConfiguration {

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
    public BiNotifier biNotifier(BiGovProperties props, InboxService inbox, InboxHub hub, UserService users, Principals principals, BiAccess access, Entitlements entitlements,
            BiStore store) {
        return new BiNotifier(props::tellPeople, inbox, hub, users, principals, access::has, r -> BiAccess.rank(r) >= BiAccess.rank("member"), entitlements, store);
    }

    @Bean
    public BiService biService(BiProperties props, BiStore store, BiFolder folder, BiAccess access, AuditLog audit, UserService users, RoleCatalog roles,
            PackAccess packs, Entitlements entitlements, GovernanceProperties governance, SecurityProperties security, BiGovProperties gov,
            BiNotifier notifier) {
        return new BiService(props, store, folder, access, audit, users, roles, packs, entitlements, governance, security, gov, notifier);
    }

    /** The BI product's hooks into the item store (reports and boards: what their bodies must be to publish, and what a dataset publish does to them) come from the {@code rupaka} module, collected live. */
    @Bean
    public com.ash.drishtiplatform.framework.server.modules.host.ModuleSpi biItemHooksSpi() {
        return new com.ash.drishtiplatform.framework.server.modules.host.ModuleSpi(BiItemHooks.class, com.ash.drishtiplatform.framework.module.runtime.Contributions.Surface.SPI);
    }
}
