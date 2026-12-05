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

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("module")
@Tag("module-banking")
class IdSlotsTest {

    private static int h(String s) {
        int x = s.hashCode();
        return x ^ (x >>> 16);
    }

    @Test
    void findAnswersTheLowestIndexOfEachId() {
        int n = 200_000;
        String[] ids = new String[n];
        for (int i = 0; i < n; i++) {
            ids[i] = i < n - 1_000 ? "ID-" + i : "ID-" + (i - (n - 1_000));      // the last 1,000 repeat the first 1,000
        }
        IdSlots s = new IdSlots(n);
        for (int i = 0; i < n; i++) {
            int at = i;
            s.put(h(ids[i]), i, j -> ids[j].equals(ids[at]));
        }
        for (int i = 0; i < n - 1_000; i += 7) {
            String id = ids[i];
            assertThat(s.find(h(id), j -> ids[j].equals(id))).isEqualTo(i);
        }
        assertThat(s.find(h("ID-5"), j -> ids[j].equals("ID-5"))).isEqualTo(5);
        assertThat(s.find(h("absent"), j -> ids[j].equals("absent"))).isEqualTo(-1);
        assertThat(s.length()).isEqualTo(524_288);
    }

    @Test
    void idsThatCollideByHashAreToldApart() {
        String[] ids = {"Aa", "BB", "AaAa", "BBBB", "AaBB", "BBAa"};            // all share String.hashCode within pairs
        IdSlots s = new IdSlots(ids.length);
        for (int i = 0; i < ids.length; i++) {
            int at = i;
            s.put(7, i, j -> ids[j].equals(ids[at]));                           // one hash for all: the worst case
        }
        for (int i = 0; i < ids.length; i++) {
            String id = ids[i];
            assertThat(s.find(7, j -> ids[j].equals(id))).isEqualTo(i);
        }
        assertThat(s.find(7, j -> false)).isEqualTo(-1);
    }

    @Test
    void emptyAndSingleTablesTerminate() {
        assertThat(new IdSlots(0).find(1, j -> true)).isEqualTo(-1);
        IdSlots one = new IdSlots(1);
        one.put(3, 0, j -> false);
        assertThat(one.find(9, j -> false)).isEqualTo(-1);
        assertThat(one.find(3, j -> j == 0)).isEqualTo(0);
    }
}
