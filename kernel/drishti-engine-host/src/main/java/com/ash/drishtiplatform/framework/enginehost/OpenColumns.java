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
package com.ash.drishtiplatform.framework.enginehost;

import java.util.AbstractSet;
import java.util.Collections;
import java.util.Iterator;
import java.util.function.Predicate;

/**
 * The columns an OPEN input's table offers: the caller names the columns, so the set cannot be listed, only asked ({@code contains}). A column is
 * offered when some bound kind serves it: its source keeps it as a column, or says nothing about its columns (a source that cannot say, as
 * every asked column is tried). It lists nothing ({@code size} 0), so an engine's "which of mine are missing" check
 * ({@code table.columns().contains(c)}) is exact and a column no kind keeps is named missing instead of read as nulls.
 */
final class OpenColumns extends AbstractSet<String> {

    private final Predicate<String> offered;

    OpenColumns(Predicate<String> offered) {
        this.offered = offered;
    }

    @Override
    public boolean contains(Object c) {
        return c instanceof String s && offered.test(s);
    }

    @Override
    public Iterator<String> iterator() {
        return Collections.emptyIterator();
    }

    @Override
    public int size() {
        return 0;
    }
}
