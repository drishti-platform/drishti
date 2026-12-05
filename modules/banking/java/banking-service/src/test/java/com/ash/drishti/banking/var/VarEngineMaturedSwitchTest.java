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
package com.ash.drishti.banking.var;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishti.kernel.api.services.EngineAnswer;
import com.ash.drishti.kernel.api.services.EngineColumn;
import com.ash.drishti.kernel.api.services.EngineTable;
import java.lang.reflect.Proxy;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * i9a mini-drill gap 1: the tree's matured switch on the engine path names the date's grain as the in-tree tree does (positions, trades,
 * items), from the engine's index ({@code scope-index.SUPPLIED}), without opening the in-tree date; the shape is the in-tree one.
 */
@Tag("module")
@Tag("module-banking")
class VarEngineMaturedSwitchTest {

    @Test
    void theEngineIndexNamesTheGrainAsTheInTreeTreeDoes() {
        assertThat(book(true, true, true).grainWord()).isEqualTo("positions");
        assertThat(book(false, false).grainWord()).isEqualTo("trades");
        assertThat(book(true, false).grainWord()).isEqualTo("items");
        assertThat(book().grainWord()).as("no records: as in-tree, items").isEqualTo("items");
    }

    @Test
    void theEngineSwitchHasTheInTreeShape() {
        Map<String, Object> off = VarViews.maturedSwitch(book(true, true).grainWord(), false, 0, null);
        assertThat(off).containsEntry("grain", "positions").containsEntry("on", false).containsEntry("kept", 0).doesNotContainKey("why");
        Map<String, Object> dropped = VarViews.maturedSwitch("trades", true, 3, "too many");
        assertThat(dropped).containsEntry("why", "too many").containsEntry("note", VarMaturedSwitch.NOT_OFFICIAL).containsEntry("kept", 3);
    }

    /** A book of an index answer with one row per flag (SUPPLIED as given), no positions. */
    private static EngineScopeBook book(boolean... supplied) {
        EngineTable idx = (EngineTable) Proxy.newProxyInstance(EngineTable.class.getClassLoader(), new Class<?>[] {EngineTable.class},
                (p, m, a) -> switch (m.getName()) {
                    case "rows" -> supplied.length;
                    case "column" -> column((String) a[0], supplied);
                    case "name" -> "scope-index";
                    default -> null;
                });
        EngineAnswer answer = (EngineAnswer) Proxy.newProxyInstance(EngineAnswer.class.getClassLoader(), new Class<?>[] {EngineAnswer.class},
                (p, m, a) -> "table".equals(m.getName()) && "scope-index".equals(a[0]) ? idx : null);
        return new EngineScopeBook(answer);
    }

    private static EngineColumn column(String name, boolean[] supplied) {
        return (EngineColumn) Proxy.newProxyInstance(EngineColumn.class.getClassLoader(), new Class<?>[] {EngineColumn.class},
                (p, m, a) -> switch (m.getName()) {
                    case "name" -> name;
                    case "integer" -> (long) (int) a[0];                   // ORDINAL = row; POSITION = row
                    case "flag" -> "SUPPLIED".equals(name) && supplied[(int) a[0]];
                    case "isNull" -> false;
                    case "value", "text" -> "T" + a[0];
                    case "number" -> 0d;
                    default -> null;
                });
    }
}
