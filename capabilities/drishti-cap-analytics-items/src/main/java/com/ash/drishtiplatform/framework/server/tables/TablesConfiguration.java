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
package com.ash.drishtiplatform.framework.server.tables;

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.framework.engine.ViewPipeline;
import com.ash.drishtiplatform.framework.server.data.DataViewService;
import com.ash.drishtiplatform.framework.server.edition.EditionCommands;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import com.ash.drishtiplatform.framework.server.sources.DeclaredScans;
import com.ash.drishtiplatform.framework.tables.read.TableReads;
import com.ash.drishtiplatform.rachana.wire.TableRows;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * The virtual tables' beans ({@code drishti.tables.*}, rupaka/TABLES_AND_MODELS.md section 7a): the catalogue under the tables kind of the one resolution and the
 * reads for a viewer (the request's {@link com.ash.drishtiplatform.framework.engine.ViewerContext}: who, their attributes, masks and kinds), and the view
 * pipeline's port for panels whose source is a virtual table (docs/architecture/ARCHITECTURE.md V13).
 */
@Configuration
public class TablesConfiguration {

    @Bean
    public TablesService tablesService(Environment env, DataViewService data, com.ash.drishtiplatform.framework.engine.source.SourceRouter router,
            EditionCommands edition, SecurityProperties security, com.ash.drishtiplatform.framework.identity.items.ItemStore store,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.tables.catalog.PersonalTables> personal,
            org.springframework.beans.factory.ObjectProvider<DeclaredScans> scans) {
        var dir = com.ash.drishtiplatform.framework.packs.PackPaths.resourceDirs(env).get("tables");     // the one resolution's folders
        Path root = (dir.kernel() != null ? dir.kernel() : dir.site()).toAbsolutePath().normalize();
        long maxRows = env.getProperty("drishti.tables.read-max-rows", Long.class, 2_000_000L);
        long warn = env.getProperty("drishti.tables.scan-warn-rows", Long.class, 1_000_000L);
        TablesService tables = new TablesService(root, data, router, edition, security::enabled, maxRows, warn, java.time.Clock.systemUTC());
        tables.site(dir.site());    // the site's own tables: the only layer Admin writes
        tables.resolved(() -> com.ash.drishtiplatform.framework.packs.PackPaths.scan(env, "tables"));                                                          // the files come from the one resolution (module, site, kernel)
        tables.itemStore(new BiItemTableStore(store));
        tables.domains(com.ash.drishtiplatform.framework.server.modules.DomainFolders.on(env));    // an off module's tables and models are not read                     // the editors' published tables and models beside the files (Q16)
        personal.ifAvailable(tables::personalTables);                  // personal tables (personal:<name>, TableScope): the declared-entry store's, when there is one
        scans.ifAvailable(tables::declaredScans);                      // their columnar read branch (k4): read in place by the query engine
        return tables;
    }

    /** The editors of tables, models and Python-driven tables (docs/architecture/THIN_CONSOLE_DESIGN.md sections 8.7.1 to 8.7.4): their API is {@link EditorController}. */
    @Bean
    public EditorService tablesEditorService(TablesService tables, DataViewService data, com.ash.drishtiplatform.framework.server.security.Entitlements entitlements,
            com.ash.drishtiplatform.framework.server.items.ItemAccess access, com.ash.drishtiplatform.framework.server.items.ItemService bi, com.ash.drishtiplatform.framework.identity.PreferenceStore preferences,
            com.ash.drishtiplatform.framework.server.security.RoleCatalog roles, SecurityProperties security) {
        EditorService editors = new EditorService(tables, data, entitlements, access, bi, preferences, roles, security.enabled());
        return editors;
    }

    /** A Sutra panel's {@code source: { table }}: the table read for the page's viewer, its rows as objects of its columns. */
    @Bean
    public TableRows sutraTableRows(TablesService tables, ViewPipeline pipeline) {
        TableRows rows = (masker, table, date) -> {
            com.ash.drishtiplatform.framework.engine.ViewerContext who = masker instanceof com.ash.drishtiplatform.framework.engine.ViewerContext v ? v
                    : com.ash.drishtiplatform.framework.engine.ViewerContext.of(d -> DataNode.of(masker.mask(d)), masker::mayOpen);
            try {
                TableReads.Read r = tables.read(tables.reads(who), who, table, date == null ? null : date.toString(), null, null);
                List<com.ash.drishtiplatform.rachana.api.Node> out = new ArrayList<>(r.rows().size());
                for (List<Object> row : r.rows()) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    for (int i = 0; i < r.columns().size(); i++) {
                        Object v = row.get(i);
                        m.put(r.columns().get(i), DataNode.MASK.equals(v) ? DataNode.masked() : v);
                    }
                    out.add(DataNode.of(m));
                }
                return out;
            } catch (DrishtiException e) {
                throw new TableRows.Refused(e.getMessage());
            }
        };
        pipeline.tables(rows);
        return rows;
    }
}
