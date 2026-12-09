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
package com.ash.drishtiplatform.framework.server.switches;

import java.util.ArrayList;
import java.util.List;

/**
 * What depends on a kind (a command's kind, a Sutra's name), as Admin shows it before something is switched off or approved. Given by the
 * artifact service; a start without it counts nothing.
 */
public interface ImpactLookup {

    /** The dependants of {@code kind} for {@code command} (the name Admin asks about). */
    Impact ofKind(String command, String kind);

    /** One named dependant. */
    public record Item(String name, String owner, String detail) {}

    /** All dependants of one category (the API shows the first 25; actions use all). */
    public record Group(String category, String label, int count, List<Item> items) {}

    /**
     * @param kind pack, connector or bi
     * @param subtype for bi: dataset, report, board, notebook or python
     * @param templated true when a loaded pack's connector template would write the connector back (connectors only)
     * @param templatePack the pack whose template it is
     * @param notes what the administrator should read before choosing
     */
    public record Impact(String kind, String subtype, String name, List<Group> groups, int total, boolean templated, String templatePack, List<String> notes) {

        public boolean blocked() {
            return total > 0;
        }

        /** One line for the audit trail and the archive record. */
        public String summary() {
            if (groups.isEmpty()) {
                return "nothing depends on it";
            }
            List<String> parts = new ArrayList<>();
            groups.forEach(g -> parts.add(g.label() + " (" + g.count() + ")"));
            return String.join(", ", parts);
        }
    }
}
