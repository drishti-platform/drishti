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
package com.ash.drishtiplatform.framework.server.analytics.items;

import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.identity.items.ItemStore;
import com.ash.drishtiplatform.framework.server.analytics.host.AnalyticsAccess;
import com.ash.drishtiplatform.framework.server.analytics.host.BiNotifier;
import com.ash.drishtiplatform.framework.server.collab.InboxHub;
import com.ash.drishtiplatform.framework.server.collab.InboxService;
import com.ash.drishtiplatform.framework.server.collab.Principals;
import com.ash.drishtiplatform.framework.server.governance.GovernanceProperties;
import com.ash.drishtiplatform.framework.server.items.ItemAccess;
import com.ash.drishtiplatform.framework.server.items.ItemFolder;
import com.ash.drishtiplatform.framework.server.items.ItemGovProperties;
import com.ash.drishtiplatform.framework.server.items.ItemKinds;
import com.ash.drishtiplatform.framework.server.items.ItemProperties;
import com.ash.drishtiplatform.framework.server.items.ItemRules;
import com.ash.drishtiplatform.framework.server.items.ItemService;
import com.ash.drishtiplatform.framework.server.model.ModelItemRules;
import com.ash.drishtiplatform.framework.server.model.mq.ModelItems;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import com.ash.drishtiplatform.framework.server.security.RoleCatalog;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Beans of business intelligence phases 1 and 4: the powers, the BI folder reader, the service, and publishing and governance. */
@Configuration
@EnableConfigurationProperties({ItemProperties.class, ItemGovProperties.class})
public class BiConfiguration {

    @Bean
    public ItemAccess biAccess(SecurityProperties security, RoleCatalog roles) {
        return new ItemAccess(security, roles);
    }

    /** The BI pages (/bi/...) are closed to a person without the bi power: a link to one is drawn disabled with these words (DoorGate). */
    @Bean
    public com.ash.drishtiplatform.framework.identity.DoorGate biDoors(ItemAccess access) {
        return p -> access.has(p, ItemAccess.BI) ? java.util.List.of() : java.util.List.of(new com.ash.drishtiplatform.framework.identity.DoorGate.Closed(
                "/bi/", true, "needs the bi power: an administrator grants it on a role"));
    }

    @Bean(initMethod = "start", destroyMethod = "close")
    public ItemFolder biFolder(ItemProperties props, org.springframework.core.env.Environment env, ItemKinds kinds) {
        var dirs = com.ash.drishtiplatform.framework.packs.PackPaths.resourceDirs(env);      // the one resolution's folders
        var tables = dirs.get("tables");
        var items = dirs.get("rupaka");
        ItemFolder.refuseRetiredFolder(items.site(), kinds.byFolder().keySet());                           // the site's old bi/ folder: refused at start, naming rupaka/
        return new ItemFolder(props.dir(), tables.site().toString(), props.folderRefresh(), props.watch())
                .withKinds(kinds)
                .withDefaults(items.kernel(), tables.kernel())                    // the release's folders, apart from the site's (the files themselves come from the resolution)
                .withModuleDirs(kind -> com.ash.drishtiplatform.framework.packs.PackPaths.moduleDirs(env, kind))                 // the modules' own rupaka and tables folders are watched too
                .withResolution(kind -> com.ash.drishtiplatform.framework.packs.PackPaths.scan(env, kind), dirs)                                              // the shipped BI and table files: module, site, kernel (a name is unique across them)
                .withUploads(java.nio.file.Path.of(com.ash.drishtiplatform.framework.common.sources.UploadSpace.adminDir(com.ash.drishtiplatform.framework.packs.PackPaths.dataDir(env), env.getProperty("drishti.admin.bi-uploads-dir")), "bi"),
                        java.nio.file.Path.of(com.ash.drishtiplatform.framework.common.sources.UploadSpace.adminDir(com.ash.drishtiplatform.framework.packs.PackPaths.dataDir(env), env.getProperty("drishti.admin.bi-uploads-dir")), "tables"))       // Drishti's own: BI files uploaded in Admin
                .withDomains(com.ash.drishtiplatform.framework.server.modules.DomainFolders.on(env));
    }

    /** The module set changed (i9f MM06): the module BI and tables folders watched follow it, and the files are read again. */
    @Bean
    @org.springframework.core.annotation.Order(1)
    public com.ash.drishtiplatform.framework.server.modules.ModuleSetFollower biFolderFollower(ItemFolder folder) {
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
    public BiNotifier biNotifier(ItemGovProperties props, InboxService inbox, InboxHub hub, UserService users, Principals principals, ItemAccess access, Entitlements entitlements,
            ItemStore store) {
        return new BiNotifier(props::tellPeople, inbox, hub, users, principals, access::has, r -> ItemAccess.rank(r) >= ItemAccess.rank("member"), entitlements, store);
    }

    @Bean
    public ItemService biService(ItemProperties props, ItemStore store, ItemFolder folder, ItemAccess access, AuditLog audit, UserService users, RoleCatalog roles,
            PackAccess packs, Entitlements entitlements, GovernanceProperties governance, SecurityProperties security, ItemGovProperties gov,
            BiNotifier notifier, ItemKinds kinds, ItemRules rules) {
        return new ItemService(props, store, folder, access, audit, users, roles, packs, entitlements, governance, security, gov, notifier, kinds, rules);
    }

    /** The kinds of item: the model layer's (dataset, model, table), then the Analytics product's (report, board, notebook, python, theme and the folders their files come from). */
    @Bean
    public ItemKinds itemKinds() {
        return ProductItemKinds.all();
    }

    /** The rules of the model layer's kinds, for the item store. */
    @Bean
    public ItemRules itemRules() {
        return new ModelItemRules();
    }

    /** The model layer's view of the item store. */
    @Bean
    public ModelItems modelItems(ItemService items) {
        return new ItemServiceAsModelItems(items);
    }

    /** The analytics host's view of the powers. */
    @Bean
    public AnalyticsAccess analyticsAccess(ItemService items) {
        return new ItemServiceAsAnalyticsAccess(items);
    }
}
