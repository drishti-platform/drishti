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

import java.util.function.IntPredicate;

/**
 * An open-addressing table of indexes into someone else's id list: it holds only {@code int}s (index + 1, 0 = empty), never an id, so a
 * book of a million trades carries 4 bytes a slot where a {@code HashMap<String,Integer>} carried about 120. The ids stay where they are
 * (a column of the answer); the caller says whether an index holds the id it looks for.
 */
final class IdSlots {

    private final int[] slots;
    private final int mask;

    /** A table sized for {@code n} puts: the smallest power of two at or above {@code n x 4 / 3} (and above n, so a probe always ends). */
    IdSlots(int n) {
        long want = Math.max(2L, (4L * n + 2) / 3);
        int len = 2;
        while (len < want) {
            len <<= 1;
        }
        slots = new int[len];
        mask = len - 1;
    }

    /** Puts {@code index} for a hash; a slot whose index {@code sameId} accepts is left as it is: the first index wins. */
    void put(int hash, int index, IntPredicate sameId) {
        int i = hash & mask;
        for (int probes = 0; probes < slots.length; probes++, i = (i + 1) & mask) {
            int s = slots[i];
            if (s == 0) {
                slots[i] = index + 1;
                return;
            }
            if (sameId.test(s - 1)) {
                return;
            }
        }
    }

    /** The index {@code matches} accepts among those put under the hash's probe run; -1 when none. */
    int find(int hash, IntPredicate matches) {
        int i = hash & mask;
        for (int probes = 0; probes < slots.length; probes++, i = (i + 1) & mask) {
            int s = slots[i];
            if (s == 0) {
                return -1;
            }
            if (matches.test(s - 1)) {
                return s - 1;
            }
        }
        return -1;
    }

    int length() {
        return slots.length;
    }

    long bytes() {
        return 16L + 4L * slots.length;
    }
}
