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
package com.ash.drishtiplatform.framework.tables.catalog;

import com.ash.drishtiplatform.framework.tables.def.TableDef;
import java.util.List;

/**
 * Where one person's personal tables come from ({@code personal:<name>}, {@link com.ash.drishtiplatform.api.kernel.data.TableScope}): asked for
 * one owner at a time, never for "all". The declared-entry store implements it; until then a server has none ({@link #NONE}).
 */
public interface PersonalTables {

    /** No personal tables. */
    PersonalTables NONE = owner -> List.of();

    /** The personal tables of {@code owner} (a signed-in user's name), each named {@code personal:<name>}. */
    List<TableDef> tables(String owner);

    /**
     * A stamp that changes whenever {@code owner}'s personal tables change (added, edited, removed): part of every key under which a viewer's
     * catalogue, or what it read, is kept. By default the definitions' own hash.
     */
    default String stamp(String owner) {
        return Integer.toHexString(tables(owner).hashCode());
    }
}
