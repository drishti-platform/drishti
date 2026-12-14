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
package com.ash.drishtiplatform.framework.server.items;

import com.ash.drishtiplatform.api.extension.Extensions;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.items.ItemStore;
import java.util.List;
import java.util.function.Predicate;

/**
 * What the BI item store asks of the BI product (the {@code rupaka} module) about the items that are the product's own: a report or a board. The store
 * keeps every item (datasets, models, tables, reports, boards, notebooks, Python items, themes), their workspaces, versions and approval steps; what it
 * cannot know without the report grammar it asks here. A site with no {@code rupaka} module has none: {@link #NONE} accepts every body, knows no board and
 * finds no report that reads a dataset (a dataset publish then has nothing to break). The module provides one as a bean or a service
 * ({@code Extensions}); the platform declares the type ({@code BiConfiguration}).
 */
public interface ItemHooks {

    /** No product: every default is the answer of a site that has no reports. */
    ItemHooks NONE = new ItemHooks() { };

    /** The hooks of the loaded module; {@link #NONE} when no module provides any. */
    static ItemHooks current() {
        List<ItemHooks> all = Extensions.of(ItemHooks.class);
        return all.isEmpty() ? NONE : all.get(0);
    }

    /** Refuses (a {@code DrishtiException} with the product's code) a report or board whose body cannot be published; does nothing for any other kind. */
    default void checkOnPublish(ItemStore.Item i) {
    }

    /** True for a report with board pages, shown as a board. */
    default boolean isBoard(String kind, String body) {
        return false;
    }

    /** The report body a new board of {@code content} becomes (a board is a report with board pages); null when the item keeps its own body. */
    default String boardOnCreate(String content, String title) {
        return null;
    }

    /** A board, or a report's board pages, shows other reports: those must be published before the board is {@code verb}. */
    default void requirePublishedReports(ItemStore.Item board, String verb) {
    }

    /** A 2.3 board file of the BI folder read as the report with board pages it now is; null when it does not parse (or there is no product). */
    default String boardFileToReport(String text, String file) {
        return null;
    }

    /** A problem found in an uploaded report or board file: where, what, and whether it is an error (else a warning). */
    record BodyProblem(String path, String message, boolean error) {
    }

    /** The problems of an uploaded file of a kind the product owns ({@code report}, {@code board}); none for any other kind. */
    default List<BodyProblem> problems(String kind, String text) {
        return List.of();
    }

    /** What publishing a dataset or table does to the reports that read it; null when it concerns none (not a table, or no reports). */
    default PublishImpact publishImpact(ItemStore.Item dataset, boolean applyRenames) {
        return null;
    }

    /** The effect of one dataset publish on the reports that read it (what the item store reports and refuses). */
    interface PublishImpact {

        /** The new version removes or renames something a report may use. */
        boolean breaking();

        /** Published reports are among those broken. */
        boolean breaksPublished();

        /** How many published reports are broken. */
        int publishedCount();

        /** The refusal text: the reports {@code canRead} lets the caller see by name, the rest counted. */
        String refusal(String datasetTitle, Predicate<ItemStore.Item> canRead);

        /** The published reports that are broken. */
        List<ItemStore.Item> publishedReports();

        /** The warnings of a publish that breaks reports (what was removed and which published report uses it). */
        List<String> warnings();

        /** Rewrites the reports that only lose renamed names (published as a new version of the dataset, {@code version}); the warnings to show. */
        List<String> applyRenames(Principal p, int version, String datasetTitle);
    }
}
